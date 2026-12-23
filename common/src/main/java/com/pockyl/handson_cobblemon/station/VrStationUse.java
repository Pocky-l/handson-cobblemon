package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.CobblemonBlocks;
import com.cobblemon.mod.common.block.PCBlock;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.item.PokedexItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.handson_cobblemon.client.vr.VrPokedex;

/**
 * How the machines with a display open with tracked hands (VR): the PC starts by itself as the player steps up to it
 * ({@link PcApproach}), and a screen of Cobblemon's that comes for a machine just used is brought onto that machine instead of a
 * panel in the air.
 */
public final class VrStationUse {
    /** PCs this many blocks about the player are looked at. */
    private static final int ABOUT = 3;
    /** A screen that comes this long after a block's use may be that block's. */
    private static final long USED_NANOS = 15_000_000_000L;

    private static final PcApproach APPROACH = new PcApproach();
    private static BlockPos usedAt;
    private static long usedNanos;

    private VrStationUse() {
    }

    /**
     * Whether a use of a machine's block is for the machine. Sneaking it is not; but sneaking with empty hands the game uses the block
     * all the same, and in VR, where one sneaks by a press of the stick, Cobblemon's screen would come up on a panel.
     */
    static boolean isMeant(Player player) {
        return !player.isShiftKeyDown() || WorldHands.isTracking() && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty();
    }

    /** Before the game uses a block. */
    public static void before(LocalPlayer player, BlockPos pos) {
        if (!WorldHands.isTracking()) {
            return;
        }
        BlockState state = player.level().getBlockState(pos);
        if (state.is(CobblemonBlocks.PC) || state.is(CobblemonBlocks.PASTURE)) {
            usedAt = pos.immutable();
            usedNanos = System.nanoTime();
        } else if (state.is(CobblemonBlocks.LECTERN) && LecternBehavior.lying(pos).getItem() instanceof PokedexItem
                && VrPokedex.isShown() && isMeant(player)) {
            // Both Pokedexes are drawn into one texture: the one in the air makes room for the one the player turns to.
            VrPokedex.drop();
        }
    }

    /**
     * A PC's or pasture's screen came that no station waits for, its answer late or its use taken past the station: it is let go, and
     * the machine asked anew through its station. Where none opens (switched off in the options) the screen is shown after all. Once
     * for each use, so that it can never go round.
     */
    static boolean bringsBack(PCGUI gui) {
        BlockPos pos = usedAt;
        usedAt = null;
        if (pos == null || !WorldHands.isTracking() || System.nanoTime() - usedNanos > USED_NANOS) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        // Not from within the change of the screen.
        minecraft.tell(() -> {
            if (minecraft.level != null && !WorldHands.openStation(pos)) {
                minecraft.setScreen(gui);
            }
        });
        return true;
    }

    /** After each client tick. */
    static void tick(ClientLevel level) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (level == null || player == null || !WorldHands.isTracking()) {
            return;
        }
        WorldHands.station().filter(view -> level.getBlockState(view.pos()).is(CobblemonBlocks.PC))
                .ifPresent(view -> APPROACH.spent(Vec3.atCenterOf(view.pos().above())));
        WorldHands.head().ifPresent(head -> {
            Vec3 eyes = head.position();
            Vec3 forward = new Vec3(head.forward().toVector3f());
            BlockPos best = null;
            double most = 0.0;
            for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(eyes).offset(-ABOUT, -ABOUT, -ABOUT),
                    BlockPos.containing(eyes).offset(ABOUT, 1, ABOUT))) {
                BlockState state = level.getBlockState(pos);
                if (state.is(CobblemonBlocks.PC) && state.getValue(PCBlock.Companion.getPART()) == PCBlock.PCPart.BOTTOM) {
                    // Its facing names its back.
                    Direction out = state.getValue(HorizontalDirectionalBlock.FACING).getOpposite();
                    double sight = PcApproach.sight(eyes, forward, Vec3.atCenterOf(pos.above()), Vec3.atLowerCornerOf(out.getNormal()),
                            WorldHands.scale());
                    if (sight > most && isSeen(level, player, eyes, pos)) {
                        most = sight;
                        best = pos.immutable();
                    }
                }
            }
            boolean allowed = minecraft.screen == null && WorldHands.station().isEmpty() && !VrPokedex.isShown()
                    && !player.isSpectator() && player.isAlive() && !player.isPassenger() && CobblemonClient.INSTANCE.getBattle() == null;
            double speed = Math.hypot(player.getX() - player.xo, player.getZ() - player.zo) * 20.0;
            if (APPROACH.tick(best == null ? null : best.asLong(), best == null ? null : Vec3.atCenterOf(best.above()), eyes, speed, allowed)) {
                WorldHands.openStation(best);
            }
        });
    }

    /** Whether nothing stands between the eyes and the monitor. */
    private static boolean isSeen(ClientLevel level, LocalPlayer player, Vec3 eyes, BlockPos pc) {
        BlockHitResult hit = level.clip(new ClipContext(eyes, Vec3.atCenterOf(pc.above()), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pc) || hit.getBlockPos().equals(pc.above());
    }

    static void forget() {
        APPROACH.forget();
        usedAt = null;
    }
}
