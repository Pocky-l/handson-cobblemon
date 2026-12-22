package com.pockyl.handson_cobblemon.client.vr;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.item.PokedexItem;
import com.cobblemon.mod.common.pokedex.scanner.PokedexUsageContext;
import com.cobblemon.mod.common.pokedex.scanner.ScannableEntity;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import com.pockyl.diegesis.api.client.HandFeel;
import com.pockyl.diegesis.api.client.WorldHand;
import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.handson_cobblemon.client.HeldPokedex;

import java.util.List;

/**
 * Cobblemon's scanner with tracked hands (VR). Its picture, meant for the whole window, comes to a pane of light that stands on
 * the Pokedex's upper edge, a viewfinder: what is seen in its middle, past the rings, is what is scanned ({@link #look}), so the
 * player holds the device up at a Pokemon. The world is not zoomed and not drawn again; the pane is see-through. All the
 * scanning stays Cobblemon's.
 */
public final class VrScan {
    /** The pane in GUI pixels: Cobblemon's frames of names reach 177 pixels out from the middle and its rings 58. */
    static final int WIDTH = 384;
    static final int HEIGHT = 216;
    private static final int SCALE = 4;
    /** The pane's width in metres of the player's. */
    private static final float WIDE = 0.42F;
    /** It stands this far over the device's upper edge, metres, and leans back from upright by so many degrees. */
    private static final float GAP = 0.015F;
    private static final float LEAN = 12.0F;
    /** It grows out of the device from this share of its size. */
    private static final float GROWS_FROM = 0.35F;
    /** Cobblemon's picture comes and goes in this many of its steps. */
    private static final float TRANSITION = 12.0F;
    /** The pane's own faint tint, so that its thin lines are seen before a bright sky: light it adds, and light it takes. */
    private static final float TINT_RED = 0.01F;
    private static final float TINT_GREEN = 0.06F;
    private static final float TINT_BLUE = 0.08F;
    private static final float TINT = 0.22F;
    private static final float DEPTH = -11000.0F;

    private static TextureTarget target;
    private static boolean drawing;
    private static boolean ready;
    private static InteractionHand hand = InteractionHand.MAIN_HAND;
    /** The pane's space (its middle at 0, x to the right and y up, in metres) to the hand's; null while there is none. */
    private static Matrix4f pane;
    /** The line from between the eyes through the pane's middle, in the world. */
    private static Vec3 eye;
    private static Vec3 through;
    private static ScannableEntity seen;
    private static boolean registered;

    private VrScan() {
    }

    private static PokedexUsageContext context() {
        return CobblemonClient.INSTANCE.getPokedexUsageContext();
    }

    /** Whether the scanner's picture belongs onto the pane and not onto the window. */
    public static boolean isOnDevice() {
        return isScanning() && pane != null;
    }

    private static boolean isScanning() {
        PokedexUsageContext context = context();
        return WorldHands.isTracking() && (context.getScanningGuiOpen() || context.getTransitionIntervals() > 0.0F);
    }

    /** While the scanner's picture is drawn for the pane, the window counts as this big, in GUI pixels. */
    public static boolean isDrawing() {
        return drawing;
    }

    public static int width() {
        return WIDTH;
    }

    public static int height() {
        return HEIGHT;
    }

    /** From where Cobblemon looks for a Pokemon to scan: the eyes; null when it is not this player with the pane up. */
    public static Vec3 from(Entity scanning) {
        return look(scanning) == null ? null : eye;
    }

    /** The way it looks: through the pane's middle; null when it is not this player with the pane up. */
    public static Vec3 look(Entity scanning) {
        return through != null && scanning == Minecraft.getInstance().player && isOnDevice() ? through : null;
    }

    /** Before the hands of this frame are drawn: where the pane stands, and what is seen through it. */
    static void frame(WorldHand at, ItemStack stack) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !isScanning()) {
            pane = null;
            through = null;
            seen = null;
            return;
        }
        if (player.isUsingItem() && player.getUseItem().getItem() instanceof PokedexItem) {
            hand = player.getUsedItemHand();
        }
        if (at.hand() != hand) {
            return;
        }
        // The upper edge's middle of the device as it lies in the hand, its hinge the lowest.
        Vector3f foot = VrPokedexLook.closed(stack).transformPosition(new Vector3f(0.5F, 1.0F / 16.0F, 3.0F / 16.0F));
        float grown = Mth.lerp(HeldPokedex.part(context().getTransitionIntervals() / TRANSITION, 0.0F, 1.0F), GROWS_FROM, 1.0F);
        float high = WIDE * HEIGHT / WIDTH;
        pane = new Matrix4f().translation(foot).rotateX(-LEAN * Mth.DEG_TO_RAD).translate(0.0F, GAP + high / 2.0F * grown, 0.0F).scale(grown);
        eye = WorldHands.head().map(head -> head.position()).orElse(null);
        through = eye == null ? null : at.position().add(paneFromHand(at)).subtract(eye).normalize();
        feel(at.hand());
    }

    /** The way from the hand to the pane's middle, in the world; null while there is no pane. */
    static Vec3 paneFromHand(WorldHand at) {
        return pane == null ? null : new Vec3(new Quaternionf(at.rotation()).transform(pane.getTranslation(new Vector3f())))
                .scale(WorldHands.scale());
    }

    /** The holding hand feels a Pokemon come into the rings, and its scan done. */
    private static void feel(InteractionHand in) {
        ScannableEntity now = context().getScannableEntityInFocus();
        if (now != null && now != seen) {
            WorldHands.feel(in, HandFeel.TICK, 1.0F);
        }
        seen = now;
        boolean done = context().getRegisterCompleted();
        if (done && !registered) {
            WorldHands.feel(in, HandFeel.POP, 1.0F);
        }
        registered = done;
    }

    /** Called before each frame is drawn: Cobblemon's picture as of its last step. */
    public static void beforeFrame(float frameTicks) {
        if (!isOnDevice()) {
            ready = false;
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (target == null) {
            target = new TextureTarget(WIDTH * SCALE, HEIGHT * SCALE, true, Minecraft.ON_OSX);
            GlStateManager._bindTexture(target.getColorTextureId());
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        }
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0.0F, WIDTH, HEIGHT, 0.0F, 1000.0F, 21000.0F), VertexSorting.ORTHOGRAPHIC_Z);
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.translation(0.0F, 0.0F, DEPTH);
        RenderSystem.applyModelViewMatrix();
        target.setClearColor(TINT_RED, TINT_GREEN, TINT_BLUE, TINT);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        Lighting.setupFor3DItems();
        drawing = true;
        try {
            GuiGraphics graphics = new GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource());
            context().getRenderer().renderScanOverlay(graphics, frameTicks);
            graphics.flush();
        } finally {
            drawing = false;
            minecraft.getMainRenderTarget().bindWrite(true);
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
        }
        GlStateManager._bindTexture(target.getColorTextureId());
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        ready = true;
    }

    /** @param pose at the hand, in metres of the player's */
    static void draw(InteractionHand in, PoseStack pose, MultiBufferSource buffers) {
        if (!ready || pane == null || in != hand) {
            return;
        }
        float right = WIDE / 2.0F;
        float top = right * HEIGHT / WIDTH;
        Matrix4f at = new Matrix4f(pose.last().pose()).mul(pane);
        VertexConsumer consumer = buffers.getBuffer(Glow.PANE);
        consumer.addVertex(at, -right, top, 0.0F).setUv(0.0F, 1.0F);
        consumer.addVertex(at, -right, -top, 0.0F).setUv(0.0F, 0.0F);
        consumer.addVertex(at, right, -top, 0.0F).setUv(1.0F, 0.0F);
        consumer.addVertex(at, right, top, 0.0F).setUv(1.0F, 1.0F);
    }

    /**
     * How the pane is drawn: Cobblemon's blending leaves the texture's colours already weighed by their alpha, so they are added
     * to what is behind as they are, over what their alpha leaves of it.
     */
    private static final class Glow extends RenderType {
        private static final TransparencyStateShard WEIGHED = new TransparencyStateShard("handson_cobblemon_scan_pane", () -> {
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        }, () -> {
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
        });
        private static final EmptyTextureStateShard PICTURE = new EmptyTextureStateShard(
                () -> RenderSystem.setShaderTexture(0, target.getColorTextureId()), () -> {
        });
        private static final RenderType PANE = of();

        private Glow(Runnable setup, Runnable clear) {
            super("handson_cobblemon_scan_pane", DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS, 256, false, false, setup, clear);
        }

        /** Built without {@code RenderType.create} (not public in plain Minecraft). */
        private static RenderType of() {
            List<RenderStateShard> shards = List.of(POSITION_TEX_SHADER, PICTURE, WEIGHED, LEQUAL_DEPTH_TEST, NO_CULL, COLOR_WRITE);
            return new Glow(() -> shards.forEach(RenderStateShard::setupRenderState), () -> shards.forEach(RenderStateShard::clearRenderState));
        }
    }
}
