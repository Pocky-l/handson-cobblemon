package com.pockyl.handson_cobblemon.client.vr;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A tracked hand of a player as others see it ({@link SeenHands}).
 *
 * @param position the front end of the arm the VR mod draws, in the world
 * @param rotation the hand's turn in the world; a hand at rest points along -Z, its back up
 */
public record SeenHand(Vec3 position, Quaternionf rotation) {
    /** A point given in the hand's own space (blocks), in the world. */
    public Vec3 at(float x, float y, float z) {
        Vector3f offset = rotation.transform(new Vector3f(x, y, z));
        return position.add(offset.x, offset.y, offset.z);
    }
}
