package com.pockyl.handson_cobblemon.held;

import com.cobblemon.mod.common.api.tags.CobblemonItemTags;
import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Map;

/**
 * Where the hand holds an item for a Pokemon. A treat: just before its mouth, at its height, so the Pokemon looks up at the
 * player over the treat and only reaches forward to take it; seen from above the treat lies just below its face, never
 * over it. A spray: upright before its chest, the head aimed at it, under the line of sight to its face. A bottle: its neck
 * at the mouth, tipping up as it drinks. A powder: the packet over its head, tipped out. A stone: held up from below and to
 * the side, its face to the player, pressed to the chest (never higher than the player's own chest: a big Pokemon is
 * touched where the hand comes to it); a TM to the brow, held from above and to the side so the eyes stay seen. Out of
 * the arm's reach it is held out towards that spot. The mouth is found from Cobblemon's
 * locators as its animation has them (the face, else between the eyes, else the front of the head), so the hand follows
 * the head as it moves. The hand is never held lower than a kneeling player's would be (a very small Pokemon stretches up
 * to it) nor higher than a raised arm (a tall one bends down to it).
 */
final class FeedSpot {
    /** The palm before the mouth: a gap, and how much of the head's size further out. */
    private static final double GAP = 0.06;
    private static final double GAP_HEAD = 0.25;
    /** And below it by about the treat's own height: the treat on the palm comes to the mouth's height. */
    private static final double BELOW = 0.08;
    private static final double BELOW_HEAD = 0.1;
    /** The top of a treat lying on the palm, above the palm. */
    private static final double TREAT_TOP = 0.18;
    /** The treat's top stays this far below the line from the eyes to the mouth, so it never covers the mouth or face. */
    private static final double SIGHT_CLEAR = 0.03;
    /** The lowest a palm is held, above the Pokemon's feet. */
    private static final double LOWEST = 0.28;
    /** Head sizes as Cobblemon's models have them (crown to face). */
    private static final double HEAD_MIN = 0.06;
    private static final double HEAD_MAX = 0.45;
    /** The arm reaches the palm from where the player stands: this far from the eyes along the ground. */
    private static final double REACH_ACROSS = 1.35;
    /** The palm is held at most this far above the eyes (the arm raised). */
    private static final double REACH_UP = 0.45;
    /** A spray is held this far before the chest (and the head's share), its top this far above the hand. */
    private static final double SPRAY_GAP = 0.32;
    private static final double SPRAY_TOP = 0.32;
    /** A bottle's neck reaches this far from the hand: the hand is held that far back from the mouth. */
    private static final double NECK = 0.2;
    /** A powder is shaken out from this high over the crown. */
    private static final double OVER_CROWN = 0.3;
    /**
     * A bottle or packet is held this far to the side of the giving hand, so it tips across the view towards the mouth
     * or over the head, and a spray beside the chest: seen from the eyes the gesture then never hides behind the fist.
     */
    private static final double ASIDE_DRINK = 0.17;
    private static final double ASIDE_SPRINKLE = 0.15;
    private static final double ASIDE_SPRAY = 0.1;
    /** A bottle tips from this angle off upright, towards the mouth, to this one as it is drunk; a powder packet is tipped this far. */
    private static final float DRINK_FROM = 40.0F;
    private static final float DRINK_TO = 100.0F;
    private static final float SPRINKLE_TIP = 118.0F;
    private static final float SPRINKLE_SHAKE = 12.0F;
    /** A stone or TM is held this far before the spot it is pressed to, then goes in by it. */
    static final double HOVER = 0.1;
    /** From the fist to the middle of a stone or TM held up in it (blocks). */
    static final double ITEM_OUT = 0.13;
    /** A stone leans from upright across to the middle of the chest by this; a TM hangs from the fist across to the brow. */
    private static final float PRESS_TIP = 28.0F;
    private static final float TEACH_TIP = 130.0F;
    /** A stone's fist may go this much lower than a treat's palm. */
    private static final double PRESS_LOWER = 0.16;
    /** A stone is pressed no higher than this below the player's eyes. */
    private static final double CHEST_BELOW_EYES = 0.3;
    /** An item to hold is taken this far before the body's middle at least (of its width). */
    private static final double GRIP_BEFORE = 0.45;
    /** The palm an item to hold is handed on stays no lower than this many degrees under the middle of the view. */
    private static final float VIEW_BELOW = 18.0F;
    /** It is held at most this far to the side of the body's middle: this much of the width, at least the minimum. */
    private static final double ASIDE_WIDTH = 0.25;
    private static final double ASIDE_MIN = 0.3;
    /** The stone's top stays under the line of sight to the mouth. */
    private static final double PRESS_TOP = 0.2;

    /**
     * The mouth, the palm before it, the way from the Pokemon to the player along the ground, the head's size, the body's
     * middle (for a spray), the crown (for a powder), the box's width, the player's eyes and the lowest a hand is held;
     * the chest and brow a stone or TM is pressed to; for an item given to hold, where its model shows it (paw, mouth,
     * face or head), where the one it held is shown, and the palm it is handed over on.
     */
    record Spot(Vec3 mouth, Vec3 palm, Vec3 toward, double head, Vec3 body, Vec3 crown, double width, Vec3 eye, double lowest,
                Vec3 chest, Vec3 brow, Vec3 place, Vec3 back, Vec3 handTo) {
        /** Where the hand holds the item for a gesture (the palm, or the fist round a bottle or packet); {@code side} 1 right hand. */
        Vec3 hold(FeedItems.Gesture kind, float side) {
            Vec3 aside = aside(side);
            return switch (kind) {
                case PALM, BITTER -> palm;
                case SPRAY -> limit(belowSight(eye, mouth, mouth.add(toward.scale(SPRAY_GAP + GAP_HEAD * head))
                        .add(aside.scale(ASIDE_SPRAY)).subtract(0.0, 0.1 + 0.3 * head, 0.0), SPRAY_TOP), this);
                case DRINK -> limit(mouth.add(toward.scale(GAP + GAP_HEAD * head)).add(aside.scale(ASIDE_DRINK))
                        .subtract(0.0, NECK * 0.5, 0.0), this);
                case SPRINKLE -> limit(crown.add(0.0, OVER_CROWN, 0.0).add(toward.scale(0.05)).add(aside.scale(ASIDE_SPRINKLE)), this);
                case PRESS, TEACH -> {
                    Vec3 to = touch(kind);
                    // The fist below and to the side of the spot, the item's middle on it, a little before it.
                    Vec3 fist = to.subtract(top(kind, this, side, 0.0F, 0.0F).scale(ITEM_OUT)).add(toward.scale(HOVER));
                    fist = reach(fist);
                    // Lower than a treat's palm if need be: the stone is pressed to a low chest, not held over the face.
                    yield new Vec3(fist.x, Mth.clamp(fist.y, lowest - PRESS_LOWER, eye.y + REACH_UP), fist.z);
                }
                case HOLD -> limit(reach(handTo), this);
            };
        }

        /** The spot a stone (the chest) or a TM (the brow) is pressed to. */
        Vec3 touch(FeedItems.Gesture kind) {
            return kind == FeedItems.Gesture.TEACH ? brow : chest;
        }

        /** The spot can be pressed from where the player stands; else the item is held out towards it. */
        boolean reaches(FeedItems.Gesture kind) {
            return across(eye, touch(kind)) <= REACH_ACROSS;
        }

        /** As far towards {@code point} as the arm reaches from the eyes, along the way to it. */
        private Vec3 reach(Vec3 point) {
            double across = across(eye, point);
            return across <= REACH_ACROSS ? point : eye.add(point.subtract(eye).scale(REACH_ACROSS / across));
        }

        /** Across the way to the player, to the giving hand's side as the player faces the Pokemon. */
        Vec3 aside(float side) {
            return new Vec3(-toward.z, 0.0, toward.x).scale(-side);
        }
    }

    /**
     * The way the item's top points, in the world: a spray upright, its head tipped a little at the Pokemon; a bottle
     * tipping across towards the mouth as it is drunk ({@code pour} 0 to 1); a powder packet tipped out over the head,
     * shaken; a stone held up leaning across to the middle of the chest, a TM held nearly flat across to the brow.
     */
    /** The middle of a stone or TM in the hand, in the world, pressed in by {@code press} (0 to 1). */
    static Vec3 held(FeedItems.Gesture kind, Spot spot, float side, float press) {
        return spot.hold(kind, side).add(spot.toward().scale(-HOVER * press)).add(top(kind, spot, side, 0.0F, 0.0F).scale(ITEM_OUT));
    }

    static Vec3 top(FeedItems.Gesture kind, Spot spot, float side, float pour, float now) {
        Vec3 at = kind == FeedItems.Gesture.SPRAY ? spot.toward().scale(-1.0) : spot.aside(side).scale(-1.0);
        float angle = switch (kind) {
            case SPRAY -> 14.0F;
            case DRINK -> Mth.lerp(pour, DRINK_FROM, DRINK_TO);
            case SPRINKLE -> SPRINKLE_TIP + SPRINKLE_SHAKE * Mth.sin(now * 1.6F) * pour;
            case PRESS -> PRESS_TIP;
            case TEACH -> TEACH_TIP;
            default -> 0.0F;
        };
        double rad = angle * Mth.DEG_TO_RAD;
        return new Vec3(0.0, Math.cos(rad), 0.0).add(at.scale(Math.sin(rad))).normalize();
    }

    private static double across(Vec3 eye, Vec3 point) {
        return Math.sqrt((point.x - eye.x) * (point.x - eye.x) + (point.z - eye.z) * (point.z - eye.z));
    }

    private static Vec3 limit(Vec3 point, Spot spot) {
        double y = Mth.clamp(point.y, spot.lowest(), spot.eye().y + REACH_UP);
        return new Vec3(point.x, y, point.z);
    }

    private FeedSpot() {
    }

    static Spot of(PokemonEntity pokemon, Entity actor, float partialTick) {
        Vec3 feet = pokemon.getPosition(partialTick);
        Vec3 eye = actor.getEyePosition(partialTick);
        Vec3 flat = new Vec3(eye.x - feet.x, 0.0, eye.z - feet.z);
        Vec3 toward = flat.lengthSqr() < 1.0E-6 ? actor.getViewVector(partialTick).scale(-1.0).multiply(1.0, 0.0, 1.0).normalize()
                : flat.normalize();

        Vector3f crown = locator(pokemon, "head");
        Vector3f face = locator(pokemon, "face");
        Vector3f eye1 = locator(pokemon, "eye1");
        Vector3f eye2 = locator(pokemon, "eye2");
        Vector3f eyes = eye1 != null && eye2 != null ? eye1.add(eye2, new Vector3f()).mul(0.5F) : null;
        Vector3f front = face != null ? face : eyes;

        double head;
        Vec3 mouth;
        if (front != null && crown != null) {
            head = Mth.clamp(front.distance(crown), HEAD_MIN, HEAD_MAX);
            // The mouth lies below the eyes, about a third of the head down.
            mouth = feet.add(front.x, front.y, front.z).subtract(0.0, head * (face != null ? 0.2 : 0.45), 0.0);
        } else if (front != null) {
            head = Mth.clamp(pokemon.getBbWidth() * 0.3, HEAD_MIN, HEAD_MAX);
            mouth = feet.add(front.x, front.y, front.z).subtract(0.0, head * 0.45, 0.0);
        } else if (crown != null) {
            head = Mth.clamp(pokemon.getBbWidth() * 0.3, HEAD_MIN, HEAD_MAX);
            mouth = feet.add(crown.x, crown.y, crown.z).add(toward.scale(head * 0.6)).subtract(0.0, head * 0.7, 0.0);
        } else {
            head = Mth.clamp(pokemon.getBbWidth() * 0.3, HEAD_MIN, HEAD_MAX);
            mouth = new Vec3(feet.x, feet.y + pokemon.getEyeHeight() - head * 0.3, feet.z)
                    .add(toward.scale(pokemon.getBbWidth() * 0.4));
        }
        Vec3 palm = mouth.add(toward.scale(GAP + GAP_HEAD * head)).subtract(0.0, BELOW + BELOW_HEAD * head, 0.0);
        palm = belowSight(eye, mouth, palm, TREAT_TOP);
        double highest = eye.y + REACH_UP;
        if (palm.y > highest) {
            palm = new Vec3(palm.x, highest, palm.z);
        }
        if (palm.y < feet.y + LOWEST) {
            palm = new Vec3(palm.x, feet.y + LOWEST, palm.z);
        }
        Vec3 top = crown != null ? feet.add(crown.x, crown.y, crown.z) : mouth.add(0.0, head, 0.0);
        Vec3 body = new Vec3(feet.x, Math.min(feet.y + pokemon.getBbHeight() * 0.5, mouth.y - head * 0.5), feet.z)
                .add(toward.scale(pokemon.getBbWidth() * 0.25));
        // The chest: below the head, as far out as the face less part of the head, at least a third of the body's width.
        double ahead = Math.max((mouth.x - feet.x) * toward.x + (mouth.z - feet.z) * toward.z, 0.0);
        double chestOut = Math.max(ahead - head * 0.35, pokemon.getBbWidth() * 0.42);
        double chestY = Mth.clamp(mouth.y - head * 0.9, feet.y + pokemon.getBbHeight() * 0.3,
                Math.max(mouth.y - head * 0.45, feet.y + pokemon.getBbHeight() * 0.3));
        chestY = Math.min(chestY, eye.y - CHEST_BELOW_EYES);
        Vec3 chest = new Vec3(feet.x, chestY, feet.z).add(toward.scale(chestOut));
        chest = belowSight(eye, mouth, chest, PRESS_TOP);
        // The brow: above the eyes, on the face's front.
        Vec3 brow = front != null ? feet.add(front.x, front.y, front.z).add(0.0, head * (face != null ? 0.6 : 0.45), 0.0)
                .add(toward.scale(head * 0.1)) : mouth.add(0.0, head * 0.75, 0.0);
        // An item given to hold: where Cobblemon shows it on the model, and where it shows the one it held.
        FeedGesture gesture = Feeding.on(pokemon);
        boolean holding = gesture != null && gesture.kind == FeedItems.Gesture.HOLD;
        Vec3 place = holding ? shownAt(pokemon, gesture.stack.isEmpty() ? gesture.returned : gesture.stack, feet, mouth) : mouth;
        Vec3 back = holding && !gesture.returned.isEmpty() ? shownAt(pokemon, gesture.returned, feet, mouth) : place;
        Vec3 handTo = palm;
        if (place.distanceToSqr(mouth) > head * head * 0.36) {
            // Held in a paw or worn: the palm before that place (brought round before the body when it is at the side),
            // raised into the lower part of the view if need be (no higher than a treat's palm), so the item flies the rest
            // of the way to it.
            double out = (place.x - feet.x) * toward.x + (place.z - feet.z) * toward.z;
            double before = pokemon.getBbWidth() * GRIP_BEFORE;
            handTo = (out < before ? place.add(toward.scale(before - out)) : place).add(toward.scale(GAP)).subtract(0.0, BELOW, 0.0);
            // And no further to the side than part of the body's width: a big Pokemon's paw out at its side is reached for
            // before its body, in view.
            Vec3 sideways = new Vec3(-toward.z, 0.0, toward.x);
            double aside = (handTo.x - feet.x) * sideways.x + (handTo.z - feet.z) * sideways.z;
            double most = Math.max(ASIDE_MIN, pokemon.getBbWidth() * ASIDE_WIDTH);
            if (Math.abs(aside) > most) {
                handTo = handTo.subtract(sideways.scale(aside - Math.copySign(most, aside)));
            }
            double across = Math.sqrt((handTo.x - eye.x) * (handTo.x - eye.x) + (handTo.z - eye.z) * (handTo.z - eye.z));
            float drop = Mth.clamp(actor.getViewXRot(partialTick) + VIEW_BELOW, 5.0F, 80.0F);
            double seen = Math.min(eye.y - across * Math.tan(drop * Mth.DEG_TO_RAD), palm.y);
            handTo = new Vec3(handTo.x, Mth.clamp(Math.max(handTo.y, seen), feet.y + LOWEST, highest), handTo.z);
        }
        return new Spot(mouth, palm, toward, head, body, top, pokemon.getBbWidth(), eye, feet.y + LOWEST, chest, brow, place, back,
                handTo);
    }

    /** Where Cobblemon draws {@code item} held by the Pokemon: on the face or head when worn there, else its item locator. */
    private static Vec3 shownAt(PokemonEntity pokemon, ItemStack item, Vec3 feet, Vec3 mouth) {
        Vector3f at = null;
        if (item.is(CobblemonItemTags.WEARABLE_FACE_ITEMS)) {
            at = locator(pokemon, "item_face");
        } else if (item.is(CobblemonItemTags.WEARABLE_HAT_ITEMS)) {
            at = locator(pokemon, "item_hat");
        }
        if (at == null) {
            at = locator(pokemon, "item");
        }
        return at == null ? mouth : feet.add(at.x, at.y, at.z);
    }

    /**
     * The palm lowered until the treat on it lies under the player's line of sight to the mouth: a Pokemon at eye height
     * takes it from under its chin, one far below is seen over it anyway.
     */
    private static Vec3 belowSight(Vec3 eye, Vec3 mouth, Vec3 palm, double itemTop) {
        double toMouth = Math.sqrt((mouth.x - eye.x) * (mouth.x - eye.x) + (mouth.z - eye.z) * (mouth.z - eye.z));
        double toPalm = Math.sqrt((palm.x - eye.x) * (palm.x - eye.x) + (palm.z - eye.z) * (palm.z - eye.z));
        if (toMouth < 1.0E-3) {
            return palm;
        }
        double sight = eye.y + (mouth.y - eye.y) * (toPalm / toMouth);
        double over = palm.y + itemTop - (sight - SIGHT_CLEAR);
        return over > 0.0 ? palm.subtract(0.0, over, 0.0) : palm;
    }

    /**
     * The palm can be held there from where the player stands (the player never moves for it); else the treat is tossed.
     * Cobblemon gives a treat only to a Pokemon close to the player, so this is for a mouth far inside a big body.
     */
    static boolean inReach(Entity actor, Vec3 palm) {
        Vec3 eye = actor.getEyePosition();
        double across = Math.sqrt((palm.x - eye.x) * (palm.x - eye.x) + (palm.z - eye.z) * (palm.z - eye.z));
        return across <= REACH_ACROSS;
    }

    /** A locator's place relative to the Pokemon's feet as its last drawn frame had it, or null. */
    private static Vector3f locator(PokemonEntity pokemon, String name) {
        if (!(pokemon.getDelegate() instanceof PosableState state)) {
            return null;
        }
        Map<String, MatrixWrapper> locators = state.getLocatorStates();
        MatrixWrapper locator = locators.get(name);
        if (locator == null) {
            return null;
        }
        Matrix4f matrix = locator.getMatrix();
        return matrix.getTranslation(new Vector3f());
    }
}
