package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.block.entity.LecternBlockEntity;
import com.cobblemon.mod.common.client.gui.pokedex.PokedexGUI;
import com.cobblemon.mod.common.net.messages.server.block.AdjustBlockEntityViewerCountPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector2f;
import org.joml.Vector3f;

import java.util.Optional;

import com.pockyl.diegesis.api.client.StationBehavior;
import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.diegesis.api.event.SceneEvent;
import com.pockyl.handson_cobblemon.client.LecternDisplay;
import com.pockyl.handson_cobblemon.client.vr.VrDisplay;
import com.pockyl.handson_cobblemon.client.vr.VrPokedex;
import com.pockyl.handson_cobblemon.client.vr.VrScreen;

/**
 * The Pokedex on Cobblemon's lectern at its station: the use goes to the server as Cobblemon's own (it counts the reader,
 * lights the lying Pokedex and sends its screen); the screen that comes back is shown on the lying device's displays
 * instead of over the world, and every click, drag, wheel turn and key on them goes to it. Leaving ends it as Cobblemon's
 * Escape does (the close sound, the reader counted off, the device dark again).
 */
public final class LecternBehavior implements StationBehavior {
    static final String NODE = "pokedex";
    /** The displays wake as the screen comes and darken as the player leaves. */
    private static final float ON_SECONDS = 0.25F;
    private static final float OFF_SECONDS = 0.2F;
    /** How long the server may take to send the screen before the station gives up (a lectern emptied meanwhile). */
    private static final long WAIT_NANOS = 2_000_000_000L;
    /** The height on the node's plane where the cursor is read: the panels'. */
    private static final float POINTER_HEIGHT = 0.02F;

    /** The station waiting for the server's Pokedex screen, at most one. */
    private static LecternBehavior waiting;
    /** The station whose screen is being called right now. */
    private static LecternBehavior forwarding;

    /** The displays' extent on the node, its pixels: the scene's collider. */
    private static final float HALF_WIDTH = 4.51F;
    private static final float HALF_HEIGHT = 3.02F;
    /** By hand a touch this near a small thing counts for it, GUI pixels: 1 cm on the device, 0.56 of a block wide. */
    private static final float FINGER_HELP = 5.5F;

    private final VrDisplay finger = new VrDisplay(new VrDisplay.Face(NODE, -HALF_WIDTH, -HALF_HEIGHT, HALF_WIDTH, HALF_HEIGHT,
            POINTER_HEIGHT, -1.0F), FINGER_HELP, new VrScreen(new VrScreen.Host() {
                @Override
                public Screen screen() {
                    return leaving ? null : screen;
                }

                @Override
                public void forward(Runnable call) {
                    LecternBehavior.this.forward(call);
                }
            }));
    private StationView station;
    private BlockPos pos;
    private PokedexGUI screen;
    private ItemStack pokedex = ItemStack.EMPTY;
    private float age;
    /** When the station asked for the screen, nanoseconds of the real clock: it is still caught as the station is left. */
    private long askedAt;
    private float shownAt = -1.0F;
    private float offAt = -1.0F;
    private boolean leaving;
    /** Cobblemon's screen closed itself: the reader is already counted off and the close sound played. */
    private boolean closedByScreen;
    private double pointX = -1.0;
    private double pointY = -1.0;
    private double strokeX;
    private double strokeY;

    /**
     * Called from {@code Minecraft.setScreen}: true when the station takes the change instead. The Pokedex screen the server
     * opens for this lectern goes onto the lying device; the screen closing itself while the station passes it a click
     * leaves the station.
     */
    public static boolean onSetScreen(Screen next) {
        if (next == null && forwarding != null) {
            forwarding.closedByScreen();
            return true;
        }
        if (next instanceof PokedexGUI gui && waiting != null && waiting.pos.equals(gui.getBlockPos())
                && System.nanoTime() - waiting.askedAt < WAIT_NANOS) {
            LecternBehavior station = waiting;
            waiting = null;
            station.receive(gui);
            return true;
        }
        return false;
    }

    @Override
    public void onSceneReady(StationView view) {
        view.node(NODE).ifPresent(node -> node.setPainter(this::paint));
    }

    @Override
    public void onOpen(StationView view) {
        leaving = false;
        closedByScreen = false;
        offAt = -1.0F;
        shownAt = -1.0F;
        askedAt = System.nanoTime();
        station = view;
        pos = view.pos();
        pokedex = lying(pos);
        waiting = this;
        use(pos);
    }

    /** The Pokedex lying on the lectern at {@code pos}, or an empty stack. */
    static ItemStack lying(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof LecternBlockEntity lectern) {
            return lectern.getItemStack();
        }
        return ItemStack.EMPTY;
    }

    /** The block's use as vanilla sends it, on the reader's side: the station's own open kept it from going out. */
    private static void use(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() == null || minecraft.player == null) {
            return;
        }
        Vec3 eye = minecraft.player.getEyePosition();
        Vec3 center = pos.getCenter();
        Direction face = Direction.getNearest(eye.x - center.x, 0.0, eye.z - center.z);
        Vec3 at = center.add(face.getStepX() * 0.5, 0.0, face.getStepZ() * 0.5);
        minecraft.getConnection().send(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,
                new BlockHitResult(at, face, pos, false), 0));
    }

    private void receive(PokedexGUI gui) {
        if (leaving) {
            // Came after the station was left: the reader is counted off as Cobblemon's screen does when it closes (the screen
            // itself was never shown, so its own close cannot run).
            new AdjustBlockEntityViewerCountPacket(gui.getBlockPos(), false).sendToServer();
            return;
        }
        screen = LecternDisplay.show(gui);
        shownAt = age;
    }

    @Override
    public void tick(StationView view) {
        if (!leaving && VrPokedex.isShown()) {
            // The player opened the Pokedex in their hand (VR): both are drawn into the one texture, the hand's is the wanted one.
            PcBehavior.leave(view);
            return;
        }
        if (screen != null && !leaving) {
            forward(screen::tick);
        } else if (waiting == this && System.nanoTime() - askedAt > WAIT_NANOS) {
            // The server answered the use without a Pokedex screen.
            waiting = null;
            if (!leaving) {
                PcBehavior.leave(view);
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
        finger.leave();
        leaving = true;
        if (screen != null) {
            if (!closedByScreen) {
                // Cobblemon's Escape: a search being typed is let go first, then the close sound and the reader counted off.
                forward(() -> {
                    screen.setFocused(null);
                    screen.onClose();
                });
            }
            offAt = age;
        }
        pointX = -1.0;
        LecternDisplay.pointAt(-1.0, -1.0);
    }

    @Override
    public boolean holdsBlock(StationView view) {
        if (offAt >= 0.0F && age - offAt >= OFF_SECONDS && screen != null) {
            LecternDisplay.hide(screen);
            screen = null;
        }
        return offAt >= 0.0F && age - offAt < OFF_SECONDS;
    }

    private void closedByScreen() {
        closedByScreen = true;
        if (!leaving) {
            PcBehavior.leave(station);
        }
    }

    /** The world was left: nothing waits for a screen of it any more. */
    public static void forget() {
        waiting = null;
        forwarding = null;
    }

    /** Calls into Cobblemon's screen; a close it asks for meanwhile is the station's. */
    private void forward(Runnable call) {
        LecternBehavior outer = forwarding;
        forwarding = this;
        try {
            call.run();
        } finally {
            forwarding = outer;
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The displays
    // ---------------------------------------------------------------------------------------------------------------

    /** How lit the displays are: 0 dark, 1 lit. */
    private float lit() {
        if (offAt >= 0.0F) {
            return 1.0F - Mth.clamp((age - offAt) / OFF_SECONDS, 0.0F, 1.0F);
        }
        if (shownAt < 0.0F) {
            return 0.0F;
        }
        float t = Mth.clamp((age - shownAt) / ON_SECONDS, 0.0F, 1.0F);
        return 1.0F - (1.0F - t) * (1.0F - t);
    }

    private void paint(PoseStack poseStack, MultiBufferSource buffers, int light) {
        if (screen == null) {
            return;
        }
        float lit = lit();
        if (lit <= 0.0F) {
            return;
        }
        LecternDisplay.paint(poseStack, buffers, light, Mth.lerp(lit, 0.25F, 1.0F), pokedex);
    }

    /** Where the cursor is on the screen this frame, GUI pixels, or off it. */
    private void point(StationView view, float dt) {
        pointX = -1.0;
        pointY = -1.0;
        if (screen != null && !leaving) {
            Optional<Vector3f> on = view.pointerOn(NODE, POINTER_HEIGHT);
            if (on.isPresent()) {
                Vector2f at = LecternDisplay.toScreen(on.get().x, on.get().z);
                if (at != null) {
                    pointX = at.x;
                    pointY = at.y;
                }
            }
        }
        if (WorldHands.isTracking()) {
            Vector2f cursor = finger.frame(view, onScreen() ? new Vector2f((float) pointX, (float) pointY) : null, dt);
            LecternDisplay.pointAt(cursor == null ? -1.0 : cursor.x, cursor == null ? -1.0 : cursor.y);
            return;
        }
        LecternDisplay.pointAt(pointX, pointY);
    }

    private boolean onScreen() {
        return screen != null && !leaving && pointX >= 0.0;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Input
    // ---------------------------------------------------------------------------------------------------------------

    @Override
    public void onEvent(StationView view, SceneEvent event) {
        if (!(event instanceof SceneEvent.Stroke stroke) || !stroke.node().equals(NODE) || screen == null || leaving) {
            return;
        }
        if (WorldHands.isTracking()) {
            finger.stroke(stroke.phase());
            return;
        }
        switch (stroke.phase()) {
            case START -> {
                if (onScreen()) {
                    strokeX = pointX;
                    strokeY = pointY;
                    forward(() -> screen.mouseClicked(pointX, pointY, stroke.button()));
                }
            }
            case MOVE -> {
                if (onScreen() && (pointX != strokeX || pointY != strokeY)) {
                    double dx = pointX - strokeX;
                    double dy = pointY - strokeY;
                    forward(() -> screen.mouseDragged(pointX, pointY, stroke.button(), dx, dy));
                    strokeX = pointX;
                    strokeY = pointY;
                }
            }
            case END -> {
                double x = onScreen() ? pointX : strokeX;
                double y = onScreen() ? pointY : strokeY;
                forward(() -> screen.mouseReleased(x, y, stroke.button()));
            }
            default -> {
            }
        }
    }

    @Override
    public boolean onScroll(StationView view, String node, double amount) {
        if (NODE.equals(node) && onScreen()) {
            forward(() -> screen.mouseScrolled(pointX, pointY, 0.0, amount));
            return true;
        }
        return false;
    }

    /** While the search is typed into, every key is the screen's; otherwise Escape and the inventory key leave the station. */
    @Override
    public boolean onKey(StationView view, int keyCode, int scanCode, int modifiers) {
        if (!typing()) {
            return false;
        }
        forward(() -> screen.keyPressed(keyCode, scanCode, modifiers));
        return true;
    }

    @Override
    public boolean onChar(StationView view, char character, int modifiers) {
        if (!typing()) {
            return false;
        }
        forward(() -> screen.charTyped(character, modifiers));
        return true;
    }

    /** The headset's keyboard was put away: the search is typed, the Pokedex stays open. */
    @Override
    public void onTypingEnd(StationView view) {
        finger.typingEnded();
    }

    private boolean typing() {
        return screen != null && !leaving && screen.getFocused() instanceof EditBox box && box.isFocused();
    }
}
