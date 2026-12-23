package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.gui.pasture.PasturePCGUIConfiguration;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.Optional;
import java.util.function.Consumer;

import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.client.StationBehavior;
import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.diegesis.api.event.SceneEvent;
import com.pockyl.handson_cobblemon.client.PcDisplay;
import com.pockyl.handson_cobblemon.client.pc.PcDesktop;
import com.pockyl.handson_cobblemon.client.pc.PcTube;
import com.pockyl.handson_cobblemon.client.vr.VrDisplay;

/**
 * The PC at its station: the monitor's tube comes on with an old desktop on it, and the use goes to the server as
 * Cobblemon's own (it links the PC, turns it on and sends its screen); that screen opens in a window on the desktop instead of
 * over the world. Every click, drag, wheel turn and key on the monitor goes to the desktop, which passes it to its windows.
 * Closing the PC's window is Cobblemon's Escape; opening it again from the desktop is the PC's use again. Leaving (Escape, or
 * turning off from the start menu) ends Cobblemon's screen as its Escape does and switches the tube off.
 */
public final class PcBehavior implements StationBehavior, PcDesktop.Host {
    /** The monitor's glass in the monitor node's pixels: x across, z up. */
    private static final float GLASS_HALF_WIDTH = 6.0F;
    private static final float GLASS_HALF_HEIGHT = 5.5F;
    /** The desktop across the glass's whole width; its shape (360 x 330) is the glass's 12 x 11, so it fills it. */
    private static final float SCREEN_HALF_HEIGHT = GLASS_HALF_WIDTH * PcDisplay.HEIGHT / PcDisplay.WIDTH;
    private static final float SCREEN_Y = 0.02F;
    /** By hand a touch this near a small thing counts for it, GUI pixels: 1 cm on the glass, 0.75 of a block wide. */
    private static final float FINGER_HELP = 5.0F;
    /** Cobblemon's PC texture (64 x 64) and the switched-off glass on it: the monitor's front, 12 x 11 pixels. */
    private static final ResourceLocation GLASS = ResourceLocation.fromNamespaceAndPath("cobblemon",
            "textures/block/functional/pc.png");
    private static final float[] GLASS_UV = {28.0F / 64.0F, 35.0F / 64.0F, 40.0F / 64.0F, 46.0F / 64.0F};
    /**
     * How long the server may take to send the PC's screen before the station gives up (a PC it refused to open), nanoseconds
     * of the real clock: a screen that comes while the station is being left, or after, is still caught and ended.
     */
    private static final long WAIT_NANOS = 2_000_000_000L;

    /** The station waiting for the server's PC screen, at most one. */
    private static PcBehavior waiting;
    /** The station whose desktop is being called right now. */
    private static PcBehavior forwarding;

    private final PcTube tube = new PcTube(GLASS_HALF_WIDTH, SCREEN_HALF_HEIGHT, GLASS, GLASS_UV);
    private final VrDisplay finger = new VrDisplay(new VrDisplay.Face("monitor", -GLASS_HALF_WIDTH, -GLASS_HALF_HEIGHT,
            GLASS_HALF_WIDTH, GLASS_HALF_HEIGHT, SCREEN_Y, 1.0F), FINGER_HELP, new Glass());
    private PcDesktop desktop;
    private StationView station;
    private BlockPos pos;
    private float age;
    private float onAt = -1.0F;
    private float offAt = -1.0F;
    private long askedAt;
    private boolean leaving;
    /** Cobblemon's screen came at least once since the station opened. */
    private boolean served;
    private boolean stroking;
    private double pointX = -1.0;
    private double pointY = -1.0;
    private double strokeX;
    private double strokeY;

    /**
     * Called from {@code Minecraft.setScreen}: true when the station takes the change instead. The PC's screen sent for a
     * station's use goes onto its desktop; the PC's screen closing itself while the station passes it a click closes its window.
     */
    public static boolean onSetScreen(Screen next) {
        if (next == null && forwarding != null) {
            forwarding.closedByScreen();
            return true;
        }
        if (next instanceof PCGUI gui && !(gui.getConfiguration() instanceof PasturePCGUIConfiguration) && waiting != null
                && System.nanoTime() - waiting.askedAt < WAIT_NANOS) {
            PcBehavior station = waiting;
            waiting = null;
            station.receive(gui);
            return true;
        }
        // After the pasture's turn (PastureBehavior.onSetScreen), which has its own screens to wait for.
        return next instanceof PCGUI late && !(late.getConfiguration() instanceof PasturePCGUIConfiguration) && VrStationUse.bringsBack(late);
    }

    @Override
    public void onSceneReady(StationView view) {
        view.node("monitor").ifPresent(node -> node.setPainter(this::paint));
    }

    @Override
    public void onOpen(StationView view) {
        leaving = false;
        served = false;
        stroking = false;
        offAt = -1.0F;
        onAt = age;
        station = view;
        pos = view.pos();
        desktop = PcDisplay.show(new PcDesktop(this));
        requestStorage();
    }

    @Override
    public void requestStorage() {
        if (desktop == null || leaving) {
            return;
        }
        waiting = this;
        askedAt = System.nanoTime();
        desktop.storageRequested();
        use(pos);
    }

    @Override
    public void turnOff() {
        leave(station);
    }

    /** The block's use as vanilla sends it, on the monitor's side: the station's own open kept it from going out. */
    static void use(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() == null || minecraft.player == null || pos == null) {
            return;
        }
        Vec3 eye = minecraft.player.getEyePosition();
        Vec3 center = pos.getCenter();
        Direction face = Direction.getNearest(eye.x - center.x, 0.0, eye.z - center.z);
        Vec3 at = center.add(face.getStepX() * 0.5, 0.0, face.getStepZ() * 0.5);
        minecraft.getConnection().send(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,
                new BlockHitResult(at, face, pos, false), 0));
    }

    private void receive(PCGUI gui) {
        if (leaving || desktop == null) {
            // Came after the station was left: ended at once, so the PC does not stay linked and on.
            forward(() -> gui.closeNormally(true));
            return;
        }
        // At the start it is simply there as the picture comes up; opened later, it flies out of its icon.
        desktop.storageArrived(gui, served || age - onAt > PcTube.OPEN_END);
        served = true;
    }

    @Override
    public void tick(StationView view) {
        if (desktop != null && !leaving) {
            forward(desktop::tick);
        }
        if (waiting == this && System.nanoTime() - askedAt > WAIT_NANOS) {
            waiting = null;
            if (leaving) {
                return;
            }
            if (!served) {
                // The server answered the station's first use without a PC screen.
                leave(view);
            } else if (desktop != null) {
                desktop.storageFailed();
            }
        }
    }

    @Override
    public void frame(StationView view, float dt) {
        age += dt;
        point(view, dt);
    }

    @Override
    public void onClose(StationView view) {
        // A screen still on its way stays awaited (WAIT_NANOS) and is ended as it comes (receive).
        leaving = true;
        stroking = false;
        finger.leave();
        if (desktop != null) {
            forward(desktop::shutDown);
        }
        offAt = age;
        pointX = -1.0;
    }

    @Override
    public boolean holdsBlock(StationView view) {
        if (offAt >= 0.0F && age - offAt >= PcTube.OFF_END && desktop != null) {
            PcDisplay.hide(desktop);
            desktop = null;
        }
        return offAt >= 0.0F && age - offAt < PcTube.OFF_END;
    }

    private void closedByScreen() {
        if (!leaving && desktop != null) {
            desktop.storageClosed();
        }
    }

    /** The world was left: nothing waits for a screen of it any more. */
    public static void forget() {
        waiting = null;
        forwarding = null;
    }

    /** Leaves the station as its Escape would; worked by tracked hands (VR) it has no screen to close. */
    static void leave(StationView view) {
        Screen current = Minecraft.getInstance().screen;
        if (DiegesisClient.isStationScreen(current)) {
            current.onClose();
        } else if (WorldHands.isTracking()) {
            view.leave();
        }
    }

    /** Calls into the desktop; a close Cobblemon's screen asks for meanwhile is the station's. */
    private void forward(Runnable call) {
        PcBehavior outer = forwarding;
        forwarding = this;
        try {
            call.run();
        } finally {
            forwarding = outer;
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The monitor
    // ---------------------------------------------------------------------------------------------------------------

    private void paint(PoseStack poseStack, MultiBufferSource buffers, int light) {
        if (onAt < 0.0F || offAt >= 0.0F && age - offAt >= PcTube.OFF_END) {
            return;
        }
        RenderType picture = desktop != null && PcDisplay.ready() ? PcDisplay.renderType() : null;
        tube.draw(poseStack, buffers, age - onAt, offAt < 0.0F ? -1.0F : age - offAt, picture, light);
    }

    /** Where the cursor is on the desktop this frame, GUI pixels, or off it. */
    private void point(StationView view, float dt) {
        pointX = -1.0;
        pointY = -1.0;
        if (desktop != null && !leaving) {
            Optional<Vector3f> on = view.pointerOn("monitor", SCREEN_Y);
            if (on.isPresent()) {
                double sx = (GLASS_HALF_WIDTH - on.get().x) / (2.0F * GLASS_HALF_WIDTH) * PcDisplay.WIDTH;
                double sy = (SCREEN_HALF_HEIGHT - on.get().z) / (2.0F * SCREEN_HALF_HEIGHT) * PcDisplay.HEIGHT;
                if (sx >= 0.0 && sx < PcDisplay.WIDTH && sy >= 0.0 && sy < PcDisplay.HEIGHT) {
                    pointX = sx;
                    pointY = sy;
                }
            }
        }
        if (WorldHands.isTracking() && desktop != null) {
            desktop.byFinger(true);
            Vector2f cursor = finger.frame(view, onScreen() ? new Vector2f((float) pointX, (float) pointY) : null, dt);
            PcDisplay.pointAt(cursor == null ? -1.0 : cursor.x, cursor == null ? -1.0 : cursor.y);
            return;
        }
        PcDisplay.pointAt(pointX, pointY);
    }

    /** The picture is whole and the cursor on it: it takes clicks. */
    private boolean onScreen() {
        return desktop != null && !leaving && pointX >= 0.0 && age - onAt >= PcTube.OPEN_END;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Input
    // ---------------------------------------------------------------------------------------------------------------

    @Override
    public void onEvent(StationView view, SceneEvent event) {
        if (!(event instanceof SceneEvent.Stroke stroke) || !stroke.node().equals("monitor") || desktop == null || leaving) {
            return;
        }
        if (WorldHands.isTracking()) {
            finger.stroke(stroke.phase());
            return;
        }
        PcDesktop shown = desktop;
        switch (stroke.phase()) {
            case START -> {
                if (onScreen()) {
                    stroking = true;
                    strokeX = pointX;
                    strokeY = pointY;
                    double x = pointX;
                    double y = pointY;
                    forward(() -> shown.press(x, y, stroke.button()));
                }
            }
            case MOVE -> {
                if (stroking && onScreen() && (pointX != strokeX || pointY != strokeY)) {
                    double dx = pointX - strokeX;
                    double dy = pointY - strokeY;
                    double x = pointX;
                    double y = pointY;
                    forward(() -> shown.drag(x, y, stroke.button(), dx, dy));
                    strokeX = pointX;
                    strokeY = pointY;
                }
            }
            case END -> {
                if (stroking) {
                    stroking = false;
                    double x = onScreen() ? pointX : strokeX;
                    double y = onScreen() ? pointY : strokeY;
                    forward(() -> shown.release(x, y, stroke.button()));
                }
            }
            default -> {
            }
        }
    }

    @Override
    public boolean onScroll(StationView view, String node, double amount) {
        if ("monitor".equals(node) && onScreen()) {
            PcDesktop shown = desktop;
            double x = pointX;
            double y = pointY;
            forward(() -> shown.scroll(x, y, amount));
            return true;
        }
        return false;
    }

    /** The headset's keyboard was put away: the box name, the search or the address is typed, nothing closes. */
    @Override
    public void onTypingEnd(StationView view) {
        finger.typingEnded();
    }

    /** The desktop under a finger (VR). */
    private final class Glass implements VrDisplay.Surface {
        private static final int LEFT = GLFW.GLFW_MOUSE_BUTTON_LEFT;
        private float touchX;
        private float touchY;

        private void call(Consumer<PcDesktop> work) {
            PcDesktop shown = desktop;
            if (shown != null && !leaving) {
                forward(() -> work.accept(shown));
            }
        }

        @Override
        public Object at(float x, float y) {
            return desktop == null || x < 0.0F || y < 0.0F ? null : desktop.thingAt(x, y);
        }

        @Override
        public boolean scrolls(float x, float y) {
            touchX = x;
            touchY = y;
            return desktop != null && desktop.scrollsAt(x, y);
        }

        @Override
        public void scroll(float pixels) {
            call(shown -> shown.scrollBy(touchX, touchY, pixels));
        }

        @Override
        public void press(float x, float y) {
            call(shown -> shown.press(x, y, LEFT));
        }

        @Override
        public void drag(float x, float y, float movedX, float movedY) {
            call(shown -> shown.drag(x, y, LEFT, movedX, movedY));
        }

        @Override
        public void release(float x, float y) {
            call(shown -> shown.release(x, y, LEFT));
        }

        @Override
        public boolean carries() {
            return desktop != null && desktop.carries();
        }

        @Override
        public boolean typing() {
            return desktop != null && !leaving && desktop.typing();
        }

        @Override
        public boolean typesAt(float x, float y) {
            return desktop != null && desktop.typesAt(x, y);
        }

        @Override
        public void stopTyping() {
            call(PcDesktop::stopTyping);
        }
    }

    /**
     * While a box name or the search is typed into, every key is the PC screen's (Escape leaves the box). Otherwise the arrows
     * turn the boxes while the PC's window is in front, and Escape and the inventory key are the station's: leaving.
     */
    @Override
    public boolean onKey(StationView view, int keyCode, int scanCode, int modifiers) {
        if (desktop == null || leaving || !desktop.wantsKey(keyCode)) {
            return false;
        }
        PcDesktop shown = desktop;
        forward(() -> shown.key(keyCode, scanCode, modifiers));
        return true;
    }

    @Override
    public boolean onChar(StationView view, char character, int modifiers) {
        if (desktop == null || leaving || !desktop.typing()) {
            return false;
        }
        PcDesktop shown = desktop;
        forward(() -> shown.type(character, modifiers));
        return true;
    }
}
