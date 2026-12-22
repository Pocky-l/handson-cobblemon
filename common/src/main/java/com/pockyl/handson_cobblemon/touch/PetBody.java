package com.pockyl.handson_cobblemon.touch;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The petting player's body with the arm at its real length: the player turns to the Pokemon, settles into a stance by
 * the spot's height and bends at the hips until the palm lies on the spot, as far as brings the shoulder nearest to it:
 * all the way down to a low one, only a little towards one as high as the shoulder (a Pokemon on higher ground). Nothing
 * grows or shrinks: when no bend and no step brings the hand there, the Pokemon is out of reach and has to be closer.
 */
public final class PetBody {
    /** The player model at scale 1, in blocks: hips above the feet, shoulder pivot and neck above the hips. */
    static final double HIP = 12.0 / 16.0;
    static final double HIP_TO_SHOULDER = 10.0 / 16.0;
    static final double HIP_TO_NECK = 12.0 / 16.0;
    static final double SHOULDER_SIDE = 5.0 / 16.0;
    /** The palm: the middle of the hand on the arm's inner face, from the arm's pivot (blocks at scale 1). */
    public static final float PALM_SIDE = 1.0F / 16.0F;
    public static final float PALM_DOWN = 8.0F / 16.0F;
    static final double ARM = Math.sqrt(PALM_SIDE * PALM_SIDE + PALM_DOWN * PALM_DOWN);
    /** The deepest bend forward and the most the player leans back from something right at the chest (radians). */
    static final float MAX_LEAN = 0.9F;
    private static final float MAX_LEAN_BACK = 0.25F;
    /**
     * The model drawn, standing or reaching up, steps up rather than bows: it takes the least of these bends (radians)
     * that a step reaches with, so it stands nearly upright and its head stays out of the Pokemon's; a deep bow with the
     * legs apart looks strange from the side. Only a spot no such step reaches gets the deeper bend.
     */
    private static final float[] COMFORT_LEANS = {0.1F, 0.2F, 0.35F};
    /** A palm this much past the arm's end still lies on the Pokemon: fur and rounded shapes. */
    private static final double SLACK = 0.04;
    /**
     * How far short of the spot the arm may be (blocks at scale 1): for a hand that starts, as the last resort, and for
     * one already on the Pokemon. The second is much the wider, so a head that nods or turns at the arm's end does not
     * end what has just begun.
     */
    public static final double STARTS_SHORT = 0.08;
    public static final double KEEPS_SHORT = 0.2;
    /** The body faces the Pokemon at most this far from where it stood (degrees); beyond, it is behind the player. */
    private static final float MAX_TURN = 80.0F;
    /** A spot this near the player (blocks, level) is at the shoulder whichever way the player faces: a long head over it. */
    private static final double AT_SHOULDER = 0.35;
    /**
     * Sitting: the legs come forward flat on the ground (pixels, radians) and the hips go down until the thighs lie on
     * it, the bottom two pixels above the ground. The legs come forward first and the hips follow, so the rigid legs
     * never go into the ground on the way.
     */
    static final float SIT_DROP = 10.0F;
    static final float SIT_LEG = -Mth.HALF_PI;
    private static final float LEGS_FIRST = 0.65F;
    /** A spot on a head no higher than this above the feet is a small Pokemon at the feet: the player sits down. */
    private static final double SIT_HEIGHT = 0.7;
    /**
     * Sitting down, the player shifts its seat forward until the spot is this far ahead of the hips, by at most this
     * much (blocks at scale 1): the Pokemon sits between the legs instead of beyond the feet, where the player's box
     * would not let it come. Only the model moves; the player stays where it stands.
     */
    private static final double SIT_FLAT = 0.6;
    private static final double MAX_SCOOT = 0.4;
    /** Reaching up: the heels rise this much (blocks at scale 1) for a spot this far above the resting shoulder. */
    static final double TIPTOE = 1.5 / 16.0;
    private static final double TIPTOE_SPAN = 0.4;
    /**
     * Standing or reaching up, a spot the slight bend does not reach is reached with a step: the whole model goes forward
     * this much at most (blocks at scale 1), the legs apart in an easy stride of at most {@link #STRIDE} each, the hips
     * only as much lower as that stride takes. Only the model moves: the player, its box and its view stay.
     */
    private static final double MAX_STEP = 0.45;
    /**
     * Only for the model drawn (never for whether the arm reaches): it may step up to this much (blocks at scale 1), so
     * it stands nearly upright, but its hips stay at least {@link #POSE_GAP} from the spot, out of the Pokemon.
     */
    private static final double POSE_STEP = 0.9;
    private static final double POSE_GAP = 0.5;
    static final float STRIDE = 0.3F;
    private static final double LEG_LENGTH = 12.0 / 16.0;
    /** Lengths of the step tried from the shortest up, and how finely the deepest bend is compared with a lesser one. */
    private static final int STEPS_TRIED = 9;
    private static final float BEND_STEP = 0.02F;

    /** How the player settles to pet: sits by a small one, steps up and bows to a middle one, reaches up to a big one. */
    enum Stance {
        SIT, KNEEL, REACH
    }

    final Stance stance;
    /** The body's own yaw (degrees) and what is added to it, so it faces the Pokemon. */
    final float baseYaw;
    final float turn;
    /** Forward bend at the hips (radians, negative leans back). */
    final float lean;
    /**
     * How far the hips sank (blocks), how far the heels rose (blocks) and how far forward the model moved (blocks): the
     * seat sliding in, or the step.
     */
    final double drop;
    final double rise;
    final double scoot;
    final Vec3 shoulder;
    final Vec3 forward;
    final Vec3 right;
    /** The palm can lie on the spot without the arm growing. */
    final boolean reached;
    /** How much farther than the arm the spot still is, 0 when reached (blocks). */
    final double shortBy;

    private PetBody(Stance stance, float baseYaw, float turn, float lean, double drop, double rise, double scoot,
                    Vec3 shoulder, Vec3 forward, Vec3 right, double shortBy) {
        this.stance = stance;
        this.baseYaw = baseYaw;
        this.turn = turn;
        this.lean = lean;
        this.drop = drop;
        this.rise = rise;
        this.scoot = scoot;
        this.shoulder = shoulder;
        this.forward = forward;
        this.right = right;
        this.shortBy = shortBy;
        this.reached = shortBy <= 0.0;
    }

    /**
     * The stance for a spot: sitting by a small Pokemon's head at the feet, reaching up to a spot above the shoulder or to
     * a big one's side at chest height (both hands on it), else stepping up and bowing a little (KNEEL).
     */
    static Stance stance(Vec3 feet, double scale, Vec3 spot, boolean onHead) {
        double height = spot.y - feet.y;
        if (onHead && height <= SIT_HEIGHT * scale) {
            return Stance.SIT;
        }
        if (height >= (HIP + HIP_TO_SHOULDER) * scale - 0.05 || !onHead && height >= HIP * scale) {
            return Stance.REACH;
        }
        return Stance.KNEEL;
    }

    /**
     * How far short of a head at {@code spot} the arm is (blocks, 0 when it reaches) for a player of this scale who stands
     * at {@code feet} facing it, in the stance the player takes for it.
     */
    public static double shortOf(Vec3 feet, double scale, Vec3 spot) {
        float facing = (float) (Mth.atan2(feet.x - spot.x, spot.z - feet.z) * Mth.RAD_TO_DEG);
        return solve(feet, facing, scale, spot, true, stance(feet, scale, spot, true), 1.0F).shortBy;
    }

    /** The body that puts the palm of the given arm on {@code target} in the middle stance, or as near as it gets. */
    static PetBody solve(Entity actor, float partialTick, Vec3 target, boolean rightArm) {
        return solve(actor, partialTick, target, rightArm, Stance.KNEEL, 1.0F);
    }

    /** The same in the given stance, settled into by {@code settled} (0 to 1). */
    static PetBody solve(Entity actor, float partialTick, Vec3 target, boolean rightArm, Stance stance, float settled) {
        return solve(actor, partialTick, target, rightArm, stance, settled, false);
    }

    /**
     * The body as the model is drawn: the same reach, but a longer step where it saves a deep bow ({@link #POSE_STEP}).
     * Whether the arm reaches is never asked of it.
     */
    static PetBody pose(Entity actor, float partialTick, Vec3 target, boolean rightArm, Stance stance, float settled) {
        return solve(actor, partialTick, target, rightArm, stance, settled, true);
    }

    private static PetBody solve(Entity actor, float partialTick, Vec3 target, boolean rightArm, Stance stance,
                                 float settled, boolean posed) {
        double scale = actor instanceof LivingEntity living ? living.getScale() : 1.0;
        float bodyYaw = actor instanceof LivingEntity living ? Mth.rotLerp(partialTick, living.yBodyRotO, living.yBodyRot)
                : actor.getViewYRot(partialTick);
        return solve(actor.getPosition(partialTick), bodyYaw, scale, target, rightArm, stance, settled, posed);
    }

    /** The same for a player standing at {@code feet} with its body facing {@code bodyYaw} (degrees). */
    static PetBody solve(Vec3 feet, float bodyYaw, double scale, Vec3 target, boolean rightArm, Stance stance,
                         float settled) {
        return solve(feet, bodyYaw, scale, target, rightArm, stance, settled, false);
    }

    private static PetBody solve(Vec3 feet, float bodyYaw, double scale, Vec3 target, boolean rightArm, Stance stance,
                                 float settled, boolean posed) {
        double side = rightArm ? 1.0 : -1.0;
        double dx = target.x - feet.x;
        double dz = target.z - feet.z;
        double flat = Math.sqrt(dx * dx + dz * dz);
        // Facing the spot puts it before the chest; turning a little further puts it before the reaching shoulder.
        float towards = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        float shoulderAngle = flat > 1.0E-3 ? (float) (Math.asin(Mth.clamp(SHOULDER_SIDE * scale * 0.5 / flat, 0.0, 1.0))
                * Mth.RAD_TO_DEG) : 0.0F;
        float wanted = Mth.wrapDegrees(towards - (float) side * shoulderAngle - bodyYaw);
        float turn = Mth.clamp(wanted, -MAX_TURN, MAX_TURN);
        float yaw = (bodyYaw + turn) * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
        Vec3 right = new Vec3(-Mth.cos(yaw), 0.0, -Mth.sin(yaw));

        double scoot = 0.0;
        if (stance == Stance.SIT) {
            scoot = Mth.clamp(flat - SIT_FLAT * scale, 0.0, MAX_SCOOT * scale) * settled;
            feet = feet.add(forward.scale(scoot));
        }
        double restShoulder = (HIP + HIP_TO_SHOULDER) * scale;
        double below = feet.y + restShoulder - target.y;
        double seated = stance == Stance.SIT ? sitDrop(settled) / 16.0 * scale : 0.0;
        double rise = stance == Stance.REACH
                ? TIPTOE * scale * settled * Mth.clamp(-below / (TIPTOE_SPAN * scale), 0.0, 1.0) : 0.0;
        double arm = ARM * scale;
        Shape shape = new Shape(feet, forward, right, side, scale, seated, rise);
        double reach = arm + SLACK * scale;
        // The model drawn stands as upright as a step lets it, bowing deeper only where no step reaches; the reach is
        // asked with the least step and any bend, as it always was (a Pokemon still coming is waited for by that step:
        // Petting.EASY_STEP).
        float upright = posed ? COMFORT_LEANS[0] / MAX_LEAN : 1.0F;
        if (stance != Stance.SIT && nearest(shape, target, upright) > reach) {
            double longest = MAX_STEP * scale;
            double step = -1.0;
            if (posed) {
                longest = Math.max(longest, Math.min(POSE_STEP * scale, flat - POSE_GAP * scale));
                for (float lean : COMFORT_LEANS) {
                    float most = lean / MAX_LEAN;
                    if (nearest(shape, target, most) <= reach) {
                        step = 0.0;
                        break;
                    }
                    step = step(feet, forward, right, side, scale, target, reach, most, longest);
                    if (step >= 0.0) {
                        break;
                    }
                }
            }
            if (step < 0.0) {
                step = Math.max(0.0, step(feet, forward, right, side, scale, target, reach, 1.0F, longest));
            }
            step *= settled;
            if (step > 0.0) {
                scoot = step;
                rise = 0.0;
                shape = stepped(feet, forward, right, side, scale, step);
            }
        }

        float t;
        float best = bestBend(shape, target);
        double atRest = shape.at(0.0F).distanceTo(target);
        if (atRest <= arm) {
            // Something right at the chest: lean back until the arm fits, as far as a lean back goes.
            t = shape.at(-1.0F).distanceTo(target) <= arm ? -1.0F : bisect(shape, target, arm, -1.0F, 0.0F);
        } else if (shape.at(best).distanceTo(target) > arm) {
            t = best;
        } else {
            t = bisect(shape, target, arm, 0.0F, best);
        }
        Vec3 shoulder = shape.at(t);
        double shortBy = Math.max(0.0, shoulder.distanceTo(target) - arm - SLACK * scale);
        if (Math.abs(wanted) > MAX_TURN && flat > AT_SHOULDER * scale) {
            shortBy = Math.max(shortBy, 1.0);
        }
        return new PetBody(stance, bodyYaw, turn, shape.lean(t), shape.drop(t), rise, scoot, shoulder, forward, right,
                shortBy);
    }

    /** The shoulder pivot for a body facing {@code yaw} (degrees), bent by {@code lean} with the hips {@code drop} lower. */
    static Vec3 shoulder(Vec3 feet, float yaw, float lean, double drop, double rise, boolean rightArm, double scale) {
        float rad = yaw * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(rad), 0.0, Mth.cos(rad));
        Vec3 right = new Vec3(-Mth.cos(rad), 0.0, -Mth.sin(rad));
        return new Shape(feet, forward, right, rightArm ? 1.0 : -1.0, scale, 0.0, rise).with(lean, drop);
    }

    /** How far forward the legs have come while sitting down, as the leg's pitch (radians, 0 hanging down). */
    static float sitLeg(float settled) {
        return SIT_LEG * PetGesture.smootherstep(settled / LEGS_FIRST);
    }

    /** How far the hips have gone down while sitting down (pixels): never so far that a leg's edge goes into the ground. */
    static float sitDrop(float settled) {
        float leg = Math.abs(sitLeg(settled));
        float lowest = 12.0F * Mth.cos(leg) + 2.0F * Mth.sin(leg);
        return Math.max(0.0F, Math.min(SIT_DROP * settled, 12.0F - lowest));
    }

    /**
     * The least step (blocks) with which a bend of at most {@code most} (0 to 1) reaches the spot. When none does: -1 for a
     * limited bend, else the step that comes nearest.
     */
    private static double step(Vec3 feet, Vec3 forward, Vec3 right, double side, double scale, Vec3 target, double reach,
                               float most, double longest) {
        double under = 0.0;
        double nearestStep = 0.0;
        double nearest = Double.MAX_VALUE;
        for (int i = 1; i <= STEPS_TRIED; i++) {
            double step = longest * i / STEPS_TRIED;
            double distance = nearest(stepped(feet, forward, right, side, scale, step), target, most);
            if (distance <= reach) {
                double enough = step;
                for (int j = 0; j < 9; j++) {
                    double mid = (under + enough) * 0.5;
                    if (nearest(stepped(feet, forward, right, side, scale, mid), target, most) > reach) {
                        under = mid;
                    } else {
                        enough = mid;
                    }
                }
                return enough;
            }
            under = step;
            if (distance < nearest) {
                nearest = distance;
                nearestStep = step;
            }
        }
        return most < 1.0F ? -1.0 : nearestStep;
    }

    /** The bend (0 to 1) that brings the shoulder nearest the spot: the deepest for a low one, less for one as high. */
    private static float bestBend(Shape shape, Vec3 target) {
        float low = 0.0F;
        float high = 1.0F;
        if (shape.at(1.0F).distanceToSqr(target) <= shape.at(1.0F - BEND_STEP).distanceToSqr(target)) {
            return 1.0F;
        }
        for (int i = 0; i < 16; i++) {
            float a = low + (high - low) / 3.0F;
            float b = high - (high - low) / 3.0F;
            if (shape.at(a).distanceToSqr(target) <= shape.at(b).distanceToSqr(target)) {
                high = b;
            } else {
                low = a;
            }
        }
        return (low + high) * 0.5F;
    }

    /** How near the shoulder gets to the spot with the best bend of at most {@code most} (0 to 1; blocks). */
    private static double nearest(Shape shape, Vec3 target, float most) {
        return shape.at(Math.min(bestBend(shape, target), most)).distanceTo(target);
    }

    private static Shape stepped(Vec3 feet, Vec3 forward, Vec3 right, double side, double scale, double step) {
        return new Shape(feet.add(forward.scale(step)), forward, right, side, scale, stepDrop(step, scale), 0.0);
    }

    /** How far apart each leg is in a step of {@code step} blocks (radians): up to {@link #STRIDE} for the longest. */
    static float stride(double step, double scale) {
        return STRIDE * (float) Mth.clamp(step / (MAX_STEP * scale), 0.0, 1.0);
    }

    /** How far the hips go down in the stride of a step of {@code step} blocks (blocks). */
    static double stepDrop(double step, double scale) {
        return LEG_LENGTH * scale * (1.0 - Mth.cos(stride(step, scale)));
    }

    /** Finds the bend at which the shoulder is one arm from the spot; the distance falls from {@code from} to {@code to}. */
    private static float bisect(Shape shape, Vec3 target, double arm, float from, float to) {
        float near = to;
        float far = from;
        for (int i = 0; i < 14; i++) {
            float mid = (near + far) * 0.5F;
            if (shape.at(mid).distanceTo(target) > arm) {
                far = mid;
            } else {
                near = mid;
            }
        }
        return near;
    }

    /**
     * One family of bends: 0 upright, 1 the deepest bend, -1 the most lean back; the hips sit {@code seated} lower and the
     * heels rise {@code rise}.
     */
    private record Shape(Vec3 feet, Vec3 forward, Vec3 right, double side, double scale, double seated, double rise) {
        float lean(float t) {
            return t >= 0.0F ? t * MAX_LEAN : t * MAX_LEAN_BACK;
        }

        double drop(float t) {
            return seated;
        }

        Vec3 at(float t) {
            return with(lean(t), drop(t));
        }

        Vec3 with(float lean, double drop) {
            double reach = HIP_TO_SHOULDER * scale;
            return feet.add(0.0, HIP * scale - drop + rise + reach * Mth.cos(lean), 0.0)
                    .add(forward.scale(reach * Mth.sin(lean)))
                    .add(right.scale(side * SHOULDER_SIDE * scale));
        }
    }
}
