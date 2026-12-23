package com.pockyl.handson_cobblemon.client.others;

import com.cobblemon.mod.common.item.PokedexItem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;

import com.pockyl.handson_cobblemon.HandsOnConfig;
import com.pockyl.handson_cobblemon.client.HeldPokedex;
import com.pockyl.handson_cobblemon.client.vr.VrPokedex;
import com.pockyl.handson_cobblemon.net.ModNetwork;
import com.pockyl.handson_cobblemon.net.PokedexSync;

import java.util.HashMap;
import java.util.Map;

/**
 * The Pokedex held up by the players around, as the server tells it ({@link PokedexSync}), each taken up and put away at
 * the pace of one's own; and one's own Pokedex going up or down, told to the server.
 */
public final class OthersPokedex {
    /** The way up and back down, as long as one's own takes (ms). */
    private static final float OPEN_MS = 580.0F;
    private static final float CLOSE_MS = 380.0F;
    /** The server repeats a Pokedex still up every second; without word this long it is put away. */
    private static final long HEARD_MS = 3000L;

    private static final Map<Integer, Seen> SEEN = new HashMap<>();
    private static ClientLevel level;
    private static ClientPacketListener connection;
    private static boolean sentUp;
    private static boolean sentOffHand;

    private OthersPokedex() {
    }

    /** One player's Pokedex: up or not, which hand, where on its way; and what the pose worked out for the drawing. */
    static final class Seen {
        boolean up;
        boolean offHand;
        long changedAt;
        float changedFrom;
        long heardAt;

        /** Set by {@link OthersPose} each time the model is posed, for {@link OthersDevice} right after. */
        boolean posed;
        HumanoidArm side = HumanoidArm.RIGHT;
        float lift;
        float otherHand;
        float open;
        final Matrix4f device = new Matrix4f();

        /** 0 in the hand as the game shows it, 1 up; linear in time. */
        float phase(long now) {
            float elapsed = now - changedAt;
            return up ? Math.min(1.0F, changedFrom + elapsed / OPEN_MS) : Math.max(0.0F, changedFrom - elapsed / CLOSE_MS);
        }

        private void raise(long now) {
            if (!up) {
                changedFrom = phase(now);
                up = true;
                changedAt = now;
            }
        }

        private void lower(long now) {
            if (up) {
                changedFrom = phase(now);
                up = false;
                changedAt = now;
            }
        }

        InteractionHand hand() {
            return offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        }
    }

    /** The server's word on another player's Pokedex. */
    public static void receive(PokedexSync.Relay relay) {
        long now = Util.getMillis();
        Seen seen = SEEN.get(relay.playerId());
        if (!relay.up()) {
            if (seen != null) {
                seen.lower(now);
            }
            return;
        }
        if (seen == null) {
            seen = new Seen();
            SEEN.put(relay.playerId(), seen);
            if (!relay.fresh()) {
                // Come near a player who has had it up for a while: it is up already, not raised again.
                seen.up = true;
                seen.changedFrom = 1.0F;
                seen.changedAt = now;
            }
        }
        seen.offHand = relay.offHand();
        seen.heardAt = now;
        seen.raise(now);
    }

    /** Every client tick: one's own Pokedex told to the server; the others' put away when word or the device is gone. */
    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() != connection) {
            connection = minecraft.getConnection();
            sentUp = false;
        }
        if (minecraft.level != level) {
            level = minecraft.level;
            SEEN.clear();
        }
        if (minecraft.player != null) {
            send();
        }
        if (SEEN.isEmpty()) {
            return;
        }
        long now = Util.getMillis();
        SEEN.entrySet().removeIf(entry -> {
            Seen seen = entry.getValue();
            Entity entity = level == null ? null : level.getEntity(entry.getKey());
            if (!(entity instanceof Player player) || !holds(player, seen)) {
                return true;
            }
            if (seen.up && now - seen.heardAt > HEARD_MS) {
                seen.lower(now);
            }
            return !seen.up && seen.phase(now) <= 0.0F;
        });
    }

    private static void send() {
        // One that hangs in the air (VR) is not seen: others see the closed Pokedex in the hand, as it was.
        InteractionHand vr = VrPokedex.seenIn();
        boolean up = vr != null || HeldPokedex.isOpen();
        boolean offHand = (vr != null ? vr : HeldPokedex.heldHand()) == InteractionHand.OFF_HAND;
        if (up != sentUp || up && offHand != sentOffHand) {
            ModNetwork.sendToServer(new PokedexSync.Raise(up, offHand));
            sentUp = up;
            sentOffHand = offHand;
        }
    }

    /** The player's Pokedex as seen, or null: none up or on its way, or the viewer does not want to see it. */
    static Seen of(Player player) {
        if (SEEN.isEmpty() || !HandsOnConfig.on(HandsOnConfig.OTHERS_POKEDEX)) {
            return null;
        }
        Seen seen = SEEN.get(player.getId());
        return seen != null && holds(player, seen) ? seen : null;
    }

    private static boolean holds(Player player, Seen seen) {
        return player.getItemInHand(seen.hand()).getItem() instanceof PokedexItem;
    }

    /** One step of the way, eased in and out without a jolt: 0 before {@code from}, 1 after {@code to}. */
    static float part(float phase, float from, float to) {
        float t = Mth.clamp((phase - from) / (to - from), 0.0F, 1.0F);
        return t * t * t * (t * (t * 6.0F - 15.0F) + 10.0F);
    }
}
