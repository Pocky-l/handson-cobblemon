package com.pockyl.handson_cobblemon.client.pc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import com.pockyl.handson_cobblemon.client.pc.wiki.WikiImages;
import com.pockyl.handson_cobblemon.client.pc.wiki.WikiLayout;
import com.pockyl.handson_cobblemon.client.pc.wiki.WikiNet;
import com.pockyl.handson_cobblemon.client.pc.wiki.WikiPages;
import com.pockyl.handson_cobblemon.client.pc.wiki.WikiPages.Location;

/**
 * The official Cobblemon wiki in a browser of the old desktop's time: back, forward, reload (stop while a page comes),
 * home, an address bar that opens a page by its name or searches the wiki, a status bar with the link under the cursor and
 * the progress, a scroll bar and the wheel. Pages are fetched live when the player opens one; links of the wiki are
 * followed inside the window, links elsewhere are only named in the status bar. Pages and pictures are kept while the game
 * runs.
 */
final class WikiApp implements PcApp {
    static final int WIDTH = 344;
    static final int HEIGHT = 242;
    /** Reading is not touching: the screen saver waits this long while the wiki is in front. */
    static final double SAVER_AFTER = 120.0;
    private static final String LANG = "handson_cobblemon.station.pc.wiki.";
    private static final int BAR = 22;
    private static final int STATUS = 12;
    private static final int SCROLLBAR = 9;
    private static final int MARGIN = 6;
    private static final int VIEW_TOP = BAR;
    private static final int VIEW_BOTTOM = HEIGHT - STATUS;
    private static final int VIEW_RIGHT = WIDTH - SCROLLBAR;
    private static final int VIEW_HEIGHT = VIEW_BOTTOM - VIEW_TOP;
    private static final int PAGE_TOP = 5;
    private static final int CONTENT_WIDTH = VIEW_RIGHT - 2 * MARGIN;
    private static final int STEP = 22;
    private static final int FIELD_X = 84;
    private static final int FIELD_RIGHT = 300;
    private static final int BUTTON = 18;
    private static final int BACK = 0;
    private static final int FORWARD = 1;
    private static final int RELOAD = 2;
    private static final int HOME = 3;
    private static final int GO = 4;
    private static final int[] BUTTON_X = {3, 22, 41, 60, 302};
    private static final int UP = 10;
    private static final int DOWN = 11;
    private static final int PAGE_UP = 12;
    private static final int PAGE_DOWN = 13;
    private static final int THUMB = 14;
    /** What a finger is on: the address field, a button of the window, a link of the page. */
    private static final Object FIELD = new Object();

    private record Button(int id) {
    }

    private record Link(int target) {
    }

    private static final Component WIKI = Component.translatable("handson_cobblemon.station.pc.app.wiki");

    /** Places the player went to, kept while the game runs, for the links' visited colour. */
    private static final Set<String> VISITED = new HashSet<>();

    private static final class Entry {
        Location location;
        WikiPages.Doc doc;
        double scroll;

        Entry(Location location) {
            this.location = location;
        }
    }

    private final Font font = Minecraft.getInstance().font;
    private final WikiField address;
    private final List<Entry> history = new ArrayList<>();
    private int index = -1;
    private WikiPages.Doc doc;
    private WikiLayout layout;
    private final Map<Integer, Integer> linkColors = new HashMap<>();
    private int visitedSeen = -1;
    private CompletableFuture<WikiPages.Loaded> pending;
    private Entry pendingEntry;
    private double pendingSince;
    private double scroll;
    private double target;
    private double lastFrame = now();
    private int pressed = -1;
    private double pressedAt;
    private double repeatAt;
    private int pressedLink = -1;
    private double thumbGrab;
    private boolean thumbDragging;
    private String note;
    private double noteUntil;
    private int mouseX = -1000;
    private int mouseY = -1000;
    private boolean finger;

    WikiApp() {
        address = new WikiField(font, FIELD_X + 3, 7, FIELD_RIGHT - FIELD_X - 6);
        go(Location.page(WikiNet.MAIN_PAGE, null));
    }

    @Override
    public PcDesktop.Kind kind() {
        return PcDesktop.Kind.WIKI;
    }

    @Override
    public Component title() {
        if (doc == null) {
            return WIKI;
        }
        return Component.literal(doc.title() + " - ").append(WIKI);
    }

    @Override
    public int width() {
        return WIDTH;
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    @Override
    public double saverAfter() {
        return SAVER_AFTER;
    }

    static double now() {
        return PcDesktop.now();
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Going places
    // ---------------------------------------------------------------------------------------------------------------

    /** Opens {@code location} as a new step in the history (the steps ahead dropped). */
    private void go(Location location) {
        if (location.isAnchorOnly()) {
            if (layout != null) {
                Integer at = layout.anchors.get(location.anchor());
                if (at != null) {
                    target = clampScroll(at - 2);
                }
            }
            return;
        }
        if (index >= 0) {
            history.get(index).scroll = target;
        }
        while (history.size() > index + 1) {
            history.remove(history.size() - 1);
        }
        Entry entry = new Entry(location);
        add(entry);
        open(entry, false);
    }

    private void add(Entry entry) {
        history.add(entry);
        if (history.size() > 100) {
            history.remove(0);
        }
        index = history.size() - 1;
    }

    /** Shows the history's entry: from memory when the page was seen, else fetched. */
    private void open(Entry entry, boolean fresh) {
        pending = null;
        pendingEntry = null;
        if (entry.location == null) {
            display(entry, entry.doc, entry.scroll);
            return;
        }
        if (entry.location.namespace().equals("special")) {
            display(entry, WikiPages.special(entry.location), 0.0);
            return;
        }
        WikiPages.Doc known = fresh ? null : WikiPages.cached(entry.location);
        if (known != null) {
            display(entry, known, entry.scroll);
            return;
        }
        pendingEntry = entry;
        pendingSince = now();
        pending = WikiPages.load(entry.location);
        if (doc == null) {
            address.setValue(entry.location.address());
        }
    }

    /** A fetch that ended: its page, or the error page. */
    private void poll() {
        if (pending == null || !pending.isDone()) {
            return;
        }
        CompletableFuture<WikiPages.Loaded> done = pending;
        Entry entry = pendingEntry;
        pending = null;
        pendingEntry = null;
        WikiPages.Doc made;
        try {
            made = WikiPages.doc(done.join(), entry.location);
            WikiPages.keep(made, entry.location);
        } catch (RuntimeException e) {
            made = WikiPages.failed(WikiNet.problemOf(e), entry.location);
        }
        display(entry, made, entry.scroll);
    }

    private void display(Entry entry, WikiPages.Doc shown, double at) {
        doc = shown;
        if (shown.location() != null) {
            Location found = shown.location().withoutAnchor();
            if (entry.location != null && entry.location.anchor() != null && found.title() != null) {
                found = Location.page(found.title(), entry.location.anchor());
            }
            entry.location = found;
            VISITED.add(found.withoutAnchor().key());
        } else {
            entry.location = null;
            entry.doc = shown;
        }
        String subtitle = shown.wiki() ? Component.translatable(LANG + "from").getString() : "";
        layout = WikiLayout.build(shown.content(), shown.error() ? "" : shown.title(), subtitle, CONTENT_WIDTH, font);
        linkColors.clear();
        double place = at;
        if (entry.location != null && entry.location.anchor() != null && at <= 0.0) {
            Integer anchor = layout.anchors.get(entry.location.anchor());
            if (anchor != null) {
                place = anchor - 2;
            }
        }
        scroll = clampScroll(place);
        target = scroll;
        if (!address.focused()) {
            address.setValue(shown.address());
        }
    }

    private void back() {
        if (index > 0) {
            history.get(index).scroll = target;
            index--;
            open(history.get(index), false);
        }
    }

    private void forward() {
        if (index < history.size() - 1) {
            history.get(index).scroll = target;
            index++;
            open(history.get(index), false);
        }
    }

    private void reload() {
        if (pending != null) {
            pending = null;
            pendingEntry = null;
            note(Component.translatable(LANG + "stopped").getString());
            return;
        }
        if (index < 0) {
            return;
        }
        Entry entry = history.get(index);
        entry.scroll = target;
        WikiImages.forgetFailed();
        if (entry.location != null) {
            WikiPages.forget(entry.location);
        }
        open(entry, true);
    }

    /** What the address bar's words lead to: a page, a search, or the page saying other sites do not open here. */
    private void submit() {
        String typed = address.value().trim();
        address.blur();
        if (typed.isEmpty()) {
            address.setValue(doc != null ? doc.address() : "");
            return;
        }
        Location location = WikiPages.typed(typed);
        if (location != null) {
            go(location);
            if (doc != null && pending != null) {
                address.setValue(location.address());
            }
            return;
        }
        if (index >= 0) {
            history.get(index).scroll = target;
        }
        while (history.size() > index + 1) {
            history.remove(history.size() - 1);
        }
        Entry entry = new Entry(null);
        entry.doc = WikiPages.outside(typed);
        add(entry);
        open(entry, false);
    }

    private void follow(String href) {
        Location location = WikiPages.resolve(href);
        if (location == null) {
            note(Component.translatable(LANG + "outside", host(href)).getString());
            return;
        }
        go(location);
    }

    private void note(String text) {
        note = text;
        noteUntil = now() + 2.5;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Scrolling
    // ---------------------------------------------------------------------------------------------------------------

    private int pageHeight() {
        return layout == null ? 0 : layout.height + PAGE_TOP;
    }

    private double maxScroll() {
        return Math.max(0, pageHeight() - VIEW_HEIGHT);
    }

    private double clampScroll(double value) {
        return Mth.clamp(value, 0.0, maxScroll());
    }

    private void scrollBy(double amount) {
        target = clampScroll(target + amount);
    }

    private int trackTop() {
        return VIEW_TOP + SCROLLBAR;
    }

    private int trackBottom() {
        return VIEW_BOTTOM - SCROLLBAR;
    }

    /** The thumb's top and height on the track. */
    private int[] thumb() {
        int track = trackBottom() - trackTop();
        int page = Math.max(1, pageHeight());
        int height = page <= VIEW_HEIGHT ? track : Math.max(14, (int) ((long) track * VIEW_HEIGHT / page));
        double max = maxScroll();
        int top = trackTop() + (max <= 0 ? 0 : (int) Math.round((track - height) * scroll / max));
        return new int[] {top, height};
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Input, in the window's content pixels
    // ---------------------------------------------------------------------------------------------------------------

    private int buttonAt(double x, double y) {
        if (y >= 2 && y < 2 + BUTTON) {
            for (int id = 0; id < BUTTON_X.length; id++) {
                if (x >= BUTTON_X[id] && x < BUTTON_X[id] + BUTTON) {
                    return id;
                }
            }
        }
        if (x >= VIEW_RIGHT && x < WIDTH && y >= VIEW_TOP && y < VIEW_BOTTOM) {
            if (y < trackTop()) {
                return UP;
            }
            if (y >= trackBottom()) {
                return DOWN;
            }
            int[] thumb = thumb();
            if (y < thumb[0]) {
                return PAGE_UP;
            }
            return y >= thumb[0] + thumb[1] ? PAGE_DOWN : THUMB;
        }
        return -1;
    }

    private boolean enabled(int id) {
        return switch (id) {
            case BACK -> index > 0;
            case FORWARD -> index < history.size() - 1;
            case RELOAD -> index >= 0;
            default -> true;
        };
    }

    private boolean inField(double x, double y) {
        return x >= FIELD_X && x < FIELD_RIGHT && y >= 4 && y < 18;
    }

    private boolean inView(double x, double y) {
        return x >= 0 && x < VIEW_RIGHT && y >= VIEW_TOP && y < VIEW_BOTTOM;
    }

    @Override
    public void mouseClicked(double x, double y, int button) {
        if (button == 3) {
            back();
            return;
        }
        if (button == 4) {
            forward();
            return;
        }
        if (inField(x, y) && button == 0) {
            if (!address.focused()) {
                address.focus();
            } else {
                address.click(x);
            }
            return;
        }
        if (address.focused()) {
            address.blur();
            address.setValue(doc != null ? doc.address() : address.value());
        }
        if (button != 0) {
            return;
        }
        int id = buttonAt(x, y);
        if (id >= 0 && enabled(id)) {
            pressed = id;
            pressedAt = now();
            repeatAt = pressedAt + 0.35;
            switch (id) {
                case UP -> scrollBy(-STEP);
                case DOWN -> scrollBy(STEP);
                case PAGE_UP -> scrollBy(-(VIEW_HEIGHT - STEP));
                case PAGE_DOWN -> scrollBy(VIEW_HEIGHT - STEP);
                case THUMB -> {
                    thumbDragging = true;
                    thumbGrab = y - thumb()[0];
                }
                default -> PcDesktop.click();
            }
            return;
        }
        if (inView(x, y) && layout != null) {
            WikiLayout.Area area = areaAt(layout.links, x, y);
            pressedLink = area == null ? -1 : area.target;
        }
    }

    @Override
    public void mouseDragged(double x, double y, int button, double dx, double dy) {
        mouseX = (int) Math.floor(x);
        mouseY = (int) Math.floor(y);
        if (thumbDragging) {
            int track = trackBottom() - trackTop();
            int[] thumb = thumb();
            double room = Math.max(1, track - thumb[1]);
            double top = y - thumbGrab - trackTop();
            scroll = clampScroll(top / room * maxScroll());
            target = scroll;
        }
    }

    @Override
    public void mouseReleased(double x, double y, int button) {
        int id = pressed;
        pressed = -1;
        thumbDragging = false;
        if (id >= 0 && id <= GO && buttonAt(x, y) == id && enabled(id)) {
            switch (id) {
                case BACK -> back();
                case FORWARD -> forward();
                case RELOAD -> reload();
                case HOME -> go(Location.page(WikiNet.MAIN_PAGE, null));
                case GO -> {
                    if (address.focused() || !address.value().equals(doc != null ? doc.address() : "")) {
                        submit();
                    } else {
                        reload();
                    }
                }
                default -> {
                }
            }
        }
        int link = pressedLink;
        pressedLink = -1;
        if (link >= 0 && layout != null && inView(x, y)) {
            WikiLayout.Area area = areaAt(layout.links, x, y);
            if (area != null && area.target == link) {
                PcDesktop.click();
                follow(layout.hrefs.get(link));
            }
        }
    }

    @Override
    public void mouseScrolled(double x, double y, double amount) {
        scrollBy(-amount * STEP * 1.5);
    }

    @Override
    public void byFinger(boolean now) {
        finger = now;
    }

    @Override
    public Object thingAt(double x, double y) {
        if (inField(x, y)) {
            return FIELD;
        }
        int id = buttonAt(x, y);
        if (id >= 0) {
            return enabled(id) && (id < UP || maxScroll() > 0.0) ? new Button(id) : null;
        }
        WikiLayout.Area area = layout != null && inView(x, y) ? areaAt(layout.links, x, y) : null;
        return area == null ? null : new Link(area.target);
    }

    @Override
    public boolean scrollsAt(double x, double y) {
        return inView(x, y) && maxScroll() > 0.0;
    }

    @Override
    public void scrollBy(double x, double y, double pixels) {
        scrollBy(pixels);
        scroll = target;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (address.focused()) {
            switch (keyCode) {
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> submit();
                case GLFW.GLFW_KEY_ESCAPE -> {
                    address.blur();
                    address.setValue(doc != null ? doc.address() : "");
                }
                default -> address.keyPressed(keyCode);
            }
            return true;
        }
        boolean alt = (modifiers & GLFW.GLFW_MOD_ALT) != 0;
        switch (keyCode) {
            case GLFW.GLFW_KEY_UP -> scrollBy(-STEP);
            case GLFW.GLFW_KEY_DOWN -> scrollBy(STEP);
            case GLFW.GLFW_KEY_PAGE_UP -> scrollBy(-(VIEW_HEIGHT - STEP));
            case GLFW.GLFW_KEY_PAGE_DOWN -> scrollBy(VIEW_HEIGHT - STEP);
            case GLFW.GLFW_KEY_SPACE -> scrollBy((modifiers & GLFW.GLFW_MOD_SHIFT) != 0 ? -(VIEW_HEIGHT - STEP) : VIEW_HEIGHT - STEP);
            case GLFW.GLFW_KEY_HOME -> target = 0.0;
            case GLFW.GLFW_KEY_END -> target = maxScroll();
            case GLFW.GLFW_KEY_BACKSPACE -> back();
            case GLFW.GLFW_KEY_LEFT -> {
                if (alt) {
                    back();
                }
            }
            case GLFW.GLFW_KEY_RIGHT -> {
                if (alt) {
                    forward();
                }
            }
            case GLFW.GLFW_KEY_F5 -> reload();
            case GLFW.GLFW_KEY_F6 -> address.focus();
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public void charTyped(char character, int modifiers) {
        if (address.focused()) {
            address.charTyped(character);
        }
    }

    @Override
    public boolean typing() {
        return address.focused();
    }

    @Override
    public boolean typesAt(double x, double y) {
        return address.focused() && inField(x, y);
    }

    /** The words stay in the field: the button beside it goes there. */
    @Override
    public void stopTyping() {
        address.blur();
    }

    @Override
    public boolean wantsKey(int keyCode) {
        return switch (keyCode) {
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_PAGE_DOWN, GLFW.GLFW_KEY_SPACE,
                 GLFW.GLFW_KEY_HOME, GLFW.GLFW_KEY_END, GLFW.GLFW_KEY_BACKSPACE, GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT,
                 GLFW.GLFW_KEY_F5, GLFW.GLFW_KEY_F6 -> true;
            default -> false;
        };
    }

    @Override
    public void tick() {
        poll();
        if (pressed < 0) {
            return;
        }
        double at = now();
        if (at >= repeatAt) {
            repeatAt = at + 0.05;
            switch (pressed) {
                case UP -> scrollBy(-STEP / 2.0);
                case DOWN -> scrollBy(STEP / 2.0);
                case PAGE_UP -> {
                    if (mouseY < thumb()[0]) {
                        scrollBy(-(VIEW_HEIGHT - STEP));
                    }
                }
                case PAGE_DOWN -> {
                    int[] thumb = thumb();
                    if (mouseY >= thumb[0] + thumb[1]) {
                        scrollBy(VIEW_HEIGHT - STEP);
                    }
                }
                default -> {
                }
            }
        }
    }

    @Override
    public boolean close() {
        pending = null;
        pendingEntry = null;
        return true;
    }

    private WikiLayout.Area areaAt(List<WikiLayout.Area> areas, double x, double y) {
        double px = x - MARGIN;
        double py = y - VIEW_TOP - PAGE_TOP + Math.round(scroll);
        double time = now();
        for (int i = areas.size() - 1; i >= 0; i--) {
            WikiLayout.Area area = areas.get(i);
            if (area.contains(px, py) && layout.shown(area.seq, area.frame, time)) {
                return area;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Drawing
    // ---------------------------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (mouseX > -1000) {
            this.mouseX = mouseX;
            this.mouseY = mouseY;
        } else if (!thumbDragging) {
            this.mouseX = -1000;
            this.mouseY = -1000;
        }
        poll();
        WikiImages.upload();
        double at = now();
        double dt = Math.min(0.1, at - lastFrame);
        lastFrame = at;
        if (!thumbDragging) {
            target = clampScroll(target);
            double step = (target - scroll) * Math.min(1.0, dt * 16.0);
            scroll = Math.abs(target - scroll) < 0.5 ? target : scroll + step;
        }
        graphics.flush();
        page(graphics, at);
        toolbar(graphics, at);
        scrollbar(graphics);
        status(graphics, at);
        graphics.flush();
    }

    private void page(GuiGraphics graphics, double time) {
        graphics.fill(0, VIEW_TOP, VIEW_RIGHT, VIEW_BOTTOM, 0xFFFFFFFF);
        if (layout == null) {
            return;
        }
        int offset = (int) Math.round(scroll);
        int top = offset - PAGE_TOP;
        int bottom = top + VIEW_HEIGHT;
        graphics.enableScissor(0, VIEW_TOP, VIEW_RIGHT, VIEW_BOTTOM);
        graphics.pose().pushPose();
        graphics.pose().translate(MARGIN, VIEW_TOP + PAGE_TOP - offset, 0.0F);
        WikiLayout.Area hoveredLink = inView(mouseX, mouseY) ? areaAt(layout.links, mouseX, mouseY) : null;
        int hovered = hoveredLink == null ? -1 : hoveredLink.target;
        // Backgrounds, frames, slots, and the frames of pictures not here yet.
        for (WikiLayout.Op op : layout.ops) {
            if (op.y + op.h < top || op.y > bottom || !layout.shown(op.seq, op.frame, time)) {
                continue;
            }
            switch (op.kind) {
                case FILL -> graphics.fill(op.x, op.y, op.x + op.w, op.y + op.h, op.color);
                case SLOT -> slot(graphics, op);
                case ARROW -> craftArrow(graphics, op.x, op.y);
                default -> {
                }
            }
        }
        graphics.flush();
        // Pictures: the ones near the view are asked for (every frame of a sequence, so the next is there when its turn
        // comes), the ones here drawn.
        for (WikiLayout.Op op : layout.ops) {
            if (op.kind != WikiLayout.Kind.PICTURE) {
                continue;
            }
            boolean near = op.y + op.h >= top - VIEW_HEIGHT && op.y <= bottom + VIEW_HEIGHT;
            boolean visible = op.y + op.h >= top && op.y <= bottom && layout.shown(op.seq, op.frame, time);
            if (!near) {
                continue;
            }
            if (op.path != null && op.path.startsWith("pc:")) {
                if (visible) {
                    PcDesktop.icon(graphics, PcDesktop.Kind.WIKI, op.x, op.y, op.w / 16.0F);
                }
                continue;
            }
            WikiImages.Picture picture = op.path == null ? null : WikiImages.get(op.path, op.fallback, op.texels);
            if (!visible) {
                continue;
            }
            if (picture != null && picture.state() == WikiImages.State.READY && picture.texture() != null) {
                graphics.blit(picture.texture(), op.x, op.y, op.w, op.h, 0.0F, 0.0F, picture.width(), picture.height(),
                        picture.width(), picture.height());
            } else {
                boolean broken = picture == null || picture.state() == WikiImages.State.FAILED;
                placeholder(graphics, op, broken);
            }
        }
        graphics.flush();
        // Words.
        refreshLinkColors();
        for (WikiLayout.Op op : layout.ops) {
            if (op.kind != WikiLayout.Kind.TEXT || op.y + op.h * op.scale < top || op.y > bottom
                    || !layout.shown(op.seq, op.frame, time)) {
                continue;
            }
            int color = op.link >= 0 ? linkColors.getOrDefault(op.link, op.color) : op.color;
            FormattedCharSequence text = op.text;
            if (op.link >= 0 && op.link == hovered) {
                text = FormattedCharSequence.forward(op.string, op.style.withUnderlined(true));
            }
            if (op.scale == 1) {
                graphics.drawString(font, text, op.x, op.y, color, false);
            } else {
                graphics.pose().pushPose();
                graphics.pose().translate(op.x, op.y, 0.0F);
                graphics.pose().scale(op.scale, op.scale, 1.0F);
                graphics.drawString(font, text, 0, 0, color, false);
                graphics.pose().popPose();
            }
        }
        graphics.pose().popPose();
        graphics.disableScissor();
        // The item under the cursor, named as the wiki names it.
        if (inView(mouseX, mouseY)) {
            WikiLayout.Area tip = areaAt(layout.tips, mouseX, mouseY);
            if (tip != null) {
                tooltip(graphics, layout.tipTexts.get(tip.target), mouseX, mouseY);
            }
        }
    }

    /** Links to pages already opened are drawn in the visited colour. */
    private void refreshLinkColors() {
        if (visitedSeen == VISITED.size() && !linkColors.isEmpty()) {
            return;
        }
        visitedSeen = VISITED.size();
        linkColors.clear();
        for (int i = 0; i < layout.hrefs.size(); i++) {
            Location location = WikiPages.resolve(layout.hrefs.get(i));
            if (location != null && !location.isAnchorOnly() && VISITED.contains(location.withoutAnchor().key())) {
                linkColors.put(i, WikiLayout.VISITED);
            }
        }
        if (linkColors.isEmpty()) {
            linkColors.put(-1, 0);
        }
    }

    private static void slot(GuiGraphics graphics, WikiLayout.Op op) {
        graphics.fill(op.x, op.y, op.x + op.w, op.y + op.h, 0xFF8B8B8B);
        graphics.fill(op.x, op.y, op.x + op.w - 1, op.y + 1, 0xFF373737);
        graphics.fill(op.x, op.y, op.x + 1, op.y + op.h - 1, 0xFF373737);
        graphics.fill(op.x + 1, op.y + op.h - 1, op.x + op.w, op.y + op.h, 0xFFFFFFFF);
        graphics.fill(op.x + op.w - 1, op.y + 1, op.x + op.w, op.y + op.h, 0xFFFFFFFF);
    }

    /** The arrow between a crafting grid and its result. */
    private static void craftArrow(GuiGraphics graphics, int x, int y) {
        int color = 0xFF8B8B8B;
        graphics.fill(x + 1, y + 5, x + 10, y + 7, color);
        for (int i = 0; i < 6; i++) {
            graphics.fill(x + 9 + i, y + i, x + 10 + i, y + 12 - i, color);
        }
    }

    private void placeholder(GuiGraphics graphics, WikiLayout.Op op, boolean broken) {
        graphics.fill(op.x, op.y, op.x + op.w, op.y + op.h, 0xFFC8CCD1);
        graphics.fill(op.x + 1, op.y + 1, op.x + op.w - 1, op.y + op.h - 1, 0xFFF2F3F5);
        if (!broken || op.w < 12 || op.h < 12) {
            return;
        }
        // A torn picture: a small frame with a red cross, the picture's name beside it if there is room.
        int x = op.x + 3;
        int y = op.y + 3;
        graphics.fill(x, y, x + 7, y + 7, 0xFF8C8C8C);
        graphics.fill(x + 1, y + 1, x + 6, y + 6, 0xFFFFFFFF);
        for (int i = 0; i < 3; i++) {
            graphics.fill(x + 2 + i, y + 2 + i, x + 3 + i, y + 3 + i, 0xFFD0301C);
            graphics.fill(x + 4 - i, y + 2 + i, x + 5 - i, y + 3 + i, 0xFFD0301C);
        }
        if (op.alt != null && !op.alt.isEmpty() && op.w > 30 && op.h >= 14) {
            String alt = font.plainSubstrByWidth(op.alt, op.w - 14);
            graphics.drawString(font, alt, x + 10, y, WikiLayout.GRAY, false);
        }
    }

    private void tooltip(GuiGraphics graphics, String text, int x, int y) {
        int w = font.width(text) + 6;
        int h = 12;
        int tx = Mth.clamp(x + 8, 1, VIEW_RIGHT - w - 1);
        // Under a cursor; over a finger, whose hand is below it.
        int ty = y + 14 + h <= VIEW_BOTTOM && (!finger || y - h - 8 < VIEW_TOP) ? y + 14 : y - h - (finger ? 8 : 4);
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 200.0F);
        graphics.fill(tx, ty, tx + w, ty + h, 0xFF000000);
        graphics.fill(tx + 1, ty + 1, tx + w - 1, ty + h - 1, 0xFFFFFFE1);
        graphics.drawString(font, text, tx + 3, ty + 2, 0xFF000000, false);
        graphics.pose().popPose();
    }

    private void toolbar(GuiGraphics graphics, double time) {
        graphics.fillGradient(0, 0, WIDTH, BAR, 0xFFFDFDFB, 0xFFE3E0D0);
        graphics.fill(0, BAR - 1, WIDTH, BAR, 0xFFB5B2A3);
        int over = buttonAt(mouseX, mouseY);
        for (int id = 0; id <= GO; id++) {
            int x = BUTTON_X[id];
            boolean enabled = enabled(id);
            boolean down = pressed == id && over == id;
            boolean lit = enabled && (over == id || down);
            if (lit) {
                int face0 = down ? 0xFFE2E0D5 : 0xFFFFFFFF;
                int face1 = down ? 0xFFF2F1EA : 0xFFE6E3D6;
                graphics.fill(x + 1, 2, x + BUTTON - 1, 2 + BUTTON, down ? 0xFF6F6D61 : 0xFF8C8A7C);
                graphics.fill(x, 3, x + BUTTON, 1 + BUTTON, down ? 0xFF6F6D61 : 0xFF8C8A7C);
                graphics.fillGradient(x + 1, 3, x + BUTTON - 1, 1 + BUTTON, face0, face1);
            }
            int shift = down ? 1 : 0;
            int gx = x + 4 + shift;
            int gy = 6 + shift;
            int color = !enabled ? 0xFFADAA9C : 0xFF1E4FA8;
            switch (id) {
                case BACK -> glyph(graphics, ARROW_LEFT, gx, gy, color);
                case FORWARD -> glyph(graphics, ARROW_RIGHT, gx, gy, color);
                case RELOAD -> glyph(graphics, pending != null ? STOP : RELOAD_GLYPH, gx, gy,
                        pending != null ? 0xFFC4381B : color);
                case HOME -> glyph(graphics, HOUSE, gx, gy, color);
                default -> glyph(graphics, ARROW_RIGHT, gx, gy, 0xFF2C8A22);
            }
        }
        graphics.fill(80, 4, 81, 18, 0xFFC5C2B2);
        graphics.fill(81, 4, 82, 18, 0xFFFFFFFF);
        // The address bar.
        graphics.fill(FIELD_X, 4, FIELD_RIGHT, 18, 0xFF7F9DB9);
        graphics.fill(FIELD_X + 1, 5, FIELD_RIGHT - 1, 17, 0xFFFFFFFF);
        graphics.enableScissor(FIELD_X + 1, 5, FIELD_RIGHT - 1, 17);
        address.render(graphics);
        graphics.disableScissor();
        // A Poke Ball spinning while a page comes.
        graphics.pose().pushPose();
        graphics.pose().translate(WIDTH - 12.0F, 11.0F, 0.0F);
        if (pending != null) {
            graphics.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees((float) ((time - pendingSince) * 360.0 % 360.0)));
        }
        PcDesktop.ball(graphics, -8, -8, 1.0F);
        graphics.pose().popPose();
    }

    private void scrollbar(GuiGraphics graphics) {
        int x = VIEW_RIGHT;
        graphics.fill(x, VIEW_TOP, WIDTH, VIEW_BOTTOM, 0xFFF4F3EE);
        graphics.fill(x, VIEW_TOP, x + 1, VIEW_BOTTOM, 0xFFE1DED2);
        boolean scrolls = maxScroll() > 0;
        scrollButton(graphics, x, VIEW_TOP, true, pressed == UP, scrolls);
        scrollButton(graphics, x, VIEW_BOTTOM - SCROLLBAR, false, pressed == DOWN, scrolls);
        if (!scrolls) {
            return;
        }
        int[] thumb = thumb();
        boolean lit = thumbDragging || buttonAt(mouseX, mouseY) == THUMB;
        graphics.fill(x + 1, thumb[0], WIDTH, thumb[0] + thumb[1], 0xFF8AA4E4);
        graphics.fillGradient(x + 2, thumb[0] + 1, WIDTH - 1, thumb[0] + thumb[1] - 1, lit ? 0xFFDCE7FF : 0xFFCADAFC,
                lit ? 0xFFC2D4FA : 0xFFB4C8F5);
        int middle = thumb[0] + thumb[1] / 2;
        if (thumb[1] >= 12) {
            for (int i = -2; i <= 2; i += 2) {
                graphics.fill(x + 3, middle + i, WIDTH - 2, middle + i + 1, 0xFF8AA4E4);
            }
        }
    }

    private static void scrollButton(GuiGraphics graphics, int x, int y, boolean up, boolean down, boolean enabled) {
        graphics.fill(x + 1, y, WIDTH, y + SCROLLBAR, 0xFF8AA4E4);
        graphics.fillGradient(x + 2, y + 1, WIDTH - 1, y + SCROLLBAR - 1, down ? 0xFFB4C8F5 : 0xFFCADAFC,
                down ? 0xFFCADAFC : 0xFFB4C8F5);
        int color = enabled ? 0xFF4D6185 : 0xFF9AA6BE;
        int cx = x + 4;
        int cy = y + 3;
        for (int i = 0; i < 3; i++) {
            int row = up ? cy + i : cy + 2 - i;
            graphics.fill(cx - i, row, cx + i + 1, row + 1, color);
        }
    }

    private void status(GuiGraphics graphics, double time) {
        int y = VIEW_BOTTOM;
        graphics.fill(0, y, WIDTH, HEIGHT, 0xFFECE9D8);
        graphics.fill(0, y, WIDTH, y + 1, 0xFFB5B2A3);
        graphics.fill(0, y + 1, WIDTH, y + 2, 0xFFFFFFFF);
        int pictures = layout == null ? 0 : WikiImages.loading();
        boolean busy = pending != null || pictures > 0;
        int textRight = busy ? WIDTH - 72 : WIDTH - 4;
        String text = statusText(time, pictures);
        graphics.drawString(font, font.plainSubstrByWidth(text, textRight - 4), 4, y + 3, 0xFF1B1B1B, false);
        if (!busy) {
            return;
        }
        // An old progress bar: green blocks, sliding while the page is on its way.
        int bx = WIDTH - 68;
        int by = y + 3;
        graphics.fill(bx, by, bx + 64, by + 7, 0xFF7F9DB9);
        graphics.fill(bx + 1, by + 1, bx + 63, by + 6, 0xFFFFFFFF);
        if (pending != null) {
            int start = (int) ((time - pendingSince) * 40.0) % 80 - 16;
            for (int bxi = start; bxi < start + 16; bxi += 4) {
                int x0 = Math.max(bx + 2, bx + 2 + bxi);
                int x1 = Math.min(bx + 62, bx + 2 + bxi + 3);
                if (x1 > x0) {
                    graphics.fill(x0, by + 2, x1, by + 5, 0xFF2FB34A);
                }
            }
        } else {
            int blocks = Math.max(1, 15 - Math.min(14, pictures));
            for (int i = 0; i < blocks; i++) {
                graphics.fill(bx + 2 + i * 4, by + 2, bx + 5 + i * 4, by + 5, 0xFF2FB34A);
            }
        }
    }

    private String statusText(double time, int pictures) {
        if (pending != null && pendingEntry != null && pendingEntry.location != null) {
            Location location = pendingEntry.location;
            if (location.query() != null) {
                return Component.translatable(LANG + "searching", location.query()).getString();
            }
            return Component.translatable(LANG + "opening", location.title()).getString();
        }
        if (note != null && time < noteUntil) {
            return note;
        }
        int over = buttonAt(mouseX, mouseY);
        if (over >= 0 && over <= GO) {
            return Component.translatable(LANG + switch (over) {
                case BACK -> "back";
                case FORWARD -> "forward";
                case RELOAD -> pending != null ? "stop" : "reload";
                case HOME -> "home";
                default -> "go";
            }).getString();
        }
        if (layout != null && inView(mouseX, mouseY)) {
            WikiLayout.Area link = areaAt(layout.links, mouseX, mouseY);
            if (link != null) {
                String href = layout.hrefs.get(link.target);
                Location location = WikiPages.resolve(href);
                if (location == null) {
                    return Component.translatable(LANG + "outside", host(href)).getString();
                }
                if (location.isAnchorOnly()) {
                    return (doc != null ? doc.address() : "") + "#" + location.anchor();
                }
                return location.address();
            }
        }
        if (pictures > 0) {
            return Component.translatable(LANG + "pictures", pictures).getString();
        }
        return doc == null ? "" : Component.translatable(LANG + "done").getString();
    }

    private static String host(String href) {
        try {
            String host = URI.create(href.startsWith("//") ? "https:" + href : href).getHost();
            return host == null ? href : host;
        } catch (IllegalArgumentException e) {
            return href;
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Toolbar glyphs, 9 x 9, one pixel per GUI pixel
    // ---------------------------------------------------------------------------------------------------------------

    private static final String[] ARROW_LEFT = {
            "...#.....",
            "..##.....",
            ".########",
            "#########",
            "#########",
            ".########",
            "..##.....",
            "...#.....",
            "........."};
    private static final String[] ARROW_RIGHT = {
            ".....#...",
            ".....##..",
            "########.",
            "#########",
            "#########",
            "########.",
            ".....##..",
            ".....#...",
            "........."};
    private static final String[] RELOAD_GLYPH = {
            "..####.#.",
            ".#....##.",
            "#....###.",
            "#........",
            "#.......#",
            "#.......#",
            ".#.....#.",
            "..#####..",
            "........."};
    private static final String[] STOP = {
            "##.....##",
            "###...###",
            ".###.###.",
            "..#####..",
            "...###...",
            "..#####..",
            ".###.###.",
            "###...###",
            "##.....##"};
    private static final String[] HOUSE = {
            "....#....",
            "...###...",
            "..#####..",
            ".#######.",
            "#########",
            ".##...##.",
            ".##.#.##.",
            ".##.#.##.",
            ".#######."};

    private static void glyph(GuiGraphics graphics, String[] rows, int x, int y, int color) {
        for (int row = 0; row < rows.length; row++) {
            String line = rows[row];
            int start = -1;
            for (int col = 0; col <= line.length(); col++) {
                boolean on = col < line.length() && line.charAt(col) == '#';
                if (on && start < 0) {
                    start = col;
                } else if (!on && start >= 0) {
                    graphics.fill(x + start, y + row, x + col, y + row + 1, color);
                    start = -1;
                }
            }
        }
    }
}
