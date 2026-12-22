package com.pockyl.handson_cobblemon.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.station.PotReach;
import com.pockyl.handson_cobblemon.station.PotStir;

/**
 * The campfire pot by tracked hands (VR), in plain numbers: the soup goes round the way the ladle does and comes to rest, and where
 * the lid and a hand count as over the pot. What a dipped vessel pays is in {@link StationGameTests}.
 */
@GameTestHolder(HandsOnCobblemon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VrPotGameTests {
    private static final float FRAME = 1.0F / 72.0F;

    private VrPotGameTests() {
    }

    /** Rounds of the ladle's foot, 2 px off the middle, for so many seconds; {@code turn} radians a second. */
    private static void rounds(PotStir stir, float turn, float seconds, boolean inSoup) {
        for (float t = 0.0F; t < seconds; t += FRAME) {
            stir.feed(2.0F * (float) Math.cos(t * turn), 2.0F * (float) Math.sin(t * turn), inSoup, FRAME);
        }
    }

    @GameTest(template = "empty")
    public static void theSoupGoesRoundWithTheLadle(GameTestHelper helper) {
        PotStir stir = new PotStir();
        helper.assertTrue(stir.current() == 0.0F, "an untouched soup turns");
        rounds(stir, 4.0F, 2.0F, true);
        float with = stir.current();
        helper.assertTrue(with > 0.5F, "stirred from +x to +z it turns " + with);
        rounds(stir, -4.0F, 3.0F, true);
        helper.assertTrue(stir.current() < -0.5F, "stirred the other way it turns " + stir.current());
        stir.feed(0.0F, 0.0F, false, FRAME);
        rounds(stir, 0.0F, 12.0F, false);
        helper.assertTrue(stir.current() == 0.0F, "left alone it still turns " + stir.current());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aLadleOutOfTheSoupOrAtRestStirsNothing(GameTestHelper helper) {
        PotStir stir = new PotStir();
        rounds(stir, 4.0F, 2.0F, false);
        helper.assertTrue(stir.current() == 0.0F, "a ladle in the air stirs");
        // Put in far from where it was in the air: no stroke through the soup.
        helper.assertTrue(stir.feed(-3.0F, 3.0F, true, FRAME) == 0.0F, "the way through the air counted");
        for (int i = 0; i < 144; i++) {
            stir.feed(-3.0F + (i % 2) * 0.004F, 3.0F, true, FRAME);
        }
        helper.assertTrue(stir.current() == 0.0F, "a trembling hand stirs " + stir.current());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theLidGoesOnOnlyOverThePot(GameTestHelper helper) {
        helper.assertTrue(PotReach.putsLidOn(8.0F, 12.5F, 8.0F) && PotReach.putsLidOn(12.0F, 18.0F, 5.0F), "over the pot it goes on");
        // Its stand behind the pot, the campfire's side, high in the air, under the pot.
        helper.assertFalse(PotReach.putsLidOn(8.0F, 12.0F, 14.5F) || PotReach.putsLidOn(-2.0F, 12.0F, 8.0F)
                || PotReach.putsLidOn(8.0F, 30.0F, 8.0F) || PotReach.putsLidOn(8.0F, 2.0F, 8.0F), "beside the pot it goes on");
        float surface = 11.0F;
        helper.assertTrue(PotReach.inSoup(8.0F, 10.0F, 6.0F, surface) && PotReach.inSoup(8.0F, 6.0F, 8.0F, surface), "a hand in the soup");
        helper.assertFalse(PotReach.inSoup(8.0F, 14.5F, 8.0F, surface) || PotReach.inSoup(1.0F, 10.0F, 8.0F, surface), "a hand off the soup");
        helper.assertTrue(PotReach.overPot(8.0F, 20.0F, 8.0F) && !PotReach.overPot(8.0F, 20.0F, 16.0F), "over the pot");
        helper.succeed();
    }
}
