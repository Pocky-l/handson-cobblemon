package com.pockyl.handson_cobblemon.client.pc;

import net.minecraft.util.StringUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

/**
 * The wiki browser's address bar: dark text on a white field without a shadow, a caret, a selection drawn as the old
 * desktop drew it (white on blue), the clipboard, and the text sliding sideways to keep the caret in view.
 */
final class WikiField {
    private static final int MAX_LENGTH = 300;

    private final Font font;
    private final int x;
    private final int y;
    private final int width;
    private String value = "";
    private int cursor;
    private int anchor;
    private int scroll;
    private boolean focused;
    private double focusedAt;

    WikiField(Font font, int x, int y, int width) {
        this.font = font;
        this.x = x;
        this.y = y;
        this.width = width;
    }

    String value() {
        return value;
    }

    void setValue(String text) {
        value = text.length() > MAX_LENGTH ? text.substring(0, MAX_LENGTH) : text;
        cursor = 0;
        anchor = 0;
        scroll = 0;
    }

    boolean focused() {
        return focused;
    }

    /** Focused with all the text chosen, as a click into an old browser's address bar did. */
    void focus() {
        focused = true;
        focusedAt = PcDesktop.now();
        anchor = 0;
        cursor = value.length();
    }

    void blur() {
        focused = false;
        cursor = 0;
        anchor = 0;
        scroll = 0;
    }

    void click(double px) {
        int at = scroll + font.plainSubstrByWidth(value.substring(scroll), (int) Math.round(px - x)).length();
        cursor = Math.min(value.length(), at);
        if (!Screen.hasShiftDown()) {
            anchor = cursor;
        }
        focusedAt = PcDesktop.now();
    }

    boolean keyPressed(int keyCode) {
        boolean shift = Screen.hasShiftDown();
        if (Screen.isSelectAll(keyCode)) {
            anchor = 0;
            cursor = value.length();
            return true;
        }
        if (Screen.isCopy(keyCode)) {
            Minecraft.getInstance().keyboardHandler.setClipboard(selected());
            return true;
        }
        if (Screen.isCut(keyCode)) {
            Minecraft.getInstance().keyboardHandler.setClipboard(selected());
            insert("");
            return true;
        }
        if (Screen.isPaste(keyCode)) {
            insert(Minecraft.getInstance().keyboardHandler.getClipboard());
            return true;
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_BACKSPACE -> {
                if (cursor == anchor && cursor > 0) {
                    anchor = Screen.hasControlDown() ? wordStart(cursor) : cursor - 1;
                }
                insert("");
            }
            case GLFW.GLFW_KEY_DELETE -> {
                if (cursor == anchor && cursor < value.length()) {
                    anchor = Screen.hasControlDown() ? wordEnd(cursor) : cursor + 1;
                }
                insert("");
            }
            case GLFW.GLFW_KEY_LEFT -> move(Screen.hasControlDown() ? wordStart(cursor) : cursor == anchor || shift
                    ? cursor - 1 : Math.min(cursor, anchor), shift);
            case GLFW.GLFW_KEY_RIGHT -> move(Screen.hasControlDown() ? wordEnd(cursor) : cursor == anchor || shift
                    ? cursor + 1 : Math.max(cursor, anchor), shift);
            case GLFW.GLFW_KEY_HOME -> move(0, shift);
            case GLFW.GLFW_KEY_END -> move(value.length(), shift);
            default -> {
                return false;
            }
        }
        return true;
    }

    void charTyped(char character) {
        if (StringUtil.isAllowedChatCharacter(character)) {
            insert(Character.toString(character));
        }
    }

    private void move(int to, boolean select) {
        cursor = Math.max(0, Math.min(value.length(), to));
        if (!select) {
            anchor = cursor;
        }
        focusedAt = PcDesktop.now();
    }

    private String selected() {
        return value.substring(Math.min(cursor, anchor), Math.max(cursor, anchor));
    }

    private void insert(String text) {
        String clean = text.replace("\n", " ").replace("\r", "").replace("\t", " ");
        int from = Math.min(cursor, anchor);
        int to = Math.max(cursor, anchor);
        String next = value.substring(0, from) + clean + value.substring(to);
        if (next.length() > MAX_LENGTH) {
            clean = clean.substring(0, Math.max(0, clean.length() - (next.length() - MAX_LENGTH)));
            next = value.substring(0, from) + clean + value.substring(to);
        }
        value = next;
        cursor = from + clean.length();
        anchor = cursor;
        focusedAt = PcDesktop.now();
    }

    private int wordStart(int from) {
        int at = Math.max(0, from - 1);
        while (at > 0 && value.charAt(at) == ' ') {
            at--;
        }
        while (at > 0 && value.charAt(at - 1) != ' ' && value.charAt(at - 1) != '/') {
            at--;
        }
        return at;
    }

    private int wordEnd(int from) {
        int at = from;
        while (at < value.length() && value.charAt(at) == ' ') {
            at++;
        }
        while (at < value.length() && value.charAt(at) != ' ' && value.charAt(at) != '/') {
            at++;
        }
        return at;
    }

    void render(GuiGraphics graphics) {
        // The text slides so the caret stays inside the field.
        if (cursor < scroll) {
            scroll = cursor;
        }
        while (scroll < cursor && font.width(value.substring(scroll, cursor)) > width - 2) {
            scroll++;
        }
        scroll = Math.min(scroll, value.length());
        String shown = font.plainSubstrByWidth(value.substring(scroll), width);
        int textY = y;
        graphics.drawString(font, shown, x, textY, 0xFF1B1B1B, false);
        if (!focused) {
            return;
        }
        int from = Math.max(scroll, Math.min(cursor, anchor));
        int to = Math.min(scroll + shown.length(), Math.max(cursor, anchor));
        if (to > from) {
            int x0 = x + font.width(value.substring(scroll, from));
            int x1 = x + font.width(value.substring(scroll, to));
            graphics.fill(x0, textY - 1, x1, textY + 9, 0xFF316AC5);
            graphics.drawString(font, value.substring(from, to), x0, textY, 0xFFFFFFFF, false);
        }
        if ((long) ((PcDesktop.now() - focusedAt) * 1000.0) / 500L % 2L == 0L) {
            int cx = x + font.width(value.substring(scroll, Math.max(scroll, cursor))) - (cursor > scroll ? 1 : 0);
            graphics.fill(cx, textY - 1, cx + 1, textY + 9, 0xFF000000);
        }
    }
}
