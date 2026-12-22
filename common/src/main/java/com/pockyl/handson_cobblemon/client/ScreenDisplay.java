package com.pockyl.handson_cobblemon.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.List;

import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;

/**
 * A display on a block at its station: one of Cobblemon's own screens, laid out at the texture's top left corner and drawn
 * into a texture of its own every frame, of which a band (its top left {@link #width} x {@link #height} GUI pixels) is shown on
 * the block. The station passes every click, drag, wheel turn and key on the display to the screen, so all it does stays
 * Cobblemon's. While it is drawn the texture stands for the window ({@link #drawingTarget()}) and clips are in its pixels
 * ({@link #clip}).
 */
public final class ScreenDisplay {
    /**
     * Pixels of the texture per GUI pixel while the hands are tracked (VR), where the window says nothing about the eyes. At 50 cm
     * a GUI pixel takes 5 to 6 pixels of a headset on the PC and the pasture, 12 on the TM Machine's big lid; a power of two keeps
     * the screens' pixels whole in every smaller level the eyes read them at.
     */
    private static final int VR_SCALE = 8;
    private static final float DEPTH = -11000.0F;
    private static final List<ScreenDisplay> ALL = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static ScreenDisplay drawing;
    private static boolean initializing;

    private final ResourceLocation location;
    private final String what;
    private final int width;
    private final int height;
    private final float share;
    private final Backdrop backdrop;
    private final Picture picture = new Picture();
    private TextureTarget target;
    private boolean registered;
    private boolean ready;
    private int scale = 2;
    private Screen screen;
    private Around around = Around.NONE;
    private double mouseX = -1.0;
    private double mouseY = -1.0;
    private int clipX;
    private int clipY;

    /**
     * @param name   the texture's name in this mod's namespace
     * @param what   what is drawn, for the log
     * @param width  the band's width, GUI pixels
     * @param height the band's height, GUI pixels
     * @param share  roughly the share of the window's width the band takes at its station: picks the pixels per GUI pixel
     */
    public ScreenDisplay(String name, String what, int width, int height, float share) {
        this(name, what, width, height, share, null);
    }

    /** @param backdrop drawn on the band before the screen each frame, or null for a black band */
    public ScreenDisplay(String name, String what, int width, int height, float share, Backdrop backdrop) {
        this.backdrop = backdrop;
        this.location = HandsOnCobblemon.id(name);
        this.what = what;
        this.width = width;
        this.height = height;
        this.share = share;
        ALL.add(this);
    }

    /** A screen that knows which of its widgets other mods added after its own {@code init} (added by this mod's mixin). */
    public interface OwnWidgets {
        List<AbstractWidget> handson_cobblemon$addedByOthers();
    }

    /** True while a display sets up its screen: the screen then notes the widgets it made itself. */
    public static boolean initializing() {
        return initializing;
    }

    /** The widgets other mods added to a screen a display showed, in their order; empty for any other screen. */
    public static List<AbstractWidget> addedByOthers(Screen screen) {
        return screen instanceof OwnWidgets own ? own.handson_cobblemon$addedByOthers() : List.of();
    }

    /** What a display shows behind its screen: drawn on the band, in GUI pixels, before the screen each frame. */
    public interface Backdrop {
        void draw(GuiGraphics graphics, Screen screen, float partialTick);
    }

    /** What has to change around the drawing of a screen and be put back after it. */
    public interface Around {
        Around NONE = () -> () -> {
        };

        /** Called before the screen is drawn; the returned action runs after it, also when it failed. */
        Runnable before();

        /** Draws over the screen on the band, in GUI pixels, each frame it was drawn, before the action {@link #before} returned. */
        default void over(GuiGraphics graphics) {
        }
    }

    /**
     * Shows {@code made} on the display from the next frame, laid out at {@code screenWidth} x {@code screenHeight} so that it
     * stands at the texture's top left corner.
     */
    public <T extends Screen> T show(T made, int screenWidth, int screenHeight, Around around) {
        initializing = true;
        try {
            made.init(Minecraft.getInstance(), screenWidth, screenHeight);
        } finally {
            initializing = false;
        }
        screen = made;
        this.around = around;
        ready = false;
        mouseX = -1.0;
        mouseY = -1.0;
        return made;
    }

    /** The display goes dark; the screen is let go without its {@code removed} (the station ends what it opened). */
    public void hide(Screen shown) {
        if (screen == shown) {
            screen = null;
            around = Around.NONE;
            ready = false;
        }
    }

    /**
     * The world was left: every display goes dark. The stations are dropped with the world without being closed, so their own
     * {@link #hide} never comes, and the screen would be drawn on every frame from then on.
     */
    public static void hideAll() {
        for (ScreenDisplay display : ALL) {
            display.hide(display.screen);
        }
    }

    public Screen screen() {
        return screen;
    }

    /** True once a picture has been drawn for the shown screen. */
    public boolean ready() {
        return ready && screen != null;
    }

    /** The cursor on the band in GUI pixels, or off it (any negative). */
    public void pointAt(double x, double y) {
        mouseX = x;
        mouseY = y;
    }

    /** Where the cursor is on the band, GUI pixels (negative off it): for local checks. */
    public double[] cursor() {
        return new double[] {mouseX, mouseY};
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public RenderType renderType() {
        return RenderType.text(location);
    }

    /** The display being drawn right now, or null. */
    public static ScreenDisplay drawing() {
        return drawing;
    }

    /** While a display is drawn, the target that stands for the window; else null. */
    public static RenderTarget drawingTarget() {
        return drawing == null ? null : drawing.target;
    }

    /**
     * While a display is drawn with the cursor on it: how far the cursor is past the whole GUI pixel the screen is given, x and
     * y, 0 to 1; else null. What follows the cursor can be moved by it to follow it smoothly.
     */
    public static float[] cursorRest() {
        ScreenDisplay shown = drawing;
        if (shown == null || shown.mouseX < 0.0 || shown.mouseY < 0.0) {
            return null;
        }
        return new float[] {(float) (shown.mouseX - Math.floor(shown.mouseX)), (float) (shown.mouseY - Math.floor(shown.mouseY))};
    }

    /**
     * While a display is drawn: the clips asked for from now on are moved by {@code x, y} GUI pixels, for what is drawn moved on
     * the band (the game's clips do not follow the pose in this version). Back to 0, 0 when it is done.
     */
    public static void shiftClips(int x, int y) {
        ScreenDisplay shown = drawing;
        if (shown != null) {
            shown.clipX = x;
            shown.clipY = y;
        }
    }

    /** A clip of the screen being drawn, in the texture's pixels. */
    public void clip(ScreenRectangle rectangle) {
        if (rectangle == null) {
            RenderSystem.disableScissor();
        } else {
            RenderSystem.enableScissor((rectangle.left() + clipX) * scale, target.height - (rectangle.bottom() + clipY) * scale,
                    Math.max(0, rectangle.width() * scale), Math.max(0, rectangle.height() * scale));
        }
    }

    /** Called once a frame before the game draws: every shown display's picture for this frame. */
    public static void beforeFrames(float partialTick) {
        for (ScreenDisplay display : ALL) {
            if (display.screen != null) {
                display.beforeFrame(partialTick);
            }
        }
    }

    private void beforeFrame(float partialTick) {
        Screen shown = screen;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        prepare(minecraft);
        RenderTarget main = minecraft.getMainRenderTarget();
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0.0F, width, height, 0.0F, 1000.0F, 21000.0F),
                VertexSorting.ORTHOGRAPHIC_Z);
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.translation(0.0F, 0.0F, DEPTH);
        RenderSystem.applyModelViewMatrix();
        target.setClearColor(0.0F, 0.0F, 0.0F, 1.0F);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        Lighting.setupFor3DItems();
        int x = mouseX < 0.0 ? -1000 : Mth.floor(mouseX);
        int y = mouseY < 0.0 ? -1000 : Mth.floor(mouseY);
        Runnable after = around.before();
        clipX = 0;
        clipY = 0;
        drawing = this;
        try {
            GuiGraphics graphics = new GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource());
            if (backdrop != null) {
                backdrop.draw(graphics, shown, partialTick);
            }
            shown.render(graphics, x, y, partialTick);
            around.over(graphics);
            graphics.flush();
            if (GlStateManager.getBoundFramebuffer() != target.frameBufferId) {
                target.bindWrite(true);
            }
            // Whatever the screen drew see-through, the display is lit and solid.
            RenderSystem.colorMask(false, false, false, true);
            RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 1.0F);
            RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.colorMask(true, true, true, true);
        } catch (RuntimeException e) {
            HandsOnCobblemon.LOGGER.warn("{} failed to draw on its display", what, e);
            screen = null;
        } finally {
            drawing = null;
            after.run();
            RenderSystem.disableScissor();
            main.bindWrite(true);
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
        }
        GlStateManager._bindTexture(target.getColorTextureId());
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        ready = screen != null;
    }

    private void prepare(Minecraft minecraft) {
        int wanted = WorldHands.isTracking() ? VR_SCALE : Mth.clamp(Mth.ceil(minecraft.getWindow().getWidth() * share / width), 2, 8);
        int textureWidth = width * wanted;
        int textureHeight = height * wanted;
        if (target == null) {
            target = new TextureTarget(textureWidth, textureHeight, true, Minecraft.ON_OSX);
            filter();
        } else if (target.width != textureWidth || target.height != textureHeight) {
            target.resize(textureWidth, textureHeight, Minecraft.ON_OSX);
            filter();
            ready = false;
        }
        scale = wanted;
        if (!registered) {
            minecraft.getTextureManager().register(location, picture);
            registered = true;
        }
    }

    private void filter() {
        GlStateManager._bindTexture(target.getColorTextureId());
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    }

    /** The render target's colour texture under the display's name; the target owns it. */
    private final class Picture extends AbstractTexture {
        @Override
        public void load(ResourceManager resourceManager) {
        }

        @Override
        public int getId() {
            return target == null ? 0 : target.getColorTextureId();
        }

        @Override
        public void setFilter(boolean blur, boolean mipmap) {
        }

        @Override
        public void releaseId() {
        }

        @Override
        public void close() {
        }
    }
}
