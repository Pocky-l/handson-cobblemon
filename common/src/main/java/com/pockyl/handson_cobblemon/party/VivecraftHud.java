package com.pockyl.handson_cobblemon.party;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.vivecraft.client_vr.ClientDataHolderVR;
import org.vivecraft.client_vr.VRData;
import org.vivecraft.client_vr.gameplay.VRPlayer;
import org.vivecraft.client_vr.gameplay.screenhandlers.GuiHandler;
import org.vivecraft.client_vr.gameplay.screenhandlers.KeyboardHandler;
import org.vivecraft.client_vr.gameplay.screenhandlers.RadialHandler;

/**
 * Where Vivecraft last drew the game's HUD in the world: at the wrist or the hand of the off hand's controller or before the eyes, as
 * its settings say. Its mod API does not tell, so this reads what it keeps of its drawing (1.3.15). Loaded only with Vivecraft
 * here ({@link VrPartyHud}), which gives up on it should another version have changed.
 */
final class VivecraftHud {
    /** The picture is this wide at scale 1, metres of the player's. */
    private static final double WIDE = 1.5;

    private VivecraftHud() {
    }

    /** The party's panel on it, null while the HUD is not in the world: a radial menu or the keyboard is there instead. */
    static PartyPanel panel(int width, int height, int slots) {
        ClientDataHolderVR data = ClientDataHolderVR.getInstance();
        VRData world = data.vrPlayer == null ? null : data.vrPlayer.getVRDataWorld();
        if (world == null || GuiHandler.GUI_RENDER_POS_ROOM == null || KeyboardHandler.SHOWING || RadialHandler.isShowing()
                || data.bowTracker.isDrawing()) {
            return null;
        }
        Matrix4f turn = new Matrix4f().rotationY(world.rotation_radians).mul(GuiHandler.GUI_RENDER_ROTATION_ROOM);
        Vector3f aside = turn.transformDirection(GuiHandler.GUI_OFFSET_LOCAL, new Vector3f()).mul(world.worldScale);
        Vec3 middle = VRPlayer.roomToWorldPos(GuiHandler.GUI_RENDER_POS_ROOM, world).add(aside.x, aside.y, aside.z);
        Vec3 right = new Vec3(turn.transformDirection(new Vector3f(1.0F, 0.0F, 0.0F)));
        Vec3 up = new Vec3(turn.transformDirection(new Vector3f(0.0F, 1.0F, 0.0F)));
        return new PartyPanel(middle, right, up, WIDE * GuiHandler.GUI_SCALE_APPLIED * world.worldScale / width, width, height, slots);
    }
}
