package com.pockyl.handson_cobblemon.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector2f;

import com.pockyl.diegesis.api.event.SceneEvent.Stroke.Phase;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.client.vr.VrCarry;
import com.pockyl.handson_cobblemon.client.vr.VrDisplay;
import com.pockyl.handson_cobblemon.client.vr.VrSnap;
import com.pockyl.handson_cobblemon.client.vr.VrStrokes;

/**
 * A finger on a station's display (VR), in plain numbers: small things found from beside them, a Pokemon taken from slot to slot by
 * two taps or in one go, and what a finger lost or a station left does to a touch under way.
 */
@GameTestHolder(HandsOnCobblemon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VrStationGameTests {
    private static final float FRAME = 1.0F / 72.0F;

    private VrStationGameTests() {
    }

    /** A row of slots 25 wide, 27 apart, at the top; a list on the lower half; nothing between them. A thing lies in slot 0. */
    private static final class Shelf implements VrDisplay.Surface, VrCarry.Places {
        private final VrCarry carry = new VrCarry(this);
        private final VrStrokes finger = new VrStrokes(5.0F, this);
        private int thing;
        private int taken = -1;
        private int clicks;
        private float scrolled;
        private boolean typing;

        @Override
        public Integer at(float x, float y) {
            int slot = (int) Math.floor(x / 27.0F);
            return x < 0.0F || slot > 3 || x - slot * 27.0F >= 25.0F || y < 0.0F || y >= 25.0F ? null : slot;
        }

        @Override
        public boolean scrolls(float x, float y) {
            return y >= 100.0F;
        }

        @Override
        public void press(float x, float y) {
            carry.press(x, y);
        }

        @Override
        public void drag(float x, float y, float movedX, float movedY) {
        }

        @Override
        public void release(float x, float y) {
            carry.release(x, y);
        }

        @Override
        public void scroll(float pixels) {
            scrolled += pixels;
        }

        @Override
        public boolean carries() {
            return taken >= 0;
        }

        @Override
        public boolean isThing(float x, float y) {
            return at(x, y) != null;
        }

        @Override
        public void click(float x, float y) {
            clicks++;
            Integer slot = at(x, y);
            if (slot == null) {
                return;
            }
            if (taken >= 0) {
                thing = slot;
                taken = -1;
            } else if (slot == thing) {
                taken = slot;
            }
        }

        @Override
        public void putBack() {
            taken = -1;
        }

        @Override
        public boolean typing() {
            return typing;
        }

        @Override
        public void stopTyping() {
            typing = false;
        }

        /** Touches there and stays for a few frames. */
        private Shelf touch(float x, float y) {
            finger.frame(new Vector2f(x, y), FRAME);
            finger.stroke(Phase.HOVER);
            finger.frame(new Vector2f(x, y), FRAME);
            finger.stroke(Phase.START);
            return hold(x, y);
        }

        private Shelf hold(float x, float y) {
            for (int i = 0; i < 5; i++) {
                finger.frame(new Vector2f(x, y), FRAME);
                finger.stroke(Phase.MOVE);
            }
            return this;
        }

        private Shelf lift(float x, float y) {
            finger.frame(new Vector2f(x, y), FRAME);
            finger.stroke(Phase.END);
            return away();
        }

        private Shelf away() {
            finger.frame(null, FRAME);
            return this;
        }
    }

    @GameTest(template = "empty")
    public static void aTouchBesideASmallThingFindsIt(GameTestHelper helper) {
        VrSnap.Things button = (x, y) -> x >= 100.0F && x < 106.0F && y >= 50.0F && y < 56.0F ? "button" : null;
        Vector2f found = VrSnap.nearest(97.0F, 53.0F, 5.0F, button);
        helper.assertTrue(button.at(found.x, found.y) != null, "3 pixels beside it the touch finds the button, found " + found);
        helper.assertTrue(found.distance(97.0F, 53.0F) < 4.5F, "and goes no further than it must: " + found);
        helper.assertTrue(VrSnap.nearest(90.0F, 53.0F, 5.0F, button).equals(90.0F, 53.0F), "10 pixels beside it it stays");
        helper.assertTrue(VrSnap.nearest(103.0F, 51.0F, 5.0F, button).equals(103.0F, 51.0F), "on it it stays");
        VrSnap.Things two = (x, y) -> x < 10.0F ? "left" : x >= 14.0F ? "right" : null;
        helper.assertTrue("right".equals(two.at(VrSnap.nearest(13.0F, 0.0F, 5.0F, two).x, 0.0F)), "of two the nearer one wins");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void twoTapsCarryFromSlotToSlot(GameTestHelper helper) {
        Shelf shelf = new Shelf().touch(12.0F, 12.0F).lift(12.0F, 12.0F);
        helper.assertTrue(shelf.carries(), "a tap picks up and the thing stays on the cursor");
        Vector2f cursor = shelf.finger.cursor();
        helper.assertTrue(cursor != null && cursor.equals(12.0F, 12.0F), "it stays where the finger was: " + cursor);
        shelf.touch(66.0F, 12.0F).lift(66.0F, 12.0F);
        helper.assertTrue(!shelf.carries() && shelf.thing == 2, "the next tap puts it down there, it is in " + shelf.thing);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void pressCarryLiftGoesInOneGo(GameTestHelper helper) {
        Shelf shelf = new Shelf().touch(12.0F, 12.0F).hold(40.0F, 40.0F);
        Vector2f cursor = shelf.finger.cursor();
        helper.assertTrue(shelf.carries() && cursor.equals(40.0F, 40.0F), "the thing is at the finger itself: " + cursor);
        shelf.hold(93.0F, 12.0F).lift(93.0F, 12.0F);
        helper.assertTrue(!shelf.carries() && shelf.thing == 3, "lifted over a slot it is put down, it is in " + shelf.thing);
        shelf.touch(93.0F, 12.0F).hold(60.0F, 60.0F).lift(60.0F, 60.0F);
        helper.assertTrue(!shelf.carries() && shelf.thing == 3, "lifted over nothing it goes back, it is in " + shelf.thing);
        shelf.touch(93.0F, 12.0F).lift(93.0F, 12.0F).touch(60.0F, 60.0F).lift(60.0F, 60.0F);
        helper.assertTrue(!shelf.carries() && shelf.thing == 3, "and so it does with a tap on nothing");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aLostFingerPutsBackAndClicksNothing(GameTestHelper helper) {
        Shelf shelf = new Shelf().touch(12.0F, 12.0F).hold(66.0F, 12.0F);
        shelf.finger.frame(null, FRAME);
        shelf.finger.stroke(Phase.END);
        shelf.away();
        helper.assertTrue(!shelf.carries() && shelf.thing == 0, "lost over another slot, it goes back to its own");
        helper.assertTrue(shelf.clicks == 1, "with no click but the first: " + shelf.clicks);

        shelf = new Shelf().touch(12.0F, 12.0F).hold(66.0F, 12.0F);
        shelf.finger.frame(new Vector2f(66.0F, 12.0F), FRAME);
        shelf.finger.stroke(Phase.END);
        shelf.finger.leave();
        shelf.away();
        helper.assertTrue(shelf.clicks == 1, "a station left with the finger down puts nothing down: " + shelf.clicks);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aListIsDrawnAlongAndTypingEndsElsewhere(GameTestHelper helper) {
        Shelf shelf = new Shelf();
        shelf.typing = true;
        shelf.touch(40.0F, 150.0F).hold(40.0F, 140.0F).hold(40.0F, 120.0F);
        helper.assertTrue(shelf.clicks == 0 && Math.abs(shelf.scrolled - 20.0F) < 0.01F,
                "the list goes along from where the drag began, by " + shelf.scrolled);
        helper.assertTrue(shelf.finger.cursor() == null && shelf.finger.over() == null, "and nothing is hovered meanwhile");
        helper.assertTrue(shelf.typing, "scrolling leaves the text field alone");
        shelf.lift(40.0F, 120.0F).touch(12.0F, 12.0F);
        helper.assertTrue(!shelf.typing, "a tap elsewhere ends the typing");
        helper.succeed();
    }
}
