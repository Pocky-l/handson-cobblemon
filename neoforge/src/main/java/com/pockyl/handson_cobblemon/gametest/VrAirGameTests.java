package com.pockyl.handson_cobblemon.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.client.vr.VrAir;
import com.pockyl.handson_cobblemon.client.vr.VrGlass;
import com.pockyl.handson_cobblemon.client.vr.VrGrip;
import com.pockyl.handson_cobblemon.client.vr.VrWorker;
import com.pockyl.handson_cobblemon.station.PcApproach;

/** The Pokedex hanging in the air for tracked hands (VR), who works its display, and the PC that starts for one who steps up to it. */
@GameTestHolder(HandsOnCobblemon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VrAirGameTests {
    private static final Vec3 EYES = new Vec3(100.5, 65.6, -40.25);
    private static final Vec3 UP = new Vec3(0.0, 1.0, 0.0);

    private VrAirGameTests() {
    }

    /** Wherever the player looks it comes up before them on their level, square to the eyes, its top edge up. */
    @GameTest(template = "empty")
    public static void pokedexComesUpFacingTheEyes(GameTestHelper helper) {
        for (int turn = 0; turn < 360; turn += 30) {
            for (float pitch : new float[] {-80.0F, -30.0F, 0.0F, 45.0F, 90.0F}) {
                Quaternionf head = new Quaternionf().rotateY((float) Math.toRadians(turn)).rotateX((float) Math.toRadians(pitch));
                Vec3 forward = new Vec3(head.transform(new Vector3f(0.0F, 0.0F, -1.0F)));
                Vec3 level = VrAir.level(forward, new Vec3(head.transform(new Vector3f(0.0F, 1.0F, 0.0F))));
                Vec3 straight = new Vec3(new Quaternionf().rotateY((float) Math.toRadians(turn)).transform(new Vector3f(0.0F, 0.0F, -1.0F)));
                helper.assertTrue(level.distanceTo(straight) < 1.0E-3, "ahead at " + turn + "/" + pitch + ": " + level);
                Vec3 place = VrAir.before(EYES, level, 1.0F);
                VrAir air = new VrAir();
                air.hang(place, VrAir.facing(place, EYES, level), 1.0F);
                Matrix4f device = air.matrix();
                Vec3 face = new Vec3(device.transformDirection(new Vector3f(0.0F, 1.0F, 0.0F)).normalize());
                helper.assertTrue(face.distanceTo(EYES.subtract(place).normalize()) < 1.0E-3, "its face looks at the eyes");
                helper.assertTrue(device.transformDirection(new Vector3f(0.0F, 0.0F, -1.0F)).normalize().y > 0.9F, "its top edge is up");
                Vec3 across = new Vec3(device.transformDirection(new Vector3f(1.0F, 0.0F, 0.0F)).normalize());
                helper.assertTrue(across.distanceTo(level.cross(UP)) < 1.0E-3, "its right side is at the right hand");
            }
        }
        Vec3 place = VrAir.before(EYES, new Vec3(0.0, 0.0, -1.0), 1.0F);
        helper.assertTrue(VrAir.nearer(EYES, place, 9.0, 1.0F) == place, "nothing in the way");
        helper.assertTrue(VrAir.nearer(EYES, place, 0.5, 1.0F).distanceTo(EYES) < 0.4, "before a wall");
        helper.assertTrue(VrAir.nearer(EYES, place, 0.1, 1.0F).distanceTo(EYES) > 0.3, "never in the face");
        helper.succeed();
    }

    /** Taken anywhere it does not jump, goes rigidly with the hand and stays where it is let go. */
    @GameTest(template = "empty")
    public static void pokedexCarriedRigidly(GameTestHelper helper) {
        for (float scale : new float[] {0.5F, 1.0F, 3.0F}) {
            VrAir air = hung();
            VrAir.Hand hand = new VrAir.Hand(air.at().add(0.2, -0.15, 0.1), new Quaternionf().rotationXYZ(0.3F, 0.8F, -0.2F));
            Matrix4f before = air.matrix();
            Vec3 at = air.at();
            air.take(0, hand, null, scale);
            air.carry(hand, null, scale);
            helper.assertTrue(air.at().distanceTo(at) < 1.0E-4 && air.matrix().equals(before, 1.0E-4F), "taken, it does not jump");
            Quaternionf turned = new Quaternionf().rotationXYZ(-0.9F, 0.1F, 1.2F);
            VrAir.Hand moved = new VrAir.Hand(hand.at().add(1.0, 0.4, -2.0), turned);
            air.carry(moved, null, scale);
            Vector3f was = new Quaternionf(hand.turn()).conjugate().transform(at.subtract(hand.at()).toVector3f());
            Vector3f is = new Quaternionf(turned).conjugate().transform(air.at().subtract(moved.at()).toVector3f());
            helper.assertTrue(was.distance(is) < 1.0E-4F, "it is where the hand took it");
            helper.assertTrue(air.isHeldBy(0) && !air.isHeldBy(1), "in that hand");
            air.carry(null, null, scale);
            Vec3 left = air.at();
            air.letGo(0, null, scale);
            air.carry(hand, hand, scale);
            helper.assertTrue(!air.isHeld() && air.at().equals(left), "let go, it stays");
        }
        helper.succeed();
    }

    /** Stepping about leaves it there; walking off gives it up, but never out of a hand. */
    @GameTest(template = "empty")
    public static void pokedexLeftBehind(GameTestHelper helper) {
        VrAir air = hung();
        for (double back = 0.0; back <= 4.0; back += 0.5) {
            helper.assertTrue(!air.isLeftBehind(EYES.add(0.0, 0.0, back), 1.0F), "a few steps, " + back);
        }
        Vec3 far = EYES.add(0.0, 0.0, VrAir.LEFT_BEHIND + 0.1);
        helper.assertTrue(air.isLeftBehind(far, 1.0F) && air.isLeftBehind(far, 0.2F), "walked off");
        helper.assertTrue(!air.isLeftBehind(far, 2.0F), "for one twice as big it is near still");
        VrAir.Hand hand = at(air, 0.9F, 0.6F);
        air.take(1, hand, null, 1.0F);
        helper.assertTrue(!air.isLeftBehind(far, 1.0F), "in a hand it is never left");
        air.letGo(1, null, 1.0F);
        helper.assertTrue(air.isLeftBehind(far, 1.0F), "let go there it is");
        helper.succeed();
    }

    /** The second hand sizes it; as the first lets go, the second has it, without a jump: handed over. */
    @GameTest(template = "empty")
    public static void pokedexHandedOverAndSized(GameTestHelper helper) {
        VrAir air = hung();
        VrAir.Hand main = at(air, 0.95F, 0.6F);
        VrAir.Hand off = at(air, 0.05F, 0.6F);
        air.take(0, main, off, 1.0F);
        air.take(1, off, main, 1.0F);
        helper.assertTrue(air.isInBothHands() && air.isHeldBy(0) && air.isHeldBy(1), "both have it");
        Vec3 before = air.at();
        air.carry(main, off, 1.0F);
        helper.assertTrue(air.at().distanceTo(before) < 1.0E-3 && Math.abs(air.size() - 1.0F) < 1.0E-3F, "nothing moved: " + air.size());
        Vec3 apart = off.at().subtract(main.at());
        VrAir.Hand further = new VrAir.Hand(main.at().add(apart.scale(1.3)), off.turn());
        air.carry(main, further, 1.0F);
        helper.assertTrue(Math.abs(air.size() - 1.3F) < 0.02F, "pulled bigger: " + air.size());
        Vec3 held = air.at();
        Matrix4f pose = air.matrix();
        air.letGo(0, further, 1.0F);
        air.carry(main, further, 1.0F);
        helper.assertTrue(air.isHeldBy(1) && !air.isHeldBy(0), "the other hand has it");
        helper.assertTrue(air.at().distanceTo(held) < 1.0E-3 && air.matrix().equals(pose, 1.0E-3F), "without a jump");
        // Hands at one place cannot size it: it goes over.
        VrAir.Hand close = new VrAir.Hand(further.at().add(0.02, 0.0, 0.0), new Quaternionf());
        air.take(0, close, further, 1.0F);
        helper.assertTrue(air.isHeldBy(0) && !air.isInBothHands(), "too near for both, it changes hands");
        air.letGo(1, close, 1.0F);
        helper.assertTrue(air.isHeldBy(0), "the first one's letting go is nothing any more");
        helper.succeed();
    }

    /** A line at any point of the bent displays from any side before them meets that very point. */
    @GameTest(template = "empty")
    public static void beamMeetsTheBentDisplays(GameTestHelper helper) {
        float wide = VrGrip.WIDTH;
        for (int i = 1; i < 20; i++) {
            for (int j = 1; j < 10; j++) {
                float across = VrGlass.width(wide) * i / 20.0F;
                float down = VrGlass.height(wide) * j / 10.0F;
                Vector3f on = VrGlass.fold(across, down, 0.0F, VrGrip.BEND, wide);
                if (Math.abs(across - VrGlass.width(wide) / 2.0F) < 0.01F) {
                    // At the hinge the bent halves' glass runs into each other: either one may answer.
                    continue;
                }
                Vector3f from = new Vector3f(0.5F, 3.0F, 1.6F);
                Vector3f way = new Vector3f(on).sub(from).normalize().div(wide);
                Vector3f met = VrGlass.meet(from, way, VrGrip.BEND, wide);
                helper.assertTrue(met != null && Math.hypot(met.x - across, met.y - down) < 1.0E-3, "at " + across + "/" + down + ": " + met);
                helper.assertTrue(Math.abs(met.z - from.distance(on) * wide) < 1.0E-3F, "its length in metres: " + met.z);
                helper.assertTrue(VrGlass.meet(from, way.negate(), VrGrip.BEND, wide) == null, "not backwards");
            }
        }
        helper.succeed();
    }

    /** One cursor for two hands: the last to press has it, one that is down keeps it from one that only points. */
    @GameTest(template = "empty")
    public static void lastHandToPressWorksTheDisplay(GameTestHelper helper) {
        VrWorker worker = new VrWorker();
        helper.assertTrue(settle(worker, "..", "..", "..") == VrWorker.NONE, "nobody");
        helper.assertTrue(settle(worker, ".x", "..", "..") == 1, "the one that is there");
        helper.assertTrue(settle(worker, "xx", ".x", ".x") == 1, "it presses");
        helper.assertTrue(settle(worker, "xx", ".x", "..") == 1, "and keeps it while down");
        helper.assertTrue(settle(worker, "xx", "xx", "x.") == 0, "the other presses: it takes over");
        helper.assertTrue(settle(worker, "xx", "xx", "..") == 0, "and the first one's holding on is nothing");
        helper.assertTrue(settle(worker, "xx", "..", "..") == 0, "both point: the last that pressed");
        helper.assertTrue(settle(worker, ".x", "..", "..") == 1, "it went away");
        helper.assertTrue(settle(worker, "xx", "xx", "xx") == 0, "both at once: the one that did not have it");
        worker.reset();
        helper.assertTrue(settle(worker, "..", "..", "..") == VrWorker.NONE, "reset");
        helper.succeed();
    }

    /** Started by standing before it and looking at it for a moment, not in passing, from behind or with the back to it. */
    @GameTest(template = "empty")
    public static void pcStartsForOneWhoStepsUp(GameTestHelper helper) {
        Vec3 monitor = new Vec3(10.5, 65.5, 10.5);
        Vec3 out = new Vec3(0.0, 0.0, 1.0);
        Vec3 before = monitor.add(0.0, 0.12, 1.3);
        Vec3 at = new Vec3(0.0, 0.0, -1.0);
        helper.assertTrue(PcApproach.sight(before, at, monitor, out, 1.0) > 0.9, "before it");
        helper.assertTrue(PcApproach.sight(before, new Vec3(1.0, 0.0, 0.0), monitor, out, 1.0) == 0.0, "looking past it");
        helper.assertTrue(PcApproach.sight(monitor.add(0.0, 0.1, -1.3), at.reverse(), monitor, out, 1.0) == 0.0, "behind it");
        helper.assertTrue(PcApproach.sight(monitor.add(0.0, 0.1, 2.2), at, monitor, out, 1.0) == 0.0, "too far");
        helper.assertTrue(PcApproach.sight(monitor.add(0.0, 3.0, 1.0), at, monitor, out, 1.0) == 0.0, "a floor above");

        PcApproach approach = new PcApproach();
        helper.assertTrue(starts(approach, 1L, monitor, before, 3.0, true, 40) == 0, "walking by");
        helper.assertTrue(starts(approach, 1L, monitor, before, 0.0, false, 40) == 0, "in a battle");
        int after = starts(approach, 1L, monitor, before, 0.1, true, 40);
        helper.assertTrue(after > 4 && after < 20, "it starts after a moment: " + after);
        helper.assertTrue(starts(approach, 1L, monitor, before, 0.0, true, 100) == 0, "turned off, it stays off");
        Vec3 step = monitor.add(0.0, 0.1, PcApproach.AWAY - 0.1);
        helper.assertTrue(starts(approach, null, null, step, 0.0, true, 5) == 0
                && starts(approach, 1L, monitor, before, 0.0, true, 40) == 0, "a small step back is not away");
        starts(approach, null, null, monitor.add(0.0, 0.1, PcApproach.AWAY + 0.1), 0.0, true, 1);
        helper.assertTrue(starts(approach, 1L, monitor, before, 0.0, true, 40) > 0, "come back to, it starts again");
        helper.assertTrue(starts(approach, 2L, monitor.add(1.0, 0.0, 0.0), before, 0.0, true, 40) > 0, "the next one is its own");
        // Eyes going from one to the other start neither.
        PcApproach torn = new PcApproach();
        for (int i = 0; i < 60; i++) {
            long pc = i / 4 % 2;
            helper.assertTrue(!torn.tick(pc, monitor.add(pc, 0.0, 0.0), before, 0.0, true), "undecided");
        }
        helper.succeed();
    }

    /** The tick it starts in, counted from 1, or 0. */
    private static int starts(PcApproach approach, Long pc, Vec3 monitor, Vec3 eyes, double speed, boolean allowed, int ticks) {
        for (int i = 1; i <= ticks; i++) {
            if (approach.tick(pc, monitor, eyes, speed, allowed)) {
                return i;
            }
        }
        return 0;
    }

    private static int settle(VrWorker worker, String there, String down, String came) {
        return worker.settle(both(there), both(down), both(came));
    }

    private static boolean[] both(String hands) {
        return new boolean[] {hands.charAt(0) == 'x', hands.charAt(1) == 'x'};
    }

    private static VrAir hung() {
        VrAir air = new VrAir();
        Vec3 level = new Vec3(0.0, 0.0, -1.0);
        Vec3 place = VrAir.before(EYES, level, 1.0F);
        air.hang(place, VrAir.facing(place, EYES, level), 1.0F);
        return air;
    }

    /** A hand at a point of the device, across and down its flat face. */
    private static VrAir.Hand at(VrAir air, float across, float down) {
        Vector3f point = air.matrix().transformPosition(new Vector3f(across, 0.0F, down));
        return new VrAir.Hand(air.at().add(new Vec3(point)), new Quaternionf().rotationXYZ(across, down, 0.1F));
    }
}
