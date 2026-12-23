package com.pockyl.handson_cobblemon.party;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * One ball in the air on the thrower's side: along its arc, then lying where it fell until Cobblemon's Pokemon comes out of it, or
 * back to the panel when none does. Cobblemon has its own flying ball, straight from the player to the Pokemon in half a second:
 * others see that one, here it is left out and ours is at the place just as it opens. Times in seconds.
 */
final class PartyBall {
    /** Cobblemon's Pokemon comes out so long after the server sent it. */
    static final double OPENS = 0.5;
    /** So long after its fall a ball still waits for the server; a battle takes longer to begin. */
    private static final double WAITS = 1.0;
    private static final double WAITS_BATTLE = 3.0;
    static final double BACK = 0.35;
    /** Half its size as it flies: what it lies above the ground by. */
    static final double RADIUS = 0.11;
    private static final double GROWS = 0.3;
    private static final double SPIN = 720.0;

    final UUID pokemon;
    final ItemStack stack;
    final double thrownAt;
    final Vec3 from;
    final Vec3 velocity;
    /** What it flies into, a wild Pokemon or a player, or -1; and when. */
    final int target;
    final double hitsAt;
    /** The way it takes, and after a hit the way it bounces off. */
    BallArc arc;
    double arcAt;
    boolean told;
    boolean struck;
    /** Nothing will come out where it falls. */
    boolean dud;
    PokemonEntity out;
    double seenAt;
    Vec3 backFrom;
    double backAt;
    Vec3 at;

    PartyBall(UUID pokemon, ItemStack stack, Vec3 from, Vec3 velocity, BallArc arc, double now, int target, double hitsAt) {
        this.pokemon = pokemon;
        this.stack = stack;
        this.from = from;
        this.velocity = velocity;
        this.arc = arc;
        thrownAt = now;
        arcAt = now;
        this.target = target;
        this.hitsAt = now + hitsAt;
        at = from;
    }

    /** One that was not thrown: straight back to the panel. */
    static PartyBall back(UUID pokemon, ItemStack stack, Vec3 from, double now) {
        PartyBall ball = new PartyBall(pokemon, stack, from, Vec3.ZERO, null, now, -1, 0.0);
        ball.turnBack(now);
        return ball;
    }

    void turnBack(double now) {
        backFrom = at;
        backAt = now;
    }

    boolean isBack(double now) {
        return backFrom != null && now >= backAt + BACK;
    }

    double landsAt() {
        return arcAt + arc.seconds();
    }

    /** Nobody came out of it in the time that takes. */
    boolean isLeft(double now) {
        return out == null && now > landsAt() + (dud ? 0.3 : struck ? WAITS_BATTLE : WAITS);
    }

    /** Cobblemon's Pokemon is there and still in its ball: from now on this ball stands for Cobblemon's. */
    void comesOut(PokemonEntity entity, double now) {
        out = entity;
        seenAt = now;
    }

    boolean isOpen(double now) {
        return out != null && (now >= seenAt + OPENS || out.isRemoved());
    }

    /** Its middle now; {@code home} is its place on the panel, null when that is not there. */
    void move(double now, Vec3 home) {
        if (backFrom != null) {
            double share = Mth.clamp((now - backAt) / BACK, 0.0, 1.0);
            Vec3 to = home == null ? backFrom : home;
            at = backFrom.lerp(to, share * share * (3.0 - 2.0 * share)).add(0.0, 0.25 * Math.sin(share * Math.PI) * (home == null ? 0.0 : 1.0), 0.0);
            return;
        }
        double flown = now - arcAt;
        double rest = flown - arc.seconds();
        at = arc.at(flown).add(0.0, RADIUS * Mth.clamp(flown / GROWS, 0.0, 1.0), 0.0);
        if (rest > 0.0 && rest < 0.25) {
            at = at.add(0.0, 0.07 * Math.sin(rest / 0.25 * Math.PI), 0.0);
        }
        if (out != null) {
            double share = Mth.clamp((now - seenAt) / OPENS, 0.0, 1.0);
            Vec3 end = arc.end().add(0.0, RADIUS, 0.0);
            at = at.add(out.position().add(0.0, RADIUS, 0.0).subtract(end).scale(share * share * (3.0 - 2.0 * share)));
        }
    }

    /** Its width: as in the hand at first and on the panel, bigger in the air so that it is seen from afar. */
    double width(double now, double inHand) {
        if (backFrom != null) {
            return Mth.lerp(Mth.clamp((now - backAt) / BACK, 0.0, 1.0), arc == null ? inHand : 2.0 * RADIUS, inHand * 0.4);
        }
        return Mth.lerp(Mth.clamp((now - thrownAt) / GROWS, 0.0, 1.0), inHand, 2.0 * RADIUS);
    }

    /** How far it has rolled over ahead, degrees. */
    float roll(double now) {
        return arc == null ? 0.0F : (float) (SPIN * Math.min(now - thrownAt, landsAt() - thrownAt) % 360.0);
    }
}
