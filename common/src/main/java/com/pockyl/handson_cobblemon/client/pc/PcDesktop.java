package com.pockyl.handson_cobblemon.client.pc;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.client.ScreenDisplay;

/**
 * The PC's monitor as an old desktop computer: a green hill for wallpaper, application icons along the top (opened with a
 * double click), windows that come to the front, minimize, close and move by their title bars, a taskbar with a button per
 * window, a start menu listing the applications and turning the PC off, and the world's clock. Cobblemon's PC screen is one
 * application ({@link StorageApp}); the others are this mod's own small games and a browser of the official wiki
 * ({@link WikiApp}). The party's lead
 * lives on it ({@link PcBuddy}), and left alone it turns to a screen saver ({@link PcScreensaver}). Drawn as one screen on
 * the monitor's display; the station passes it the cursor in the desktop's GUI pixels.
 */
public final class PcDesktop extends Screen {
    /** The whole desktop, GUI pixels: the monitor glass's 12 x 11 pixels. */
    public static final int WIDTH = 360;
    public static final int HEIGHT = 330;
    static final int TASKBAR = 22;
    static final int TASKBAR_TOP = HEIGHT - TASKBAR;

    /** The applications, in their order on the desktop and in the start menu. */
    public enum Kind {
        STORAGE("storage"), PAIRS("pairs"), SHADOWS("shadows"), WIKI("wiki");

        final Component name;

        Kind(String key) {
            this.name = Component.translatable("handson_cobblemon.station.pc.app." + key);
        }
    }

    /** What the desktop asks of the station. */
    public interface Host {
        /** Cobblemon's PC screen again, as the PC's use sends it: it comes back to {@link #storageArrived}. */
        void requestStorage();

        /** Leaves the station, the picture going off. */
        void turnOff();
    }

    private static final int START_WIDTH = 62;
    private static final int TRAY_WIDTH = 46;
    private static final int TASK_WIDTH = 100;
    private static final int ICON_CELL = 66;
    private static final int ICON_TOP = 4;
    private static final int ICON_SIZE = 24;
    private static final int MENU_WIDTH = 140;
    private static final int MENU_HEADER = 28;
    private static final int MENU_ENTRY = 20;
    private static final int MENU_FOOTER = 24;
    private static final int MENU_HEIGHT = MENU_HEADER + 3 + Kind.values().length * MENU_ENTRY + 3 + MENU_FOOTER;
    private static final int MENU_TOP = TASKBAR_TOP - MENU_HEIGHT;
    private static final double DOUBLE_CLICK = 0.45;
    private static final double ZOOM_SECONDS = 0.15;

    /**
     * Pixel art of a green hill and a meadow under a blue sky with clouds, at its own pixel size (about one GUI pixel each):
     * "Simple nature pixel background" by CraftPix.net, OGA-BY 3.0, https://opengameart.org/content/simple-nature-pixel-background-for-video-game
     */
    private static final ResourceLocation WALLPAPER = HandsOnCobblemon.id("textures/gui/pc_wallpaper.png");
    private static final int WALLPAPER_WIDTH = 371;
    private static final int WALLPAPER_HEIGHT = 324;
    /** The games' icons, the wiki's and the power button, 16 x 16 each, side by side. */
    private static final ResourceLocation ICONS = HandsOnCobblemon.id("textures/gui/pc_icons.png");

    private static final Component START_TEXT = Component.translatable("handson_cobblemon.station.pc.start")
            .withStyle(ChatFormatting.BOLD, ChatFormatting.ITALIC);
    private static final Component TURN_OFF = Component.translatable("handson_cobblemon.station.pc.turn_off");

    private static ItemStack ball;
    private static ItemStack pc;

    /** A control that acts when the button is let go over it. */
    private record Control(Type type, PcWindow window, Kind kind) {
        enum Type {
            CLOSE, MINIMIZE, TASK, ENTRY, TURN_OFF
        }
    }

    /** What a finger is on that is no {@link Control}: the start button, the title bar a window is moved by. */
    private static final Object START = new Object();
    private static final Object TITLE_BAR = new Object();
    /** The title bar's end beside its small buttons belongs to them, for a finger (GUI pixels). */
    private static final int TITLE_END = 5;

    /** A rectangle flying between a window and its button or icon, as old desktops showed a window opening or going down. */
    private record Zoom(int[] from, int[] to, double start) {
    }

    private final Host host;
    private final PcBuddy buddy = PcBuddy.lead();
    private final PcScreensaver saver = new PcScreensaver();
    /** When the PC was last touched: a press, a key, the cursor moving. */
    private double lastInput = now();
    private int lastMouseX = Integer.MIN_VALUE;
    private int lastMouseY = Integer.MIN_VALUE;
    /** The press that woke the screen saver: it and its release do nothing else. */
    private boolean waking;
    private boolean buddyPressed;
    /** Back to front. */
    private final List<PcWindow> windows = new ArrayList<>();
    /** In the taskbar's order: as they were opened. */
    private final List<PcWindow> opened = new ArrayList<>();
    private final List<Zoom> zooms = new ArrayList<>();
    private final java.util.Map<PcWindow, Double> showAt = new java.util.IdentityHashMap<>();
    private boolean storagePending;
    private boolean menuOpen;
    private Kind selected;
    private Kind lastClicked;
    private double lastClickAt;
    private Control pressed;
    private PcWindow pressedIn;
    private PcWindow dragging;
    /** Worked by a finger (VR) and not by the mouse. */
    private boolean finger;
    private double dragFromX;
    private double dragFromY;
    private int dragWindowX;
    private int dragWindowY;

    public PcDesktop(Host host) {
        super(Component.translatable("handson_cobblemon.station.pc.window"));
        this.host = host;
    }

    static double now() {
        return Util.getMillis() / 1000.0;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Cobblemon's PC screen
    // ---------------------------------------------------------------------------------------------------------------

    /** The PC's screen is waiting for the server: its taskbar button shows meanwhile. */
    public void storageRequested() {
        storagePending = true;
    }

    /** The server did not send the PC's screen. */
    public void storageFailed() {
        storagePending = false;
    }

    /** Cobblemon's PC screen came: it opens in its window, in the middle as its own screen stands, flying out of its icon. */
    public void storageArrived(PCGUI gui, boolean zoom) {
        storagePending = false;
        StorageApp app = new StorageApp(gui);
        // In the middle as its own screen stands; one grown round an addon's button keeps clear of the taskbar.
        int top = Math.max(PcWindow.TITLE, Math.min((HEIGHT - app.height()) / 2, TASKBAR_TOP - PcWindow.BORDER - app.height()));
        PcWindow window = new PcWindow(app, (WIDTH - app.width()) / 2, top);
        add(window, zoom ? iconBox(Kind.STORAGE) : null);
    }

    /** Cobblemon's PC screen closed itself: its window goes. */
    public void storageClosed() {
        PcWindow window = find(Kind.STORAGE);
        if (window != null) {
            remove(window);
        }
    }

    /** Leaving the station: Cobblemon's PC screen, if open, ends as its Escape ends it (its window stays for the picture). */
    public void shutDown() {
        menuOpen = false;
        for (PcWindow window : List.copyOf(windows)) {
            if (window.app.kind() != Kind.STORAGE) {
                window.app.close();
            }
        }
        PCGUI gui = storage();
        if (gui != null) {
            StorageApp.escape(gui);
        }
    }

    /** Cobblemon's PC screen while its application is open, or null. */
    public PCGUI storage() {
        PcWindow window = find(Kind.STORAGE);
        return window == null ? null : ((StorageApp) window.app).gui;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Windows
    // ---------------------------------------------------------------------------------------------------------------

    private PcWindow find(Kind kind) {
        for (PcWindow window : windows) {
            if (window.app.kind() == kind) {
                return window;
            }
        }
        return null;
    }

    /** The window in front, if it is not minimized: the one keys go to. */
    private PcWindow focused() {
        for (int i = windows.size() - 1; i >= 0; i--) {
            PcWindow window = windows.get(i);
            if (!window.minimized) {
                return window;
            }
        }
        return null;
    }

    private boolean shown(PcWindow window) {
        if (window.minimized) {
            return false;
        }
        Double at = showAt.get(window);
        return at == null || now() >= at;
    }

    /** The front window under {@code x, y}, or null. */
    private PcWindow windowAt(double x, double y) {
        for (int i = windows.size() - 1; i >= 0; i--) {
            PcWindow window = windows.get(i);
            if (shown(window) && window.partAt(x, y) != null) {
                return window;
            }
        }
        return null;
    }

    private void add(PcWindow window, int[] from) {
        windows.add(window);
        opened.add(window);
        if (from != null) {
            zoom(from, box(window));
            showAt.put(window, now() + ZOOM_SECONDS);
        }
    }

    private void remove(PcWindow window) {
        windows.remove(window);
        opened.remove(window);
        showAt.remove(window);
        if (pressedIn == window) {
            pressedIn = null;
        }
        if (dragging == window) {
            dragging = null;
        }
    }

    private void toFront(PcWindow window) {
        windows.remove(window);
        windows.add(window);
    }

    private void minimize(PcWindow window) {
        window.minimized = true;
        zoom(box(window), taskBox(window));
    }

    private void restore(PcWindow window) {
        window.minimized = false;
        toFront(window);
        zoom(taskBox(window), box(window));
        showAt.put(window, now() + ZOOM_SECONDS);
    }

    /** Opens an application, or brings its window up if it is open; {@code from} is where it was opened. */
    private void open(Kind kind, int[] from) {
        PcWindow window = find(kind);
        if (window != null) {
            if (window.minimized) {
                restore(window);
            } else {
                toFront(window);
            }
            return;
        }
        if (kind == Kind.STORAGE) {
            if (!storagePending) {
                storagePending = true;
                host.requestStorage();
            }
            return;
        }
        if (kind == Kind.WIKI) {
            PcWindow made = new PcWindow(new WikiApp(), (WIDTH - WikiApp.WIDTH) / 2, TASKBAR_TOP - PcWindow.BORDER - WikiApp.HEIGHT);
            made.moveBy(0, 0);
            add(made, from);
            return;
        }
        PcApp app = switch (kind) {
            case PAIRS -> new PairsGame();
            default -> new ShadowsGame();
        };
        int games = 0;
        for (PcWindow other : windows) {
            if (other.app.kind() != Kind.STORAGE && other.app.kind() != Kind.WIKI) {
                games++;
            }
        }
        PcWindow made = new PcWindow(app, (WIDTH - app.width()) / 2 - 20 + games * 14, 34 + PcWindow.TITLE + games * 14);
        made.moveBy(0, 0);
        add(made, from);
    }

    private void zoom(int[] from, int[] to) {
        zooms.add(new Zoom(from, to, now()));
    }

    private static int[] box(PcWindow window) {
        return new int[] {window.left(), window.top(), window.right(), window.bottom()};
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Input, in the desktop's GUI pixels
    // ---------------------------------------------------------------------------------------------------------------

    /** Something touched the PC: the screen saver ends. True when it was on: the touch only woke the PC. */
    private boolean touched() {
        lastInput = now();
        if (saver.active()) {
            saver.stop();
            return true;
        }
        return false;
    }

    public void press(double x, double y, int button) {
        pressed = null;
        pressedIn = null;
        dragging = null;
        buddyPressed = false;
        waking = touched();
        if (waking) {
            return;
        }
        if (!menuOpen && buddy != null && button == 0 && buddy.press(x, y)) {
            buddyPressed = true;
            return;
        }
        if (menuOpen) {
            Control control = menuControlAt(x, y);
            if (control != null) {
                pressed = control;
            } else {
                menuOpen = false;
            }
            return;
        }
        if (y >= TASKBAR_TOP) {
            if (button != 0) {
                return;
            }
            if (x < START_WIDTH) {
                menuOpen = true;
                click();
            } else {
                PcWindow window = taskAt(x);
                if (window != null) {
                    pressed = new Control(Control.Type.TASK, window, null);
                }
            }
            return;
        }
        PcWindow window = windowAt(x, y);
        if (window != null) {
            selected = null;
            toFront(window);
            PcWindow.Part part = window.partAt(x, y);
            if (part == PcWindow.Part.CONTENT) {
                pressedIn = window;
                window.app.mouseClicked(x - window.x, y - window.y, button);
            } else if (button != 0) {
                return;
            } else if (part == PcWindow.Part.CLOSE) {
                pressed = new Control(Control.Type.CLOSE, window, null);
            } else if (part == PcWindow.Part.MINIMIZE) {
                pressed = new Control(Control.Type.MINIMIZE, window, null);
            } else if (part == PcWindow.Part.TITLE) {
                dragging = window;
                dragFromX = x;
                dragFromY = y;
                dragWindowX = window.x;
                dragWindowY = window.y;
            }
            return;
        }
        Kind icon = iconAt(x, y);
        if (icon != null && button == 0) {
            double at = now();
            if (finger || icon == lastClicked && at - lastClickAt < DOUBLE_CLICK) {
                lastClicked = null;
                click();
                open(icon, iconBox(icon));
            } else {
                lastClicked = icon;
                lastClickAt = at;
            }
        }
        selected = icon;
    }

    public void drag(double x, double y, int button, double dx, double dy) {
        lastInput = now();
        if (waking) {
            return;
        }
        if (buddyPressed) {
            buddy.drag(x, y);
        } else if (dragging != null) {
            int tx = dragWindowX + (int) Math.round(x - dragFromX);
            int ty = dragWindowY + (int) Math.round(y - dragFromY);
            dragging.moveBy(tx - dragging.x, ty - dragging.y);
        } else if (pressedIn != null) {
            pressedIn.app.mouseDragged(x - pressedIn.x, y - pressedIn.y, button, dx, dy);
        }
    }

    public void release(double x, double y, int button) {
        lastInput = now();
        if (waking) {
            waking = false;
            return;
        }
        if (buddyPressed) {
            buddyPressed = false;
            buddy.release();
            return;
        }
        if (pressedIn != null) {
            PcWindow window = pressedIn;
            pressedIn = null;
            window.app.mouseReleased(x - window.x, y - window.y, button);
        }
        Control control = pressed;
        pressed = null;
        dragging = null;
        if (control != null && control.equals(controlAt(x, y))) {
            act(control);
        }
    }

    /** True when the wheel turned something. */
    public boolean scroll(double x, double y, double amount) {
        if (touched()) {
            return true;
        }
        PcWindow window = menuOpen ? null : windowAt(x, y);
        if (window != null && window.partAt(x, y) == PcWindow.Part.CONTENT) {
            window.app.mouseScrolled(x - window.x, y - window.y, amount);
            return true;
        }
        return false;
    }

    /** True when the front window takes this key (or a text box of it is typed into). */
    public boolean wantsKey(int keyCode) {
        PcWindow window = focused();
        return window != null && shown(window) && (window.app.typing() || window.app.wantsKey(keyCode));
    }

    public void key(int keyCode, int scanCode, int modifiers) {
        if (touched()) {
            return;
        }
        PcWindow window = focused();
        if (window != null) {
            window.app.keyPressed(keyCode, scanCode, modifiers);
        }
    }

    public boolean typing() {
        PcWindow window = focused();
        return window != null && shown(window) && window.app.typing();
    }

    public void type(char character, int modifiers) {
        if (touched()) {
            return;
        }
        PcWindow window = focused();
        if (window != null) {
            window.app.charTyped(character, modifiers);
        }
    }

    @Override
    public void tick() {
        for (PcWindow window : List.copyOf(windows)) {
            window.app.tick();
        }
    }

    private void act(Control control) {
        PcWindow window = control.window();
        switch (control.type()) {
            case CLOSE -> {
                click();
                if (window.app.close()) {
                    remove(window);
                }
            }
            case MINIMIZE -> {
                click();
                minimize(window);
            }
            case TASK -> {
                click();
                if (window.minimized) {
                    restore(window);
                } else if (window == focused()) {
                    minimize(window);
                } else {
                    toFront(window);
                }
            }
            case ENTRY -> {
                click();
                menuOpen = false;
                open(control.kind(), entryBox(control.kind()));
            }
            case TURN_OFF -> {
                menuOpen = false;
                host.turnOff();
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // By a finger (VR)
    // ---------------------------------------------------------------------------------------------------------------

    /** Said before each touch: a finger opens an icon with one tap and carries a Pokemon in one go. */
    public void byFinger(boolean now) {
        finger = now;
        for (PcWindow window : windows) {
            window.app.byFinger(now);
        }
    }

    /** What a press there would do something to, equal while it is the same thing; null for nothing. */
    public Object thingAt(double x, double y) {
        if (saver.active()) {
            return null;
        }
        if (menuOpen) {
            return menuControlAt(x, y);
        }
        if (y >= TASKBAR_TOP) {
            return x >= 0 && x < START_WIDTH && y < HEIGHT ? START : y < HEIGHT ? controlAt(x, y) : null;
        }
        PcWindow window = windowAt(x, y);
        if (window == null) {
            return iconAt(x, y);
        }
        return switch (window.partAt(x, y)) {
            case CONTENT -> window.app.thingAt(x - window.x, y - window.y);
            case TITLE -> x < window.minimizeX() - TITLE_END ? TITLE_BAR : null;
            case CLOSE, MINIMIZE -> controlAt(x, y);
            default -> null;
        };
    }

    /** The window whose content is there, the screen saver off and the start menu shut; or null. */
    private PcWindow contentAt(double x, double y) {
        PcWindow window = saver.active() || menuOpen || y >= TASKBAR_TOP ? null : windowAt(x, y);
        return window != null && window.partAt(x, y) == PcWindow.Part.CONTENT ? window : null;
    }

    /** Whether a finger drawn over that place moves a page or a list. */
    public boolean scrollsAt(double x, double y) {
        PcWindow window = contentAt(x, y);
        return window != null && !(buddy != null && buddy.isAt(x, y)) && window.app.scrollsAt(x - window.x, y - window.y);
    }

    public void scrollBy(double x, double y, double pixels) {
        PcWindow window = contentAt(x, y);
        if (window != null) {
            lastInput = now();
            window.app.scrollBy(x - window.x, y - window.y, pixels);
        }
    }

    /** Whether a Pokemon of Cobblemon's PC is on the cursor. */
    public boolean carries() {
        PCGUI gui = storage();
        return gui != null && gui.getStorage().getGrabbedSlot() != null;
    }

    public boolean typesAt(double x, double y) {
        PcWindow window = contentAt(x, y);
        return window != null && window == focused() && window.app.typesAt(x - window.x, y - window.y);
    }

    /** The text box typed into lets go and keeps its text. */
    public void stopTyping() {
        PcWindow window = focused();
        if (window != null && window.app.typing()) {
            window.app.stopTyping();
        }
    }

    private Control controlAt(double x, double y) {
        if (menuOpen) {
            return menuControlAt(x, y);
        }
        if (y >= TASKBAR_TOP) {
            PcWindow window = taskAt(x);
            return window == null ? null : new Control(Control.Type.TASK, window, null);
        }
        PcWindow window = windowAt(x, y);
        if (window != null) {
            PcWindow.Part part = window.partAt(x, y);
            if (part == PcWindow.Part.CLOSE) {
                return new Control(Control.Type.CLOSE, window, null);
            }
            if (part == PcWindow.Part.MINIMIZE) {
                return new Control(Control.Type.MINIMIZE, window, null);
            }
        }
        return null;
    }

    private Control menuControlAt(double x, double y) {
        if (x < 0 || x >= MENU_WIDTH || y < MENU_TOP || y >= TASKBAR_TOP) {
            return null;
        }
        Kind[] kinds = Kind.values();
        for (int i = 0; i < kinds.length; i++) {
            int[] box = entryBox(kinds[i]);
            if (y >= box[1] && y < box[3]) {
                return new Control(Control.Type.ENTRY, null, kinds[i]);
            }
        }
        int[] off = turnOffBox(Minecraft.getInstance().font);
        if (x >= off[0] && x < off[2] && y >= off[1] && y < off[3]) {
            return new Control(Control.Type.TURN_OFF, null, null);
        }
        return null;
    }

    static void click() {
        sound(CobblemonSounds.PC_CLICK, 1.0F, 0.6F);
    }

    static void sound(SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Places
    // ---------------------------------------------------------------------------------------------------------------

    private static int[] iconBox(Kind kind) {
        int x = 4 + kind.ordinal() * ICON_CELL + (ICON_CELL - ICON_SIZE) / 2;
        return new int[] {x, ICON_TOP, x + ICON_SIZE, ICON_TOP + ICON_SIZE};
    }

    private static Kind iconAt(double x, double y) {
        for (Kind kind : Kind.values()) {
            int cell = 4 + kind.ordinal() * ICON_CELL;
            if (x >= cell + 4 && x < cell + ICON_CELL - 4 && y >= ICON_TOP && y < ICON_TOP + ICON_SIZE + 14) {
                return kind;
            }
        }
        return null;
    }

    private static int[] entryBox(Kind kind) {
        int top = MENU_TOP + MENU_HEADER + 3 + kind.ordinal() * MENU_ENTRY;
        return new int[] {3, top, MENU_WIDTH - 3, top + MENU_ENTRY};
    }

    private static int[] turnOffBox(Font font) {
        int width = 16 + 4 + font.width(TURN_OFF) + 6;
        int top = TASKBAR_TOP - MENU_FOOTER + 3;
        return new int[] {MENU_WIDTH - 6 - width, top, MENU_WIDTH - 6, top + 18};
    }

    /** The taskbar's buttons: the open windows, then the PC's screen while it is on its way. */
    private int taskCount() {
        return opened.size() + (storagePending ? 1 : 0);
    }

    private int taskWidth() {
        int room = WIDTH - TRAY_WIDTH - 4 - (START_WIDTH + 6);
        return Math.min(TASK_WIDTH, room / Math.max(1, taskCount()) - 2);
    }

    private int[] taskBox(int index) {
        int x = START_WIDTH + 6 + index * (taskWidth() + 2);
        return new int[] {x, TASKBAR_TOP + 2, x + taskWidth(), HEIGHT - 1};
    }

    private int[] taskBox(PcWindow window) {
        int index = opened.indexOf(window);
        return taskBox(Math.max(0, index));
    }

    private PcWindow taskAt(double x) {
        for (int i = 0; i < opened.size(); i++) {
            int[] box = taskBox(i);
            if (x >= box[0] && x < box[2]) {
                return opened.get(i);
            }
        }
        return null;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Drawing
    // ---------------------------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (mouseX != lastMouseX || mouseY != lastMouseY) {
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            touched();
        }
        double idle = now() - lastInput;
        PcWindow front = focused();
        double saverAfter = front != null && shown(front) ? front.app.saverAfter() : PcScreensaver.AFTER;
        if (idle >= saverAfter && !saver.active() && pressed == null && pressedIn == null && dragging == null
                && !buddyPressed) {
            saver.start();
        }
        if (saver.covers()) {
            saver.render(graphics, partialTick);
            return;
        }
        Font font = Minecraft.getInstance().font;
        wallpaper(graphics);
        icons(graphics, font);
        PcWindow hovered = menuOpen || mouseY >= TASKBAR_TOP ? null : windowAt(mouseX, mouseY);
        PcWindow focused = focused();
        PcWindow mouseWindow = pressedIn != null ? pressedIn : hovered != null ? hovered
                : mouseX >= 0 && mouseY < TASKBAR_TOP && !menuOpen ? focused : null;
        for (PcWindow window : List.copyOf(windows)) {
            if (!shown(window)) {
                continue;
            }
            separate(graphics);
            PcWindow.Part pressedPart = pressed != null && pressed.window() == window
                    ? pressed.type() == Control.Type.CLOSE ? PcWindow.Part.CLOSE
                    : pressed.type() == Control.Type.MINIMIZE ? PcWindow.Part.MINIMIZE : null : null;
            window.drawFrame(graphics, font, window == focused, pressedPart, hovered == window ? window.partAt(mouseX, mouseY) : null);
            int mx = window == mouseWindow ? mouseX - window.x : -1000;
            int my = window == mouseWindow ? mouseY - window.y : -1000;
            graphics.pose().pushPose();
            graphics.pose().translate(window.x, window.y, 0.0F);
            ScreenDisplay.shiftClips(window.x, window.y);
            if (window.app.clipped()) {
                graphics.enableScissor(0, 0, window.app.width(), window.app.height());
            }
            try {
                window.app.render(graphics, mx, my, partialTick);
            } finally {
                if (window.app.clipped()) {
                    graphics.disableScissor();
                }
                ScreenDisplay.shiftClips(0, 0);
                graphics.pose().popPose();
            }
        }
        separate(graphics);
        taskbar(graphics, font, mouseX, mouseY);
        if (buddy != null) {
            buddy.update(grounds(), idle);
            buddy.render(graphics, partialTick);
        }
        separate(graphics);
        if (menuOpen) {
            menu(graphics, font, mouseX, mouseY);
        }
        zooms(graphics);
        if (saver.active()) {
            separate(graphics);
            saver.render(graphics, partialTick);
        }
    }

    /** What the buddy can stand on: the title bars of the windows shown, and the taskbar. */
    private List<PcBuddy.Ground> grounds() {
        List<PcBuddy.Ground> grounds = new ArrayList<>();
        for (PcWindow window : windows) {
            if (shown(window)) {
                grounds.add(new PcBuddy.Ground(window, window.left() + 2, window.right() - 2, window.top()));
            }
        }
        grounds.add(new PcBuddy.Ground(null, 0, WIDTH, TASKBAR_TOP));
        return grounds;
    }

    /** What follows is drawn over all before it, whatever depth that had (models in the windows). */
    private static void separate(GuiGraphics graphics) {
        graphics.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    /** The wallpaper over the whole desktop above the taskbar. */
    private static void wallpaper(GuiGraphics graphics) {
        graphics.blit(WALLPAPER, 0, 0, WIDTH, TASKBAR_TOP + 4, 0.0F, 0.0F, WALLPAPER_WIDTH, WALLPAPER_HEIGHT, WALLPAPER_WIDTH,
                WALLPAPER_HEIGHT);
    }

    private void icons(GuiGraphics graphics, Font font) {
        for (Kind kind : Kind.values()) {
            int[] box = iconBox(kind);
            icon(graphics, kind, box[0], box[1], ICON_SIZE / 16.0F);
            boolean chosen = kind == selected;
            if (chosen) {
                graphics.fill(box[0], box[1], box[2], box[3], 0x66316AC5);
            }
            String label = font.plainSubstrByWidth(kind.name.getString(), ICON_CELL - 2);
            int width = font.width(label);
            int x = box[0] + ICON_SIZE / 2 - width / 2;
            int y = box[3] + 3;
            if (chosen) {
                graphics.fill(x - 2, y - 1, x + width + 1, y + 9, 0xFF316AC5);
                graphics.drawString(font, label, x, y, 0xFFFFFFFF, false);
            } else {
                graphics.drawString(font, label, x, y, 0xFFFFFFFF, true);
            }
        }
    }

    private void taskbar(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        graphics.fillGradient(0, TASKBAR_TOP, WIDTH, HEIGHT, 0xFF3C81F3, 0xFF1D52D0);
        graphics.fill(0, TASKBAR_TOP, WIDTH, TASKBAR_TOP + 1, 0xFF6BA6FF);
        // Start button, round on its right end; darker while its menu is open.
        int top = menuOpen ? 0xFF2F8A26 : 0xFF4FB043;
        int bottom = menuOpen ? 0xFF22701A : 0xFF2C8A22;
        graphics.fillGradient(0, TASKBAR_TOP, START_WIDTH - 4, HEIGHT, top, bottom);
        graphics.fillGradient(START_WIDTH - 4, TASKBAR_TOP + 1, START_WIDTH - 2, HEIGHT - 1, top, bottom);
        graphics.fillGradient(START_WIDTH - 2, TASKBAR_TOP + 2, START_WIDTH - 1, HEIGHT - 2, top, bottom);
        graphics.fillGradient(START_WIDTH - 1, TASKBAR_TOP + 4, START_WIDTH, HEIGHT - 4, top, bottom);
        ball(graphics, 4, TASKBAR_TOP + 3, 1.0F);
        graphics.drawString(font, START_TEXT, 22, TASKBAR_TOP + 7, 0xFFFFFFFF, true);
        // A button per window: pressed for the one in front.
        PcWindow focused = focused();
        for (int i = 0; i < taskCount(); i++) {
            int[] box = taskBox(i);
            PcWindow window = i < opened.size() ? opened.get(i) : null;
            Kind kind = window == null ? Kind.STORAGE : window.app.kind();
            boolean down = window != null && (window == focused
                    || pressed != null && pressed.type() == Control.Type.TASK && pressed.window() == window);
            boolean over = !menuOpen && mouseY >= box[1] && mouseY < box[3] && mouseX >= box[0] && mouseX < box[2];
            if (down) {
                graphics.fill(box[0], box[1], box[2], box[3], 0xFF1941A5);
                graphics.fill(box[0] + 1, box[1] + 1, box[2] - 1, box[3] - 1, 0xFF1E52C8);
            } else {
                graphics.fill(box[0], box[1], box[2], box[3], 0xFF2A63D8);
                graphics.fillGradient(box[0] + 1, box[1] + 1, box[2] - 1, box[3] - 1, over ? 0xFF6AA4FF : 0xFF4E8EFA,
                        over ? 0xFF3F7FF0 : 0xFF3170EA);
            }
            icon(graphics, kind, box[0] + 3, box[1] + 1, 1.0F);
            Component title = window == null ? Kind.STORAGE.name : window.app.kind().name;
            String text = font.plainSubstrByWidth(title.getString(), box[2] - box[0] - 24);
            graphics.drawString(font, text, box[0] + 21, box[1] + 6, window == null ? 0xFFC8D8F8 : 0xFFFFFFFF, true);
        }
        // Tray with the world's clock.
        graphics.fillGradient(WIDTH - TRAY_WIDTH, TASKBAR_TOP + 1, WIDTH, HEIGHT, 0xFF15A3F2, 0xFF0D82DF);
        graphics.fill(WIDTH - TRAY_WIDTH, TASKBAR_TOP + 1, WIDTH - TRAY_WIDTH + 1, HEIGHT, 0xFF0A50B4);
        String clock = clock();
        graphics.drawString(font, clock, WIDTH - TRAY_WIDTH / 2 - font.width(clock) / 2, TASKBAR_TOP + 7, 0xFFFFFFFF, false);
    }

    private void menu(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        int top = MENU_TOP;
        // Header: the player's face and name.
        graphics.fill(0, top, MENU_WIDTH, TASKBAR_TOP, 0xFF1C4DC8);
        graphics.fillGradient(1, top + 1, MENU_WIDTH - 1, top + MENU_HEADER, 0xFF4F8EF6, 0xFF1D5CD8);
        graphics.fill(1, top + 1, MENU_WIDTH - 1, top + 2, 0xFF8FB8FF);
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            graphics.fill(5, top + 4, 25, top + 24, 0xFFFFFFFF);
            PlayerFaceRenderer.draw(graphics, minecraft.player.getSkin(), 6, top + 5, 18);
            String name = font.plainSubstrByWidth(minecraft.player.getGameProfile().getName(), MENU_WIDTH - 36);
            graphics.drawString(font, Component.literal(name).withStyle(ChatFormatting.BOLD), 30, top + 10, 0xFFFFFFFF, true);
        }
        // The applications on white.
        int bodyTop = top + MENU_HEADER;
        int bodyBottom = TASKBAR_TOP - MENU_FOOTER;
        graphics.fill(1, bodyTop, MENU_WIDTH - 1, bodyBottom, 0xFFFFFFFF);
        graphics.fill(1, bodyTop, MENU_WIDTH - 1, bodyTop + 1, 0xFFE59E3A);
        Control over = menuControlAt(mouseX, mouseY);
        for (Kind kind : Kind.values()) {
            int[] box = entryBox(kind);
            boolean lit = over != null && over.type() == Control.Type.ENTRY && over.kind() == kind;
            if (lit) {
                graphics.fill(box[0], box[1], box[2], box[3], 0xFF316AC5);
            }
            icon(graphics, kind, box[0] + 3, box[1] + 2, 1.0F);
            String name = font.plainSubstrByWidth(kind.name.getString(), box[2] - box[0] - 26);
            graphics.drawString(font, name, box[0] + 23, box[1] + 6, lit ? 0xFFFFFFFF : 0xFF1B1B1B, false);
        }
        // Footer with the turn-off button.
        graphics.fillGradient(1, bodyBottom, MENU_WIDTH - 1, TASKBAR_TOP, 0xFF4F8EF6, 0xFF1D5CD8);
        int[] off = turnOffBox(font);
        boolean lit = over != null && over.type() == Control.Type.TURN_OFF;
        if (lit) {
            graphics.fill(off[0], off[1], off[2], off[3], 0x553D7BF2);
            graphics.renderOutline(off[0], off[1], off[2] - off[0], off[3] - off[1], 0xAAFFFFFF);
        }
        graphics.blit(ICONS, off[0] + 2, off[1] + 1, 16, 16, 48.0F, 0.0F, 16, 16, 64, 16);
        graphics.drawString(font, TURN_OFF, off[0] + 22, off[1] + 5, 0xFFFFFFFF, true);
    }

    private void zooms(GuiGraphics graphics) {
        double at = now();
        zooms.removeIf(zoom -> at - zoom.start() > ZOOM_SECONDS);
        for (Zoom zoom : zooms) {
            float t = (float) ((at - zoom.start()) / ZOOM_SECONDS);
            float e = 1.0F - (1.0F - t) * (1.0F - t);
            int x0 = Math.round(Mth.lerp(e, zoom.from()[0], zoom.to()[0]));
            int y0 = Math.round(Mth.lerp(e, zoom.from()[1], zoom.to()[1]));
            int x1 = Math.round(Mth.lerp(e, zoom.from()[2], zoom.to()[2]));
            int y1 = Math.round(Mth.lerp(e, zoom.from()[3], zoom.to()[3]));
            graphics.fill(x0, y0, x1, Math.min(y1, y0 + 6), 0xB03C82F7);
            graphics.renderOutline(x0, y0, x1 - x0, y1 - y0, 0xE0D8E6FF);
        }
    }

    /** The world's time of day as a clock reads it. */
    private static String clock() {
        Minecraft minecraft = Minecraft.getInstance();
        long day = minecraft.level == null ? 6000L : Math.floorMod(minecraft.level.getDayTime(), 24000L);
        int hours = (int) ((day / 1000L + 6L) % 24L);
        int minutes = (int) (day % 1000L * 60L / 1000L);
        return String.format("%d:%02d", hours, minutes);
    }

    /** An application's icon, 16 GUI pixels times {@code scale}: Cobblemon's PC for its storage, the games' own art. */
    static void icon(GuiGraphics graphics, Kind kind, int x, int y, float scale) {
        if (kind == Kind.STORAGE) {
            if (pc == null) {
                pc = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("cobblemon", "pc")));
            }
            item(graphics, pc, x, y, scale);
            return;
        }
        int size = Math.round(16 * scale);
        graphics.blit(ICONS, x, y, size, size, (kind.ordinal() - 1) * 16.0F, 0.0F, 16, 16, 64, 16);
    }

    /** A Poke Ball, as the start button's mark. */
    static void ball(GuiGraphics graphics, int x, int y, float scale) {
        if (ball == null) {
            ball = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("cobblemon", "poke_ball")));
        }
        item(graphics, ball, x, y, scale);
    }

    static void item(GuiGraphics graphics, ItemStack stack, float x, float y, float scale) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0F);
        graphics.pose().scale(scale, scale, 1.0F);
        graphics.renderItem(stack, 0, 0);
        graphics.pose().popPose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
