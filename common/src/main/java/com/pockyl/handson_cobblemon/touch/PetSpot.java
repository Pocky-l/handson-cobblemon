package com.pockyl.handson_cobblemon.touch;

import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Map;

/**
 * Where the hand goes on a Pokemon: the top of its head, wherever the click landed on it. The head is Cobblemon's own
 * {@code head} locator, or read off the model where it has none ({@link PetCrown}), taken with the head's own turn, so the
 * hand rides the head as it moves, looks round or walks, and the stroke runs over the crown towards the back of the head
 * (never off it into the air, never over the face), as long as the head is big.
 *
 * <p>Only a very big Pokemon ({@link #veryBig}: standing, its head is beyond the arm of a player on the same ground) is
 * stroked on its side, where the player pointed. That is its size, not the moment: neither the view nor a step between
 * the two changes it. The side is taken on the body's rounded shape (the ellipsoid inside its box), not on the box, so the
 * palm lies on the fur instead of in the air. That shape is round about its upright axis, so the side is kept turned
 * towards the player: a Pokemon that turns to the player under the hand does not carry the spot away from it.
 */
final class PetSpot {
    /** The palm lands a hair above the locator: the head locator sits at the top of the skull in Cobblemon's models. */
    private static final double HEAD_LIFT = 0.02;
    /**
     * A standing Pokemon whose head is this much above a standing player's eyes on the same ground is very big: no arm
     * strokes that head from there (blocks at scale 1).
     */
    private static final double OVERHEAD = 0.15;
    private static final double EYES = 1.62;
    /** As near as a player stands before a Pokemon (blocks at scale 1, from its feet to the Pokemon's box). */
    private static final double BEFORE_IT = 0.35;
    /**
     * A body fills its hitbox less than the box suggests: the flank is taken on an ellipsoid this much narrower than the
     * box, so the palm lies on the hide rather than in the air before it (Snorlax's belly sits about this far inside).
     */
    private static final double FLANK_WIDTH = 0.85;
    /**
     * The stroke on a head, in parts of the head's size (crown to face): from a little before the crown to a little more
     * than halfway to the back of the skull. The hand's own half length lies beyond the palm, so the fingertips end at
     * the back of the head, not in the air behind it.
     */
    private static final double HEAD_BEFORE = 0.15;
    private static final double HEAD_STROKE = 0.7;
    /** A head's size (blocks) when the model gives nothing to measure it by, and the bounds of a measured one. */
    private static final double HEAD_MIN = 0.06;
    private static final double HEAD_MAX = 0.4;
    /** The stroke on a flank (blocks). */
    private static final double FLANK_STROKE = 0.16;

    /**
     * The touched surface at one moment: the point, its outward normal, the way a stroke goes, and where along that way
     * the stroke runs (from {@code start}, {@code length} long; blocks).
     */
    record Surface(Vec3 point, Vec3 normal, Vec3 stroke, double start, double length) {
    }

    /**
     * The head as a frame in the world: the crown, which way the top of the head and the back of the
     * head face, the head's size (crown to face) and its block in this frame.
     */
    record Head(Vec3 crown, Vec3 up, Vec3 back, double size, HeadBox box) {
        private Vec3 across() {
            return up.cross(back);
        }

        /** A direction of the world in the head's frame: across it, up, to its back. */
        Vec3 inHead(Vec3 direction) {
            return new Vec3(direction.dot(across()), direction.dot(up), direction.dot(back));
        }

        /** A direction of the head's frame in the world. */
        Vec3 inWorld(Vec3 local) {
            return across().scale(local.x).add(up.scale(local.y)).add(back.scale(local.z));
        }
    }

    /**
     * The fur nearest to a real palm: how far the palm is over it (less than zero inside), the point, which way it faces,
     * where on the head the palm lies from its middle (level, 1 at its side; zero on a flank), the palm's movement over it as a
     * stroke goes (across, off the fur, to the back of the head or down the flank), and the head's size.
     */
    record Fur(boolean onHead, double above, Vec3 at, Vec3 normal, Vec3 side, Vec3 motion, double size) {
    }

    final boolean onHead;
    /** For the flank: the point in a frame turned to the player (x left, z towards the player), fixed when chosen. */
    private final Vec3 sidePoint;
    private final Entity actor;

    private PetSpot(boolean onHead, Vec3 sidePoint, Entity actor) {
        this.onHead = onHead;
        this.sidePoint = sidePoint;
        this.actor = actor;
    }

    /** The head, for every Pokemon but a very big one standing with its head out of reach ({@link #sideAllowed}). */
    static PetSpot head(Entity actor) {
        return new PetSpot(true, Vec3.ZERO, actor);
    }

    /**
     * Whether the head is what the hand goes to: always, except on a very big Pokemon whose head is above the standing
     * player's eyes now. A very big one lying down, or one seen from higher ground, offers its head like any other.
     */
    static boolean headFirst(PokemonEntity pokemon, Entity actor) {
        if (!sideAllowed(pokemon, actor)) {
            return true;
        }
        Vec3 head = head(pokemon, 1.0F);
        return head != null && head.y - actor.getY() <= EYES * scale(actor);
    }

    /** Whether the side may be stroked: on a very big Pokemon only. */
    static boolean sideAllowed(PokemonEntity pokemon, Entity actor) {
        return veryBig(pokemon, scale(actor));
    }

    /**
     * Whether the arm of a player of this scale, standing right before this Pokemon on the same ground, cannot reach its
     * head when it stands: too high up, or too far behind a wide body.
     */
    static boolean veryBig(PokemonEntity pokemon, double scale) {
        double up = pokemon.getBbHeight();
        double ahead = pokemon.getBbWidth() * 0.25;
        PetCrown crown = crown(pokemon);
        MatrixWrapper anchor = crown == null ? null : locator(pokemon, crown.anchor());
        if (anchor != null) {
            double size = anchor.getMatrix().transformDirection(new Vector3f(0.0F, 1.0F, 0.0F)).length();
            up = crown.standing() * size;
            ahead = crown.ahead() * size;
        }
        if (up > (EYES + OVERHEAD) * scale) {
            return true;
        }
        double flat = Math.max(BEFORE_IT * scale + pokemon.getBbWidth() * 0.5 - ahead, BEFORE_IT * scale);
        return PetBody.shortOf(Vec3.ZERO, scale, new Vec3(0.0, up, flat)) > 0.0;
    }

    private static double scale(Entity actor) {
        return actor instanceof LivingEntity living ? living.getScale() : 1.0;
    }

    /** The side of a very big Pokemon, where the player pointed. */
    static PetSpot side(PokemonEntity pokemon, Entity actor, Vec3 eye, Vec3 pointed, float partialTick) {
        Vec3 feet = pokemon.getPosition(partialTick);
        Vec3 onBody = onBody(pokemon, feet, eye, pointed);
        return new PetSpot(false, toBody(onBody.subtract(feet), towards(feet, eye)), actor);
    }

    /** The touched point in the world, before the Pokemon reacts to the touch. */
    Vec3 point(PokemonEntity pokemon, float partialTick) {
        Vec3 feet = pokemon.getPosition(partialTick);
        if (onHead) {
            Vec3 head = head(pokemon, partialTick);
            return head != null ? head : crownWithout(pokemon, feet, partialTick);
        }
        return feet.add(fromBody(sidePoint, towards(feet, actor.getPosition(partialTick))));
    }

    /**
     * The touched surface now, before the Pokemon reacts to the touch. On a head the stroke follows the head's own turn
     * (it looks round, tilts and walks), over the crown towards the back of the skull; on a flank it runs down the side.
     */
    Surface surface(PokemonEntity pokemon, float partialTick) {
        Vec3 feet = pokemon.getPosition(partialTick);
        if (onHead) {
            Head head = headFrame(pokemon, partialTick);
            if (head != null) {
                return new Surface(head.crown, head.up, head.back, -HEAD_BEFORE * head.size, HEAD_STROKE * head.size);
            }
            // A model that tells nothing of its head: the top of the box a quarter forward, stroked towards the tail.
            double size = Mth.clamp(pokemon.getBbWidth() * 0.3, HEAD_MIN, HEAD_MAX);
            return new Surface(crownWithout(pokemon, feet, partialTick), new Vec3(0.0, 1.0, 0.0),
                    fromBody(new Vec3(0.0, 0.0, -1.0), yaw(pokemon, partialTick)), -HEAD_BEFORE * size,
                    HEAD_STROKE * size);
        }
        Vec3 point = feet.add(fromBody(sidePoint, towards(feet, actor.getPosition(partialTick))));
        Vec3 normal = outward(pokemon, partialTick, point);
        Vec3 down = new Vec3(0.0, -1.0, 0.0);
        Vec3 along = down.subtract(normal.scale(down.dot(normal)));
        return new Surface(point, normal, along.lengthSqr() < 1.0E-6 ? down : along.normalize(), 0.0, FLANK_STROKE);
    }

    /** The head's place on a model that tells nothing of it: the top of the box, a quarter of its width forward. */
    private static Vec3 crownWithout(PokemonEntity pokemon, Vec3 feet, float partialTick) {
        Vec3 front = fromBody(new Vec3(0.0, 0.0, pokemon.getBbWidth() * 0.25), yaw(pokemon, partialTick));
        return feet.add(front).add(0.0, pokemon.getBbHeight() + HEAD_LIFT, 0.0);
    }

    /** The touched point for the player standing at {@code actorFeet}: where it is, or a place it may step to. */
    Vec3 pointFrom(PokemonEntity pokemon, float partialTick, Vec3 actorFeet) {
        if (onHead) {
            return point(pokemon, partialTick);
        }
        Vec3 feet = pokemon.getPosition(partialTick);
        return feet.add(fromBody(sidePoint, towards(feet, actorFeet)));
    }

    /** The point of the rounded body in the direction of {@code palm} moved by {@code offset}: where a second hand lies. */
    static Vec3 beside(PokemonEntity pokemon, float partialTick, Vec3 palm, Vec3 offset) {
        Vec3 feet = pokemon.getPosition(partialTick);
        double rx = Math.max(pokemon.getBbWidth() * 0.5 * FLANK_WIDTH, 0.05);
        double ry = Math.max(pokemon.getBbHeight() * 0.5, 0.05);
        Vec3 centre = feet.add(0.0, ry, 0.0);
        Vec3 unit = scaled(palm.add(offset).subtract(centre), rx, ry);
        if (unit.lengthSqr() < 1.0E-9) {
            return palm;
        }
        unit = unit.normalize();
        return centre.add(unit.x * rx, unit.y * ry, unit.z * rx);
    }

    /** The rounded body's outward direction at a point on it. */
    static Vec3 outward(PokemonEntity pokemon, float partialTick, Vec3 point) {
        Vec3 feet = pokemon.getPosition(partialTick);
        double rx = Math.max(pokemon.getBbWidth() * 0.5 * FLANK_WIDTH, 0.05);
        double ry = Math.max(pokemon.getBbHeight() * 0.5, 0.05);
        Vec3 off = point.subtract(feet).subtract(0.0, ry, 0.0);
        Vec3 out = new Vec3(off.x / (rx * rx), off.y / (ry * ry), off.z / (rx * rx));
        return out.lengthSqr() < 1.0E-9 ? new Vec3(0.0, 1.0, 0.0) : out.normalize();
    }

    /**
     * The fur a real palm is at: the head's, and on a very big Pokemon the side's where that is nearer. Before the Pokemon
     * reacts to the hand, so a head that leans under the palm is not taken for a palm that moves.
     *
     * @param motion how fast the palm moves over the Pokemon (blocks a tick)
     */
    static Fur furAt(PokemonEntity pokemon, Entity actor, Vec3 palm, Vec3 motion, float partialTick) {
        Head head = headOrTop(pokemon, partialTick);
        Vec3 local = head.inHead(palm.subtract(head.crown));
        double above = head.box.above(local);
        if (sideAllowed(pokemon, actor)) {
            PetSkin body = body(pokemon, palm, partialTick);
            if (body.over() < above) {
                Vec3 normal = body.normal();
                Vec3 across = new Vec3(-normal.z, 0.0, normal.x);
                across = across.lengthSqr() < 1.0E-6 ? new Vec3(1.0, 0.0, 0.0) : across.normalize();
                return new Fur(false, body.over(), body.at(), normal, Vec3.ZERO,
                        new Vec3(motion.dot(across), motion.dot(normal), motion.dot(across.cross(normal))), HEAD_MAX);
            }
        }
        HeadBox.Fur fur = head.box.under(local);
        Vec3 side = head.inWorld(new Vec3(local.x / head.box.halfWidth(), 0.0,
                (local.z - head.box.behind()) / head.box.halfLength()));
        return new Fur(true, above, head.crown.add(head.inWorld(fur.at())), head.inWorld(fur.normal()),
                new Vec3(side.x, 0.0, side.z), head.inHead(motion), head.size);
    }

    /** The head's block or the rounded body, whichever this place is nearer to. */
    static PetSkin skinNear(PokemonEntity pokemon, Vec3 place, float partialTick) {
        Head head = headOrTop(pokemon, partialTick);
        Vec3 local = head.inHead(place.subtract(head.crown));
        double above = head.box.above(local);
        PetSkin body = body(pokemon, place, partialTick);
        if (body.over() < above) {
            return body;
        }
        HeadBox.Fur fur = head.box.under(local);
        return new PetSkin(above, head.crown.add(head.inWorld(fur.at())), head.inWorld(fur.normal()));
    }

    /** The rounded body under this place: straight out from its middle. */
    private static PetSkin body(PokemonEntity pokemon, Vec3 place, float partialTick) {
        double rx = Math.max(pokemon.getBbWidth() * 0.5 * FLANK_WIDTH, 0.05);
        double ry = Math.max(pokemon.getBbHeight() * 0.5, 0.05);
        Vec3 off = place.subtract(pokemon.getPosition(partialTick)).subtract(0.0, ry, 0.0);
        double out = Math.max(scaled(off, rx, ry).length(), 1.0E-3);
        Vec3 at = place.subtract(off).add(off.scale(1.0 / out));
        return new PetSkin(off.length() * (1.0 - 1.0 / out), at, outward(pokemon, partialTick, at));
    }

    /** The head's frame, or for a model that tells nothing of its head one at the top of the box. */
    private static Head headOrTop(PokemonEntity pokemon, float partialTick) {
        Head head = headFrame(pokemon, partialTick);
        if (head != null) {
            return head;
        }
        double size = Mth.clamp(pokemon.getBbWidth() * 0.3, HEAD_MIN, HEAD_MAX);
        return new Head(crownWithout(pokemon, pokemon.getPosition(partialTick), partialTick), new Vec3(0.0, 1.0, 0.0),
                fromBody(new Vec3(0.0, 0.0, -1.0), yaw(pokemon, partialTick)), size, HeadBox.of(size).scaled(1.0, HEAD_LIFT));
    }

    /** The yaw (degrees) of a frame at {@code from} whose forward points at {@code to}. */
    static float towards(Vec3 from, Vec3 to) {
        return (float) (Mth.atan2(-(to.x - from.x), to.z - from.z) * Mth.RAD_TO_DEG);
    }

    /**
     * The point on the rounded body that the player points at: where the line of sight enters the ellipsoid inside the
     * Pokemon's box, or the ellipsoid's point under the pointed spot when the line passes beside it.
     */
    private static Vec3 onBody(PokemonEntity pokemon, Vec3 feet, Vec3 eye, Vec3 pointed) {
        double rx = Math.max(pokemon.getBbWidth() * 0.5 * FLANK_WIDTH, 0.05);
        double ry = Math.max(pokemon.getBbHeight() * 0.5, 0.05);
        Vec3 centre = feet.add(0.0, ry, 0.0);
        // In the ellipsoid's unit-sphere space the line meets a sphere of radius one.
        Vec3 from = scaled(eye.subtract(centre), rx, ry);
        Vec3 dir = scaled(pointed.subtract(eye), rx, ry);
        double a = dir.lengthSqr();
        double b = 2.0 * from.dot(dir);
        double c = from.lengthSqr() - 1.0;
        double disc = b * b - 4.0 * a * c;
        if (a > 1.0E-9 && disc >= 0.0) {
            double hit = (-b - Math.sqrt(disc)) / (2.0 * a);
            if (hit > 0.0) {
                return eye.add(pointed.subtract(eye).scale(hit));
            }
        }
        Vec3 unit = scaled(pointed.subtract(centre), rx, ry);
        if (unit.lengthSqr() < 1.0E-9) {
            unit = scaled(eye.subtract(centre), rx, ry);
        }
        unit = unit.normalize();
        return centre.add(unit.x * rx, unit.y * ry, unit.z * rx);
    }

    private static Vec3 scaled(Vec3 v, double rx, double ry) {
        return new Vec3(v.x / rx, v.y / ry, v.z / rx);
    }

    /** The crown in the world, following the Pokemon's animation; null for a model that tells nothing of its head. */
    static Vec3 head(PokemonEntity pokemon, float partialTick) {
        PetCrown crown = crown(pokemon);
        MatrixWrapper anchor = crown == null ? null : locator(pokemon, crown.anchor());
        if (anchor == null) {
            return null;
        }
        // The locator's matrix is relative to the Pokemon's feet, in world axes (Cobblemon turns and scales it by the
        // body); its stored position is the entity's, not interpolated, so the feet are taken here.
        Vector3f offset = anchor.getMatrix().transformPosition(new Vector3f(crown.crown()));
        return pokemon.getPosition(partialTick).add(offset.x, offset.y + HEAD_LIFT, offset.z);
    }

    /**
     * The crown with the head's turn: in Cobblemon's locator matrices the local y is the bone's up and the local z its
     * back (models face -z), with the body's turn and the model's scale in them. The size is the distance from the
     * crown to the face locator, else to between the eyes, else what the model or the box tells.
     */
    static Head headFrame(PokemonEntity pokemon, float partialTick) {
        PetCrown from = crown(pokemon);
        MatrixWrapper anchor = from == null ? null : locator(pokemon, from.anchor());
        if (anchor == null) {
            return null;
        }
        Matrix4f matrix = anchor.getMatrix();
        Vec3 feet = pokemon.getPosition(partialTick);
        Vector3f crown = matrix.transformPosition(new Vector3f(from.crown()));
        Vector3f up = matrix.transformDirection(new Vector3f(from.up()));
        Vector3f back = matrix.transformDirection(new Vector3f(from.back()));
        double scale = up.length();
        if (up.lengthSquared() < 1.0E-8F || back.lengthSquared() < 1.0E-8F) {
            return null;
        }
        up.normalize();
        back.fma(-back.dot(up), up);
        if (up.y < 0.2F || back.lengthSquared() < 1.0E-6F) {
            // A head turned on its side or upside down (a sleeping or flipped pose): the stroke on the world's up.
            up.set(0.0F, 1.0F, 0.0F);
            Vec3 tail = fromBody(new Vec3(0.0, 0.0, -1.0), yaw(pokemon, partialTick));
            back.set((float) tail.x, 0.0F, (float) tail.z);
        }
        back.normalize();
        Vector3f face = toward(pokemon, "face");
        if (face == null) {
            Vector3f left = toward(pokemon, "eye1");
            Vector3f right = toward(pokemon, "eye2");
            face = left != null && right != null ? left.add(right).mul(0.5F) : null;
        }
        double size = face != null ? Mth.clamp(face.distance(crown), HEAD_MIN, HEAD_MAX)
                : from.size() > 0.0 ? Mth.clamp(from.size() * scale, HEAD_MIN, HEAD_MAX)
                : Mth.clamp(pokemon.getBbWidth() * 0.3, HEAD_MIN, HEAD_MAX);
        Vec3 upWorld = new Vec3(up.x, up.y, up.z);
        HeadBox box = from.box() != null ? from.box().scaled(scale, HEAD_LIFT) : HeadBox.of(size).scaled(1.0, HEAD_LIFT);
        return new Head(feet.add(crown.x, crown.y, crown.z).add(upWorld.scale(HEAD_LIFT)), upWorld,
                new Vec3(back.x, back.y, back.z), size, box);
    }

    /** The model's own account of its head; null before the model was first drawn, or when it tells nothing. */
    private static PetCrown crown(PokemonEntity pokemon) {
        return pokemon.getDelegate() instanceof PosableState state && state.getCurrentModel() != null
                ? PetCrown.of(state.getCurrentModel()) : null;
    }

    private static MatrixWrapper locator(PokemonEntity pokemon, String name) {
        if (!(pokemon.getDelegate() instanceof PosableState state)) {
            return null;
        }
        Map<String, MatrixWrapper> locators = state.getLocatorStates();
        return locators.get(name);
    }

    /** Another locator's place relative to the feet, or null. */
    private static Vector3f toward(PokemonEntity pokemon, String name) {
        MatrixWrapper locator = locator(pokemon, name);
        return locator == null ? null : locator.getMatrix().getTranslation(new Vector3f());
    }

    static float yaw(PokemonEntity pokemon, float partialTick) {
        return Mth.rotLerp(partialTick, pokemon.yBodyRotO, pokemon.yBodyRot);
    }

    /** From the Pokemon's frame (x left, z forward) to the world. */
    static Vec3 fromBody(Vec3 local, float yaw) {
        float rad = yaw * Mth.DEG_TO_RAD;
        double sin = Mth.sin(rad);
        double cos = Mth.cos(rad);
        return new Vec3(local.x * cos - local.z * sin, local.y, local.x * sin + local.z * cos);
    }

    private static Vec3 toBody(Vec3 world, float yaw) {
        float rad = yaw * Mth.DEG_TO_RAD;
        double sin = Mth.sin(rad);
        double cos = Mth.cos(rad);
        return new Vec3(world.x * cos + world.z * sin, world.y, -world.x * sin + world.z * cos);
    }
}
