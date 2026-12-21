package com.pockyl.handson_cobblemon.client;

import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.block.tmmachine.TMMachineMenu;
import com.cobblemon.mod.common.client.gui.tmmachine.TMMachineScreen;
import com.cobblemon.mod.common.client.gui.tmmachine.TMPartySlotWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The display on the TM Machine's lid at its station: Cobblemon's own TM Machine screen, made for the open menu, shown whole
 * but for the inventory grid, which the station's own inventory row stands for. The lid's glass shows a picture put together
 * from the screen ({@link #regions}): the screen itself from its top to the end of the slot row (the move display, the move's
 * details, Start, the blank disc, the ingredients and the result), and under it, where the inventory grid was, the party's
 * slots in two rows of three (Cobblemon draws them in a column beside the screen). Everything there stays Cobblemon's. Buttons
 * other mods add to the screen are shown whole in rows under the party and still work, so nothing they do is lost here.
 */
public final class TmDisplay {
    /** Cobblemon's screen, GUI pixels, and how far to its left its party column starts. */
    private static final int SCREEN_WIDTH = TMMachineScreen.WIDTH;
    private static final int SCREEN_HEIGHT = TMMachineScreen.HEIGHT;
    private static final int PARTY_LEFT = 60;
    /** The screen is laid out this wide so that its party column lands on the texture: the screen starts at x 60. */
    private static final int LAYOUT_WIDTH = SCREEN_WIDTH + 2 * PARTY_LEFT;
    /**
     * The texture: the party column and the screen down to the last party slot (Cobblemon's six at 9 + 34 i, 31 high), then a
     * column right of the screen where the widgets other mods added to it are moved ({@link #OTHERS_X}).
     */
    private static final int TEXTURE_WIDTH = LAYOUT_WIDTH;
    private static final int TEXTURE_HEIGHT = 211;
    /** Where the widgets other mods added are stacked in the texture: right of the screen, clear of everything Cobblemon draws. */
    private static final int OTHERS_X = PARTY_LEFT + SCREEN_WIDTH + 1;
    private static final int OTHERS_GAP = 2;
    /** The share of the window's width the screen and party column alone take: the same sharpness as before the column. */
    private static final float SHARE = 0.6F * TEXTURE_WIDTH / (PARTY_LEFT + SCREEN_WIDTH);
    /** The screen down to the slot row's bottom edge; below it is the inventory grid. */
    private static final int MAIN_HEIGHT = 137;
    private static final int PARTY_GAP_X = 4;
    private static final int PARTY_GAP_Y = 3;
    private static final int PARTY_TOP = MAIN_HEIGHT + 3;
    private static final int PARTY_LEFT_ON_GLASS = (SCREEN_WIDTH - 3 * TMPartySlotWidget.WIDTH - 2 * PARTY_GAP_X) / 2;
    /**
     * What the glass shows, GUI pixels: the screen down to the slot row and the party in two rows of three under it, then the
     * other mods' widgets in rows under the party when there are any ({@link #height}).
     */
    public static final int WIDTH = SCREEN_WIDTH;
    private static final int PARTY_BOTTOM = PARTY_TOP + 2 * TMPartySlotWidget.HEIGHT + PARTY_GAP_Y;
    private static final int BASE_HEIGHT = PARTY_BOTTOM + 1;
    /**
     * Where the move of a TM on the cursor stands on the screen: its 98 x 96 panel centred over the move display. Cobblemon draws
     * it 10 right of and 49 over the point it is given.
     */
    private static final int HELD_X = 13;
    private static final int HELD_Y = 7;
    private static final int HELD_FROM_X = 10;
    private static final int HELD_FROM_Y = 49;
    private static final ScreenDisplay DISPLAY = new ScreenDisplay("tm_display", "The TM Machine's screen", TEXTURE_WIDTH,
            TEXTURE_HEIGHT, SHARE);
    private static final Region MAIN = new Region(0, 0, SCREEN_WIDTH, MAIN_HEIGHT, PARTY_LEFT, 0);

    private static Tooltip tooltip;
    /** The widgets other mods added to the shown screen, moved into the texture's own column for them. */
    private static List<AbstractWidget> others = List.of();

    private TmDisplay() {
    }

    /**
     * A rectangle of the glass's picture ({@code x}, {@code y}, {@code width}, {@code height}, GUI pixels) and where it is on the
     * screen ({@code screenX}, {@code screenY}), which is where it is in the texture too.
     */
    public record Region(int x, int y, int width, int height, int screenX, int screenY) {
        boolean contains(double px, double py) {
            return px >= x && px < x + width && py >= y && py < y + height;
        }

        /** Texture coordinates of the region's corners, 0 to 1 from the texture's top left. */
        public float u0() {
            return (float) screenX / TEXTURE_WIDTH;
        }

        public float u1() {
            return (float) (screenX + width) / TEXTURE_WIDTH;
        }

        public float v0() {
            return (float) screenY / TEXTURE_HEIGHT;
        }

        public float v1() {
            return (float) (screenY + height) / TEXTURE_HEIGHT;
        }
    }

    /** A tooltip the screen drew on the display, kept to be drawn by the real cursor instead (it would be cut on the glass). */
    private record Tooltip(Font font, List<ClientTooltipComponent> components, ClientTooltipPositioner positioner) {
    }

    /** Makes Cobblemon's screen for the menu the station opened and shows it on the lid from the next frame. */
    public static TMMachineScreen show(TMMachineMenu menu) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return null;
        }
        TMMachineScreen made = new TMMachineScreen(menu, minecraft.player.getInventory(),
                Component.translatable("block.cobblemon.tm_machine"));
        tooltip = null;
        others = List.of();
        DISPLAY.show(made, LAYOUT_WIDTH, SCREEN_HEIGHT, new ScreenDisplay.Around() {
            private MoveTemplate held;

            @Override
            public Runnable before() {
                // The stack on the station's cursor is the menu's: the screen would draw it under the cursor on the display, and
                // the move of a TM held there beside it, over the party's other slots and cut where the glass shows no screen.
                ItemStack carried = menu.getCarried();
                held = made.getHeldStackMove();
                menu.setCarried(ItemStack.EMPTY);
                made.setHeldStackMove(null);
                tooltip = null;
                return () -> {
                    menu.setCarried(carried);
                    made.setHeldStackMove(held);
                };
            }

            @Override
            public void over(GuiGraphics graphics) {
                // That move stands still over the move display instead, while the party's slots say who can learn it.
                if (held != null) {
                    made.setHeldStackMove(held);
                    made.renderHeldMoveInfoTooltip(graphics, PARTY_LEFT + HELD_X - HELD_FROM_X, HELD_Y + HELD_FROM_Y);
                    made.setHeldStackMove(null);
                }
            }
        });
        // Buttons other mods put on every container screen keep working on the glass: each is moved where the texture has room
        // for it whole and shown under the party ({@link #regions}); a click there reaches it as on the real screen.
        List<AbstractWidget> added = ScreenDisplay.addedByOthers(made);
        int y = OTHERS_GAP;
        for (AbstractWidget widget : added) {
            widget.setPosition(OTHERS_X, y);
            y += widget.getHeight() + OTHERS_GAP;
        }
        others = List.copyOf(added);
        return made;
    }

    /** The lid goes dark: the screen is let go without closing the menu (the station closes that). */
    public static void hide(TMMachineScreen shown) {
        DISPLAY.hide(shown);
        tooltip = null;
        others = List.of();
    }

    /** The world was left: nothing of the last screen is kept. */
    public static void forget() {
        tooltip = null;
        others = List.of();
    }

    /** The height of the glass's picture, GUI pixels: taller by the rows of other mods' widgets when the screen has any. */
    public static int height() {
        List<Region> regions = regions();
        int bottom = BASE_HEIGHT;
        for (Region region : regions) {
            bottom = Math.max(bottom, region.y() + region.height() + 1);
        }
        return bottom;
    }

    /** True once a picture has been drawn for the shown screen. */
    public static boolean ready() {
        Minecraft minecraft = Minecraft.getInstance();
        return DISPLAY.ready() && DISPLAY.screen() instanceof TMMachineScreen shown && minecraft.player != null
                && minecraft.player.containerMenu == shown.getMenu();
    }

    /**
     * The parts of the screen the glass shows and where: the screen down to the slot row, then a place for each of the party's
     * slots the screen has.
     */
    public static List<Region> regions() {
        List<Region> regions = new ArrayList<>();
        regions.add(MAIN);
        TMMachineScreen shown = screen();
        if (shown == null) {
            return regions;
        }
        List<TMPartySlotWidget> party = new ArrayList<>(shown.getPartySlotList());
        party.sort(Comparator.comparingInt(TMPartySlotWidget::getY));
        for (int i = 0; i < party.size() && i < 6; i++) {
            TMPartySlotWidget slot = party.get(i);
            regions.add(new Region(PARTY_LEFT_ON_GLASS + i % 3 * (TMPartySlotWidget.WIDTH + PARTY_GAP_X),
                    PARTY_TOP + i / 3 * (TMPartySlotWidget.HEIGHT + PARTY_GAP_Y), TMPartySlotWidget.WIDTH, TMPartySlotWidget.HEIGHT,
                    slot.getX(), slot.getY()));
        }
        // Other mods' widgets in rows under the party, left to right, each whole.
        int x = 0;
        int y = PARTY_BOTTOM + PARTY_GAP_Y;
        int rowHeight = 0;
        List<Region> row = new ArrayList<>();
        for (AbstractWidget widget : others) {
            if (!widget.visible) {
                continue;
            }
            int width = Math.min(widget.getWidth(), WIDTH);
            if (x > 0 && x + width > WIDTH) {
                centre(row, x - PARTY_GAP_X, regions);
                row.clear();
                x = 0;
                y += rowHeight + PARTY_GAP_Y;
                rowHeight = 0;
            }
            row.add(new Region(x, y, width, widget.getHeight(), widget.getX(), widget.getY()));
            x += width + PARTY_GAP_X;
            rowHeight = Math.max(rowHeight, widget.getHeight());
        }
        centre(row, x - PARTY_GAP_X, regions);
        return regions;
    }

    /** Adds a row of regions laid from the left, moved to stand in the middle of the picture's width. */
    private static void centre(List<Region> row, int width, List<Region> regions) {
        int shift = Math.max(0, (WIDTH - width) / 2);
        for (Region region : row) {
            regions.add(new Region(region.x() + shift, region.y(), region.width(), region.height(), region.screenX(),
                    region.screenY()));
        }
    }

    /** The point on the screen under a point of the glass's picture, GUI pixels, or null where the glass shows none of it. */
    public static double[] toScreen(double x, double y) {
        for (Region region : regions()) {
            if (region.contains(x, y)) {
                return new double[] {region.screenX() + x - region.x(), region.screenY() + y - region.y()};
            }
        }
        return null;
    }

    /** The point of the glass's picture showing a point of the screen, or null where the glass does not show it: for local checks. */
    public static double[] fromScreen(double x, double y) {
        for (Region region : regions()) {
            double px = x - region.screenX() + region.x();
            double py = y - region.screenY() + region.y();
            if (region.contains(px, py)) {
                return new double[] {px, py};
            }
        }
        return null;
    }

    /** Whether a point of the screen is on one of the party's slots. */
    public static boolean onParty(double x, double y) {
        return x >= 0.0 && x < PARTY_LEFT;
    }

    /** The cursor on the screen in GUI pixels, or off it (any negative). */
    public static void pointAt(double x, double y) {
        DISPLAY.pointAt(x, y);
    }

    public static RenderType renderType() {
        return DISPLAY.renderType();
    }

    /** The screen on the lid, or null. */
    public static TMMachineScreen screen() {
        return DISPLAY.screen() instanceof TMMachineScreen screen ? screen : null;
    }

    /** Where the cursor is on the screen, GUI pixels (negative off it): for local checks. */
    public static double[] cursor() {
        return DISPLAY.cursor();
    }

    /** Whether the lid's display is being drawn right now. */
    public static boolean drawing() {
        return DISPLAY == ScreenDisplay.drawing();
    }

    /** Keeps a tooltip the screen is drawing on the display, to be drawn by the real cursor ({@link #drawTooltip}). */
    public static void keepTooltip(Font font, List<ClientTooltipComponent> components, ClientTooltipPositioner positioner) {
        tooltip = new Tooltip(font, List.copyOf(components), positioner);
    }

    /** Draws the tooltip the screen drew this frame by the real cursor, in the window's GUI pixels. */
    public static void drawTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        Tooltip kept = tooltip;
        if (kept != null && graphics instanceof TooltipDrawing drawing) {
            drawing.handson_cobblemon$drawTooltip(kept.font(), kept.components(), mouseX, mouseY, kept.positioner());
        }
    }

    /** {@link GuiGraphics} drawing a tooltip made of components, as it draws its own (added by this mod's mixin). */
    public interface TooltipDrawing {
        void handson_cobblemon$drawTooltip(Font font, List<ClientTooltipComponent> components, int mouseX, int mouseY,
                                           ClientTooltipPositioner positioner);
    }
}
