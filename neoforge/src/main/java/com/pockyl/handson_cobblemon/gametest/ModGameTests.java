package com.pockyl.handson_cobblemon.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.client.DisplayLayout;
import com.pockyl.handson_cobblemon.client.DisplayRay;
import com.pockyl.handson_cobblemon.client.CursorLean;
import com.pockyl.handson_cobblemon.client.HeldMotion;

/**
 * In-game tests, run headless by {@code gradlew runGameTestServer}. The mod is client-side; these check that it loads on
 * a server without Cobblemon and that a click lands where the held display is seen.
 */
@GameTestHolder(HandsOnCobblemon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ModGameTests {
    private ModGameTests() {
    }

    @GameTest(template = "empty")
    public static void modLoads(GameTestHelper helper) {
        helper.succeed();
    }

    /** A point of a tilted, turned display, seen through a hand-like projection, is found again from where it shows. */
    @GameTest(template = "empty")
    public static void clickLandsOnTheDisplay(GameTestHelper helper) {
        Matrix4f localToClip = new Matrix4f()
                .perspective((float) Math.toRadians(70.0), 16.0F / 9.0F, 0.05F, 100.0F)
                .translate(0.03F, -0.05F, -0.72F)
                .rotateX((float) Math.toRadians(-6.0))
                .rotateY((float) Math.toRadians(4.0));
        float[][] points = {{0.0F, 0.0F}, {0.45F, 0.28F}, {-0.48F, -0.3F}, {0.2F, -0.1F}};
        for (float[] point : points) {
            Vector4f clip = localToClip.transform(new Vector4f(point[0], point[1], 0.0F, 1.0F));
            Vector3f hit = DisplayRay.hit(localToClip, clip.x / clip.w, clip.y / clip.w);
            helper.assertTrue(hit != null, "the ray missed the display");
            helper.assertTrue(Math.abs(hit.x - point[0]) < 1.0E-3F && Math.abs(hit.y - point[1]) < 1.0E-3F,
                    "expected " + point[0] + ", " + point[1] + " but got " + hit.x + ", " + hit.y);
        }
        helper.succeed();
    }

    /**
     * On the device bent as Cobblemon's model is in the hand (each half turned 22.5 degrees, outer edges up), a point of
     * either display is found again on that display from where it shows, so clicks follow the bent faces.
     */
    @GameTest(template = "empty")
    public static void clickFollowsTheBentDisplays(GameTestHelper helper) {
        Matrix4f device = new Matrix4f()
                .perspective((float) Math.toRadians(70.0), 16.0F / 9.0F, 0.05F, 100.0F)
                .translate(0.02F, -0.1F, -0.8F)
                .rotateX((float) Math.toRadians(84.0))
                .scale(0.9F)
                .translate(-0.5F, -1.0F / 16.0F, -0.5F);
        Matrix4f left = half(device, -22.5F);
        Matrix4f right = half(device, 22.5F);
        float[] across = {2.4F, 5.0F, 7.2F, 8.8F, 11.0F, 13.6F};
        float[] down = {4.4F, 8.0F, 11.6F};
        for (float x : across) {
            boolean isLeft = x < DisplayLayout.HINGE;
            for (float z : down) {
                Vector4f clip = (isLeft ? left : right).transform(new Vector4f(x / 16.0F - 0.5F, 0.5F - z / 16.0F, 0.0F, 1.0F));
                Vector2f got = DisplayRay.onDisplays(left, right, clip.x / clip.w, clip.y / clip.w);
                Vector2f expected = DisplayLayout.toScreen(isLeft, x, z);
                assertAt(helper, got, expected.x, expected.y);
            }
        }
        helper.succeed();
    }

    /**
     * The displays' outer edges and the hinge show the blue's edges and its middle line, at the panels' own proportions
     * (the blue's 183 rows in the middle of the display, its outline colour above and below); the frame is no display.
     */
    @GameTest(template = "empty")
    public static void panelsLieOnTheDisplays(GameTestHelper helper) {
        float across = (DisplayLayout.HINGE - DisplayLayout.LEFT_DISPLAY_FROM) / (DisplayLayout.LEFT_PANEL_END - DisplayLayout.BLUE_LEFT);
        float down = (DisplayLayout.DISPLAY_BOTTOM - DisplayLayout.DISPLAY_TOP) / (DisplayLayout.SHOWN_BOTTOM - DisplayLayout.SHOWN_TOP);
        helper.assertTrue(Math.abs(across - down) < 1.0E-5F, "the panels are drawn out of proportion");
        float blueTop = DisplayLayout.DISPLAY_TOP + (DisplayLayout.BLUE_TOP - DisplayLayout.SHOWN_TOP) * down;
        float blueBottom = DisplayLayout.DISPLAY_TOP + (DisplayLayout.BLUE_BOTTOM - DisplayLayout.SHOWN_TOP) * down;
        assertAt(helper, DisplayLayout.toScreen(true, DisplayLayout.LEFT_DISPLAY_FROM, blueTop), 18.0F, 13.0F);
        assertAt(helper, DisplayLayout.toScreen(false, DisplayLayout.RIGHT_DISPLAY_TO, blueBottom), 327.0F, 196.0F);
        assertAt(helper, DisplayLayout.toScreen(true, DisplayLayout.HINGE, 8.0F), 173.0F, 104.5F);
        assertAt(helper, DisplayLayout.toScreen(false, DisplayLayout.HINGE, 8.0F), 172.0F, 104.5F);
        helper.assertTrue(!DisplayLayout.onDisplay(true, 1.5F, 8.0F), "the frame is no display");
        helper.assertTrue(!DisplayLayout.onDisplay(false, 7.9F, 8.0F), "the left half is not the right display");
        helper.succeed();
    }

    /**
     * The way up starts exactly at the hand and ends exactly open: the device's rise past its place and the halves' rebound
     * off the hinge are nothing at both ends, never jump from one frame to the next, and the halves meet the stop moving.
     */
    @GameTest(template = "empty")
    public static void wayUpSettlesWithoutAJump(GameTestHelper helper) {
        helper.assertTrue(HeldMotion.settle(0.0F) == 0.0F && HeldMotion.settle(1.0F) == 0.0F, "the settle does not start or end at rest");
        helper.assertTrue(HeldMotion.hingeRebound(HeldMotion.HINGE_STOP) == 0.0F && HeldMotion.hingeRebound(1.0F) == 0.0F,
                "the rebound does not start at the stop or end at rest");
        helper.assertTrue(HeldMotion.unfold(0.62F, 0.62F) == 0.0F && HeldMotion.unfold(HeldMotion.HINGE_STOP, 0.62F) == 1.0F,
                "the halves do not open from bent to flat");
        float most = 0.0F;
        float least = 0.0F;
        for (int i = 1; i <= 1000; i++) {
            float phase = i / 1000.0F;
            float before = (i - 1) / 1000.0F;
            helper.assertTrue(Math.abs(HeldMotion.settle(phase) - HeldMotion.settle(before)) < 0.02F, "the settle jumps at " + phase);
            helper.assertTrue(Math.abs(HeldMotion.hingeRebound(phase) - HeldMotion.hingeRebound(before)) < 0.05F,
                    "the rebound jumps at " + phase);
            most = Math.max(most, HeldMotion.settle(phase));
            least = Math.min(least, HeldMotion.settle(phase));
        }
        helper.assertTrue(Math.abs(most - 1.0F) < 0.01F, "the settle peaks at " + most);
        helper.assertTrue(least < 0.0F && least > -0.2F, "the dip after the rise is " + least);
        float lastStep = HeldMotion.unfold(HeldMotion.HINGE_STOP, 0.62F) - HeldMotion.unfold(HeldMotion.HINGE_STOP - 0.01F, 0.62F);
        helper.assertTrue(lastStep > 0.02F, "the halves stop before the hinge's stop");
        helper.succeed();
    }

    /** While the player points, the hands' breath and drift slow to a crawl; after, they come back. */
    @GameTest(template = "empty")
    public static void handsHoldStillWhilePointing(GameTestHelper helper) {
        HeldMotion motion = new HeldMotion();
        motion.update(-1.0F, false, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        float free = sway(motion, false);
        sway(motion, true);
        float pointing = sway(motion, true);
        helper.assertTrue(free > 0.0F, "the hands do not move at all");
        helper.assertTrue(pointing < free * 0.12F, "pointing still sways " + pointing + " against " + free);
        sway(motion, false);
        sway(motion, false);
        helper.assertTrue(sway(motion, false) > free * 0.5F, "the hands do not come back to life");
        helper.succeed();
    }

    /** After a turn the device's lag comes back past still once, a little, and is still within a second and a half. */
    @GameTest(template = "empty")
    public static void lagSettlesAfterATurn(GameTestHelper helper) {
        HeldMotion motion = new HeldMotion();
        motion.update(-1.0F, false, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        float past = 0.0F;
        for (int frame = 0; frame < 90; frame++) {
            motion.update(1.0F / 60.0F, false, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
            past = Math.min(past, motion.lagPitch());
        }
        helper.assertTrue(past < -0.05F && past > -0.5F, "the lag overshoots by " + past + " degrees");
        helper.assertTrue(Math.abs(motion.lagPitch()) < 0.03F, "the lag is still " + motion.lagPitch() + " degrees");
        helper.succeed();
    }

    /**
     * A flick of the cursor across the displays tilts the device after it softly, never further than about one move across,
     * and it comes back to rest without swinging past it once the mouse stops; a slow move over the same way leans less.
     */
    @GameTest(template = "empty")
    public static void tiltFollowsTheCursorAndSettles(GameTestHelper helper) {
        CursorLean flick = new CursorLean();
        flick.update(-1.0F, 0.0F, 0.0F, false);
        float most = 0.0F;
        float least = 0.0F;
        float last = 0.0F;
        float step = 0.0F;
        for (int frame = 1; frame <= 240; frame++) {
            float x = Math.min(1.0F, frame / 3.0F);
            flick.update(1.0F / 60.0F, x, 0.0F, false);
            step = Math.max(step, Math.abs(flick.leanX() - last));
            last = flick.leanX();
            most = Math.max(most, last);
            least = Math.min(least, last);
            if (frame == 1) {
                helper.assertTrue(last < 0.01F, "the lean starts with a jolt: " + last);
            }
        }
        helper.assertTrue(most > 0.4F && most < 1.1F, "a flick across leans " + most);
        helper.assertTrue(step < 0.04F, "the lean moves " + step + " in one frame");
        helper.assertTrue(least > -0.02F, "the lean swings back past rest by " + least);
        helper.assertTrue(Math.abs(last) < 0.03F, "the lean is still " + last + " after four seconds");

        CursorLean slow = new CursorLean();
        slow.update(-1.0F, 0.0F, 0.0F, false);
        float slowMost = 0.0F;
        for (int frame = 1; frame <= 120; frame++) {
            slow.update(1.0F / 60.0F, frame / 120.0F, 0.0F, false);
            slowMost = Math.max(slowMost, slow.leanX());
        }
        helper.assertTrue(slowMost > 0.05F && slowMost < most * 0.8F, "a slow move leans " + slowMost + " against " + most);

        CursorLean far = new CursorLean();
        far.update(-1.0F, -1.0F, 0.0F, false);
        float farMost = 0.0F;
        for (int frame = 1; frame <= 60; frame++) {
            far.update(1.0F / 60.0F, Math.min(1.3F, -1.0F + frame), 0.0F, false);
            farMost = Math.max(farMost, far.leanX());
        }
        helper.assertTrue(farMost < 1.1F, "a flick off the displays leans " + farMost);
        helper.succeed();
    }

    /**
     * The tilt goes on through a break: a long frame does not drop it, and when the device is raised again on its way down
     * (the window puts the cursor in its middle) it eases back from where it is instead of jumping.
     */
    @GameTest(template = "empty")
    public static void tiltGoesOnThroughABreak(GameTestHelper helper) {
        CursorLean lean = new CursorLean();
        lean.update(-1.0F, -0.6F, 0.0F, false);
        for (int frame = 1; frame <= 15; frame++) {
            lean.update(1.0F / 60.0F, 0.6F, 0.0F, false);
        }
        float before = lean.leanX();
        lean.update(0.5F, 0.6F, 0.0F, false);
        helper.assertTrue(before > 0.1F && lean.leanX() > before * 0.8F, "a long frame drops the lean from " + before
                + " to " + lean.leanX());
        lean.rebase();
        float last = lean.leanX();
        float step = 0.0F;
        for (int frame = 1; frame <= 120; frame++) {
            lean.update(1.0F / 60.0F, 0.0F, 0.0F, false);
            step = Math.max(step, Math.abs(lean.leanX() - last));
            last = lean.leanX();
        }
        helper.assertTrue(step < 0.04F, "the cursor put in the window's middle jumps the lean by " + step);
        helper.assertTrue(Math.abs(last) < 0.03F, "the lean does not come back to rest after the break: " + last);
        helper.succeed();
    }

    /** While a button is held the lean and the point it tilts about hold; let go, the lean eases back to rest. */
    @GameTest(template = "empty")
    public static void heldButtonHoldsTheLean(GameTestHelper helper) {
        CursorLean lean = new CursorLean();
        lean.update(-1.0F, -0.5F, 0.0F, false);
        for (int frame = 1; frame <= 12; frame++) {
            lean.update(1.0F / 60.0F, 0.5F, 0.4F, false);
        }
        float x = lean.leanX();
        float y = lean.leanY();
        float pivot = lean.pivotX();
        for (int frame = 1; frame <= 30; frame++) {
            lean.update(1.0F / 60.0F, 0.5F + frame * 0.02F, 0.4F - frame * 0.02F, true);
        }
        helper.assertTrue(x > 0.1F && lean.leanX() == x && lean.leanY() == y && lean.pivotX() == pivot,
                "a held button does not hold the lean");
        float last = x;
        float step = 0.0F;
        for (int frame = 1; frame <= 120; frame++) {
            lean.update(1.0F / 60.0F, 1.1F, -0.2F, false);
            step = Math.max(step, Math.abs(lean.leanX() - last));
            last = lean.leanX();
        }
        helper.assertTrue(step < 0.06F, "letting go jumps the lean by " + step);
        helper.assertTrue(Math.abs(last) < 0.03F && Math.abs(lean.leanY()) < 0.03F, "the lean does not come back to rest");
        helper.succeed();
    }

    /** How far the hands' breath and drift move in one second at 60 frames, in summed degrees and blocks. */
    private static float sway(HeldMotion motion, boolean pointing) {
        float moved = 0.0F;
        float rise = motion.rise();
        float lean = motion.lean();
        float roll = motion.roll();
        for (int frame = 0; frame < 60; frame++) {
            motion.update(1.0F / 60.0F, pointing, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
            moved += Math.abs(motion.rise() - rise) * 100.0F + Math.abs(motion.lean() - lean) + Math.abs(motion.roll() - roll);
            rise = motion.rise();
            lean = motion.lean();
            roll = motion.roll();
        }
        return moved;
    }

    /** One half's display plane as the renderer keeps it: turned about the hinge, a hair above the face. */
    private static Matrix4f half(Matrix4f device, float turn) {
        return new Matrix4f(device)
                .translate(0.5F, 0.0F, 0.0F)
                .rotateZ((float) Math.toRadians(turn))
                .translate(-0.5F, 0.0F, 0.0F)
                .translate(0.5F, 1.02F / 16.0F, 0.5F)
                .rotateX((float) Math.toRadians(-90.0));
    }

    private static void assertAt(GameTestHelper helper, Vector2f at, float x, float y) {
        helper.assertTrue(Math.abs(at.x - x) < 0.05F && Math.abs(at.y - y) < 0.05F,
                "expected " + x + ", " + y + " but got " + at.x + ", " + at.y);
    }

    /** Punchy! leaves a hand with a Pokedex to the game: its rule file names every Pokedex, and only items that exist. */
    @GameTest(template = "empty")
    public static void punchyLeavesThePokedexToTheGame(GameTestHelper helper) {
        String path = "/assets/handson_cobblemon/punchy_rules/pokedex.json";
        java.util.Set<String> named = new java.util.HashSet<>();
        try (java.io.InputStream in = ModGameTests.class.getResourceAsStream(path)) {
            com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject()
                    .getAsJsonObject("leave_to_minecraft").getAsJsonArray("items").forEach(item -> named.add(item.getAsString()));
        } catch (java.io.IOException | RuntimeException exception) {
            helper.fail("Punchy's rule " + path + " could not be read: " + exception);
        }
        java.util.Set<String> all = new java.util.HashSet<>();
        for (net.minecraft.world.item.Item item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            if (item instanceof com.cobblemon.mod.common.item.PokedexItem) {
                all.add(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString());
            }
        }
        helper.assertTrue(named.equals(all), "Punchy's rule names every Pokedex: " + named + ", " + all);
        helper.succeed();
    }
}
