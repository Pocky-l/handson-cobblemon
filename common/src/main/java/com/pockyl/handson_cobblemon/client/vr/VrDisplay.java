package com.pockyl.handson_cobblemon.client.vr;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.client.HandFeel;
import com.pockyl.diegesis.api.client.NodeView;
import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.client.TrackedHand;
import com.pockyl.diegesis.api.client.WorldHand;
import com.pockyl.diegesis.api.client.WorldHead;
import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.diegesis.api.event.SceneEvent;

/**
 * A station's display under a finger (VR). Diegesis finds the finger on the {@code touch_screen} node and tells of it as strokes;
 * {@link VrStrokes} makes of them what the finger does on the opened Pokedex too: a press, a drag, a list drawn along that runs on.
 * This adds what the mouse has by itself: hovering is felt, a text field brings the headset's keyboard, and the hand is drawn under
 * the place it touches. The station gives it the strokes ({@link #stroke}) and once a frame the point ({@link #frame}).
 */
public final class VrDisplay {
    /** A place off every screen. */
    static final float OFF = -1000.0F;

    /**
     * The display's face in its node's pixels.
     *
     * @param y  the height of the picture over the node's origin; its front is upwards (+Y)
     * @param up which way the picture's top edge lies: 1 for the node's +Z, -1 for its -Z
     */
    public record Face(String node, float fromX, float fromZ, float toX, float toZ, float y, float up) {
    }

    /** The screen on the display, in its own pixels. A place off the screen is {@code -1000, -1000}. */
    public interface Surface extends VrTaps.Glass, VrSnap.Things {
        /** What a touch there would press, equal as long as it is the same thing; null for nothing. */
        @Override
        Object at(float x, float y);

        /** Something is carried at the cursor: it stays at the finger, and where the finger was while it is away. */
        default boolean carries() {
            return false;
        }

        /** A text field has the focus. */
        default boolean typing() {
            return false;
        }

        /** The place is on the text field typed into. */
        default boolean typesAt(float x, float y) {
            return false;
        }

        /** The player is done typing: the field lets go of the focus and keeps its text. */
        default void stopTyping() {
        }
    }

    private final Face face;
    private final Surface surface;
    private final VrStrokes strokes;
    private final VrUnderTouch[] under = {new VrUnderTouch(), new VrUnderTouch()};
    private InteractionHand hand = InteractionHand.MAIN_HAND;
    private boolean typing;
    private Object hovered;

    /** @param help how far from a small thing a touch still counts for it, the screen's pixels */
    public VrDisplay(Face face, float help, Surface surface) {
        this.face = face;
        this.surface = surface;
        this.strokes = new VrStrokes(help, surface);
    }

    /** What the finger did on the display's node, as Diegesis tells it. */
    public void stroke(SceneEvent.Stroke.Phase phase) {
        strokes.stroke(phase);
    }

    /**
     * Once a frame, before the strokes of it.
     *
     * @param at where a finger is on the screen or a hand points at, in its pixels; null for nowhere
     * @return where the cursor is on the screen, or null for off it
     */
    public Vector2f frame(StationView view, Vector2f at, float seconds) {
        strokes.frame(at, seconds);
        hands(view, seconds);
        type(surface.typing());
        Object now = strokes.over();
        if (now != null && !now.equals(hovered) && (!strokes.isDown() || surface.carries())) {
            WorldHands.feel(hand, HandFeel.TICK, 1.0F);
        }
        hovered = now;
        return strokes.cursor();
    }

    private void type(boolean wanted) {
        if (wanted != typing) {
            typing = wanted;
            DiegesisClient.textInput(wanted);
        }
    }

    /** Diegesis ended the typing: Escape, or the headset's keyboard was put away. */
    public void typingEnded() {
        typing = false;
        if (surface.typing()) {
            surface.stopTyping();
        }
    }

    /** The station is left: a touch under way comes to nothing. */
    public void leave() {
        strokes.leave();
        type(false);
        hovered = null;
        under[0].reset();
        under[1].reset();
    }

    /** The hand that works the display, or did last. */
    public InteractionHand hand() {
        return hand;
    }

    /** Where a hand's tip is in the display's node, its height the one over the picture; null while the hand is not tracked. */
    public Vector3f tip(StationView view, InteractionHand of) {
        NodeView node = view.node(face.node()).orElse(null);
        TrackedHand tracked = view.trackedHand(of).orElse(null);
        return node == null || tracked == null ? null : new Matrix4f(node.sceneMatrix()).invert()
                .transformPosition(tracked.position(), new Vector3f()).sub(0.0F, face.y(), 0.0F);
    }

    /** A metre of the player's in the node's pixels. */
    public float metre(StationView view) {
        float pixel = view.node(face.node()).map(node -> node.sceneMatrix().transformDirection(new Vector3f(1.0F, 0.0F, 0.0F)).length())
                .orElse(1.0F);
        return 16.0F * WorldHands.scale() / pixel;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The hands
    // ---------------------------------------------------------------------------------------------------------------

    /** Which hand works the display, for what it feels, and where the hands before it are drawn. */
    private void hands(StationView view, float seconds) {
        NodeView node = view.node(face.node()).orElse(null);
        if (node == null) {
            return;
        }
        Matrix4f toStation = new Matrix4f(node.sceneMatrix());
        float metre = metre(view);
        float best = Float.MAX_VALUE;
        Vector3f[] tips = new Vector3f[under.length];
        for (InteractionHand each : InteractionHand.values()) {
            // A hand with a thing in its fist is no finger: it is drawn where it is.
            Vector3f tip = view.inFist(each).isEmpty() ? tip(view, each) : null;
            if (tip == null) {
                continue;
            }
            tips[each.ordinal()] = tip;
            float distance = Math.abs(tip.y) + beside(tip);
            if (!strokes.isDown() && distance < best) {
                best = distance;
                hand = each;
            }
        }
        if (!strokes.isDown()) {
            // One that points from further off works it, whichever is nearer.
            hand = view.pointerHand(face.node()).orElse(hand);
        }
        for (InteractionHand each : InteractionHand.values()) {
            // The real one: the drawn one has the last frame's place in it already.
            WorldHand real = WorldHands.hand(each).orElse(null);
            Vector3f tip = tips[each.ordinal()];
            if (real == null || tip == null) {
                under[each.ordinal()].reset();
                continue;
            }
            float before = tip.y / metre;
            float share = VrUnderTouch.share(before, beside(tip) / metre);
            // A hand behind the display that never came through its glass stays there.
            boolean there = share > 0.0F && (before > 0.0F || strokes.isDown() && each == hand);
            Vector3f out = way(view, toStation, 0.0F, 1.0F, 0.0F);
            Vector3f up = way(view, toStation, 0.0F, 0.0F, face.up());
            Vector3f wanted = there ? VrUnderTouch.below(real, before, share, out, up, VrUnderTouch.slant(sight(real), out, up))
                    : new Vector3f();
            under[each.ordinal()].draw(real, wanted, there, seconds);
        }
    }

    /** How far past the face's edges a point of the node is, its pixels. */
    private float beside(Vector3fc tip) {
        float across = Math.max(Math.max(face.fromX() - tip.x(), tip.x() - face.toX()), 0.0F);
        float along = Math.max(Math.max(face.fromZ() - tip.z(), tip.z() - face.toZ()), 0.0F);
        return (float) Math.hypot(across, along);
    }

    /** The way from the eyes to a hand, unit length. */
    private static Vector3f sight(WorldHand hand) {
        Vec3 eyes = WorldHands.head().map(WorldHead::position)
                .orElseGet(() -> Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        return hand.position().subtract(eyes).normalize().toVector3f();
    }

    /** A direction of the node in the world, unit length. */
    private static Vector3f way(StationView view, Matrix4f toStation, float x, float y, float z) {
        Vector3f from = toStation.transformPosition(new Vector3f());
        Vector3f to = toStation.transformPosition(new Vector3f(x, y, z));
        Vec3 way = view.toWorld(to.x, to.y, to.z).subtract(view.toWorld(from.x, from.y, from.z)).normalize();
        return way.toVector3f();
    }
}
