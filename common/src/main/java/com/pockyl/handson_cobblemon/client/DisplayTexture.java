package com.pockyl.handson_cobblemon.client;

import com.cobblemon.mod.common.client.gui.pokedex.widgets.PokemonInfoWidget;
import com.google.gson.JsonSyntaxException;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.EXTTextureFilterAnisotropic;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;

import java.io.IOException;

/**
 * The picture on the device's displays: Cobblemon's Pokedex screen drawn into a texture of its own, sized to show about as
 * many pixels as the displays take on the window when the device is up, so text stays sharp at any window size. Only the
 * screen's blue is kept: everything around it is painted over with the blue's own outline colour, so no frame pixel can
 * creep onto a display edge, not even from the smaller mipmap levels the hand-held device is drawn with.
 */
public final class DisplayTexture {
    /** The texture as the game knows it, for {@link #renderType()}. */
    public static final ResourceLocation LOCATION = HandsOnCobblemon.id("pokedex_display");

    /** Share of the window's width the raised displays take, roughly: it picks the texture's pixels per GUI pixel. */
    private static final float DISPLAY_SHARE = 0.6F;
    /**
     * Pixels of the texture per GUI pixel while the hands are tracked (VR), where the window says nothing about the eyes: a power
     * of two, so the screen's pixels stay whole in every smaller level the eyes read it at.
     */
    private static final int VR_SCALE = 8;
    /** Sharper at a slant, as the hand holds it; more costs only on the GPU's texture reads. */
    private static final float ANISOTROPY = 8.0F;

    /**
     * The lit display behind the Pokedex screen's see-through glass, where the flat screen would show the world: the deep
     * blue of the device's own screen.
     */
    private static final float BACKLIGHT_RED = 0.07F;
    private static final float BACKLIGHT_GREEN = 0.26F;
    private static final float BACKLIGHT_BLUE = 0.36F;
    /** The outline of the screen's blue (58, 150, 182), painted over everything outside it. */
    private static final float OUTLINE_RED = 58.0F / 255.0F;
    private static final float OUTLINE_GREEN = 150.0F / 255.0F;
    private static final float OUTLINE_BLUE = 182.0F / 255.0F;

    /** The depth the screen is drawn at in its ortho projection. */
    private static final float DEPTH = -11000.0F;
    /**
     * The Pokemon's portrait is clipped to its viewport, a rectangle the size of Cobblemon's info widget a little below its
     * top: that clip is how its drawing is known, so it alone can be moved against the panel ({@link HeldPokedex#portraitX}).
     */
    private static final int PORTRAIT_SLACK = 2;
    private static final int PORTRAIT_DROP = 40;
    /** Space kept between a tooltip and the blue's outer edge. */
    private static final int TOOLTIP_MARGIN = 2;
    /** The game's menu blur, which Cobblemon's tooltips run on the window under them. */
    private static final ResourceLocation BLUR = ResourceLocation.withDefaultNamespace("shaders/post/blur.json");

    private static final Picture PICTURE = new Picture();
    private static TextureTarget target;
    private static boolean registered;
    private static boolean ready;
    private static int scale;
    private static boolean drawing;
    private static PokemonInfoWidget info;
    /** The picture's graphics and the clip last set on it, while it is drawn. */
    private static GuiGraphics graphics;
    private static ScreenRectangle clip;
    private static float shiftX;
    private static float shiftY;
    /** Pictures whose drawing ended with another framebuffer bound than the display's. */
    private static int stray;
    /** The menu blur made for this texture when a tooltip first needs it. */
    private static PostChain blurChain;
    private static boolean blurFailed;
    private static boolean blurred;
    /** Tooltip blurs run on the display so far (the shots read it to know a tooltip was drawn). */
    private static int blurs;

    private DisplayTexture() {
    }

    /** How the displays are drawn: lit by themselves, on the world's depth, sharing the batch of whatever holds them. */
    public static RenderType renderType() {
        return RenderType.text(LOCATION);
    }

    /** True once a picture has been drawn. */
    public static boolean ready() {
        return ready;
    }

    /** True while the Pokedex screen is drawn into the texture: clipping then works in the texture's pixels. */
    public static boolean isDrawing() {
        return drawing;
    }

    /** Pixels of the texture per GUI pixel of the Pokedex screen. */
    public static int scale() {
        return scale;
    }

    /** The texture's height in pixels. */
    public static int height() {
        return target == null ? 0 : target.height;
    }

    static void draw(Screen pokedex, int mouseX, int mouseY, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        prepare(minecraft);
        RenderTarget main = minecraft.getMainRenderTarget();

        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(
                new Matrix4f().setOrtho(0.0F, DisplayLayout.SCREEN_WIDTH, DisplayLayout.SCREEN_HEIGHT, 0.0F, 1000.0F, 21000.0F),
                VertexSorting.ORTHOGRAPHIC_Z);
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.translation(0.0F, 0.0F, DEPTH);
        RenderSystem.applyModelViewMatrix();
        info = infoWidget(pokedex);
        shiftX = 0.0F;
        shiftY = 0.0F;
        clip = null;

        target.setClearColor(BACKLIGHT_RED, BACKLIGHT_GREEN, BACKLIGHT_BLUE, 1.0F);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        Lighting.setupFor3DItems();
        drawing = true;
        try {
            graphics = new GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource());
            pokedex.renderWithTooltip(graphics, mouseX, mouseY, partialTick);
            graphics.flush();
            int bound = GlStateManager.getBoundFramebuffer();
            if (bound != target.frameBufferId) {
                // Something on the way bound a framebuffer other than the display's: what was drawn after that is lost for
                // this picture, but the frame and the opaque glass below still go to the display, never to that framebuffer.
                stray++;
                if (stray == 1) {
                    HandsOnCobblemon.LOGGER.warn("The Pokedex screen left framebuffer {} bound instead of the display's {}",
                            bound, target.frameBufferId);
                }
                target.bindWrite(true);
            }
            paintOutside();
            // The screen's glassy parts write their own alpha; the display is solid, so the texture is made opaque.
            RenderSystem.colorMask(false, false, false, true);
            RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 1.0F);
            RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.colorMask(true, true, true, true);
        } finally {
            drawing = false;
            info = null;
            graphics = null;
            clip = null;
            RenderSystem.disableScissor();
            main.bindWrite(true);
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
        }
        if (blurred) {
            // The blur leaves the texture filtered nearest, as it does the window.
            blurred = false;
            filter();
        }
        GlStateManager._bindTexture(target.getColorTextureId());
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        ready = true;
    }

    /**
     * While the Pokedex screen is drawn, the target that stands for the window: Cobblemon's tooltips bind the game's main
     * target around their blur, and everything drawn after them must still come here.
     */
    public static RenderTarget drawingTarget() {
        return drawing ? target : null;
    }

    /**
     * A Cobblemon tooltip asks for the blur under it ({@code GameRenderer.processBlurEffect}) after it has clipped to its box
     * and before it draws, inside a pose of its own. On a flat screen a tooltip may hang over the frame; on the device the
     * blue's edge would cut it, and one across the middle would fold with the hinge. So it is moved onto the half the cursor
     * is on (onto the whole blue when it is wider than a half), and then what lies under it is blurred, as on the window.
     */
    public static void tooltip(float partialTick) {
        ScreenRectangle box = clip;
        if (box != null && graphics != null) {
            // The tooltip's edge strips lie one pixel beside its clip on every side.
            int left = box.left() - 1;
            int right = box.right() + 1;
            boolean leftHalf = box.left() + box.width() / 2 < DisplayLayout.RIGHT_PANEL_START;
            int low = leftHalf ? DisplayLayout.BLUE_LEFT + TOOLTIP_MARGIN : DisplayLayout.LEFT_PANEL_END + 1;
            int high = leftHalf ? DisplayLayout.RIGHT_PANEL_START - 1 : DisplayLayout.BLUE_RIGHT - TOOLTIP_MARGIN;
            if (right - left > high - low) {
                low = DisplayLayout.BLUE_LEFT + TOOLTIP_MARGIN;
                high = DisplayLayout.BLUE_RIGHT - TOOLTIP_MARGIN;
            }
            int dx = inside(left, right, low, high);
            int dy = inside(box.top() - 1, box.bottom() + 1, DisplayLayout.BLUE_TOP + TOOLTIP_MARGIN,
                    DisplayLayout.BLUE_BOTTOM - TOOLTIP_MARGIN);
            if (dx != 0 || dy != 0) {
                graphics.pose().translate(dx, dy, 0.0F);
                RenderSystem.enableScissor((box.left() + dx) * scale, target.height - (box.bottom() + dy) * scale,
                        box.width() * scale, box.height() * scale);
            }
        }
        blur(partialTick);
    }

    /** How far the span from {@code from} to {@code to} moves to lie between {@code low} and {@code high}; 0 if it cannot. */
    private static int inside(int from, int to, int low, int high) {
        if (to - from > high - low) {
            return 0;
        }
        return to > high ? high - to : from < low ? low - from : 0;
    }

    /** What lies under a tooltip, blurred with the game's own menu blur at the strength the player set for menus. */
    private static void blur(float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        float radius = minecraft.options.getMenuBackgroundBlurriness();
        if (radius < 1.0F || blurFailed) {
            return;
        }
        if (blurChain == null) {
            try {
                blurChain = new PostChain(minecraft.getTextureManager(), minecraft.getResourceManager(), target, BLUR);
            } catch (IOException | JsonSyntaxException e) {
                blurFailed = true;
                HandsOnCobblemon.LOGGER.warn("No blur under the Pokedex tooltips on the held device", e);
                return;
            }
            blurChain.resize(target.width, target.height);
        }
        blurChain.setUniform("Radius", radius);
        blurChain.process(partialTick);
        blurred = true;
        blurs++;
    }

    /**
     * Called whenever the screen being drawn clips to a rectangle (null: no clip): inside the portrait's viewport the drawing
     * is moved by the portrait's shift, everywhere else it is where the screen puts it. A tooltip's box is its last clip.
     */
    public static void clipped(ScreenRectangle rectangle) {
        clip = rectangle;
        boolean portrait = rectangle != null && info != null
                && rectangle.width() == info.getWidth() && rectangle.height() == info.getHeight()
                && Math.abs(rectangle.left() - info.getX()) <= PORTRAIT_SLACK
                && rectangle.top() >= info.getY() && rectangle.top() - info.getY() <= PORTRAIT_DROP;
        float x = portrait ? HeldPokedex.portraitX() : 0.0F;
        float y = portrait ? HeldPokedex.portraitY() : 0.0F;
        if (x != shiftX || y != shiftY) {
            shiftX = x;
            shiftY = y;
            RenderSystem.getModelViewStack().translation(x, y, DEPTH);
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static PokemonInfoWidget infoWidget(Screen pokedex) {
        for (GuiEventListener child : pokedex.children()) {
            if (child instanceof PokemonInfoWidget widget) {
                return widget;
            }
        }
        return null;
    }

    /**
     * Everything around the screen's blue, its frame and the glow it casts, and the frame's gap between the header tabs, in
     * the blue's outline colour.
     */
    private static void paintOutside() {
        RenderSystem.clearColor(OUTLINE_RED, OUTLINE_GREEN, OUTLINE_BLUE, 1.0F);
        clear(0, 0, DisplayLayout.SCREEN_WIDTH, DisplayLayout.BLUE_TOP);
        clear(0, DisplayLayout.BLUE_BOTTOM, DisplayLayout.SCREEN_WIDTH, DisplayLayout.SCREEN_HEIGHT);
        clear(0, DisplayLayout.BLUE_TOP, DisplayLayout.BLUE_LEFT, DisplayLayout.BLUE_BOTTOM);
        clear(DisplayLayout.BLUE_RIGHT, DisplayLayout.BLUE_TOP, DisplayLayout.SCREEN_WIDTH, DisplayLayout.BLUE_BOTTOM);
        clear(DisplayLayout.NOTCH_LEFT, DisplayLayout.BLUE_TOP, DisplayLayout.NOTCH_RIGHT, DisplayLayout.NOTCH_BOTTOM);
        // The blue's rounded corners and the header tabs' inner corners let the frame's dark corner pixels through.
        int left = DisplayLayout.BLUE_LEFT;
        int right = DisplayLayout.BLUE_RIGHT;
        int top = DisplayLayout.BLUE_TOP;
        int bottom = DisplayLayout.BLUE_BOTTOM;
        clear(left, top, left + 3, top + 1);
        clear(left, top + 1, left + 1, top + 3);
        clear(right - 3, top, right, top + 1);
        clear(right - 1, top + 1, right, top + 3);
        clear(left, bottom - 1, left + 3, bottom);
        clear(left, bottom - 3, left + 1, bottom - 1);
        clear(right - 3, bottom - 1, right, bottom);
        clear(right - 1, bottom - 3, right, bottom - 1);
        clear(DisplayLayout.NOTCH_LEFT - 1, top, DisplayLayout.NOTCH_LEFT, top + 1);
        clear(DisplayLayout.NOTCH_RIGHT, top, DisplayLayout.NOTCH_RIGHT + 1, top + 1);
        RenderSystem.disableScissor();
    }

    /** Clears a rectangle given in the screen's pixels, top-down, to the clear colour. */
    private static void clear(int left, int top, int right, int bottom) {
        RenderSystem.enableScissor(left * scale, target.height - bottom * scale, (right - left) * scale, (bottom - top) * scale);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
    }

    private static void prepare(Minecraft minecraft) {
        int wanted = WorldHands.isTracking() ? VR_SCALE
                : Mth.clamp(Mth.ceil(minecraft.getWindow().getWidth() * DISPLAY_SHARE / DisplayLayout.SCREEN_WIDTH), 2, 8);
        int width = DisplayLayout.SCREEN_WIDTH * wanted;
        int height = DisplayLayout.SCREEN_HEIGHT * wanted;
        if (target == null) {
            target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
            filter();
        } else if (target.width != width || target.height != height) {
            target.resize(width, height, Minecraft.ON_OSX);
            filter();
            ready = false;
            if (blurChain != null) {
                blurChain.resize(width, height);
            }
        }
        scale = wanted;
        if (!registered) {
            minecraft.getTextureManager().register(LOCATION, PICTURE);
            registered = true;
        }
    }

    /** Smooth at any size: linear, mipmapped, and sharper at a slant where the driver offers it. */
    private static void filter() {
        GlStateManager._bindTexture(target.getColorTextureId());
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        if (GL.getCapabilities().GL_EXT_texture_filter_anisotropic) {
            float most = GL11.glGetFloat(EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT);
            GL11.glTexParameterf(GL11.GL_TEXTURE_2D, EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT,
                    Math.min(ANISOTROPY, most));
        }
    }

    /**
     * The render target's colour texture under {@link #LOCATION}. The target owns it: nothing here may delete it, and the
     * filter set in {@link #filter()} must not be reset by the render type.
     */
    private static final class Picture extends AbstractTexture {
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
