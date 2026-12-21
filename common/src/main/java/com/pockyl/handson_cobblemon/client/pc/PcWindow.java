package com.pockyl.handson_cobblemon.client.pc;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * A window on the PC's desktop: an application's content inside a frame with a blue title bar, the application's icon and
 * title, a minimize and a close button. Positions are the desktop's GUI pixels; {@link #x}, {@link #y} is the content's top
 * left corner.
 */
final class PcWindow {
    static final int BORDER = 4;
    static final int TITLE = 19;
    static final int BUTTON = 14;

    /** What a point on the window is. */
    enum Part {
        CLOSE, MINIMIZE, TITLE, CONTENT, FRAME
    }

    final PcApp app;
    int x;
    int y;
    boolean minimized;

    PcWindow(PcApp app, int x, int y) {
        this.app = app;
        this.x = x;
        this.y = y;
    }

    int left() {
        return x - BORDER;
    }

    int top() {
        return y - TITLE;
    }

    int right() {
        return x + app.width() + BORDER;
    }

    int bottom() {
        return y + app.height() + BORDER;
    }

    int closeX() {
        return right() - BORDER - BUTTON;
    }

    int minimizeX() {
        return closeX() - BUTTON - 2;
    }

    int buttonY() {
        return top() + 3;
    }

    /** What is at {@code px, py}, or null off the window (or the window minimized). */
    Part partAt(double px, double py) {
        if (minimized || px < left() || px >= right() || py < top() || py >= bottom()) {
            return null;
        }
        if (py >= buttonY() && py < buttonY() + BUTTON) {
            if (px >= closeX() && px < closeX() + BUTTON) {
                return Part.CLOSE;
            }
            if (px >= minimizeX() && px < minimizeX() + BUTTON) {
                return Part.MINIMIZE;
            }
        }
        if (py < y) {
            return Part.TITLE;
        }
        if (px >= x && px < x + app.width() && py < y + app.height()) {
            return Part.CONTENT;
        }
        return Part.FRAME;
    }

    /** Moves the window by {@code dx, dy}, kept whole on the desktop above the taskbar. */
    void moveBy(int dx, int dy) {
        int w = app.width();
        int h = app.height();
        x = Math.max(BORDER, Math.min(PcDesktop.WIDTH - BORDER - w, x + dx));
        y = Math.max(TITLE, Math.min(PcDesktop.TASKBAR_TOP - BORDER - h, y + dy));
    }

    /** The frame and the title bar; {@code pressed} and {@code hovered} are title buttons or null. */
    void drawFrame(GuiGraphics graphics, Font font, boolean focused, Part pressed, Part hovered) {
        int left = left();
        int top = top();
        int right = right();
        int bottom = bottom();
        int frame = focused ? 0xFF0831D9 : 0xFF6F86D9;
        // Frame and body: the body shows where the application leaves its corners open.
        graphics.fill(left, top + 3, right, bottom, frame);
        graphics.fill(x, y, x + app.width(), y + app.height(), 0xFFECE9D8);
        graphics.fill(left + 1, y, left + 2, bottom - 1, focused ? 0xFF3D7BF2 : 0xFF8FA6E6);
        graphics.fill(right - 2, y, right - 1, bottom - 1, focused ? 0xFF0019B8 : 0xFF5C74C9);
        // Title bar with rounded top corners; paler while another window is in front.
        int light = focused ? 0xFF3B8CFF : 0xFFA9BEF0;
        graphics.fill(left + 3, top, right - 3, top + 1, light);
        graphics.fill(left + 1, top + 1, right - 1, top + 3, light);
        if (focused) {
            graphics.fillGradient(left, top + 3, right, top + 10, 0xFF2A7BFF, 0xFF0858E8);
            graphics.fillGradient(left, top + 10, right, y, 0xFF0858E8, 0xFF0A4DD2);
        } else {
            graphics.fillGradient(left, top + 3, right, top + 10, 0xFF9DB5EE, 0xFF7F9BE3);
            graphics.fillGradient(left, top + 10, right, y, 0xFF7F9BE3, 0xFF7590DC);
        }
        PcDesktop.icon(graphics, app.kind(), left + 4, top + 2, 1.0F);
        int titleRight = minimizeX() - 4;
        String title = font.plainSubstrByWidth(app.title().getString(), titleRight - (left + 23));
        graphics.drawString(font, net.minecraft.network.chat.Component.literal(title).withStyle(ChatFormatting.BOLD),
                left + 23, top + 6, focused ? 0xFFFFFFFF : 0xFFE4EAF8, focused);
        // Minimize: a blue button with a bar at its foot. Close: a red one with a cross.
        int by = buttonY();
        button(graphics, minimizeX(), by, false, focused, pressed == Part.MINIMIZE, hovered == Part.MINIMIZE);
        graphics.fill(minimizeX() + 4, by + 9, minimizeX() + 9, by + 11, 0xFFFFFFFF);
        button(graphics, closeX(), by, true, focused, pressed == Part.CLOSE, hovered == Part.CLOSE);
        for (int i = 0; i < 6; i++) {
            int cx = closeX() + 4 + i;
            graphics.fill(cx, by + 4 + i, cx + 1, by + 5 + i, 0xFFFFFFFF);
            graphics.fill(cx, by + 9 - i, cx + 1, by + 10 - i, 0xFFFFFFFF);
        }
    }

    private static void button(GuiGraphics graphics, int x, int y, boolean close, boolean focused, boolean pressed,
                               boolean hovered) {
        graphics.fill(x, y, x + BUTTON, y + BUTTON, focused ? 0xFFFFFFFF : 0xFFDCE3F7);
        int top;
        int bottom;
        if (close) {
            top = pressed ? 0xFFB8341A : hovered ? 0xFFF09070 : 0xFFE8774F;
            bottom = pressed ? 0xFFD0563A : hovered ? 0xFFD24A2A : 0xFFC4381B;
            if (!focused) {
                top = 0xFFD9A08F;
                bottom = 0xFFC47A66;
            }
        } else {
            top = pressed ? 0xFF1A4BC4 : hovered ? 0xFF5E9CFF : 0xFF3F86F5;
            bottom = pressed ? 0xFF3A74E6 : hovered ? 0xFF2C66E0 : 0xFF1D57D6;
            if (!focused) {
                top = 0xFF9EB4EC;
                bottom = 0xFF7F98DD;
            }
        }
        graphics.fillGradient(x + 1, y + 1, x + BUTTON - 1, y + BUTTON - 1, top, bottom);
    }
}
