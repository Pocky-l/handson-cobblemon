package com.pockyl.handson_cobblemon.client;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import org.joml.Vector2f;
import org.lwjgl.glfw.GLFW;

import com.pockyl.handson_cobblemon.HandsOnConfig;

/**
 * The screen the game shows while the Pokedex is held up: see-through, so the world and the hands stay in view. It passes
 * the live Pokedex screen ({@link PokedexScreens}, already set up at its own size) every click, scroll and key, with the
 * cursor cast onto the displays; {@link PokedexDisplay} draws it onto them. Every one of them tells the hands the player is
 * working the device, so they hold still for it; a button held also holds the view's answer to the cursor.
 *
 * <p>The cursor is drawn here, on the point of the displays it points at ({@link HeldPokedex#pointer}): the window's own
 * would stay put while the hands carry that point a few pixels, so it is hidden while the Pokedex is up.
 *
 * <p>The movement keys (walk, jump, sneak, sprint) still move the player while nothing is typed into the Pokedex's search:
 * the game gives a screen every key, so the movement keys are kept by {@link WalkInput}, which the player's input reads.
 */
final class HoldScreen extends Screen {
    /**
     * The cursor, an arrow like the system's: B its outline, W its face, one window pixel each (two from 2160 rows up).
     */
    private static final String[] ARROW = {
            "B",
            "BB",
            "BWB",
            "BWWB",
            "BWWWB",
            "BWWWWB",
            "BWWWWWB",
            "BWWWWWWB",
            "BWWWWWWWB",
            "BWWWWWWWWB",
            "BWWWWWWWWWB",
            "BWWWWWWBBBBB",
            "BWWWBWWB",
            "BWWB BWWB",
            "BWB  BWWB",
            "BB    BWWB",
            "B     BWWB",
            "       BWWB",
            "       BWWB",
            "        BB"};
    private static final int OUTLINE = 0xFF000000;
    private static final int FACE = 0xFFFFFFFF;

    private final Screen pokedex;
    /** Where the last press or drag was on the display: drags pass the Pokedex screen its own movement. */
    private float heldX;
    private float heldY;

    HoldScreen(Screen pokedex) {
        super(pokedex.getTitle());
        this.pokedex = pokedex;
    }

    /** The Pokedex screen shown on the displays. */
    Screen pokedex() {
        return pokedex;
    }

    @Override
    public void added() {
        pokedex.added();
        HeldPokedex.raise(this);
        WalkInput.start();
    }

    @Override
    protected void init() {
        GLFW.glfwSetInputMode(Minecraft.getInstance().getWindow().getWindow(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_HIDDEN);
    }

    @Override
    public void removed() {
        // Keys still down are the game's again once the screen is gone (it reads them afresh); none stays stuck here.
        WalkInput.stop();
        pokedex.removed();
        HeldPokedex.lower(this);
        // The game takes the cursor back right after this when it closes, or the next screen keeps it shown.
        GLFW.glfwSetInputMode(Minecraft.getInstance().getWindow().getWindow(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
    }

    @Override
    public void tick() {
        Minecraft game = Minecraft.getInstance();
        if (!game.options.getCameraType().isFirstPerson()) {
            onClose();
            return;
        }
        if (!OtherHands.canHoldPokedex() || HeldPokedex.isUnseen()) {
            // Another mod keeps the hands, or keeps them from being drawn: the same page goes on in Cobblemon's own screen.
            PokedexScreens.letGo(pokedex);
            game.setScreen(pokedex);
            HeldPokedex.vanish();
            return;
        }
        if (typing()) {
            // Typing a W into the search must not walk on.
            WalkInput.release();
        }
        pokedex.tick();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        HeldPokedex.screenFrame();
        Window window = minecraft.getWindow();
        Vector2f at = HeldPokedex.pointer(minecraft.mouseHandler.xpos() * width / window.getScreenWidth(),
                minecraft.mouseHandler.ypos() * height / window.getScreenHeight(), width, height);
        int pixel = Math.max(1, Math.round(window.getHeight() / 1080.0F));
        float scale = (float) (pixel / window.getGuiScale());
        // The GUI is drawn over the window's own width in GUI pixels, which the screen's whole-number width rounds up.
        float acrossDrawn = (float) (window.getWidth() / window.getGuiScale() / width);
        float downDrawn = (float) (window.getHeight() / window.getGuiScale() / height);
        graphics.pose().pushPose();
        graphics.pose().translate(at.x * acrossDrawn, at.y * downDrawn, 0.0F);
        graphics.pose().scale(scale, scale, 1.0F);
        for (int row = 0; row < ARROW.length; row++) {
            String line = ARROW[row];
            int from = 0;
            for (int i = 1; i <= line.length(); i++) {
                if (i == line.length() || line.charAt(i) != line.charAt(from)) {
                    char c = line.charAt(from);
                    if (c != ' ') {
                        graphics.fill(from, row, i, row + 1, c == 'B' ? OUTLINE : FACE);
                    }
                    from = i;
                }
            }
        }
        graphics.pose().popPose();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        HeldPokedex.pointed();
        Vector2f at = display(mouseX, mouseY);
        pokedex.mouseMoved(at.x, at.y);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        HeldPokedex.pointed();
        HeldPokedex.pressed(true);
        Vector2f at = display(mouseX, mouseY);
        heldX = at.x;
        heldY = at.y;
        return pokedex.mouseClicked(at.x, at.y, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        HeldPokedex.pointed();
        HeldPokedex.pressed(false);
        Vector2f at = display(mouseX, mouseY);
        return pokedex.mouseReleased(at.x, at.y, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        HeldPokedex.pointed();
        Vector2f at = display(mouseX, mouseY);
        float movedX = at.x - heldX;
        float movedY = at.y - heldY;
        heldX = at.x;
        heldY = at.y;
        return pokedex.mouseDragged(at.x, at.y, button, movedX, movedY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        HeldPokedex.pointed();
        Vector2f at = display(mouseX, mouseY);
        return pokedex.mouseScrolled(at.x, at.y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!typing() && HandsOnConfig.on(HandsOnConfig.WALK_WITH_POKEDEX) && WalkInput.press(keyCode, scanCode, true)) {
            return true;
        }
        HeldPokedex.pointed();
        return pokedex.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        WalkInput.press(keyCode, scanCode, false);
        return pokedex.keyReleased(keyCode, scanCode, modifiers);
    }

    /** True while the Pokedex's search box has the keyboard: keys are letters then. */
    private boolean typing() {
        return pokedex.getFocused() instanceof EditBox box && box.isFocused();
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        HeldPokedex.pointed();
        return pokedex.charTyped(codePoint, modifiers);
    }

    @Override
    public void onClose() {
        pokedex.onClose();
        if (minecraft != null && minecraft.screen == this) {
            minecraft.setScreen(null);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return pokedex.isPauseScreen();
    }

    private Vector2f display(double mouseX, double mouseY) {
        return HeldPokedex.toScreen(mouseX, mouseY, width, height);
    }
}
