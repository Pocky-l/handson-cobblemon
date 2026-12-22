package com.pockyl.handson_cobblemon.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.healing.PalmDeal;

/**
 * The Healing Machine with a tracked palm (VR), judged from series of poses at the frame rate of a headset: which ball drops as
 * the palm passes over the tray, what goes by itself and when, and how the balls come back. The tray is Cobblemon's: two rows
 * of three, 0.26 blocks apart, 0.25 between the balls of a row; the heal takes 24 ticks.
 */
@GameTestHolder(HandsOnCobblemon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RealHealingGameTests {
    private static final float FRAME = 20.0F / 72.0F;
    private static final float HEAL = 24.0F;
    private static final float START = 100.0F;
    private static final Vec3[] PLACES = {
            new Vec3(0.13, 0.0, 0.25), new Vec3(-0.13, 0.0, 0.25), new Vec3(0.13, 0.0, 0.0),
            new Vec3(-0.13, 0.0, 0.0), new Vec3(0.13, 0.0, -0.25), new Vec3(-0.13, 0.0, -0.25)};
    private static final Vec3 AWAY = new Vec3(0.3, 0.3, 1.2);

    private RealHealingGameTests() {
    }

    /** Where the palm is at a time in ticks since the heal began; null: not tracked. */
    @FunctionalInterface
    private interface Path {
        Vec3 at(float time);
    }

    private static void go(PalmDeal deal, float from, float to, float frame, Path path) {
        for (float t = from; t <= to; t += frame) {
            deal.feed(path.at(t), START + t);
        }
    }

    private static int gone(PalmDeal deal, float time) {
        int gone = 0;
        for (int i = 0; i < PLACES.length; i++) {
            gone += deal.release(i) <= START + time ? 1 : 0;
        }
        return gone;
    }

    /** From the near end of the tray over its middle to the far end, between these times. */
    private static Path along(float begins, float ends, double height) {
        return t -> new Vec3(0.0, height, 0.7 - 1.2 * Math.clamp((t - begins) / (ends - begins), 0.0F, 1.0F));
    }

    @GameTest(template = "empty")
    public static void aPalmAlongTheTrayLaysEveryBallInItsOrder(GameTestHelper helper) {
        PalmDeal deal = new PalmDeal(PLACES, START);
        go(deal, 0.0F, HEAL, FRAME, along(3.0F, 13.0F, 0.25));
        for (int i = 0; i < PLACES.length; i++) {
            helper.assertTrue(deal.isLaidByHand(i), "Ball " + i + " was not laid by the hand");
        }
        helper.assertTrue(deal.release(0) < deal.release(2) && deal.release(2) < deal.release(4), "The near balls do not go first");
        helper.assertTrue(deal.lastLanding() < START + HEAL, "The last ball lands after the heal: " + (deal.lastLanding() - START));
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aPalmOverOnePlaceLaysThatBallOnly(GameTestHelper helper) {
        PalmDeal deal = new PalmDeal(PLACES, START);
        go(deal, 0.0F, 14.0F, FRAME, t -> new Vec3(-0.2, 0.2, -0.3));
        for (int i = 0; i < PLACES.length; i++) {
            helper.assertTrue(deal.isLaidByHand(i) == (i == 5), "Ball " + i + (i == 5 ? " stayed" : " went"));
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aQuickHandMissesNoPlaceBetweenTwoFrames(GameTestHelper helper) {
        PalmDeal deal = new PalmDeal(PLACES, START);
        go(deal, 0.0F, 12.0F, 2.0F, along(5.0F, 7.0F, 0.3));
        helper.assertTrue(gone(deal, 12.0F) == PLACES.length, "Only " + gone(deal, 12.0F) + " balls went under a quick hand");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ballsLieInThePalmBeforeTheFirstGoes(GameTestHelper helper) {
        PalmDeal deal = new PalmDeal(PLACES, START);
        go(deal, 0.0F, 8.0F, FRAME, t -> Vec3.ZERO);
        helper.assertTrue(gone(deal, PalmDeal.TAKEN_UP - 0.1F) == 0, "A ball left before it was seen in the palm");
        helper.assertTrue(gone(deal, 8.0F) > 0, "No ball left a palm held over the tray");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ballsNotLaidGoByThemselvesWithinTheHeal(GameTestHelper helper) {
        Path[] idle = {t -> AWAY, t -> null, t -> new Vec3(0.0, 0.9, 0.0), t -> t < 6.0F ? AWAY : null};
        for (int path = 0; path < idle.length; path++) {
            PalmDeal deal = new PalmDeal(PLACES, START);
            go(deal, 0.0F, HEAL, FRAME, idle[path]);
            helper.assertTrue(gone(deal, PalmDeal.BY_ITSELF - 0.1F) == 0, "Path " + path + ": a ball did not wait for the hand");
            helper.assertTrue(deal.lastLanding() <= START + HEAL, "Path " + path + ": the last ball lands "
                    + (deal.lastLanding() - START) + " ticks after the start");
            helper.assertFalse(deal.isLaidByHand(0), "Path " + path + ": laid by a hand that was not there");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ballsHopIntoAPalmOverTheTray(GameTestHelper helper) {
        PalmDeal deal = new PalmDeal(PLACES, START);
        go(deal, 0.0F, HEAL, FRAME, along(3.0F, 13.0F, 0.25));
        deal.end(START + HEAL);
        go(deal, HEAL, HEAL + 20.0F, FRAME, t -> new Vec3(0.0, 0.25, 0.0));
        helper.assertTrue(deal.leave(0) < START + HEAL + 1.0F, "The balls let a palm over the tray wait");
        helper.assertTrue(deal.leave(5) > deal.leave(0), "The balls leave the tray all at once");
        helper.assertTrue(deal.inPalm(3, deal.lastCaught() + 1.0F) == 1.0F, "A caught ball does not lie in the palm");
        helper.assertTrue(deal.isOver(deal.lastCaught() + 20.0F), "The balls are never put away");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ballsWaitAMomentThenFlyToAHandElsewhere(GameTestHelper helper) {
        for (Path path : new Path[] {t -> AWAY, t -> null}) {
            PalmDeal deal = new PalmDeal(PLACES, START);
            go(deal, 0.0F, HEAL, FRAME, path);
            deal.end(START + HEAL);
            go(deal, HEAL, HEAL + 20.0F, FRAME, path);
            float leaves = deal.leave(0) - START - HEAL;
            helper.assertTrue(leaves >= PalmDeal.WAITS && leaves < PalmDeal.WAITS + 1.0F, "The balls leave after " + leaves);
            helper.assertTrue(deal.lastCaught() < START + HEAL + 20.0F, "The balls do not come back to a hand elsewhere");
        }
        helper.succeed();
    }

    /** A lagging game hears of the end early: nothing is lost, and what never left stays where it is. */
    @GameTest(template = "empty")
    public static void aHealThatEndsEarlyLeavesTheBallsInThePalm(GameTestHelper helper) {
        PalmDeal deal = new PalmDeal(PLACES, START);
        go(deal, 0.0F, 6.0F, FRAME, t -> t < 3.0F ? AWAY : new Vec3(0.13, 0.2, 0.3));
        deal.end(START + 6.0F);
        go(deal, 6.0F, 26.0F, FRAME, t -> AWAY);
        helper.assertTrue(deal.inPalm(5, START + 6.5F) == 1.0F, "A ball that never left the palm is gone");
        helper.assertTrue(deal.leave(0) <= START + 6.0F + PalmDeal.WAITS + 1.0F, "The ball laid stays on the tray");
        helper.assertTrue(deal.lastCaught() < START + 26.0F, "Not every ball is back");
        helper.succeed();
    }
}
