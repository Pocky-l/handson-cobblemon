package com.pockyl.handson_cobblemon.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.touch.HeadBox;
import com.pockyl.handson_cobblemon.touch.PetPalm;
import com.pockyl.handson_cobblemon.touch.VrCall;
import com.pockyl.handson_cobblemon.touch.VrStroke;

/**
 * Petting with tracked hands (VR), judged from series of poses at the frame rate of a headset: what is a stroke and what only
 * passes by, a palm inside the head, a trembling or lost hand, how the head leans and when it answers, and the open hand held
 * out for the call. The head is one of 0.2 blocks from crown to face (Pikachu's size) unless a test says otherwise.
 */
@GameTestHolder(HandsOnCobblemon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RealHandGameTests {
    private static final float FRAME = 20.0F / 72.0F;
    private static final double SIZE = 0.2;
    private static final HeadBox HEAD = HeadBox.of(SIZE);
    /** A palm lying on the fur: half the thickness of the drawn hand over it. */
    private static final double LYING = 0.05;

    private RealHandGameTests() {
    }

    /** Where the palm is over the crown (across, up, to the back of the head) at a time in ticks; null: not tracked. */
    @FunctionalInterface
    private interface Path {
        Vec3 at(float time);
    }

    /** One hand on one head, fed frame by frame as the game does it. */
    private static final class Hand {
        private final VrStroke stroke = new VrStroke();
        private final PetPalm palm = new PetPalm(0.0F);
        private float time = 100.0F;
        private boolean calm = true;
        private int began;
        private int ended;
        private float beganAt;

        /** Follows the path for this many ticks; the path's own time starts at 0. */
        private void go(float ticks, Path path) {
            for (float t = FRAME; t <= ticks; t += FRAME) {
                Vec3 at = path.at(t);
                // The speed as the VR mod tells it: evened out over the last three ticks.
                Vec3 before = path.at(Math.max(0.0F, t - 3.0F));
                Vec3 motion = at == null || before == null ? Vec3.ZERO : at.subtract(before).scale(1.0 / Math.min(t, 3.0F));
                time += FRAME;
                boolean was = stroke.isPetting();
                stroke.feed(at == null ? null : new VrStroke.Palm(HEAD.above(at), motion, SIZE), calm, time);
                if (stroke.isPetting() && !was) {
                    began++;
                    beganAt = t;
                } else if (!stroke.isPetting() && was) {
                    ended++;
                }
                if (stroke.isPetting()) {
                    palm.feed(at == null || !stroke.isOn() ? null : new PetPalm.Touch(motion, stroke.speed(),
                            new Vec3(at.x / HEAD.halfWidth(), 0.0, (at.z - HEAD.behind()) / HEAD.halfLength()), HEAD.above(at),
                            SIZE, Vec3.ZERO, new Vec3(0.0, 1.0, 0.0)), FRAME);
                }
            }
        }
    }

    /** From above onto the head in this many ticks. */
    private static Path down(float ticks) {
        return t -> new Vec3(0.0, 0.5 + (LYING - 0.5) * Math.min(1.0F, t / ticks), 0.0);
    }

    /** To and fro over the head, a second each way, 0.24 blocks long: a gentle stroke. */
    private static Path strokes() {
        return t -> new Vec3(0.0, LYING, 0.12 - 0.12 * Math.cos(Math.PI * t / 20.0));
    }

    @GameTest(template = "empty")
    public static void slowPalmOnTheHeadStrokes(GameTestHelper helper) {
        Hand hand = new Hand();
        hand.go(20.0F, down(16.0F));
        helper.assertTrue(hand.began == 1, "a palm laid on the head pets, " + hand.stroke.state());
        hand.go(10.0F, strokes());
        helper.assertTrue(hand.stroke.state() == VrStroke.State.STROKING, "a moving palm strokes, " + hand.stroke.state());
        helper.assertTrue(hand.stroke.direction().z > 0.95, "it goes to the back of the head, " + hand.stroke.direction());
        helper.assertTrue(hand.palm.lean().z > 0.3, "the head leans after the palm, " + hand.palm.lean());
        hand.go(35.0F, t -> strokes().at(t + 10.0F));
        helper.assertTrue(hand.stroke.isPetting(), "it turns round without letting go");
        helper.assertTrue(hand.palm.isAnswered(), "real petting is answered, strokes " + hand.palm.strokes());
        hand.go(20.0F, t -> new Vec3(0.0, LYING + 0.03 * t, 0.24));
        helper.assertTrue(hand.ended == 1 && hand.began == 1, "the hand taken away ends it once, " + hand.ended);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void restingPalmIsCalmPetting(GameTestHelper helper) {
        Hand hand = new Hand();
        hand.go(18.0F, down(16.0F));
        // A living hand is never quite still: a millimetre or two of tremble.
        Path still = t -> new Vec3(0.06 + 0.0015 * Math.sin(t * 2.1), LYING + 0.001 * Math.sin(t * 1.7), 0.08);
        hand.go(40.0F, still);
        helper.assertTrue(hand.stroke.state() == VrStroke.State.RESTING, "a palm lying still rests, " + hand.stroke.state());
        double least = Double.MAX_VALUE;
        double most = 0.0;
        for (int i = 0; i < 40; i++) {
            float from = 40.0F + i;
            hand.go(1.0F, t -> still.at(from + t));
            least = Math.min(least, hand.palm.lean().length());
            most = Math.max(most, hand.palm.lean().length());
        }
        helper.assertTrue(hand.began == 1 && hand.ended == 0, "a resting hand keeps petting");
        helper.assertTrue(most - least < 0.08, "under a still palm the head comes to rest, it leaned " + least + " to " + most);
        helper.assertFalse(hand.palm.isAnswered(), "without a stroke there is no hop");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void handPassingByDoesNotPet(GameTestHelper helper) {
        // Blocks a tick: 1.2, 2 and 4 blocks a second over the fur, along and across the head.
        for (double speed : new double[] {0.06, 0.1, 0.2}) {
            Hand along = new Hand();
            along.go((float) (2.0 / speed), t -> new Vec3(0.0, LYING, -1.0 + speed * t));
            Hand across = new Hand();
            across.go((float) (2.0 / speed), t -> new Vec3(-1.0 + speed * t, 0.0, 0.1));
            helper.assertTrue(along.began == 0 && across.began == 0, "a hand waved past does not pet, " + speed);
        }
        Hand touched = new Hand();
        touched.go(18.0F, t -> new Vec3(0.0, LYING + Math.abs(t - 9.0F) * 0.04, 0.0));
        helper.assertTrue(touched.began == 0 || !touched.palm.isAnswered(), "a pat in passing is not answered");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void walkingPlayerDoesNotPet(GameTestHelper helper) {
        Hand hand = new Hand();
        hand.calm = false;
        hand.go(40.0F, down(16.0F));
        helper.assertTrue(hand.began == 0 && !hand.stroke.isNear(), "a hand carried by does not pet");
        hand.calm = true;
        hand.go(10.0F, t -> new Vec3(0.0, LYING, 0.0));
        helper.assertTrue(hand.began == 1, "standing still it does");
        hand.calm = false;
        hand.go(12.0F, t -> new Vec3(0.0, LYING, 0.0));
        helper.assertTrue(hand.ended == 1, "walking on ends it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void tremblingAndLostHandsKeepPetting(GameTestHelper helper) {
        Hand hand = new Hand();
        hand.go(20.0F, down(16.0F));
        // A tired arm at the edge of what counts as the fur (0.13 over this head), three centimetres up and down.
        hand.go(60.0F, t -> new Vec3(0.0, 0.13 + 0.03 * Math.sin(t * 0.9), 0.0));
        helper.assertTrue(hand.began == 1 && hand.ended == 0, "a trembling hand does not flicker, " + hand.began + " " + hand.ended);
        hand.go(20.0F, t -> t < 5.0F ? null : new Vec3(0.0, LYING, 0.0));
        helper.assertTrue(hand.began == 1 && hand.ended == 0, "a hand lost for a moment still pets");
        hand.go(12.0F, t -> null);
        helper.assertTrue(hand.ended == 1 && hand.stroke.state() == VrStroke.State.GONE, "a hand lost for longer is gone");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void palmInsideTheHeadStillPets(GameTestHelper helper) {
        Hand hand = new Hand();
        // Up through the chin into the middle of the head, then on out at the top, as nothing stops a real hand.
        hand.go(20.0F, t -> new Vec3(0.02, -0.45 + 0.35 * Math.min(1.0F, t / 14.0F), 0.05));
        helper.assertTrue(hand.stroke.isPetting(), "a palm inside the head pets, " + hand.stroke.state());
        for (HeadBox head : new HeadBox[] {HeadBox.of(0.06), HEAD, HeadBox.of(0.4)}) {
            Vec3 before = null;
            double wide = head.halfWidth();
            // Slanting down through a cheek, across the head and out on the other side: the drawn hand must not jump.
            for (double x = -1.4 * wide; x <= 1.4 * wide; x += wide / 200.0) {
                Vec3 palm = new Vec3(x, -0.25 * head.height() - 0.1 * x, head.behind() + 0.2 * head.halfLength());
                HeadBox.Fur fur = head.under(palm);
                helper.assertTrue(Math.abs(head.above(fur.at())) < 1.0E-3, "the hand lies on the fur, not off it by "
                        + head.above(fur.at()));
                helper.assertTrue(before == null || before.distanceTo(fur.at()) < 0.12 * wide,
                        "it slides over the fur without a jump, at " + x + " of " + wide);
                before = fur.at();
            }
            HeadBox.Fur deep = head.under(new Vec3(0.0, -0.5 * head.height(), head.behind()));
            helper.assertTrue(deep.normal().y > 0.99, "a hand sunk in the middle lies on top");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void quickStrokeIsNoBlowAndABlowNoStroke(GameTestHelper helper) {
        Hand blow = new Hand();
        blow.go(4.0F, t -> new Vec3(0.0, 0.8 - 0.2 * t, 0.0));
        helper.assertFalse(blow.stroke.isNear(), "a fist that comes flying may hit");
        Hand hand = new Hand();
        hand.go(20.0F, down(16.0F));
        hand.go(1.5F, t -> new Vec3(0.0, LYING, 0.16 * t));
        helper.assertTrue(hand.stroke.isNear(), "a stroke that got quick does not hit");
        hand.go(2.0F, t -> new Vec3(0.0, LYING, 0.24 + 0.16 * t));
        helper.assertTrue(hand.stroke.isNear(), "nor does the hand as it runs off the head");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void openHandHeldOutCallsOnce(GameTestHelper helper) {
        VrCall.Pose held = new VrCall.Pose(new Vec3(0.1, -0.6, 0.5), 0.9, 0.1, 0.003);
        VrCall.Pose hanging = new VrCall.Pose(new Vec3(0.25, -0.95, 0.05), 0.1, -0.8, 0.003);
        VrCall.Pose palmDown = new VrCall.Pose(new Vec3(0.1, -0.6, 0.5), -0.9, 0.1, 0.003);
        VrCall.Pose reaching = new VrCall.Pose(new Vec3(0.1, -0.6, 0.5), 0.9, 0.1, 0.05);
        helper.assertTrue(calls(held) == 1, "an open hand held out still calls, and only once");
        helper.assertTrue(calls(hanging) == 0, "a hand at the side does not call");
        helper.assertTrue(calls(palmDown) == 0, "a hand with its back up does not call");
        helper.assertTrue(calls(reaching) == 0, "a moving hand does not call");
        helper.assertTrue(calls(null) == 0, "nor one that is busy");
        VrCall call = new VrCall();
        int calls = 0;
        for (int tick = 0; tick < 120; tick++) {
            // Held out, taken down for a second, held out again; a quiver on the way is no taking down.
            boolean down = tick >= 50 && tick < 70 || tick == 30;
            call.feed(down ? hanging : held, tick);
            if (call.isCalling(tick)) {
                call.answered();
                calls++;
            }
        }
        helper.assertTrue(calls == 2, "taken down and held out again it calls again, " + calls);
        helper.succeed();
    }

    private static int calls(VrCall.Pose pose) {
        VrCall call = new VrCall();
        int calls = 0;
        for (int tick = 0; tick < 100; tick++) {
            call.feed(pose, tick);
            if (call.isCalling(tick)) {
                call.answered();
                calls++;
            }
        }
        return calls;
    }
}
