package com.pockyl.handson_cobblemon.client.pc;

import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Cobblemon's own PC screen as an application: laid out at its own size, so it stands at the window's content corner, and
 * given every click, drag, wheel turn and key of its window. Closing its window is Cobblemon's Escape (markings saved, the
 * PC's off sound, the link dropped); the screen then closes itself and the desktop lets the window go.
 */
final class StorageApp implements PcApp {
    static final int WIDTH = 349;
    static final int HEIGHT = 205;
    private static final Component TITLE = Component.translatable("handson_cobblemon.station.pc.window");

    /** Room kept around an addon's button below or beside Cobblemon's frame (GUI pixels). */
    private static final int ADDON_MARGIN = 4;

    final PCGUI gui;
    private int width = WIDTH;
    private int height = HEIGHT;

    /**
     * Laid out at Cobblemon's own size; an addon that puts a button outside Cobblemon's frame (More Cobblemon Tweaks' Sort
     * below it) gets a window grown evenly round the frame, so the frame stays centred and the button is on the window.
     */
    StorageApp(PCGUI gui) {
        this.gui = gui;
        Minecraft minecraft = Minecraft.getInstance();
        gui.init(minecraft, WIDTH, HEIGHT);
        int outX = 0;
        int outY = 0;
        for (GuiEventListener child : gui.children()) {
            if (child instanceof AbstractWidget widget && widget.visible) {
                outX = Math.max(outX, Math.max(-widget.getX(), widget.getX() + widget.getWidth() - WIDTH));
                outY = Math.max(outY, Math.max(-widget.getY(), widget.getY() + widget.getHeight() - HEIGHT));
            }
        }
        if (outX > 0 || outY > 0) {
            // Each way on its own (the frame is centred each way), and never past the desktop's room for a window.
            width = Math.min(WIDTH + 2 * (outX > 0 ? outX + ADDON_MARGIN : 0), PcDesktop.WIDTH - 2 * PcWindow.BORDER);
            height = Math.min(HEIGHT + 2 * (outY > 0 ? outY + ADDON_MARGIN : 0),
                    PcDesktop.TASKBAR_TOP - 2 * PcWindow.BORDER - PcWindow.TITLE);
            gui.init(minecraft, width, height);
        }
    }

    @Override
    public PcDesktop.Kind kind() {
        return PcDesktop.Kind.STORAGE;
    }

    @Override
    public Component title() {
        return TITLE;
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    @Override
    public boolean clipped() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        gui.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void mouseClicked(double x, double y, int button) {
        gui.mouseClicked(x, y, button);
    }

    @Override
    public void mouseDragged(double x, double y, int button, double dx, double dy) {
        gui.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public void mouseReleased(double x, double y, int button) {
        gui.mouseReleased(x, y, button);
    }

    @Override
    public void mouseScrolled(double x, double y, double amount) {
        gui.mouseScrolled(x, y, 0.0, amount);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return gui.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void charTyped(char character, int modifiers) {
        gui.charTyped(character, modifiers);
    }

    @Override
    public boolean typing() {
        return gui.getFocused() instanceof EditBox box && box.isFocused();
    }

    /** The arrows turn the boxes, as on Cobblemon's screen. */
    @Override
    public boolean wantsKey(int keyCode) {
        return keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT;
    }

    @Override
    public void tick() {
        gui.tick();
    }

    @Override
    public boolean close() {
        escape(gui);
        return false;
    }

    /** Cobblemon's Escape: a name being typed is let go first, then markings saved, the off sound, the link dropped. */
    static void escape(PCGUI gui) {
        gui.setFocused(null);
        gui.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
    }
}
