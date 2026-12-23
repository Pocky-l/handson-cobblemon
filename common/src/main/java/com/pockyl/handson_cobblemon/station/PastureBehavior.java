package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.block.PastureBlock;
import com.cobblemon.mod.common.client.gui.pasture.PasturePCGUIConfiguration;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.Optional;

import com.pockyl.diegesis.api.client.StationBehavior;
import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.diegesis.api.event.SceneEvent;
import com.pockyl.handson_cobblemon.client.PastureDisplay;
import com.pockyl.handson_cobblemon.client.pc.PcTube;
import com.pockyl.handson_cobblemon.client.vr.VrDisplay;
import com.pockyl.handson_cobblemon.client.vr.VrScreen;

/**
 * The pasture at its station: the small monitor's tube comes on, and the use goes to the server as Cobblemon's own (it links
 * the pasture and sends its screen); that screen, Cobblemon's PC screen with the pasture panel, lights up on the glass instead
 * of over the world. Every click, drag, wheel turn and key on the monitor goes to it. Leaving ends it as its Escape does and
 * switches the tube off; the screen closing itself (its exit button, the server's close) leaves the station too, as there is
 * nothing else on this monitor.
 */
public final class PastureBehavior implements StationBehavior {
    /** The monitor's glass in the monitor node's pixels: x across, z up (the top half's 10 x 8 at x 3..13, y 3..11). */
    private static final float GLASS_HALF_WIDTH = 5.0F;
    /** The picture across the glass's whole width; its shape (359 x 287) is the glass's 10 x 8, so it fills it. */
    private static final float SCREEN_HALF_HEIGHT = GLASS_HALF_WIDTH * PastureDisplay.HEIGHT / PastureDisplay.WIDTH;
    private static final float SCREEN_Y = 0.02F;
    /** Cobblemon's pasture texture (128 x 128) and the glass on it as the block shows it switched off (grey) and on (blue). */
    private static final ResourceLocation GLASS = ResourceLocation.fromNamespaceAndPath("cobblemon",
            "textures/block/functional/pasture.png");
    private static final float[] GLASS_OFF_UV = {46.0F / 128.0F, 34.0F / 128.0F, 56.0F / 128.0F, 42.0F / 128.0F};
    private static final float[] GLASS_ON_UV = {62.0F / 128.0F, 50.0F / 128.0F, 72.0F / 128.0F, 58.0F / 128.0F};
    /**
     * How long the server may take to send the pasture's screen before the station gives up (a pasture it refused to open),
     * nanoseconds of the real clock: a screen that comes while the station is being left is still caught and ended.
     */
    private static final long WAIT_NANOS = 2_000_000_000L;
    /**
     * Moved further than this from the monitor (blocks, from the eyes), the player has walked away: the station is left, as
     * Cobblemon's screen could not stay open there either (its link to the pasture ends out of range).
     */
    private static final double LEAVE_DISTANCE = 6.0;

    /** The station waiting for the server's pasture screen, at most one. */
    private static PastureBehavior waiting;
    /** The station whose screen is being called right now. */
    private static PastureBehavior forwarding;
    /** The station showing a pasture screen, at most one. */
    private static PastureBehavior shown;

    /** By hand a touch this near a small thing counts for it, GUI pixels: 1 cm on the glass, 0.625 of a block wide. */
    private static final float FINGER_HELP = 6.0F;

    private final VrDisplay finger = new VrDisplay(new VrDisplay.Face("monitor", -GLASS_HALF_WIDTH, -SCREEN_HALF_HEIGHT,
            GLASS_HALF_WIDTH, SCREEN_HALF_HEIGHT, SCREEN_Y, 1.0F), FINGER_HELP, new VrScreen(new VrScreen.Host() {
                @Override
                public Screen screen() {
                    return leaving || ended ? null : gui;
                }

                @Override
                public void forward(Runnable call) {
                    PastureBehavior.this.forward(call);
                }
            }));
    private PcTube tube;
    private PCGUI gui;
    private Screen picture;
    private BlockPos pos;
    private float age;
    private float onAt = -1.0F;
    private float offAt = -1.0F;
    private long askedAt;
    private boolean leaving;
    /** Cobblemon's screen was ended (its Escape, its exit button, the server's close): never ended twice. */
    private boolean ended;
    /** The screen closed itself: the station leaves on the next tick, out of the screen's own call. */
    private boolean leaveAsked;
    private boolean stroking;
    private double pointX = -1.0;
    private double pointY = -1.0;
    private double strokeX;
    private double strokeY;

    /**
     * Called from {@code Minecraft.setScreen}: true when the station takes the change instead. The pasture's screen sent for
     * the station's use goes onto its monitor; the screen closing itself while the station passes it something ends the station.
     */
    public static boolean onSetScreen(Screen next) {
        if (next == null && forwarding != null) {
            forwarding.closedByScreen();
            return true;
        }
        if (next instanceof PCGUI gui && gui.getConfiguration() instanceof PasturePCGUIConfiguration && waiting != null
                && System.nanoTime() - waiting.askedAt < WAIT_NANOS) {
            PastureBehavior station = waiting;
            waiting = null;
            station.receive(gui);
            return true;
        }
        return next instanceof PCGUI late && late.getConfiguration() instanceof PasturePCGUIConfiguration && VrStationUse.bringsBack(late);
    }

    /**
     * The screen Cobblemon's pasture handlers look for in {@code Minecraft.screen}: the station's pasture screen while one is on
     * a monitor (the window then shows the station's own screen), else {@code current}.
     */
    public static Screen screenForHandlers(Screen current) {
        PastureBehavior station = shown;
        if (current instanceof PCGUI || station == null || station.gui == null || station.ended) {
            return current;
        }
        return station.gui;
    }

    /**
     * The server closes the pasture's screen ({@code ClosePasturePacket}): on a monitor it is ended as Cobblemon's handler ends
     * it, by its configuration's exit function, and the station leaves. False when no station shows one.
     */
    public static boolean closeFromServer() {
        PastureBehavior station = shown;
        if (station == null || station.gui == null || station.ended) {
            return false;
        }
        PCGUI closing = station.gui;
        station.ended = true;
        station.leaveAsked = true;
        station.forward(() -> closing.getConfiguration().getExitFunction().invoke(closing));
        return true;
    }

    @Override
    public void onSceneReady(StationView view) {
        view.node("monitor").ifPresent(node -> node.setPainter(this::paint));
    }

    @Override
    public void onOpen(StationView view) {
        leaving = false;
        ended = false;
        leaveAsked = false;
        stroking = false;
        offAt = -1.0F;
        onAt = age;
        pos = view.pos();
        gui = null;
        tube(view.level());
        picture = PastureDisplay.showWaiting();
        shown = this;
        waiting = this;
        askedAt = System.nanoTime();
        PcBehavior.use(pos);
    }

    /**
     * The tube over the glass the block showed when the station opened (grey, or blue while another player was at it: Cobblemon
     * lights it for a linked player), lit as its face is in the world, so nothing changes as the station opens.
     */
    private void tube(Level level) {
        BlockState state = level.getBlockState(pos);
        BlockState top = level.getBlockState(pos.above());
        Direction facing = state.hasProperty(HorizontalDirectionalBlock.FACING) ? state.getValue(HorizontalDirectionalBlock.FACING)
                : Direction.NORTH;
        int shade = facing.getAxis() == Direction.Axis.X ? PcTube.EAST_WEST_SHADE : PcTube.NORTH_SOUTH_SHADE;
        boolean on = top.hasProperty(PastureBlock.Companion.getON()) && top.getValue(PastureBlock.Companion.getON());
        tube = new PcTube(GLASS_HALF_WIDTH, SCREEN_HALF_HEIGHT, GLASS, on ? GLASS_ON_UV : GLASS_OFF_UV, shade);
    }

    private void receive(PCGUI made) {
        if (leaving || ended) {
            // Came after the station was left: ended at once, so the pasture does not stay linked and on.
            forward(() -> made.closeNormally(true));
            return;
        }
        gui = PastureDisplay.show(made);
        picture = gui;
    }

    @Override
    public void tick(StationView view) {
        if (leaveAsked) {
            leaveAsked = false;
            if (!leaving) {
                PcBehavior.leave(view);
            }
            return;
        }
        if (gui != null && !leaving && !ended) {
            PCGUI ticking = gui;
            forward(ticking::tick);
        }
        Player player = Minecraft.getInstance().player;
        if (!leaving && player != null && pos != null
                && player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos.above())) > LEAVE_DISTANCE * LEAVE_DISTANCE) {
            PcBehavior.leave(view);
            return;
        }
        if (waiting == this && !leaving && System.nanoTime() - askedAt > WAIT_NANOS) {
            // The server answered the station's use without a pasture screen.
            waiting = null;
            PcBehavior.leave(view);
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
        finger.leave();
        leaving = true;
        stroking = false;
        if (gui != null && !ended) {
            ended = true;
            PCGUI closing = gui;
            // Cobblemon's Escape: a name being typed let go first, then markings saved, the off sound, the link dropped.
            forward(() -> {
                closing.setFocused(null);
                closing.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            });
        }
        offAt = age;
        pointX = -1.0;
    }

    @Override
    public boolean holdsBlock(StationView view) {
        if (offAt >= 0.0F && age - offAt >= PcTube.OFF_END && picture != null) {
            PastureDisplay.hide(picture);
            picture = null;
            gui = null;
            if (shown == this) {
                shown = null;
            }
        }
        return offAt >= 0.0F && age - offAt < PcTube.OFF_END;
    }

    /** The world was left: nothing waits for a screen of it, and no screen of it is on a monitor. */
    public static void forget() {
        waiting = null;
        forwarding = null;
        shown = null;
    }

    private void closedByScreen() {
        if (!leaving) {
            ended = true;
            leaveAsked = true;
        }
    }

    /** Calls into the screen; a close it asks for meanwhile is the station's. */
    private void forward(Runnable call) {
        PastureBehavior outer = forwarding;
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
        if (onAt < 0.0F || offAt >= 0.0F && age - offAt >= PcTube.OFF_END || tube == null) {
            return;
        }
        RenderType shownPicture = picture != null && PastureDisplay.ready() ? PastureDisplay.renderType() : null;
        tube.draw(poseStack, buffers, age - onAt, offAt < 0.0F ? -1.0F : age - offAt, shownPicture, light);
    }

    /** Where the cursor is on the picture this frame, GUI pixels, or off it. */
    private void point(StationView view, float dt) {
        pointX = -1.0;
        pointY = -1.0;
        if (picture != null && !leaving) {
            Optional<Vector3f> on = view.pointerOn("monitor", SCREEN_Y);
            if (on.isPresent()) {
                double sx = (GLASS_HALF_WIDTH - on.get().x) / (2.0F * GLASS_HALF_WIDTH) * PastureDisplay.WIDTH;
                double sy = (SCREEN_HALF_HEIGHT - on.get().z) / (2.0F * SCREEN_HALF_HEIGHT) * PastureDisplay.HEIGHT;
                if (sx >= 0.0 && sx < PastureDisplay.WIDTH && sy >= 0.0 && sy < PastureDisplay.HEIGHT) {
                    pointX = sx;
                    pointY = sy;
                }
            }
        }
        if (WorldHands.isTracking()) {
            Vector2f cursor = finger.frame(view, onScreen() ? new Vector2f((float) pointX, (float) pointY) : null, dt);
            PastureDisplay.pointAt(cursor == null ? -1.0 : cursor.x, cursor == null ? -1.0 : cursor.y);
            return;
        }
        PastureDisplay.pointAt(pointX, pointY);
    }

    /** The screen is there, its picture whole and the cursor on it: it takes clicks. */
    private boolean onScreen() {
        return gui != null && !leaving && !ended && pointX >= 0.0 && age - onAt >= PcTube.OPEN_END;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Input
    // ---------------------------------------------------------------------------------------------------------------

    @Override
    public void onEvent(StationView view, SceneEvent event) {
        if (!(event instanceof SceneEvent.Stroke stroke) || !stroke.node().equals("monitor") || gui == null || leaving || ended) {
            return;
        }
        if (WorldHands.isTracking()) {
            finger.stroke(stroke.phase());
            return;
        }
        PCGUI screen = gui;
        switch (stroke.phase()) {
            case START -> {
                if (onScreen()) {
                    stroking = true;
                    strokeX = pointX;
                    strokeY = pointY;
                    double x = pointX;
                    double y = pointY;
                    forward(() -> screen.mouseClicked(x, y, stroke.button()));
                }
            }
            case MOVE -> {
                if (stroking && onScreen() && (pointX != strokeX || pointY != strokeY)) {
                    double dx = pointX - strokeX;
                    double dy = pointY - strokeY;
                    double x = pointX;
                    double y = pointY;
                    forward(() -> screen.mouseDragged(x, y, stroke.button(), dx, dy));
                    strokeX = pointX;
                    strokeY = pointY;
                }
            }
            case END -> {
                if (stroking) {
                    stroking = false;
                    double x = onScreen() ? pointX : strokeX;
                    double y = onScreen() ? pointY : strokeY;
                    forward(() -> screen.mouseReleased(x, y, stroke.button()));
                }
            }
            default -> {
            }
        }
    }

    @Override
    public boolean onScroll(StationView view, String node, double amount) {
        if ("monitor".equals(node) && onScreen()) {
            PCGUI screen = gui;
            double x = pointX;
            double y = pointY;
            forward(() -> screen.mouseScrolled(x, y, 0.0, amount));
            return true;
        }
        return false;
    }

    /**
     * While a box name or the search is typed into, every key is the screen's (Escape leaves the box). Otherwise the arrows
     * turn the boxes, and Escape and the inventory key are the station's: leaving.
     */
    @Override
    public boolean onKey(StationView view, int keyCode, int scanCode, int modifiers) {
        PCGUI screen = gui;
        if (screen == null || leaving || ended
                || !(typing(screen) || keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT)) {
            return false;
        }
        forward(() -> screen.keyPressed(keyCode, scanCode, modifiers));
        return true;
    }

    @Override
    public boolean onChar(StationView view, char character, int modifiers) {
        PCGUI screen = gui;
        if (screen == null || leaving || ended || !typing(screen)) {
            return false;
        }
        forward(() -> screen.charTyped(character, modifiers));
        return true;
    }

    /** The headset's keyboard was put away: the box name or the search is typed, the pasture stays open. */
    @Override
    public void onTypingEnd(StationView view) {
        finger.typingEnded();
    }

    private static boolean typing(PCGUI screen) {
        return screen.getFocused() instanceof EditBox box && box.isFocused();
    }
}
