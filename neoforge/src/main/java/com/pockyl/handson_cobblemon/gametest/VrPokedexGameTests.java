package com.pockyl.handson_cobblemon.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

import com.pockyl.diegesis.api.client.FingerTouch;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.client.DisplayLayout;
import com.pockyl.handson_cobblemon.client.vr.VrBothHands;
import com.pockyl.handson_cobblemon.client.vr.VrGlass;
import com.pockyl.handson_cobblemon.client.vr.VrGrip;
import com.pockyl.handson_cobblemon.client.vr.VrTaps;

import java.util.Locale;

/**
 * The Pokedex opened in a tracked hand (VR), in plain numbers: how it lies in the right and the left hand, how two hands carry
 * and size it, and what a finger on its glass means: a tap, a drag, a list moved.
 */
@GameTestHolder(HandsOnCobblemon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VrPokedexGameTests {
    private static final float BEND = 6.0F;
    private static final float FRAME = 1.0F / 72.0F;
    /** The drawn arm: this thick to every side of its line, from the hand's point 0.3 back. */
    private static final float ARM = 0.05F;
    private static final float ARM_LONG = 0.3F;

    private VrPokedexGameTests() {
    }

    @GameTest(template = "empty")
    public static void theHandHoldsTheOpenPokedexByItsCorner(GameTestHelper helper) {
        for (boolean right : new boolean[] {true, false}) {
            for (float size : new float[] {VrGrip.LEAST_SIZE, 1.0F, VrGrip.MOST_SIZE}) {
                String which = (right ? "right" : "left") + " hand, size " + size;
                Matrix4f device = VrGrip.open(right, size, BEND);
                float wide = VrGrip.WIDTH * size;
                Vector3f held = device.transformPosition(VrGrip.held(right, BEND));
                near(helper, which + ": the grip is at the arm's front upper edge", held.distance(0.0F, ARM, 0.0F), 0.0F, 0.02F + 0.06F * wide);
                Vector3f face = device.transformDirection(new Vector3f(0.0F, 1.0F, 0.0F)).normalize();
                // The hand held level before the chest: the eyes are back and up from it.
                helper.assertTrue(face.dot(new Vector3f(0.0F, 0.6F, 0.8F)) > 0.93F, which + ": the face looks " + face);
                Vector3f middle = device.transformPosition(new Vector3f(0.5F, 0.0F, 0.5F));
                helper.assertTrue(right ? middle.x < -0.1F : middle.x > 0.1F, which + ": the device is on the wrong side, " + middle);
                for (int i = 0; i <= 20; i++) {
                    for (int j = 0; j <= 20; j++) {
                        Vector3f on = device.transformPosition(VrGlass.fold(VrGlass.width(wide) * i / 20.0F, VrGlass.height(wide) * j / 20.0F,
                                0.0F, BEND, wide));
                        boolean inArm = Math.abs(on.x) < ARM && Math.abs(on.y) < ARM && on.z > 0.0F && on.z < ARM_LONG;
                        helper.assertFalse(inArm, which + ": the arm goes through the display at " + i + ", " + j);
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theLeftHandHoldsItMirrored(GameTestHelper helper) {
        Matrix4f right = VrGrip.open(true, 1.2F, BEND);
        Matrix4f left = VrGrip.open(false, 1.2F, BEND);
        for (float x : new float[] {0.0F, 0.3F, 1.0F}) {
            for (float z : new float[] {0.2F, 0.8F}) {
                Vector3f one = right.transformPosition(new Vector3f(x, 0.05F, z));
                Vector3f other = left.transformPosition(new Vector3f(1.0F - x, 0.05F, z));
                near(helper, "mirrored at " + x + ", " + z, one.distance(-other.x, other.y, other.z), 0.0F, 1.0E-4F);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theWayOutOfTheHandHasNoJump(GameTestHelper helper) {
        Matrix4f closed = new Matrix4f().translate(-0.05F, -0.04F, -0.1F).rotateX(0.8F).scale(0.24F).translate(-0.5F, -0.5F, -0.5F);
        Vector3f before = null;
        for (int i = 0; i <= 30; i++) {
            float share = i / 30.0F;
            float bend = 22.5F + (BEND - 22.5F) * share;
            Matrix4f device = VrGrip.between(closed, VrGrip.open(true, 1.0F, bend), share, VrGrip.held(true, bend));
            Vector3f at = device.transformPosition(new Vector3f(0.0F, 0.0F, 0.2F));
            if (before != null) {
                near(helper, "a step at " + share, at.distance(before), 0.0F, 0.05F);
            }
            before = at;
        }
        near(helper, "it ends open", before.distance(VrGrip.open(true, 1.0F, BEND).transformPosition(new Vector3f(0.0F, 0.0F, 0.2F))),
                0.0F, 1.0E-4F);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void bothHandsCarryAndSizeIt(GameTestHelper helper) {
        Quaternionf first = new Quaternionf().rotateY(0.4F).rotateX(0.3F);
        Quaternionf second = new Quaternionf().rotateY(-0.5F).rotateX(0.2F);
        Matrix4f device = VrGrip.open(true, 1.0F, BEND);
        Vector3f held = VrGrip.held(true, BEND);
        // The second hand at the device's other edge.
        Vector3f edge = first.transform(device.transformPosition(new Vector3f(0.02F, 0.05F, 0.5F)));
        VrBothHands both = VrBothHands.take(device, held, first, edge, second);
        helper.assertTrue(both != null, "the second hand did not take the edge");
        VrBothHands.Carried still = both.carry(first, edge, second);
        near(helper, "taking it changes no size", still.size(), 1.0F, 1.0E-3F);
        near(helper, "taking it does not move it", still.inFirstHand().transformPosition(new Vector3f(0.5F, 0.0F, 0.2F))
                .distance(device.transformPosition(new Vector3f(0.5F, 0.0F, 0.2F))), 0.0F, 1.0E-3F);

        Vector3f grip = first.transform(device.transformPosition(held, new Vector3f()));
        Vector3f apart = new Vector3f(edge).sub(grip).mul(1.3F).add(grip);
        VrBothHands.Carried pulled = both.carry(first, apart, second);
        near(helper, "pulled apart by 1.3", pulled.size(), 1.3F, 1.0E-3F);
        near(helper, "the edge stays in the second hand", first.transform(pulled.inFirstHand().transformPosition(both.taken())).distance(apart),
                0.0F, 1.0E-3F);
        near(helper, "never bigger than its most", both.carry(first, new Vector3f(edge).sub(grip).mul(4.0F).add(grip), second).size(),
                VrGrip.MOST_SIZE, 1.0E-4F);
        near(helper, "never smaller than its least", both.carry(first, new Vector3f(edge).sub(grip).mul(0.2F).add(grip), second).size(),
                VrGrip.LEAST_SIZE, 1.0E-4F);

        // Both hands turned together turn the device with them: in the first hand it stays as it was.
        Quaternionf turn = new Quaternionf().rotateY(1.1F).rotateZ(0.3F);
        VrBothHands.Carried turned = both.carry(new Quaternionf(turn).mul(first), turn.transform(new Vector3f(edge)),
                new Quaternionf(turn).mul(second));
        near(helper, "turned with both hands", turned.inFirstHand().transformPosition(new Vector3f(0.1F, 0.0F, 0.2F))
                .distance(device.transformPosition(new Vector3f(0.1F, 0.0F, 0.2F))), 0.0F, 1.0E-3F);
        helper.assertTrue(VrBothHands.take(device, held, first, new Vector3f(grip).add(0.02F, 0.0F, 0.0F), second) == null,
                "two hands on one corner must not carry it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void bothBentHalvesAreOneGlass(GameTestHelper helper) {
        float wide = VrGrip.WIDTH;
        for (float across : new float[] {0.03F, 0.15F, 0.25F, 0.38F}) {
            for (float before : new float[] {0.04F, 0.001F}) {
                Vector3f back = VrGlass.unfold(VrGlass.fold(across, 0.1F, before, BEND, wide), BEND, wide);
                near(helper, "there and back at " + across, back.distance(across, 0.1F, before), 0.0F, 1.0E-4F);
            }
        }
        Vector2f corner = VrGlass.pixel(0.0F, 0.0F, wide);
        near(helper, "the left edge's pixel", corner.x, DisplayLayout.BLUE_LEFT, 0.01F);
        Vector2f far = VrGlass.pixel(VrGlass.width(wide), VrGlass.height(wide), wide);
        near(helper, "the right edge's pixel", far.x, DisplayLayout.BLUE_RIGHT, 0.01F);
        // A hand before the middle of the right half, pointing straight into the device.
        Vector3f from = VrGlass.fold(VrGlass.width(wide) * 0.75F, 0.12F, 0.3F, BEND, wide);
        Vector3f way = VrGlass.fold(VrGlass.width(wide) * 0.75F, 0.12F, 0.29F, BEND, wide).sub(from).mul(100.0F);
        Vector3f met = VrGlass.meet(from, way, BEND, wide);
        helper.assertTrue(met != null, "the pointing hand misses the glass");
        near(helper, "points across", met.x, VrGlass.width(wide) * 0.75F, 1.0E-3F);
        near(helper, "points from", met.z, 0.3F, 1.0E-3F);
        helper.assertTrue(VrGlass.meet(from, way.negate(new Vector3f()), BEND, wide) == null, "it points away from the glass");
        helper.succeed();
    }

    /** A finger on a glass, and a screen whose left half is a list. */
    private static final class Finger implements VrTaps.Glass {
        private static final float WIDE = VrGrip.WIDTH;
        private final FingerTouch touch = new FingerTouch(VrGlass.width(WIDE), VrGlass.height(WIDE), 1.0F);
        private final VrTaps taps = new VrTaps();
        private double time = 10.0;
        private Vector3f at = new Vector3f(0.1F, 0.1F, 0.1F);
        private int presses;
        private int releases;
        private float pressedX;
        private float dragged;
        private float scrolled;

        /** Moves the tip in a straight line: across, down and before the glass, in metres. */
        private Finger to(float across, float down, float before, float seconds) {
            Vector3f from = at;
            Vector3f to = new Vector3f(across, down, before);
            int frames = Math.max(1, Math.round(seconds / FRAME));
            for (int i = 1; i <= frames; i++) {
                at = from.lerp(to, (float) i / frames, new Vector3f());
                time += FRAME;
                FingerTouch.Phase phase = touch.feed(at.x, at.y, at.z, time);
                Vector2f pixel = VrGlass.pixel(touch.across(), touch.down(), WIDE);
                taps.feed(phase, touch.isTap(), pixel.x, pixel.y, FRAME, this);
            }
            return this;
        }

        @Override
        public boolean scrolls(float x, float y) {
            return x < DisplayLayout.LEFT_PANEL_END;
        }

        @Override
        public void press(float x, float y) {
            presses++;
            pressedX = x;
        }

        @Override
        public void drag(float x, float y, float movedX, float movedY) {
            dragged += movedX;
        }

        @Override
        public void release(float x, float y) {
            releases++;
        }

        @Override
        public void scroll(float pixels) {
            scrolled += pixels;
        }
    }

    /** How many of the screen's pixels a metre of glass is, down. */
    private static float pixelsDown() {
        return (VrGlass.pixel(0.0F, 0.2F, Finger.WIDE).y - VrGlass.pixel(0.0F, 0.1F, Finger.WIDE).y) / 0.1F;
    }

    @GameTest(template = "empty")
    public static void aTapPressesOnce(GameTestHelper helper) {
        Finger finger = new Finger().to(0.3F, 0.1F, 0.05F, 0.2F).to(0.3F, 0.1F, -0.03F, 0.1F);
        helper.assertTrue(finger.presses == 1 && finger.releases == 0, "a button is pressed as the finger goes down");
        // A trembling hand moves along the glass by less than a drag.
        finger.to(0.306F, 0.108F, -0.02F, 0.1F).to(0.3F, 0.1F, 0.05F, 0.1F);
        helper.assertTrue(finger.presses == 1 && finger.releases == 1 && finger.dragged == 0.0F, "one press and one release");

        Finger list = new Finger().to(0.1F, 0.1F, 0.05F, 0.2F).to(0.1F, 0.1F, -0.03F, 0.1F);
        helper.assertTrue(list.presses == 0, "a list waits whether the finger scrolls it");
        list.to(0.1F, 0.1F, 0.05F, 0.1F);
        helper.assertTrue(list.presses == 1 && list.releases == 1 && list.scrolled == 0.0F, "a tap on a list presses its entry");
        near(helper, "pressed where it touched", list.pressedX, VrGlass.pixel(0.1F, 0.1F, Finger.WIDE).x, 0.6F);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aDragMovesTheListWithTheFinger(GameTestHelper helper) {
        Finger finger = new Finger().to(0.1F, 0.2F, 0.05F, 0.2F).to(0.1F, 0.2F, -0.02F, 0.1F).to(0.1F, 0.1F, -0.02F, 0.6F);
        float travelled = 0.1F * pixelsDown();
        float slop = FingerTouch.SLOP * pixelsDown();
        helper.assertTrue(finger.scrolled < travelled && finger.scrolled > travelled - slop * 1.4F, String.format(Locale.ROOT,
                "the finger went up %.1f pixels, the list %.1f", travelled, finger.scrolled));
        // Held still before it comes up: the list stops where it is.
        finger.to(0.1F, 0.1F, -0.021F, 0.3F);
        float stopped = finger.scrolled;
        finger.to(0.1F, 0.1F, 0.06F, 0.1F).to(0.1F, 0.1F, 0.1F, 0.5F);
        near(helper, "a list stopped by the finger stays", finger.scrolled, stopped, 0.01F);
        helper.assertTrue(finger.presses == 0 && finger.releases == 0, "a drag over a list presses nothing");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aListLetGoOfRunsOnAndStops(GameTestHelper helper) {
        Finger finger = new Finger().to(0.1F, 0.22F, 0.05F, 0.2F).to(0.1F, 0.22F, -0.01F, 0.1F).to(0.1F, 0.12F, -0.01F, 0.15F);
        float dragged = finger.scrolled;
        finger.to(0.1F, 0.08F, 0.06F, 0.06F).to(0.1F, 0.08F, 0.1F, 0.1F);
        helper.assertTrue(finger.scrolled > dragged + 10.0F, "a flicked list runs on, went " + (finger.scrolled - dragged));
        finger.to(0.1F, 0.08F, 0.1F, 2.0F);
        helper.assertFalse(finger.taps.isRunning(), "and comes to rest");
        // Touched while it runs it stops at once, and the touch presses nothing yet.
        Finger again = new Finger().to(0.1F, 0.22F, 0.03F, 0.2F).to(0.1F, 0.22F, -0.01F, 0.05F).to(0.1F, 0.1F, -0.01F, 0.12F)
                .to(0.1F, 0.1F, 0.03F, 0.04F).to(0.1F, 0.1F, -0.01F, 0.06F);
        float held = again.scrolled;
        again.to(0.1F, 0.1F, -0.02F, 0.2F);
        near(helper, "caught by the finger", again.scrolled, held, 0.01F);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aDragGoesOverTheSeam(GameTestHelper helper) {
        float seam = VrGlass.width(Finger.WIDE) / 2.0F;
        Finger finger = new Finger().to(seam + 0.12F, 0.1F, 0.05F, 0.2F).to(seam + 0.12F, 0.1F, -0.02F, 0.1F)
                .to(seam - 0.08F, 0.1F, -0.02F, 0.5F);
        float way = VrGlass.pixel(seam + 0.12F, 0.1F, Finger.WIDE).x - VrGlass.pixel(seam - 0.08F, 0.1F, Finger.WIDE).x;
        helper.assertTrue(finger.presses == 1 && finger.releases == 0, "still the one touch");
        helper.assertTrue(-finger.dragged > way * 0.85F && -finger.dragged < way, "dragged " + -finger.dragged + " of " + way);
        helper.assertTrue(finger.scrolled == 0.0F, "what was begun off the list never scrolls it");
        finger.to(seam - 0.08F, 0.1F, 0.05F, 0.1F);
        helper.assertTrue(finger.releases == 1, "and one release");
        helper.succeed();
    }

    private static void near(GameTestHelper helper, String what, float is, float wanted, float off) {
        helper.assertTrue(Math.abs(is - wanted) <= off, String.format(Locale.ROOT, "%s: %.4f, not %.4f", what, is, wanted));
    }
}
