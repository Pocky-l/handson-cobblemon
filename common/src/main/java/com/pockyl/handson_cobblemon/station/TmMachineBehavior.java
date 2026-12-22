package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.CobblemonItems;
import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.api.tms.TechnicalMachine;
import com.cobblemon.mod.common.api.tms.TechnicalMachineRecipe;
import com.cobblemon.mod.common.block.tmmachine.TMMachineBlock;
import com.cobblemon.mod.common.block.tmmachine.TMMachineMenu;
import com.cobblemon.mod.common.client.gui.tmmachine.TMMachineScreen;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import com.pockyl.diegesis.api.client.MenuAccess;
import com.pockyl.diegesis.api.client.NodeView;
import com.pockyl.diegesis.api.client.ScreenOverlay;
import com.pockyl.diegesis.api.client.StationBehavior;
import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.diegesis.api.event.SceneEvent;
import com.pockyl.handson_cobblemon.client.TmDisplay;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The TM Machine at its station ({@link TmMachineStation}): the lid lifts to the station's angle and Cobblemon's screen lights on
 * its inside, whole but for the inventory grid ({@link TmDisplay}); whatever is clicked on the machine with a stack goes where the
 * chosen move wants it (the blank disc onto the reader, each ingredient into its own place, as the burn checks them in order), a
 * TM clicked on a party slot of the screen is taught as the screen teaches it; choosing a move lays the machine for it from the
 * inventory; while it burns the disc turns on the reader; the finished TM slides out of the front, where a click takes it.
 */
final class TmMachineBehavior implements StationBehavior {
    /** The lid's angle at the station, degrees from shut: leaning back a little past upright, square to the camera. */
    static final float STATION_ANGLE = 105.0F;
    /** Cobblemon's open lid in the world. */
    private static final float WORLD_OPEN_ANGLE = 45.0F;
    private static final float LIFT_SECONDS = 0.45F;
    private static final float SHUT_SECONDS = 0.4F;
    /**
     * The glass inside the lid's frame, in the lid's pixels (origin the hinge, the lid lying shut along -Z): 14 x 14, from 1 to
     * 15 away from the hinge. The display's picture fills its height, its top away from the hinge.
     */
    private static final float GLASS_HALF_WIDTH = 7.0F;
    private static final float GLASS_NEAR = -1.0F;
    private static final float GLASS_FAR = -15.0F;
    /** Just under the glass (at 1), inside the lid's frame. */
    private static final float DISPLAY_Y = 0.96F;
    private static final float BACKING_Y = 0.98F;
    /** The dark of the screen around Cobblemon's picture, over the whole glass. */
    private static final int BACKING = 0x20262A;
    /** How long the picture takes to light up once it is there, seconds. */
    private static final float LIGHT_SECONDS = 0.25F;
    /** How fast the disc turns while it burns, degrees a second, and how quickly it gets there and stops. */
    private static final float SPIN_SPEED = 720.0F;
    private static final float SPIN_EASE = 3.0F;
    private static final float SLIDE_SECONDS = 0.35F;
    /** How far in the finished disc starts before it slides out, pixels. */
    private static final float SLIDE_DEPTH = 8.0F;
    /**
     * How far the finished disc tips down out of its slot at the station, its face to the player, degrees: lying flat it would be
     * a thin line seen from the station's camera. It lies flat again as the lid shuts, as the world's machine has it.
     */
    private static final float TIP = 30.0F;
    /** Where the inventory row sits, as a share of the window from its left and top: laid things fly from there. */
    private static final float ROW_X = 0.82F;
    private static final float ROW_Y = 0.95F;
    /** By hand (VR) they come from the player, low in their view. */
    private static final float PLAYER_Y = 0.97F;
    private static final float FLIGHT_SECONDS = 0.35F;
    private static final float FLIGHT_GAP = 0.15F;
    private static final float FLIGHT_ARC = 4.0F;

    private final TmMachineModel model = new TmMachineModel();
    private TMMachineScreen screen;
    private final TmHands hands = new TmHands(() -> screen);
    /** How lit the screen's dark is (1 while the lid stands at the station) and how lit the picture on it is. */
    private float dark;
    private float lit;
    /** The picture of the last screen stays in its texture: it fades on the lid as the lid shuts. */
    private boolean pictureKept;
    /** Between the station's open and its close. */
    private boolean open;
    private float age;
    private float lidAngle;
    private float shutUntil = -1.0F;
    private float spin;
    private float spinSpeed;
    /** 1 when the finished disc is out; less while it slides. */
    private float slide = 1.0F;
    private boolean hadResult;
    private float tip;
    /** The stack on the cursor the screen was last told about: it shows what a TM held there teaches. */
    private ItemStack toldCarried = ItemStack.EMPTY;
    /** The parts of the screen the lid showed last, kept for the picture fading as the lid shuts. */
    private List<TmDisplay.Region> shownRegions = List.of();
    /** The picture's height in GUI pixels as last shown: it fills the glass's height, so it sets the scale. */
    private int shownHeight = TmDisplay.height();
    /** Things laid from the inventory, flying from the inventory row to their places one by one. */
    private final List<Flight> flights = new ArrayList<>();

    /** One thing laid from the inventory: its place's node, the menu slot, when it leaves the row and when it lands. */
    private static final class Flight {
        final String node;
        final int target;
        final float leaves;
        boolean flying;

        Flight(String node, int target, float leaves) {
            this.node = node;
            this.target = target;
            this.leaves = leaves;
        }
    }
    private TechnicalMachine lastChosen;
    private boolean chosenSeen;
    private double pointX = -1.0;
    private double pointY = -1.0;
    private double strokeX;
    private double strokeY;

    @Override
    public void onSceneReady(StationView view) {
        lidAngle = worldAngle(view);
        view.node("lid").ifPresent(lid -> {
            lid.rotateTo(lidAngle, 0.0F, 0.0F, 0.0F);
            lid.setPainter((poseStack, buffers, light) -> paintLid(view, poseStack, buffers, light));
        });
        view.node("machine").ifPresent(node -> node.setPainter((poseStack, buffers, light) ->
                model.paint(TmMachineModel.Part.BODY, poseStack, buffers, light, view.level(), view.pos(), 1.0F)));
        view.node("blank").ifPresent(node -> node.setPainter((poseStack, buffers, light) -> {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(spin));
            poseStack.translate(-8.0F, -TmMachineModel.DISC, -8.0F);
            model.paint(TmMachineModel.Part.DISC, poseStack, buffers, light, view.level(), view.pos(), 1.0F);
            poseStack.popPose();
        }));
        view.node("result").ifPresent(node -> node.setPainter((poseStack, buffers, light) -> {
            float out = 1.0F - (1.0F - slide) * (1.0F - slide);
            poseStack.pushPose();
            // Tipped down about the slot's edge, its face to the player, while the station is open; flat again as the lid shuts.
            poseStack.mulPose(Axis.XP.rotationDegrees(-tip * out));
            poseStack.translate(-10.0F, -TmMachineModel.DISPENSED_Y, (1.0F - out) * SLIDE_DEPTH);
            model.paint(TmMachineModel.Part.DISPENSED, poseStack, buffers, light, view.level(), view.pos(), 1.0F);
            poseStack.popPose();
        }));
        input(view);
        view.setInventoryFilter(this::usable);
        BlockState state = view.level().getBlockState(view.pos());
        model.use(state);
        hadResult = model.has(TmMachineModel.Part.DISPENSED);
        slide = 1.0F;
    }

    /** The lid takes the mouse, the glass turned over to the player takes tracked hands (VR). */
    private static void input(StationView view) {
        boolean hands = WorldHands.isTracking();
        view.node("lid").ifPresent(node -> node.setEnabled(!hands));
        view.node(TmHands.NODE).ifPresent(node -> node.setEnabled(hands));
    }

    private float worldAngle(StationView view) {
        BlockState state = view.level().getBlockState(view.pos());
        return state.hasProperty(TMMachineBlock.Companion.getOPEN()) && state.getValue(TMMachineBlock.Companion.getOPEN())
                ? WORLD_OPEN_ANGLE : 0.0F;
    }

    @Override
    public void onOpen(StationView view) {
        input(view);
        shutUntil = -1.0F;
        open = true;
        pictureKept = false;
        lit = 0.0F;
        lidAngle = STATION_ANGLE;
        view.node("lid").ifPresent(lid -> lid.rotateTo(STATION_ANGLE, 0.0F, 0.0F, LIFT_SECONDS));
        if (worldAngle(view) == 0.0F) {
            view.playSound(CobblemonSounds.TM_MACHINE_OPEN, "lid", 0.8F, 1.0F);
        }
    }

    @Override
    public void onMenuOpened(StationView view) {
        TMMachineMenu menu = menu(view);
        if (menu == null) {
            return;
        }
        screen = TmDisplay.show(menu);
        lastChosen = null;
        chosenSeen = false;
        // The screen's tooltips are drawn by the real cursor over the scene, not on the glass.
        view.showOverlay(new TooltipOverlay());
    }

    /** Draws the tooltip the lid's screen drew this frame by the cursor; takes no mouse, keys or clicks of its own. */
    private static final class TooltipOverlay implements ScreenOverlay {
        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            TmDisplay.drawTooltip(graphics, mouseX, mouseY);
        }

        @Override
        public boolean beside() {
            return true;
        }

        @Override
        public boolean contains(double mouseX, double mouseY) {
            return false;
        }
    }

    @Override
    public void onClose(StationView view) {
        hands.leave();
        open = false;
        for (Flight flight : flights) {
            view.node(flight.node).ifPresent(node -> {
                node.moveTo(0.0F, 0.0F, 0.0F, 0.0F);
                node.setVisible(true);
            });
        }
        flights.clear();
        toldCarried = ItemStack.EMPTY;
        if (screen != null) {
            pictureKept = lit > 0.0F;
            TmDisplay.hide(screen);
            screen = null;
        }
        pointX = -1.0;
        float angle = worldAngle(view);
        lidAngle = angle;
        view.node("lid").ifPresent(lid -> lid.rotateTo(angle, 0.0F, 0.0F, SHUT_SECONDS));
        shutUntil = age + SHUT_SECONDS;
        if (angle == 0.0F) {
            view.playSound(CobblemonSounds.TM_MACHINE_CLOSE, "lid", 0.8F, 1.0F);
        }
    }

    @Override
    public boolean holdsBlock(StationView view) {
        return age < shutUntil;
    }

    @Override
    public void tick(StationView view) {
        TMMachineMenu menu = menu(view);
        if (screen != null && menu != null && screen.getMenu() == menu) {
            // The station's clicks are not the screen's own: tell it when the stack on the cursor changed, as its own clicks
            // do, so that a TM held there marks the party's slots that can learn it and is taught by a click on one.
            ItemStack held = WorldHands.isTracking() ? hands.shown(menu) : menu.getCarried();
            if (!ItemStack.matches(held, toldCarried)) {
                toldCarried = held.copy();
                screen.setHeldMoveItemChanged(true);
            }
            TmHands.tick(screen, menu, held);
        }
        if (menu == null || !working(view)) {
            return;
        }
        TechnicalMachine chosen = menu.getCurrentlySelectedTM();
        if (!chosenSeen) {
            // What was chosen before the station opened is taken as it is: only a choice made here lays the machine.
            chosenSeen = true;
            lastChosen = chosen;
            showWanted(view, chosen);
            return;
        }
        if (chosen != lastChosen) {
            lastChosen = chosen;
            showWanted(view, chosen);
            if (chosen != null) {
                lay(view, menu, chosen);
            }
        }
    }

    @Override
    public void frame(StationView view, float dt) {
        age += dt;
        BlockState state = view.level().getBlockState(view.pos());
        model.use(state);
        boolean burning = state.hasProperty(TMMachineBlock.Companion.getACTIVE()) && state.getValue(TMMachineBlock.Companion.getACTIVE())
                && model.has(TmMachineModel.Part.DISC);
        spinSpeed = Mth.lerp(Math.min(1.0F, dt * SPIN_EASE), spinSpeed, burning ? SPIN_SPEED : 0.0F);
        spin = (spin + spinSpeed * dt) % 360.0F;
        boolean result = model.has(TmMachineModel.Part.DISPENSED);
        if (result && !hadResult) {
            slide = 0.0F;
        }
        hadResult = result;
        slide = Math.min(1.0F, slide + dt / SLIDE_SECONDS);
        // The screen's dark comes with the lid on its way up and goes with it on its way down, so the glass is clear when the
        // world's machine is drawn again; the picture lights once it is there and goes dark with the lid.
        dark = open ? Math.min(1.0F, dark + dt / LIFT_SECONDS) : Math.max(0.0F, dark - dt / SHUT_SECONDS);
        tip = TIP * dark;
        fly(view);
        if (screen != null && TmDisplay.ready()) {
            lit = Math.min(dark, lit + dt / LIGHT_SECONDS);
        } else if (!open) {
            lit = Math.min(lit, dark);
        }
        if (WorldHands.isTracking()) {
            touch(view, dt);
        } else {
            point(view);
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The display
    // ---------------------------------------------------------------------------------------------------------------

    private void paintLid(StationView view, PoseStack poseStack, MultiBufferSource buffers, int light) {
        poseStack.pushPose();
        poseStack.translate(-8.0F, -TmMachineModel.TOP, -16.0F);
        model.paint(TmMachineModel.Part.LID, poseStack, buffers, light, view.level(), view.pos(), 1.0F);
        poseStack.popPose();
        if (dark <= 0.0F) {
            return;
        }
        Matrix4f pose = poseStack.last().pose();
        VertexConsumer back = buffers.getBuffer(RenderType.textBackground());
        quad(back, pose, GLASS_HALF_WIDTH, GLASS_FAR, -GLASS_HALF_WIDTH, GLASS_NEAR, BACKING_Y, 0.0F, 0.0F, 0.0F, 0.0F,
                alpha(dark) | BACKING, false);
        boolean picture = screen != null ? TmDisplay.ready() : pictureKept;
        if (!picture || lit <= 0.0F) {
            return;
        }
        if (screen != null) {
            shownRegions = TmDisplay.regions();
            shownHeight = TmDisplay.height();
        }
        VertexConsumer display = buffers.getBuffer(TmDisplay.renderType());
        int color = alpha(lit) | 0xFFFFFF;
        // The picture's top edge lies away from the hinge, its left on +X (the viewer's left); the texture's rows run bottom up.
        float scale = displayScale(shownHeight);
        float halfWidth = TmDisplay.WIDTH * scale / 2.0F;
        for (TmDisplay.Region region : shownRegions) {
            quad(display, pose, halfWidth - region.x() * scale, GLASS_FAR + region.y() * scale,
                    halfWidth - (region.x() + region.width()) * scale,
                    GLASS_FAR + (region.y() + region.height()) * scale, DISPLAY_Y,
                    region.u0(), 1.0F - region.v0(), region.u1(), 1.0F - region.v1(), color, true);
        }
    }

    /** Lid pixels per GUI pixel of a picture this tall: it fills the glass's height. */
    private static float displayScale(int height) {
        return (GLASS_NEAR - GLASS_FAR) / height;
    }

    private static int alpha(float share) {
        return Mth.clamp(Math.round(share * 255.0F), 0, 255) << 24;
    }

    /** A flat quad at height {@code y}, from both sides; u runs from x0 to x1, v from z0 to z1. */
    private static void quad(VertexConsumer consumer, Matrix4f pose, float x0, float z0, float x1, float z1, float y,
                             float u0, float v0, float u1, float v1, int argb, boolean textured) {
        float[][] corners = {{x0, z0, u0, v0}, {x1, z0, u1, v0}, {x1, z1, u1, v1}, {x0, z1, u0, v1}};
        for (int side = 0; side < 2; side++) {
            for (int i = 0; i < 4; i++) {
                float[] c = corners[side == 0 ? i : 3 - i];
                VertexConsumer vertex = consumer.addVertex(pose, c[0], y, c[1]).setColor(argb);
                if (textured) {
                    vertex.setUv(c[2], c[3]);
                }
                vertex.setLight(LightTexture.FULL_BRIGHT);
            }
        }
    }

    /** Where the cursor is on the display this frame: its ray against the display's plane, in the lid's own frame. */
    private void point(StationView view) {
        pointX = -1.0;
        pointY = -1.0;
        if (screen != null) {
            Optional<Vector3f> at = view.pointerOn("lid", DISPLAY_Y);
            if (at.isPresent()) {
                float scale = displayScale(TmDisplay.height());
                double[] on = TmDisplay.toScreen((TmDisplay.WIDTH * scale / 2.0F - at.get().x) / scale,
                        (at.get().z - GLASS_FAR) / scale);
                if (on != null) {
                    pointX = on[0];
                    pointY = on[1];
                }
            }
        }
        TmDisplay.pointAt(pointX, pointY);
    }

    /** Where a finger is on the display this frame, by the glass turned over to the player: the same x, z the other way round. */
    private void touch(StationView view, float dt) {
        Vector3f at = screen == null || !TmDisplay.ready() ? null : view.pointerOn(TmHands.NODE, 0.0F).orElse(null);
        double[] on = hands.frame(view, at == null ? null : hands.onPicture(at.x, at.z), dt);
        pointX = on == null ? -1.0 : on[0];
        pointY = on == null ? -1.0 : on[1];
        TmDisplay.pointAt(pointX, pointY);
    }

    private boolean onDisplay() {
        return screen != null && pointX >= 0.0;
    }

    @Override
    public void onEvent(StationView view, SceneEvent event) {
        if (event instanceof SceneEvent.Stroke stroke && stroke.node().equals(TmHands.NODE)) {
            hands.stroke(stroke.phase());
            return;
        }
        if (!(event instanceof SceneEvent.Stroke stroke) || !stroke.node().equals("lid") || screen == null) {
            return;
        }
        switch (stroke.phase()) {
            case START -> {
                if (onDisplay()) {
                    strokeX = pointX;
                    strokeY = pointY;
                    screen.mouseClicked(pointX, pointY, stroke.button());
                }
            }
            case MOVE -> {
                if (onDisplay() && (pointX != strokeX || pointY != strokeY)) {
                    screen.mouseDragged(pointX, pointY, stroke.button(), pointX - strokeX, pointY - strokeY);
                    strokeX = pointX;
                    strokeY = pointY;
                }
            }
            case END -> screen.mouseReleased(onDisplay() ? pointX : strokeX, onDisplay() ? pointY : strokeY, stroke.button());
            default -> {
            }
        }
    }

    @Override
    public boolean onScroll(StationView view, String node, double amount) {
        if ("lid".equals(node) && onDisplay()) {
            screen.mouseScrolled(pointX, pointY, 0.0, amount);
            return true;
        }
        return false;
    }

    /** Keys go to the screen only while its search box is being typed into; Escape then only leaves the box. */
    @Override
    public boolean onKey(StationView view, int keyCode, int scanCode, int modifiers) {
        if (!searching()) {
            return false;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            screen.setFocused(null);
            return true;
        }
        screen.keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    @Override
    public boolean onChar(StationView view, char character, int modifiers) {
        if (!searching()) {
            return false;
        }
        screen.charTyped(character, modifiers);
        return true;
    }

    /** The headset's keyboard was put away: the search is typed, the machine stays open. */
    @Override
    public void onTypingEnd(StationView view) {
        hands.typingEnded();
    }

    @Override
    public boolean onHandLetGo(StationView view, InteractionHand hand, ItemStack stack) {
        return hands.letGo(view, hand, stack);
    }

    private boolean searching() {
        return searching(screen);
    }

    static boolean searching(TMMachineScreen screen) {
        if (screen == null) {
            return false;
        }
        try {
            return screen.getMoveSearchWidget().isFocused();
        } catch (RuntimeException uninitialised) {
            return false;
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Putting things in
    // ---------------------------------------------------------------------------------------------------------------

    @Override
    public boolean onItemClick(StationView view, String node, ItemStack stack, int button, boolean shift) {
        if (hands.teachCarried()) {
            return true;
        }
        TMMachineMenu menu = menu(view);
        boolean onGlass = node.equals("lid") || node.equals(TmHands.NODE);
        boolean machine = onGlass || node.equals("blank") || node.startsWith("ingredient_");
        if (!machine || menu == null || stack.isEmpty()) {
            return false;
        }
        if (onGlass && onDisplay() && TmDisplay.onParty(pointX, pointY)) {
            // A party slot of the screen: a TM on the cursor is taught there, as the screen teaches it.
            screen.mouseClicked(pointX, pointY, button);
            screen.mouseReleased(pointX, pointY, button);
            return true;
        }
        int target = placeFor(menu, stack);
        if (target < 0) {
            // Nothing on the lid moves for a stack the machine has no place for (the screen is read there); a place shakes.
            if (!onGlass) {
                view.node(node).ifPresent(n -> n.shake(0.3F, 0.25F));
            }
            return true;
        }
        view.menu().click(target, button == 1 && !shift ? 1 : 0, ClickType.PICKUP);
        inserted(view, target);
        return true;
    }

    @Override
    public boolean onInventoryShiftClick(StationView view, int slot, ItemStack stack) {
        TMMachineMenu menu = menu(view);
        MenuAccess access = view.menu();
        if (menu == null || access == null || !menu.getCarried().isEmpty()) {
            return false;
        }
        int target = placeFor(menu, stack);
        int from = inventorySlot(menu, slot);
        if (target < 0 || from < 0) {
            return target < 0;
        }
        access.click(from, 0, ClickType.PICKUP);
        access.click(target, 0, ClickType.PICKUP);
        if (!menu.getCarried().isEmpty()) {
            access.click(from, 0, ClickType.PICKUP);
        }
        flyIn(view, target, 0);
        return true;
    }

    private static void inserted(StationView view, int target) {
        view.playSound(target == TmMachineStation.MENU_BLANK ? CobblemonSounds.TM_MACHINE_TM_INSERT : CobblemonSounds.TM_MACHINE_ITEM_INSERT,
                nodeFor(target), 0.8F, 1.0F);
    }

    /**
     * The menu slot a stack goes into: a blank disc onto the reader; an ingredient of the chosen move into its own place (the burn
     * checks them in the move's order); with no move chosen, into the first free place. -1 when it has no place.
     */
    private int placeFor(TMMachineMenu menu, ItemStack stack) {
        if (stack.is(CobblemonItems.BLANK_TM)) {
            return TmMachineStation.MENU_BLANK;
        }
        TechnicalMachine chosen = menu.getCurrentlySelectedTM();
        if (chosen != null) {
            List<TechnicalMachineRecipe> recipe = chosen.getClampedRecipe(TmMachineStation.INGREDIENTS);
            for (int i = 0; i < recipe.size(); i++) {
                if (recipe.get(i).getIngredient().test(stack)) {
                    return TmMachineStation.MENU_INGREDIENT + i;
                }
            }
            return -1;
        }
        for (int i = 0; i < TmMachineStation.INGREDIENTS; i++) {
            ItemStack there = menu.getSlot(TmMachineStation.MENU_INGREDIENT + i).getItem();
            if (there.isEmpty() || ItemStack.isSameItemSameComponents(there, stack)) {
                return TmMachineStation.MENU_INGREDIENT + i;
            }
        }
        return -1;
    }

    /**
     * A move was chosen on the display: a blank disc onto an empty reader and what the move needs, one burn's worth, into its
     * places, from the inventory, flying from the row one by one; what lay in a place the move does not want goes back. Nothing
     * comes while the cursor holds a stack.
     */
    private void lay(StationView view, TMMachineMenu menu, TechnicalMachine chosen) {
        MenuAccess access = view.menu();
        if (access == null || !menu.getCarried().isEmpty()) {
            return;
        }
        List<TechnicalMachineRecipe> recipe = chosen.getClampedRecipe(TmMachineStation.INGREDIENTS);
        int laid = 0;
        if (menu.getSlot(TmMachineStation.MENU_BLANK).getItem().isEmpty()
                && bring(access, menu, TmMachineStation.MENU_BLANK, stack -> stack.is(CobblemonItems.BLANK_TM), 1)) {
            flyIn(view, TmMachineStation.MENU_BLANK, laid++);
        }
        for (int i = 0; i < TmMachineStation.INGREDIENTS; i++) {
            int place = TmMachineStation.MENU_INGREDIENT + i;
            ItemStack there = menu.getSlot(place).getItem();
            TechnicalMachineRecipe wanted = i < recipe.size() ? recipe.get(i) : null;
            if (!there.isEmpty() && (wanted == null || !wanted.getIngredient().test(there))) {
                access.click(place, 0, ClickType.QUICK_MOVE);
                there = menu.getSlot(place).getItem();
            }
            if (wanted == null || (!there.isEmpty() && !wanted.getIngredient().test(there))) {
                continue;
            }
            int need = wanted.getCount() - there.getCount();
            if (need > 0 && bring(access, menu, place, wanted.getIngredient()::test, need)) {
                flyIn(view, place, laid++);
            }
        }
    }

    /**
     * What was laid in a place flies there from the inventory row, the {@code order}th of a laying one after another: hidden
     * until it leaves, landing with the machine's sound.
     */
    private void flyIn(StationView view, int target, int order) {
        String name = nodeFor(target);
        view.node(name).ifPresent(node -> {
            // The place itself, not where the node is now (it may still be on its way).
            Vector3f from = new Vector3f(node.definition().transform().pos());
            // By hand (VR) there is no row: what the machine takes from the inventory comes from the player before it.
            boolean byHand = WorldHands.isTracking();
            Optional<Vector3f> row = view.screenOn(byHand ? 0.5F : ROW_X, byHand ? PLAYER_Y : ROW_Y, from.y);
            if (row.isEmpty()) {
                inserted(view, target);
                return;
            }
            flights.removeIf(flight -> flight.node.equals(name));
            node.moveTo(row.get().x - from.x, 0.0F, row.get().z - from.z, 0.0F);
            node.setVisible(false);
            flights.add(new Flight(name, target, age + order * FLIGHT_GAP));
        });
    }

    /** Sends off what is due to leave the row and lands what arrived. */
    private void fly(StationView view) {
        flights.removeIf(flight -> {
            Optional<NodeView> node = view.node(flight.node);
            if (node.isEmpty()) {
                return true;
            }
            if (!flight.flying && age >= flight.leaves) {
                flight.flying = true;
                node.get().setVisible(true);
                node.get().hopTo(0.0F, 0.0F, 0.0F, FLIGHT_ARC, FLIGHT_SECONDS);
            }
            if (flight.flying && age >= flight.leaves + FLIGHT_SECONDS) {
                inserted(view, flight.target);
                return true;
            }
            return false;
        });
    }

    private static String nodeFor(int target) {
        return target == TmMachineStation.MENU_BLANK ? "blank" : "ingredient_" + (target - TmMachineStation.MENU_INGREDIENT);
    }

    /** Takes {@code count} of what matches from the inventory into a menu slot, one at a time as a right click lays them. */
    private static boolean bring(MenuAccess access, TMMachineMenu menu, int place, Predicate<ItemStack> matches, int count) {
        boolean brought = false;
        int left = count;
        for (int from = 0; from < TmMachineStation.MENU_RESULT && left > 0; from++) {
            Slot slot = menu.getSlot(from);
            if (!(slot.container instanceof Inventory) || slot.getItem().isEmpty() || !matches.test(slot.getItem())) {
                continue;
            }
            access.click(from, 0, ClickType.PICKUP);
            while (left > 0 && !menu.getCarried().isEmpty()) {
                int before = menu.getCarried().getCount();
                access.click(place, 1, ClickType.PICKUP);
                if (menu.getCarried().getCount() == before) {
                    break;
                }
                left--;
                brought = true;
            }
            if (!menu.getCarried().isEmpty()) {
                access.click(from, 0, ClickType.PICKUP);
            }
            if (!menu.getCarried().isEmpty()) {
                // The slot it came from took nothing back (should never happen): leave the rest on the cursor for the player.
                break;
            }
        }
        return brought;
    }

    /** Each place shows what the chosen move wants there, see-through while it is empty. */
    private void showWanted(StationView view, TechnicalMachine chosen) {
        List<TechnicalMachineRecipe> recipe = chosen == null ? List.of() : chosen.getClampedRecipe(TmMachineStation.INGREDIENTS);
        for (int i = 0; i < TmMachineStation.INGREDIENTS; i++) {
            List<ItemStack> ghosts = new ArrayList<>();
            if (i < recipe.size()) {
                for (ItemStack option : recipe.get(i).getIngredient().getItems()) {
                    ghosts.add(option.copyWithCount(recipe.get(i).getCount()));
                }
            }
            view.node("ingredient_" + i).ifPresent(node -> node.setGhostItems(ghosts));
        }
    }

    /**
     * The inventory row shows blank discs, TMs (taught on the screen's party slots) and what the chosen move needs; with no move
     * chosen, discs only (an ingredient means nothing before its move is chosen, and every TM's would fill the row).
     */
    private boolean usable(ItemStack stack) {
        if (stack.is(CobblemonItems.BLANK_TM) || stack.is(CobblemonItems.TECHNICAL_MACHINE)) {
            return true;
        }
        TechnicalMachine chosen = lastChosen;
        if (chosen == null) {
            return false;
        }
        for (TechnicalMachineRecipe part : chosen.getClampedRecipe(TmMachineStation.INGREDIENTS)) {
            if (part.getIngredient().test(stack)) {
                return true;
            }
        }
        return false;
    }

    static int inventorySlot(TMMachineMenu menu, int inventory) {
        for (int i = 0; i < TmMachineStation.MENU_RESULT; i++) {
            Slot slot = menu.getSlot(i);
            if (slot.container instanceof Inventory && slot.getContainerSlot() == inventory) {
                return i;
            }
        }
        return -1;
    }

    private static TMMachineMenu menu(StationView view) {
        MenuAccess access = view.menu();
        return access != null && access.handle() instanceof TMMachineMenu menu ? menu : null;
    }

    /** Whether the local player works the machine's menu, settled: its slots are the machine's. */
    private static boolean working(StationView view) {
        MenuAccess access = view.menu();
        return access != null && access.handle() instanceof TMMachineMenu && access.ticksOpen() >= 2;
    }
}
