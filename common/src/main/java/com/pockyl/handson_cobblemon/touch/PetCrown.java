package com.pockyl.handson_cobblemon.touch;

import com.cobblemon.mod.common.client.render.models.blockbench.LocatorAccess;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Where the crown of a Cobblemon model's head is, for every model alike. Most models carry a {@code head} locator on the
 * top of the skull; about two in five carry none, only locators in the eyes. For those the crown is read off the model
 * itself: the skull is the block of the model the eyes sit in (the nearest bone up from the eye whose own cube spans the
 * middle between the eyes), and the crown is on its top a little behind its front, where Cobblemon puts the locator on
 * the models that have one. It is kept relative to the eye's locator, so it follows the head's animation.
 *
 * <p>Read once per model from its resting pose, which also tells how high the head of a standing Pokemon is: a size, the
 * same whatever the Pokemon is doing.
 */
record PetCrown(String anchor, Vector3f crown, Vector3f up, Vector3f back, double size, double standing, double ahead, HeadBox box) {
    /** Locators to hang the crown on when there is no head locator, best first. */
    private static final String[] ANCHORS = {"eye1", "eye2", "eye3", "face", "mouth", "head1"};
    /** Models are measured in pixels from the ground between their feet, y down and the front at -z. */
    private static final float PIXEL = 1.0F / 16.0F;
    /** The crown's place on the skull from its front to its back, and the thinnest cube that can be one (pixels). */
    private static final float FROM_FRONT = 0.15F;
    private static final float THINNEST = 1.5F;
    /** A crown over the eyes when the model shows no skull there: this much up and back (pixels). */
    private static final float ABOVE_EYES = 2.75F;
    private static final float BEHIND_EYES = 1.0F;
    /** A head's size when nothing tells it: this share of the skull's length. */
    private static final double SIZE_OF_SKULL = 0.5;

    private static final Map<PosableModel, PetCrown> BY_MODEL = new WeakHashMap<>();
    private static final PetCrown NONE = new PetCrown("", new Vector3f(), new Vector3f(), new Vector3f(), 0.0, 0.0, 0.0, null);

    /** How far under Cobblemon's own head locator the skull's top may lie (pixels), and under the eyes' middle over it. */
    private static final float UNDER_LOCATOR = 3.0F;
    private static final float UNDER_EYES = 1.0F;

    /** One cube in the resting model's space (blocks, y down); {@code middle}: of its top, null when no cube was found. */
    private record Skull(Vector3f crown, double length, Vector3f middle, double width, double height) {
        /** The cube as seen from a crown in the resting model; null when there is none. */
        private HeadBox from(Vector3f crown) {
            return middle == null ? null : new HeadBox(width * 0.5, height, length * 0.5, crown.y - middle.y, middle.z - crown.z);
        }
    }

    /** The crown of this model, null when it has no locator to hang it on. */
    static PetCrown of(PosableModel model) {
        PetCrown known = BY_MODEL.computeIfAbsent(model, PetCrown::read);
        return known == NONE ? null : known;
    }

    private static PetCrown read(PosableModel model) {
        List<LocatorAccess> path = path(model.getLocatorAccess(), "head");
        if (path != null) {
            Vector3f crown = rest(path, "head").getTranslation(new Vector3f());
            return new PetCrown("head", new Vector3f(), new Vector3f(0.0F, 1.0F, 0.0F), new Vector3f(0.0F, 0.0F, 1.0F), 0.0,
                    -crown.y, -crown.z, skull(path, crown, UNDER_LOCATOR).from(crown));
        }
        for (String anchor : ANCHORS) {
            path = path(model.getLocatorAccess(), anchor);
            if (path != null) {
                Matrix4f rest = rest(path, anchor);
                return from(anchor, rest, skull(path, middle(model, rest, anchor), UNDER_EYES));
            }
        }
        return NONE;
    }

    /** The skull's crown hung on the anchor; {@code rest}: the anchor's matrix in the resting model. */
    private static PetCrown from(String anchor, Matrix4f rest, Skull skull) {
        Vector3f crown = skull.crown;
        Matrix4f back = rest.invert(new Matrix4f());
        return new PetCrown(anchor, back.transformPosition(new Vector3f(crown)),
                back.transformDirection(new Vector3f(0.0F, -1.0F, 0.0F)).normalize(),
                back.transformDirection(new Vector3f(0.0F, 0.0F, 1.0F)).normalize(),
                skull.length * SIZE_OF_SKULL, -crown.y, -crown.z, skull.from(crown));
    }

    /** Between the two eyes; the anchor itself on a model with one. */
    private static Vector3f middle(PosableModel model, Matrix4f anchorRest, String anchor) {
        Vector3f middle = anchorRest.getTranslation(new Vector3f());
        if (anchor.equals("eye1")) {
            List<LocatorAccess> other = path(model.getLocatorAccess(), "eye2");
            if (other != null) {
                middle.add(rest(other, "eye2").getTranslation(new Vector3f())).mul(0.5F);
            }
        }
        return middle;
    }

    /**
     * The skull round the eyes: up from the eye, the first bone with a cube of its own that spans the middle and reaches as
     * high as it, less {@code under} pixels.
     */
    private static Skull skull(List<LocatorAccess> path, Vector3f middle, float under) {
        for (int i = path.size() - 1; i >= 0; i--) {
            if (!((Object) path.get(i).getJoint() instanceof ModelPart part)) {
                continue;
            }
            Matrix4f rest = rest(path.subList(0, i + 1), null);
            Skull[] best = {null};
            double[] most = {0.0};
            part.visit(new PoseStack(), (pose, name, index, cube) -> {
                float wide = cube.maxX - cube.minX;
                float high = cube.maxY - cube.minY;
                float deep = cube.maxZ - cube.minZ;
                if (!name.isEmpty() || Math.min(wide, Math.min(high, deep)) < THINNEST || wide * high * deep <= most[0]) {
                    return;
                }
                Vector3f from = rest.transformPosition(new Vector3f(cube.minX, cube.minY, cube.minZ).mul(PIXEL));
                Vector3f to = rest.transformPosition(new Vector3f(cube.maxX, cube.minY, cube.minZ).mul(PIXEL));
                Vector3f top = rest.transformPosition(new Vector3f((cube.minX + cube.maxX) * 0.5F, cube.minY,
                        Mth.lerp(FROM_FRONT, cube.minZ, cube.maxZ)).mul(PIXEL));
                if (middle.x < Math.min(from.x, to.x) - 0.01F || middle.x > Math.max(from.x, to.x) + 0.01F
                        || top.y > middle.y + under * PIXEL) {
                    return;
                }
                most[0] = wide * high * deep;
                Vector3f over = rest.transformPosition(new Vector3f((cube.minX + cube.maxX) * 0.5F, cube.minY,
                        (cube.minZ + cube.maxZ) * 0.5F).mul(PIXEL));
                best[0] = new Skull(top, deep * PIXEL, over, wide * PIXEL, high * PIXEL);
            });
            if (best[0] != null) {
                return best[0];
            }
        }
        return new Skull(new Vector3f(middle).add(0.0F, -ABOVE_EYES * PIXEL, BEHIND_EYES * PIXEL), 0.0, null, 0.0, 0.0);
    }

    /** The bones from the root down to the one that carries this locator, or null. */
    private static List<LocatorAccess> path(LocatorAccess at, String locator) {
        if (at.getLocators().containsKey(locator)) {
            List<LocatorAccess> path = new ArrayList<>();
            path.add(at);
            return path;
        }
        for (LocatorAccess child : at.getChildren()) {
            List<LocatorAccess> path = path(child, locator);
            if (path != null) {
                path.add(0, at);
                return path;
            }
        }
        return null;
    }

    /**
     * The matrix of the last bone on the path in the resting pose, or of its locator as Cobblemon takes it: turned upright
     * ({@code LocatorAccess.update} turns every locator half round about z).
     */
    private static Matrix4f rest(List<LocatorAccess> path, String locator) {
        Matrix4f rest = new Matrix4f();
        for (LocatorAccess bone : path) {
            pose(rest, bone.getJoint());
        }
        if (locator != null) {
            pose(rest, path.get(path.size() - 1).getLocators().get(locator));
            rest.rotateZ(Mth.PI);
        }
        return rest;
    }

    private static void pose(Matrix4f rest, Object bone) {
        if (bone instanceof ModelPart part) {
            PartPose pose = part.getInitialPose();
            rest.translate(pose.x * PIXEL, pose.y * PIXEL, pose.z * PIXEL)
                    .rotateZYX(pose.zRot, pose.yRot, pose.xRot);
        }
    }
}
