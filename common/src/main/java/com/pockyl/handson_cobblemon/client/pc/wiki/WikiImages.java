package com.pockyl.handson_cobblemon.client.pc.wiki;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;

/**
 * The wiki's pictures for the PC's browser, kept while the game runs: fetched when a page shows them, PNG only (other
 * formats stay a frame with their name), decoded and scaled down off the render thread, made textures on it. The wiki
 * itself scales a big picture to the size shown ({@code /images/thumb/...}), so little is downloaded; the oldest pictures
 * are let go past a limit.
 */
public final class WikiImages {
    /** The widths asked of the wiki's thumbnailer, so its cache serves most of them. */
    private static final int FILE_CAP = 6 << 20;
    private static final int MAX_SIDE = 4096;
    private static final int KEEP = 160;
    private static final long KEEP_PIXELS = 24L << 20;
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private static final Map<String, Picture> CACHE = new LinkedHashMap<>(64, 0.75F, true);
    private static final ConcurrentLinkedQueue<Picture> DECODED = new ConcurrentLinkedQueue<>();
    private static int made;

    private WikiImages() {
    }

    public enum State {
        LOADING, READY, FAILED
    }

    /** One picture at one size. */
    public static final class Picture {
        final String path;
        final String fallback;
        final int wanted;
        volatile State state = State.LOADING;
        volatile NativeImage decoded;
        ResourceLocation texture;
        int width;
        int height;
        boolean smooth;
        double usedAt;

        private Picture(String path, String fallback, int wanted) {
            this.path = path;
            this.fallback = fallback;
            this.wanted = wanted;
        }

        public State state() {
            return state;
        }

        public ResourceLocation texture() {
            return texture;
        }

        public int width() {
            return width;
        }

        public int height() {
            return height;
        }
    }

    /**
     * The path to fetch for a picture of the wiki shown {@code texels} wide, chosen among the sizes the page itself names
     * (its src, its srcset, the file): the wiki makes thumbnails only of sizes its pages use, any other width answers with
     * no picture. The smallest at least as wide as wanted, else the widest; null when it is not the wiki's or not a format
     * this browser reads.
     */
    public static String pathFor(String src, String srcset, int shownWidth, int fileWidth, int texels) {
        String original = original(src);
        if (original == null) {
            return null;
        }
        String lower = original.toLowerCase(Locale.ROOT);
        boolean png = lower.endsWith(".png");
        if (!png && !lower.endsWith(".svg")) {
            return null;
        }
        List<String> paths = new ArrayList<>();
        List<Integer> widths = new ArrayList<>();
        offer(paths, widths, src, src.equals(original) ? fileWidth : shownWidth);
        for (String part : srcset.split(",")) {
            String[] words = part.trim().split("\\s+");
            if (words.length != 2 || shownWidth <= 0 && !words[1].endsWith("w")) {
                continue;
            }
            try {
                String size = words[1].substring(0, words[1].length() - 1);
                int width = words[1].endsWith("x") ? Math.round(Float.parseFloat(size) * shownWidth)
                        : words[1].endsWith("w") ? Integer.parseInt(size) : 0;
                offer(paths, widths, words[0], width);
            } catch (NumberFormatException ignored) {
                // A size this browser does not read: that candidate is left out.
            }
        }
        if (png) {
            offer(paths, widths, original, fileWidth);
        }
        String best = null;
        int bestWidth = 0;
        for (int i = 0; i < paths.size(); i++) {
            int width = widths.get(i);
            boolean enough = width * 10 >= texels * 9;
            boolean bestEnough = bestWidth * 10 >= texels * 9;
            if (best == null || enough && (!bestEnough || width < bestWidth) || !enough && !bestEnough && width > bestWidth) {
                best = paths.get(i);
                bestWidth = width;
            }
        }
        return best;
    }

    private static void offer(List<String> paths, List<Integer> widths, String src, int width) {
        String path = src.startsWith(WikiNet.BASE) ? src.substring(WikiNet.BASE.length()) : src;
        if (!path.startsWith("/images/") || !path.toLowerCase(Locale.ROOT).endsWith(".png") || paths.contains(path)) {
            return;
        }
        paths.add(path);
        widths.add(Math.max(1, width));
    }

    /** The file a picture's src stands for: {@code /images/a/ab/Name.png}, or null when it is not on the wiki. */
    static String original(String src) {
        String path = src;
        if (path.startsWith(WikiNet.BASE)) {
            path = path.substring(WikiNet.BASE.length());
        }
        if (!path.startsWith("/images/")) {
            return null;
        }
        int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        if (path.startsWith("/images/thumb/")) {
            String rest = path.substring("/images/thumb/".length());
            int last = rest.lastIndexOf('/');
            return last <= 0 ? null : "/images/" + rest.substring(0, last);
        }
        return path;
    }

    /** The picture at {@code path}, asked for at {@code texels} wide: starts loading the first time. Render thread. */
    public static Picture get(String path, String fallback, int texels) {
        Picture picture = CACHE.get(path);
        if (picture == null) {
            picture = new Picture(path, fallback, Math.max(8, texels));
            CACHE.put(path, picture);
            Picture loading = picture;
            WikiNet.async(() -> {
                load(loading);
                return null;
            });
        }
        picture.usedAt = now();
        return picture;
    }

    /** Pictures still on their way. */
    public static int loading() {
        int count = 0;
        for (Picture picture : CACHE.values()) {
            if (picture.state == State.LOADING) {
                count++;
            }
        }
        return count;
    }

    /** Pictures that failed are fetched again when next shown (a page reloaded). */
    public static void forgetFailed() {
        CACHE.values().removeIf(picture -> picture.state == State.FAILED);
    }

    /** Makes textures of the pictures decoded since the last frame, and lets the oldest go. Render thread. */
    public static void upload() {
        Picture picture;
        while ((picture = DECODED.poll()) != null) {
            NativeImage image = picture.decoded;
            picture.decoded = null;
            if (image == null) {
                continue;
            }
            if (CACHE.get(picture.path) != picture) {
                image.close();
                continue;
            }
            DynamicTexture texture = new DynamicTexture(image);
            texture.setFilter(picture.smooth, false);
            picture.texture = HandsOnCobblemon.id("wiki/picture_" + made++);
            Minecraft.getInstance().getTextureManager().register(picture.texture, texture);
            picture.state = State.READY;
        }
        trim();
    }

    private static void trim() {
        if (CACHE.size() <= KEEP && pixels() <= KEEP_PIXELS) {
            return;
        }
        double recent = now() - 5.0;
        List<String> gone = new ArrayList<>();
        Iterator<Map.Entry<String, Picture>> iterator = CACHE.entrySet().iterator();
        while (iterator.hasNext() && (CACHE.size() - gone.size() > KEEP || pixels() > KEEP_PIXELS)) {
            Map.Entry<String, Picture> entry = iterator.next();
            Picture picture = entry.getValue();
            if (picture.usedAt > recent || picture.state == State.LOADING) {
                continue;
            }
            gone.add(entry.getKey());
            release(picture);
            picture.width = 0;
            picture.height = 0;
        }
        gone.forEach(CACHE::remove);
    }

    private static long pixels() {
        long sum = 0;
        for (Picture picture : CACHE.values()) {
            sum += (long) picture.width * picture.height;
        }
        return sum;
    }

    private static void release(Picture picture) {
        if (picture.texture != null) {
            Minecraft.getInstance().getTextureManager().release(picture.texture);
            picture.texture = null;
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Off the render thread
    // ---------------------------------------------------------------------------------------------------------------

    private static void load(Picture picture) {
        NativeImage image = null;
        try {
            try {
                image = fetch(picture.path);
            } catch (IOException | RuntimeException first) {
                if (picture.fallback == null || picture.fallback.equals(picture.path)) {
                    throw first;
                }
                image = fetch(picture.fallback);
            }
            if (image.getWidth() > picture.wanted * 3 / 2) {
                NativeImage smaller = shrink(image, picture.wanted);
                image.close();
                image = smaller;
            }
            picture.width = image.getWidth();
            picture.height = image.getHeight();
            picture.smooth = image.getWidth() > picture.wanted * 21 / 20;
            picture.decoded = image;
            DECODED.add(picture);
        } catch (Throwable failed) {
            // Whatever went wrong (no answer, not a picture, too big, a decoder's complaint), it shows as a frame.
            if (image != null) {
                image.close();
            }
            picture.state = State.FAILED;
        }
    }

    private static NativeImage fetch(String path) throws IOException {
        byte[] bytes = WikiNet.get(path, FILE_CAP).body();
        if (bytes.length < 24) {
            throw new IOException("Not a picture");
        }
        for (int i = 0; i < PNG.length; i++) {
            if (bytes[i] != PNG[i]) {
                throw new IOException("Not a PNG");
            }
        }
        int width = readInt(bytes, 16);
        int height = readInt(bytes, 20);
        if (width <= 0 || height <= 0 || width > MAX_SIDE || height > MAX_SIDE) {
            throw new IOException("Picture too big: " + width + "x" + height);
        }
        // Read as RGBA whatever the file holds (grey, RGB, palette): shrinking and textures expect four channels.
        return NativeImage.read(NativeImage.Format.RGBA, new java.io.ByteArrayInputStream(bytes));
    }

    private static int readInt(byte[] bytes, int at) {
        return (bytes[at] & 0xFF) << 24 | (bytes[at + 1] & 0xFF) << 16 | (bytes[at + 2] & 0xFF) << 8 | bytes[at + 3] & 0xFF;
    }

    /** {@code image} averaged down to {@code width} wide (alpha-weighted, so edges keep no dark fringe). */
    private static NativeImage shrink(NativeImage image, int width) {
        int sourceWidth = image.getWidth();
        int sourceHeight = image.getHeight();
        int height = Math.max(1, Math.round(sourceHeight * (float) width / sourceWidth));
        NativeImage out = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) {
            int y0 = y * sourceHeight / height;
            int y1 = Math.max(y0 + 1, (y + 1) * sourceHeight / height);
            for (int x = 0; x < width; x++) {
                int x0 = x * sourceWidth / width;
                int x1 = Math.max(x0 + 1, (x + 1) * sourceWidth / width);
                long a = 0;
                long r = 0;
                long g = 0;
                long b = 0;
                int count = 0;
                for (int sy = y0; sy < y1; sy++) {
                    for (int sx = x0; sx < x1; sx++) {
                        int abgr = image.getPixelRGBA(sx, sy);
                        int alpha = abgr >>> 24;
                        a += alpha;
                        r += (long) (abgr & 0xFF) * alpha;
                        g += (long) (abgr >>> 8 & 0xFF) * alpha;
                        b += (long) (abgr >>> 16 & 0xFF) * alpha;
                        count++;
                    }
                }
                int pixel = 0;
                if (a > 0) {
                    int ra = (int) (r / a);
                    int ga = (int) (g / a);
                    int ba = (int) (b / a);
                    int aa = (int) (a / count);
                    pixel = aa << 24 | ba << 16 | ga << 8 | ra;
                }
                out.setPixelRGBA(x, y, pixel);
            }
        }
        return out;
    }

    private static double now() {
        return net.minecraft.Util.getMillis() / 1000.0;
    }
}
