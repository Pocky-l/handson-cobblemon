package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.CobblemonItems;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.block.tmmachine.TMMachineMenu;
import com.cobblemon.mod.common.client.gui.tmmachine.TMMachineScreen;
import com.cobblemon.mod.common.client.gui.tmmachine.TMPartySlotWidget;
import com.cobblemon.mod.common.item.components.TMMoveComponent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import com.pockyl.diegesis.api.client.FingerTouch;
import com.pockyl.diegesis.api.client.HandFeel;
import com.pockyl.diegesis.api.client.MenuAccess;
import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.client.TrackedHand;
import com.pockyl.diegesis.api.event.SceneEvent;
import com.pockyl.handson_cobblemon.client.TmDisplay;
import com.pockyl.handson_cobblemon.client.vr.VrDisplay;
import com.pockyl.handson_cobblemon.client.vr.VrScreen;

import java.util.function.Supplier;

/**
 * The TM Machine's lid worked by tracked hands (VR): a finger on its display does what the mouse does, and a TM touched to one of
 * the party's slots is taught to that Pokemon. The disc is in the fist, taken out of the inventory, or in the main hand from the
 * hotbar; the screen is told of it as of a stack on the cursor, so it marks who can learn the move. All places here are the lid's
 * picture's GUI pixels, as {@link TmDisplay} shows it.
 */
final class TmHands extends VrScreen {
    /** The lid's picture turned over to the player: the scene's node {@code glass}, the display's 14 x 14 pixels. */
    static final String NODE = "glass";
    private static final float HALF_WIDTH = 7.0F;
    private static final float BOTTOM = 1.0F;
    private static final float TOP = 15.0F;
    /** A touch this near a small thing counts for it: 1 cm on the lid. */
    private static final float HELP = 2.5F;
    /** A disc in the fist reaches this far before the palm, metres. */
    private static final float DISC = 0.05F;

    private final Supplier<TMMachineScreen> screen;
    private final VrDisplay display = new VrDisplay(new VrDisplay.Face(NODE, -HALF_WIDTH, BOTTOM, HALF_WIDTH, TOP, 0.0F, 1.0F),
            HELP, this);
    private final FingerTouch[] discs = {new FingerTouch(1.0F, 1.0F, 1.0F), new FingerTouch(1.0F, 1.0F, 1.0F)};
    private StationView view;
    /** Where the lid shows a party's slot a disc is touched to, the screen's pixels, while it is taught. */
    private double[] taughtAt;
    /** The working finger is over the party's slots. */
    private boolean onParty;

    TmHands(Supplier<TMMachineScreen> screen) {
        super(new Host() {
            @Override
            public Screen screen() {
                return screen.get();
            }

            @Override
            public void forward(Runnable call) {
                call.run();
            }
        });
        this.screen = screen;
    }

    /** The picture's point under a point of the node, or null while there is no picture. */
    Vector2f onPicture(float nodeX, float nodeZ) {
        float scale = (TOP - BOTTOM) / TmDisplay.height();
        return new Vector2f(TmDisplay.WIDTH / 2.0F - nodeX / scale, (TOP - nodeZ) / scale);
    }

    void stroke(SceneEvent.Stroke.Phase phase) {
        display.stroke(phase);
    }

    void typingEnded() {
        display.typingEnded();
    }

    void leave() {
        display.leave();
        discs[0].lose();
        discs[1].lose();
        onParty = false;
    }

    /** Once a frame; {@code at} is the finger's place on the picture. Returns the cursor's place on the screen, or null. */
    double[] frame(StationView at, Vector2f finger, float seconds) {
        view = at;
        Vector2f cursor = display.frame(at, finger, seconds);
        double[] on = cursor == null ? null : TmDisplay.toScreen(cursor.x, cursor.y);
        for (InteractionHand hand : InteractionHand.values()) {
            double[] over = disc(hand);
            on = on == null ? over : on;
        }
        onParty = on != null && TmDisplay.onParty(on[0], on[1]);
        return on;
    }

    /** A TM in the fist before the glass: where it is on the screen; touched to a slot it is taught there. */
    private double[] disc(InteractionHand hand) {
        FingerTouch touch = discs[hand.ordinal()];
        Vector3f tip = isDisc(view.inFist(hand)) && screen.get() != null ? display.tip(view, hand) : null;
        if (tip == null) {
            touch.lose();
            return null;
        }
        float metre = display.metre(view);
        touch.resize(2.0F * HALF_WIDTH, TOP - BOTTOM, metre);
        FingerTouch.Phase phase = touch.feed(HALF_WIDTH - tip.x, TOP - tip.z, tip.y - DISC * metre, System.nanoTime() / 1.0e9);
        if (phase == FingerTouch.Phase.AWAY) {
            return null;
        }
        Vector2f at = onPicture(HALF_WIDTH - touch.across(), TOP - touch.down());
        double[] on = TmDisplay.toScreen(at.x, at.y);
        if (phase == FingerTouch.Phase.DOWN) {
            teach(hand, view.inFist(hand), on);
        }
        return on;
    }

    /** The fist opened on a TM before it touched: over a party's slot it is taught, elsewhere it goes its usual way. */
    boolean letGo(StationView at, InteractionHand hand, ItemStack stack) {
        view = at;
        FingerTouch touch = discs[hand.ordinal()];
        if (!isDisc(stack) || touch.phase() != FingerTouch.Phase.HOVER) {
            return false;
        }
        Vector2f on = onPicture(HALF_WIDTH - touch.across(), TOP - touch.down());
        return teach(hand, stack, TmDisplay.toScreen(on.x, on.y));
    }

    /** What the screen takes for the stack on the cursor. */
    ItemStack shown(TMMachineMenu menu) {
        if (!menu.getCarried().isEmpty() || view == null) {
            return menu.getCarried();
        }
        for (InteractionHand hand : InteractionHand.values()) {
            if (isDisc(view.inFist(hand))) {
                return view.inFist(hand);
            }
        }
        return onParty ? inMainHand() : ItemStack.EMPTY;
    }

    /** The screen's tick, with that stack on the cursor as far as it can see. */
    static void tick(TMMachineScreen screen, TMMachineMenu menu, ItemStack shown) {
        ItemStack carried = menu.getCarried();
        menu.setCarried(shown);
        try {
            screen.tick();
        } finally {
            menu.setCarried(carried);
        }
    }

    /** The TM the working finger's own hand holds from the hotbar, or an empty stack. */
    private ItemStack inMainHand() {
        if (view == null || display.hand() != InteractionHand.MAIN_HAND || !view.inFist(InteractionHand.MAIN_HAND).isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack held = view.trackedHand(InteractionHand.MAIN_HAND).map(TrackedHand::stack).orElse(ItemStack.EMPTY);
        return isDisc(held) ? held : ItemStack.EMPTY;
    }

    private static boolean isDisc(ItemStack stack) {
        return stack.is(CobblemonItems.TECHNICAL_MACHINE);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Teaching
    // ---------------------------------------------------------------------------------------------------------------

    /** Teaches the TM a hand holds to the Pokemon of the slot there, if it can learn it; nothing is used up otherwise. */
    private boolean teach(InteractionHand hand, ItemStack disc, double[] on) {
        TMMachineScreen shown = screen.get();
        TMPartySlotWidget slot = shown == null || on == null ? null : slotAt(shown, on);
        MoveTemplate move = TMMoveComponent.Companion.getTMMove(disc);
        MenuAccess access = view.menu();
        if (slot == null || slot.getPokemon() == null || move == null || access == null
                || shown.canLearnTMMove(move, slot.getPokemon()) != 0) {
            return false;
        }
        taughtAt = on;
        try {
            if (!view.inFist(hand).isEmpty()) {
                if (view.layFromHand(hand, "lid", 1) == 0) {
                    return false;
                }
            } else {
                int from = TmMachineBehavior.inventorySlot(shown.getMenu(), Minecraft.getInstance().player.getInventory().selected);
                if (from < 0 || !shown.getMenu().getCarried().isEmpty()) {
                    return false;
                }
                access.click(from, 0, ClickType.PICKUP);
                teachCarried();
                if (!shown.getMenu().getCarried().isEmpty()) {
                    access.click(from, 0, ClickType.PICKUP);
                }
            }
        } finally {
            taughtAt = null;
        }
        view.feelHand(hand, HandFeel.CLICK, 1.0F);
        return true;
    }

    /** The hand's disc is on the menu's cursor now: the slot is clicked with it. False when nothing is being taught. */
    boolean teachCarried() {
        TMMachineScreen shown = screen.get();
        TMPartySlotWidget slot = taughtAt == null || shown == null ? null : slotAt(shown, taughtAt);
        if (slot == null) {
            return false;
        }
        ItemStack carried = shown.getMenu().getCarried();
        // The screen hears of a stack on the cursor only with its next tick.
        shown.setHeldStackMove(TMMoveComponent.Companion.getTMMove(carried));
        slot.setClickable(true);
        // The packet Cobblemon sends keeps the very stack on the cursor and is read later; here the rest of it is put back at
        // once, which would empty that stack under the packet. It gets one of its own.
        shown.getMenu().setCarried(carried.copy());
        try {
            shown.mouseClicked(taughtAt[0], taughtAt[1], GLFW.GLFW_MOUSE_BUTTON_LEFT);
        } finally {
            shown.getMenu().setCarried(carried);
        }
        shown.setDragging(false);
        return true;
    }

    private static TMPartySlotWidget slotAt(TMMachineScreen screen, double[] on) {
        for (TMPartySlotWidget slot : screen.getPartySlotList()) {
            if (slot.isMouseOver(on[0], on[1])) {
                return slot;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The finger on the picture
    // ---------------------------------------------------------------------------------------------------------------

    @Override
    public Object at(float x, float y) {
        double[] on = TmDisplay.toScreen(x, y);
        if (on == null) {
            return null;
        }
        Slot slot = TmDisplay.slotAt(on[0], on[1]);
        return slot != null && slot.hasItem() ? slot : super.at((float) on[0], (float) on[1]);
    }

    @Override
    public boolean scrolls(float x, float y) {
        double[] on = TmDisplay.toScreen(x, y);
        return on != null && super.scrolls((float) on[0], (float) on[1]);
    }

    @Override
    public void press(float x, float y) {
        double[] on = TmDisplay.toScreen(x, y);
        if (on == null) {
            return;
        }
        Slot slot = TmDisplay.slotAt(on[0], on[1]);
        if (slot != null) {
            // There is no cursor to take it on: what lies in the machine goes back into the inventory.
            if (slot.hasItem() && view != null && view.menu() != null) {
                view.menu().click(slot.index, 0, ClickType.QUICK_MOVE);
            }
        } else if (!TmDisplay.onParty(on[0], on[1]) || inMainHand().isEmpty()) {
            super.press((float) on[0], (float) on[1]);
        } else {
            teach(InteractionHand.MAIN_HAND, inMainHand(), on);
        }
    }

    @Override
    public void drag(float x, float y, float movedX, float movedY) {
        double[] on = TmDisplay.toScreen(x, y);
        if (on != null) {
            super.drag((float) on[0], (float) on[1], movedX, movedY);
        }
    }

    @Override
    public void release(float x, float y) {
        double[] on = TmDisplay.toScreen(x, y);
        if (on == null) {
            super.release(-1000.0F, -1000.0F);
        } else {
            super.release((float) on[0], (float) on[1]);
        }
    }

    @Override
    public boolean typing() {
        return TmMachineBehavior.searching(screen.get());
    }

    @Override
    public boolean typesAt(float x, float y) {
        double[] on = TmDisplay.toScreen(x, y);
        return on != null && typing() && screen.get().getMoveSearchWidget().isMouseOver(on[0], on[1]);
    }
}
