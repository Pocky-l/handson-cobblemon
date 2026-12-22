package com.pockyl.handson_cobblemon.station;

import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.client.TrackedHand;
import com.pockyl.diegesis.api.client.WorldHands;

/**
 * The pot's lid in a tracked hand (VR). It stays where it is until the hand pulls, so a grip let go at once is still a click; pulled,
 * its knob comes into the palm and it goes and turns with the hand. Let go, it eases from there onto the pot or to its stand.
 */
final class PotLidHand {
    /** What letting the lid go means. */
    enum LetGo {
        /** Gripped and let go at once, unmoved: as a click on it. */
        CLICK,
        /** Unmoved, but held: nothing. */
        NOTHING,
        ON_POT,
        BESIDE
    }

    /** The hand pulls the lid once it went this far, pixels; let go sooner than this (seconds) without a pull it was a click. */
    private static final float PULL = 1.2F;
    private static final float CLICK_TIME = 0.35F;
    private static final float INTO_PALM = 0.15F;
    private static final float SETTLE = 0.3F;
    /** The lid's middle and the top of its knob from its origin, the back edge of its underside. */
    private static final Vector3f MIDDLE = new Vector3f(0.0F, 0.0F, -5.0F);
    private static final Vector3f KNOB = new Vector3f(0.0F, 1.6F, -5.0F);
    /** The other hand takes it over within this of its middle, pixels. */
    private static final float PASS_REACH = 7.0F;

    private InteractionHand hand;
    private boolean pulled;
    private float heldFor;
    private float pulledFor;
    private final Vector3f gripPalm = new Vector3f();
    /** The hand's turn at the grip, inverted, and the lid's then; from the palm to the lid's origin before the hand's turn since. */
    private final Quaternionf gripTurn = new Quaternionf();
    private final Quaternionf lay = new Quaternionf();
    private final Vector3f offset = new Vector3f();

    /** Where the lid is drawn: its origin in scene pixels, its turn. */
    private final Vector3f at = new Vector3f(8.0F, 12.0F, 13.0F);
    private final Quaternionf turn = new Quaternionf();
    private final Vector3f from = new Vector3f();
    private final Quaternionf fromTurn = new Quaternionf();
    private float settling = SETTLE;

    boolean isHeld() {
        return hand != null;
    }

    boolean isPulled() {
        return hand != null && pulled;
    }

    InteractionHand hand() {
        return hand;
    }

    Vector3fc at() {
        return at;
    }

    Quaternionf turn() {
        return turn;
    }

    /** Whether the other hand is at the held lid, to take it over. */
    boolean passes(StationView view, InteractionHand other) {
        return isPulled() && other != hand && view.trackedHand(other)
                .map(tracked -> tracked.position().distance(middle()) < PASS_REACH).orElse(false);
    }

    /** The hand shut on the lid, or on the lid in the other hand: from now on it is this one's. */
    void grip(StationView view, InteractionHand by) {
        TrackedHand tracked = view.trackedHand(by).orElse(null);
        if (tracked == null) {
            return;
        }
        boolean over = isPulled();
        hand = by;
        pulled = over;
        heldFor = 0.0F;
        pulledFor = 0.0F;
        settling = SETTLE;
        gripPalm.set(tracked.position());
        turnOf(view, by).invert(gripTurn);
        lay.set(turn);
        offset.set(at).sub(gripPalm);
    }

    /**
     * A frame in the hand. What letting it go meant, in the frame the hand opened (or was lost, or the pot closed); null while it is
     * held or nobody holds it.
     */
    LetGo frame(StationView view, float dt) {
        if (hand == null) {
            return null;
        }
        heldFor += dt;
        TrackedHand tracked = view.trackedHand(hand).orElse(null);
        if (tracked == null || !tracked.closed()) {
            hand = null;
            if (!pulled) {
                return tracked != null && heldFor < CLICK_TIME ? LetGo.CLICK : LetGo.NOTHING;
            }
            settling = 0.0F;
            from.set(at);
            fromTurn.set(turn);
            Vector3f middle = middle();
            return tracked != null && PotReach.putsLidOn(middle.x, middle.y, middle.z) ? LetGo.ON_POT : LetGo.BESIDE;
        }
        if (!pulled) {
            if (tracked.position().distance(gripPalm) < PULL) {
                return null;
            }
            pulled = true;
        }
        pulledFor += dt;
        Quaternionf since = turnOf(view, hand).mul(gripTurn);
        Vector3f inPalm = lay.transform(KNOB, new Vector3f()).negate();
        Vector3f arm = new Vector3f(offset).lerp(inPalm, smooth(pulledFor / INTO_PALM));
        since.transform(arm);
        at.set(tracked.position()).add(arm);
        since.mul(lay, turn);
        return null;
    }

    /** Out of the hand: the lid is where its own way has it, eased there from where it was let go. */
    void rest(float dt, Vector3fc place, Quaternionf lies) {
        settling += dt;
        if (settling >= SETTLE) {
            at.set(place);
            turn.set(lies);
            return;
        }
        float share = smooth(settling / SETTLE);
        at.set(from).lerp(place, share);
        fromTurn.slerp(lies, share, turn);
    }

    void drop() {
        hand = null;
        settling = SETTLE;
    }

    private Vector3f middle() {
        return turn.transform(MIDDLE, new Vector3f()).add(at);
    }

    /** The hand's turn in the scene, which is turned from the world about the vertical only; its front (-Z) looks where it faces. */
    private static Quaternionf turnOf(StationView view, InteractionHand hand) {
        Quaternionf station = new Quaternionf().rotationY(Mth.PI - (view.facing().toYRot() + view.turn()) * Mth.DEG_TO_RAD);
        return WorldHands.hand(hand).map(real -> new Quaternionf(station).invert().mul(real.rotation()).mul(station))
                .orElseGet(Quaternionf::new);
    }

    private static float smooth(float t) {
        float k = Mth.clamp(t, 0.0F, 1.0F);
        return k * k * (3.0F - 2.0F * k);
    }
}
