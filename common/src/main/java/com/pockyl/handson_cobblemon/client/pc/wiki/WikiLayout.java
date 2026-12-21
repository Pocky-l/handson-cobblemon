package com.pockyl.handson_cobblemon.client.pc.wiki;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A wiki page laid out as an old browser would show it on the PC's small screen: paragraphs wrapped to the width, headings,
 * lists with their markers, tables with columns fitted to their content (rows told one by one when the columns cannot fit),
 * the infobox and picture frames as boxes, the wiki's crafting grids as slots, picture sequences shown one after another,
 * links and item names to hover. Positions are GUI pixels from the page's top left corner; built on the render thread
 * (it measures with the game's font).
 */
public final class WikiLayout {
    public static final int LINE = 11;
    public static final int TEXT = 0xFF202122;
    public static final int GRAY = 0xFF54595D;
    public static final int LINK = 0xFF0645AD;
    public static final int VISITED = 0xFF0B0080;
    public static final int NEW = 0xFFBA0000;
    public static final int EXTERNAL = 0xFF3366CC;
    public static final int RULE = 0xFFA2A9B1;
    public static final int BORDER = 0xFFC8CCD1;
    public static final int HEAD = 0xFFEAECF0;
    public static final int CELL = 0xFFF8F9FA;
    /** How long each picture of a sequence stays, seconds. */
    public static final double SEQUENCE_STEP = 1.6;
    /** Texture pixels per GUI pixel the PC's display draws at 1920 x 1080: thumbnails are asked for this sharp. */
    private static final int TEXELS = 3;
    private static final int HUGE = 100000;

    public enum Kind {
        FILL, TEXT, PICTURE, SLOT, ARROW
    }

    /** One thing drawn on the page. */
    public static final class Op {
        public final Kind kind;
        public int x;
        public int y;
        public int w;
        public int h;
        public int color;
        public String string;
        public Style style;
        public FormattedCharSequence text;
        public int scale = 1;
        public int link = -1;
        public String path;
        public String fallback;
        public String alt;
        public int texels;
        public int seq = -1;
        public int frame;

        Op(Kind kind, int x, int y, int w, int h) {
            this.kind = kind;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }
    }

    /** A place on the page that leads somewhere ({@link #hrefs}) or names an item ({@link #tipTexts}). */
    public static final class Area {
        public int x;
        public int y;
        public final int w;
        public final int h;
        public final int target;
        public int seq = -1;
        public int frame;

        Area(int x, int y, int w, int h, int target) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.target = target;
        }

        public boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    public final int width;
    public final int height;
    public final List<Op> ops;
    public final List<Area> links;
    public final List<Area> tips;
    public final List<String> hrefs;
    public final List<String> tipTexts;
    public final Map<String, Integer> anchors;
    private final List<Integer> sequenceFrames;

    private WikiLayout(int width, Box box, Ctx ctx) {
        this.width = width;
        this.height = box.height;
        this.ops = box.ops;
        this.links = box.links;
        this.tips = box.tips;
        this.anchors = box.anchors;
        this.hrefs = ctx.hrefs;
        this.tipTexts = ctx.tipTexts;
        this.sequenceFrames = ctx.sequenceFrames;
    }

    /** Whether a part of a picture sequence is the one shown at {@code time} seconds. */
    public boolean shown(int seq, int frame, double time) {
        if (seq < 0) {
            return true;
        }
        int frames = sequenceFrames.get(seq);
        return frames <= 1 || (int) Math.floor(time / SEQUENCE_STEP) % frames == frame;
    }

    /**
     * Lays out {@code content} under a heading: {@code title} in big letters and {@code subtitle} (may be empty) in small
     * grey ones under a rule.
     */
    public static WikiLayout build(Html.Node content, String title, String subtitle, int width, Font font) {
        Ctx ctx = new Ctx(font);
        Flow page = new Flow(ctx, width);
        if (!title.isEmpty()) {
            Flow heading = new Flow(ctx, width / 2);
            Inh inh = new Inh();
            heading.words(title, inh);
            heading.finish();
            Box big = heading.box;
            for (Op op : big.ops) {
                op.x *= 2;
                op.y *= 2;
                op.scale = 2;
            }
            big.height *= 2;
            big.width *= 2;
            page.block(big, 0);
            page.rule(RULE);
            if (!subtitle.isEmpty()) {
                Inh gray = new Inh();
                gray.color = GRAY;
                page.y += 2;
                page.words(subtitle, gray);
                page.endLine();
            }
            page.gap(6);
        }
        page.children(content, new Inh());
        page.finish();
        page.box.height += 8;
        return new WikiLayout(width, page.box, ctx);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The pieces of a layout
    // ---------------------------------------------------------------------------------------------------------------

    private enum Mode {
        LAYOUT, MIN, MAX
    }

    private static final class Ctx {
        final Font font;
        Mode mode = Mode.LAYOUT;
        final List<String> hrefs = new ArrayList<>();
        final Map<String, Integer> hrefIds = new HashMap<>();
        final List<String> tipTexts = new ArrayList<>();
        final Map<String, Integer> tipIds = new HashMap<>();
        final Map<Html.Node, Integer> sequences = new IdentityHashMap<>();
        final List<Integer> sequenceFrames = new ArrayList<>();

        Ctx(Font font) {
            this.font = font;
        }

        int href(String href) {
            return hrefIds.computeIfAbsent(href, key -> {
                hrefs.add(key);
                return hrefs.size() - 1;
            });
        }

        int tip(String text) {
            return tipIds.computeIfAbsent(text, key -> {
                tipTexts.add(key);
                return tipTexts.size() - 1;
            });
        }

        int sequence(Html.Node node, int frames) {
            return sequences.computeIfAbsent(node, key -> {
                sequenceFrames.add(frames);
                return sequenceFrames.size() - 1;
            });
        }
    }

    /** What a piece of the page takes from the elements around it. */
    private static final class Inh {
        boolean bold;
        boolean italic;
        boolean underline;
        boolean strike;
        int color = TEXT;
        int link = -1;
        /** 0 left, 1 centre, 2 right. */
        int align;
        int capWidth = Integer.MAX_VALUE;
        int capHeight = 120;
        /** Lists laid out in a line, as the wiki's navigation boxes show them. */
        boolean inline;
        boolean noMarkers;
        int listDepth;

        Inh copy() {
            Inh copy = new Inh();
            copy.bold = bold;
            copy.italic = italic;
            copy.underline = underline;
            copy.strike = strike;
            copy.color = color;
            copy.link = link;
            copy.align = align;
            copy.capWidth = capWidth;
            copy.capHeight = capHeight;
            copy.inline = inline;
            copy.noMarkers = noMarkers;
            copy.listDepth = listDepth;
            return copy;
        }

        Style style() {
            Style style = Style.EMPTY;
            if (bold) {
                style = style.withBold(true);
            }
            if (italic) {
                style = style.withItalic(true);
            }
            if (underline) {
                style = style.withUnderlined(true);
            }
            if (strike) {
                style = style.withStrikethrough(true);
            }
            return style;
        }

        boolean sameText(Inh other) {
            return bold == other.bold && italic == other.italic && underline == other.underline && strike == other.strike
                    && color == other.color && link == other.link;
        }
    }

    private static final class Box {
        final List<Op> ops = new ArrayList<>();
        final List<Area> links = new ArrayList<>();
        final List<Area> tips = new ArrayList<>();
        final Map<String, Integer> anchors = new HashMap<>();
        int width;
        int height;
        int leadingGap;
        int trailingGap;
        int firstLineTop = -1;
        int firstLineHeight = LINE;

        void put(Box child, int dx, int dy) {
            for (Op op : child.ops) {
                op.x += dx;
                op.y += dy;
                ops.add(op);
            }
            for (Area area : child.links) {
                area.x += dx;
                area.y += dy;
                links.add(area);
            }
            for (Area area : child.tips) {
                area.x += dx;
                area.y += dy;
                tips.add(area);
            }
            child.anchors.forEach((id, at) -> anchors.putIfAbsent(id, at + dy));
            width = Math.max(width, dx + child.width);
            height = Math.max(height, dy + child.height);
            if (firstLineTop < 0 && child.firstLineTop >= 0) {
                firstLineTop = child.firstLineTop + dy;
                firstLineHeight = child.firstLineHeight;
            }
        }

        void tag(int seq, int frame) {
            for (Op op : ops) {
                if (op.seq < 0) {
                    op.seq = seq;
                    op.frame = frame;
                }
            }
            for (Area area : links) {
                if (area.seq < 0) {
                    area.seq = seq;
                    area.frame = frame;
                }
            }
            for (Area area : tips) {
                if (area.seq < 0) {
                    area.seq = seq;
                    area.frame = frame;
                }
            }
        }

        void fill(int x, int y, int w, int h, int color) {
            Op op = new Op(Kind.FILL, x, y, w, h);
            op.color = color;
            ops.add(op);
        }
    }

    /** A piece of the line being built. */
    private static final class Piece {
        final Kind kind;
        final Inh inh;
        final StringBuilder text = new StringBuilder();
        int width;
        int height;
        Op picture;

        Piece(Kind kind, Inh inh) {
            this.kind = kind;
            this.inh = inh;
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Flow: blocks stacked, inline content broken into lines
    // ---------------------------------------------------------------------------------------------------------------

    private static final class Flow {
        final Ctx ctx;
        final int width;
        final Box box = new Box();
        int y;
        int gap;
        boolean any;
        final List<Piece> line = new ArrayList<>();
        int lineX;
        int lineAlign;
        boolean space;
        Inh spaceInh;

        Flow(Ctx ctx, int width) {
            this.ctx = ctx;
            this.width = Math.max(0, width);
        }

        Font font() {
            return ctx.font;
        }

        boolean measuring() {
            return ctx.mode != Mode.LAYOUT;
        }

        // --- vertical rhythm -------------------------------------------------------------------------------------

        void gap(int g) {
            gap = Math.max(gap, g);
        }

        /** Content comes at {@link #y}: the gap before it is taken (or handed to the parent at the start). */
        void start() {
            if (!any) {
                box.leadingGap = Math.max(box.leadingGap, gap);
            } else {
                y += gap;
            }
            gap = 0;
            any = true;
        }

        void finish() {
            endLine();
            box.trailingGap = gap;
            box.height = Math.max(box.height, y);
        }

        /** A box laid out elsewhere, at {@code x} on its own line. */
        void block(Box child, int x) {
            endLine();
            gap(child.leadingGap);
            start();
            box.put(child, x, y);
            y += child.height;
            gap(child.trailingGap);
        }

        /** A box laid out elsewhere, placed by the current alignment. */
        void block(Box child, Inh inh) {
            int x = measuring() ? 0 : inh.align == 1 ? (width - child.width) / 2 : inh.align == 2 ? width - child.width : 0;
            block(child, Math.max(0, x));
        }

        void rule(int color) {
            endLine();
            start();
            box.fill(0, y + 1, Math.max(1, measuring() ? 1 : width), 1, color);
            y += 3;
        }

        void anchor(String id) {
            if (!id.isEmpty()) {
                box.anchors.putIfAbsent(id, line.isEmpty() ? y + (any ? gap : 0) : y);
            }
        }

        // --- inline content ----------------------------------------------------------------------------------------

        void words(String text, Inh inh) {
            int length = text.length();
            int i = 0;
            while (i < length) {
                char c = text.charAt(i);
                if (c == ' ' || c == '\n' || c == '\t' || c == '\r') {
                    space = true;
                    spaceInh = inh;
                    i++;
                    continue;
                }
                int end = i;
                while (end < length) {
                    char e = text.charAt(end);
                    if (e == ' ' || e == '\n' || e == '\t' || e == '\r') {
                        break;
                    }
                    end++;
                }
                word(text.substring(i, end).replace('\u00A0', ' '), inh);
                i = end;
            }
        }

        int textWidth(String text, Inh inh) {
            return font().width(FormattedText.of(text, inh.style()));
        }

        void word(String word, Inh inh) {
            int wordWidth = textWidth(word, inh);
            int spaceWidth = space && !line.isEmpty() ? textWidth(" ", spaceInh) : 0;
            if (!line.isEmpty() && ctx.mode != Mode.MAX && lineX + spaceWidth + wordWidth > width) {
                endLine();
                spaceWidth = 0;
            }
            if (spaceWidth > 0) {
                text(" ", spaceInh, spaceWidth);
            }
            space = false;
            if (ctx.mode == Mode.LAYOUT && wordWidth > width && width > 8) {
                // Wider than the line: cut where the line ends.
                String rest = word;
                while (!rest.isEmpty()) {
                    int room = width - lineX;
                    String part = font().substrByWidth(FormattedText.of(rest, inh.style()), room).getString();
                    if (part.isEmpty()) {
                        if (!line.isEmpty()) {
                            endLine();
                            continue;
                        }
                        part = rest.substring(0, Character.charCount(rest.codePointAt(0)));
                    }
                    text(part, inh, textWidth(part, inh));
                    rest = rest.substring(part.length());
                    if (!rest.isEmpty()) {
                        endLine();
                    }
                }
                return;
            }
            text(word, inh, wordWidth);
        }

        private void text(String text, Inh inh, int textWidth) {
            if (line.isEmpty()) {
                lineAlign = inh.align;
            }
            Piece last = line.isEmpty() ? null : line.get(line.size() - 1);
            if (last != null && last.kind == Kind.TEXT && last.inh.sameText(inh)) {
                last.text.append(text);
                last.width += textWidth;
            } else {
                Piece piece = new Piece(Kind.TEXT, inh);
                piece.text.append(text);
                piece.width = textWidth;
                piece.height = 8;
                line.add(piece);
            }
            lineX += textWidth;
        }

        void picture(Op picture, Inh inh) {
            int spaceWidth = space && !line.isEmpty() ? textWidth(" ", spaceInh) : 0;
            if (!line.isEmpty() && ctx.mode != Mode.MAX && lineX + spaceWidth + picture.w > width) {
                endLine();
                spaceWidth = 0;
            }
            if (spaceWidth > 0) {
                text(" ", spaceInh, spaceWidth);
            }
            space = false;
            if (line.isEmpty()) {
                lineAlign = inh.align;
            }
            Piece piece = new Piece(Kind.PICTURE, inh);
            piece.picture = picture;
            piece.width = picture.w;
            piece.height = picture.h;
            line.add(piece);
            lineX += picture.w;
        }

        void lineBreak() {
            if (line.isEmpty()) {
                start();
                y += LINE;
                return;
            }
            endLine();
        }

        void endLine() {
            space = false;
            if (line.isEmpty()) {
                return;
            }
            // Trailing spaces take no room.
            Piece last = line.get(line.size() - 1);
            int lineWidth = lineX;
            if (last.kind == Kind.TEXT) {
                int trimmed = last.text.length();
                while (trimmed > 0 && last.text.charAt(trimmed - 1) == ' ') {
                    trimmed--;
                }
                if (trimmed < last.text.length()) {
                    String kept = last.text.substring(0, trimmed);
                    lineWidth -= last.width - textWidth(kept, last.inh);
                    last.width = textWidth(kept, last.inh);
                    last.text.setLength(trimmed);
                }
            }
            int height = LINE;
            for (Piece piece : line) {
                if (piece.kind == Kind.PICTURE) {
                    height = Math.max(height, piece.height + 2);
                }
            }
            start();
            int x = 0;
            if (!measuring()) {
                x = lineAlign == 1 ? (width - lineWidth) / 2 : lineAlign == 2 ? width - lineWidth : 0;
                x = Math.max(0, x);
            }
            if (box.firstLineTop < 0) {
                box.firstLineTop = y;
                box.firstLineHeight = height;
            }
            for (Piece piece : line) {
                if (piece.kind == Kind.TEXT) {
                    if (piece.text.length() > 0 && !measuring()) {
                        Op op = new Op(Kind.TEXT, x, y + (height - 8) / 2, piece.width, 8);
                        op.string = piece.text.toString();
                        op.style = piece.inh.style();
                        op.text = FormattedCharSequence.forward(op.string, op.style);
                        op.color = piece.inh.color;
                        op.link = piece.inh.link;
                        box.ops.add(op);
                        if (piece.inh.link >= 0) {
                            box.links.add(new Area(x, y, piece.width, height, piece.inh.link));
                        }
                    }
                } else {
                    Op op = piece.picture;
                    op.x = x;
                    op.y = y + (height - op.h) / 2;
                    if (!measuring()) {
                        box.ops.add(op);
                        if (op.link >= 0) {
                            box.links.add(new Area(op.x, op.y, op.w, op.h, op.link));
                        }
                    }
                }
                x += piece.width;
            }
            box.width = Math.max(box.width, x);
            y += height;
            line.clear();
            lineX = 0;
        }

        // --- the tree ----------------------------------------------------------------------------------------------

        void children(Html.Node node, Inh inh) {
            for (Html.Node child : node.children) {
                walk(child, inh);
            }
        }

        void walk(Html.Node node, Inh inh) {
            if (node.isText()) {
                words(node.text, inh);
                return;
            }
            if (hidden(node)) {
                return;
            }
            String tag = node.tag;
            Inh in = styled(node, inh);
            anchor(node.attr("id"));
            if (in.inline && !tag.equals("table") && !tag.equals("pre") && !tag.equals("img") && !tag.equals("br")
                    && !node.hasClass("item-slot") && !node.hasClass("image-sequence") && !node.hasClass("row-label")
                    && !node.hasClass("row-content")) {
                if (tag.equals("ul") || tag.equals("ol")) {
                    inlineList(node, in);
                } else {
                    children(node, in);
                }
                return;
            }
            switch (tag) {
                case "br" -> lineBreak();
                case "img" -> picture(picture(node, in), in);
                case "p" -> {
                    endLine();
                    gap(5);
                    children(node, in);
                    endLine();
                    gap(5);
                }
                case "h1", "h2", "h3", "h4", "h5", "h6" -> heading(node, in);
                case "ul", "ol" -> list(node, in);
                case "li" -> listItem(node, in, -1, 12);
                case "dl" -> {
                    endLine();
                    gap(3);
                    children(node, in);
                    endLine();
                    gap(3);
                }
                case "dt" -> {
                    endLine();
                    Inh bold = in.copy();
                    bold.bold = true;
                    children(node, bold);
                    endLine();
                }
                case "dd", "blockquote" -> indented(node, in, 12, tag.equals("blockquote") ? 12 : 0);
                case "pre" -> pre(node);
                case "hr" -> {
                    endLine();
                    gap(4);
                    rule(RULE);
                    gap(4);
                }
                case "table" -> {
                    endLine();
                    gap(5);
                    Box table = table(node, in, width);
                    block(table, node.attr("align").equals("center") || node.hasClass("infobox-table") ? center(in) : in);
                    gap(5);
                }
                case "a", "b", "strong", "i", "em", "u", "ins", "s", "del", "strike", "span", "small", "big", "sup", "sub",
                     "code", "tt", "kbd", "samp", "var", "cite", "dfn", "abbr", "font", "mark", "q", "label", "bdi", "bdo",
                     "time", "data", "nobr", "wbr" -> children(node, in);
                default -> division(node, in);
            }
        }

        /** Block elements that are not paragraphs, lists or tables: the wiki's own boxes by their classes, or plain. */
        void division(Html.Node node, Inh in) {
            if (node.hasClass("image-link")) {
                children(node, in);
                return;
            }
            if (node.hasClass("pc-file")) {
                Inh big = in.copy();
                big.capHeight = 170;
                endLine();
                children(node, big);
                endLine();
                return;
            }
            if (node.hasClass("item-slot")) {
                Box slot = slot(node, in);
                block(slot, in);
                return;
            }
            if (node.hasClass("image-sequence") || node.hasClass("infobox-image-row")) {
                sequence(node, in);
                return;
            }
            if (node.hasClass("item-slot-row") || node.hasClass("crafting-interface") || node.hasClass("main-content-grid")
                    || node.hasClass("main-footer") || node.hasClass("gallery") || node.hasClass("interface")) {
                row(node, in);
                return;
            }
            if (node.hasClass("infobox")) {
                Inh inner = in.copy();
                inner.capHeight = 110;
                framed(node, inner, Math.min(width, 210), true, CELL, BORDER, 4);
                return;
            }
            if (node.hasClass("thumb") || node.tag.equals("figure")) {
                Inh inner = in.copy();
                inner.capHeight = 150;
                framed(node, inner, -1, true, CELL, BORDER, 3);
                return;
            }
            if (node.hasClass("toc")) {
                Inh inner = in.copy();
                inner.noMarkers = true;
                framed(node, inner, -1, false, CELL, RULE, 5);
                return;
            }
            if (node.hasClass("navbox")) {
                framed(node, in, width, false, 0xFFFDFDFD, RULE, 3);
                return;
            }
            if (node.hasClass("navbox-header") || node.hasClass("infobox-title")) {
                endLine();
                gap(2);
                Flow header = new Flow(ctx, width);
                Inh bold = in.copy();
                bold.bold = true;
                bold.align = 1;
                header.children(node, bold);
                header.finish();
                if (!measuring()) {
                    header.box.ops.add(0, background(0, -2, width, header.box.height + 4, HEAD));
                }
                header.box.height += 2;
                block(header.box, 0);
                gap(4);
                return;
            }
            if (node.hasClass("row-label")) {
                endLine();
                gap(3);
                Inh bold = in.copy();
                bold.bold = true;
                children(node, bold);
                endLine();
                return;
            }
            if (node.hasClass("row-content")) {
                Inh inline = in.copy();
                inline.inline = node.hasClass("hlist") || node.parent != null && node.parent.hasClass("hlist") || inline.inline;
                indented(node, inline, 8, 0);
                return;
            }
            endLine();
            children(node, in);
            endLine();
        }

        static Op background(int x, int y, int w, int h, int color) {
            Op op = new Op(Kind.FILL, x, y, w, h);
            op.color = color;
            return op;
        }

        static Inh center(Inh in) {
            Inh centered = in.copy();
            centered.align = 1;
            return centered;
        }

        void heading(Html.Node node, Inh in) {
            endLine();
            boolean contents = node.parent != null && node.parent.hasClass("toctitle");
            int level = node.tag.charAt(1) - '0';
            gap(contents ? 0 : level <= 2 ? 12 : level == 3 ? 9 : 6);
            Inh bold = in.copy();
            bold.bold = true;
            if (contents) {
                bold.align = 1;
            }
            children(node, bold);
            endLine();
            if (level <= 2 && !contents) {
                rule(RULE);
            }
            gap(contents ? 3 : 4);
        }

        /** A box with a frame and a background: shrink-to-fit ({@code fixed} -1) or a fixed width; centred or not. */
        void framed(Html.Node node, Inh in, int fixed, boolean centred, int background, int border, int padding) {
            endLine();
            gap(6);
            int inner;
            if (ctx.mode == Mode.MIN) {
                inner = measure(node, in, Mode.MIN);
            } else if (fixed >= 0 && ctx.mode == Mode.LAYOUT) {
                inner = fixed - 2 * padding - 2;
            } else {
                inner = Math.min(measure(node, in, Mode.MAX), (ctx.mode == Mode.MAX ? HUGE : width) - 2 * padding - 2);
            }
            Flow content = new Flow(ctx, inner);
            content.children(node, in);
            content.finish();
            Box frame = new Box();
            int w = inner + 2 * padding + 2;
            int h = content.box.height + 2 * padding + 2;
            if (!measuring()) {
                frame.fill(0, 0, w, h, border);
                frame.fill(1, 1, w - 2, h - 2, background);
            }
            frame.put(content.box, padding + 1, padding + 1);
            frame.width = w;
            frame.height = h;
            block(frame, centred ? center(in) : in);
            gap(6);
        }

        void indented(Html.Node node, Inh in, int left, int right) {
            endLine();
            Flow inner = new Flow(ctx, width - left - right);
            inner.children(node, in);
            inner.finish();
            block(inner.box, left);
        }

        void list(Html.Node node, Inh in) {
            endLine();
            boolean top = in.listDepth == 0;
            gap(top ? 4 : 0);
            boolean ordered = node.tag.equals("ol");
            boolean markers = !in.noMarkers && !node.style("list-style").contains("none")
                    && !node.style("list-style-type").contains("none") && !node.hasClass("gallery");
            int number = 1;
            try {
                number = node.attr("start").isEmpty() ? 1 : Integer.parseInt(node.attr("start").trim());
            } catch (NumberFormatException ignored) {
                number = 1;
            }
            int indent = !markers ? (in.noMarkers && top ? 0 : 10) : ordered ? Math.max(14, font().width("99.") + 4) : 12;
            Inh inner = in.copy();
            inner.listDepth++;
            for (Html.Node child : node.children) {
                if (!child.isText() && child.tag.equals("li") && !hidden(child)) {
                    if (!child.attr("value").isEmpty()) {
                        try {
                            number = Integer.parseInt(child.attr("value").trim());
                        } catch (NumberFormatException ignored) {
                            // Counted on.
                        }
                    }
                    listItem(child, inner, markers ? ordered ? number : 0 : -1, indent);
                    number++;
                } else {
                    walk(child, inner);
                }
            }
            endLine();
            gap(top ? 4 : 0);
        }

        /** One item: its content indented, the marker ({@code number} 0 a bullet, -1 none) by its first line. */
        void listItem(Html.Node node, Inh in, int number, int indent) {
            endLine();
            Flow item = new Flow(ctx, width - indent);
            item.children(node, styled(node, in));
            item.finish();
            item.box.leadingGap = 0;
            gap(1);
            block(item.box, indent);
            if (number < 0 || measuring()) {
                return;
            }
            int top = y - item.box.height;
            int lineTop = top + Math.max(0, item.box.firstLineTop);
            int middle = lineTop + item.box.firstLineHeight / 2;
            if (number == 0) {
                int size = in.listDepth <= 1 ? 3 : 2;
                Op bullet = background(indent - 7, middle - 1, size, size, in.listDepth <= 1 ? TEXT : GRAY);
                box.ops.add(bullet);
            } else {
                String label = number + ".";
                Op op = new Op(Kind.TEXT, indent - 3 - font().width(label), middle - 4, font().width(label), 8);
                op.string = label;
                op.style = Style.EMPTY;
                op.text = FormattedCharSequence.forward(label, Style.EMPTY);
                op.color = TEXT;
                box.ops.add(op);
            }
        }

        /** A list told in one line, items parted by dots, as the wiki's navigation boxes show them. */
        void inlineList(Html.Node node, Inh in) {
            boolean first = true;
            for (Html.Node child : node.children) {
                if (child.isText() || hidden(child)) {
                    continue;
                }
                if (!first) {
                    Inh dot = in.copy();
                    dot.link = -1;
                    dot.bold = true;
                    dot.color = GRAY;
                    space = true;
                    spaceInh = in;
                    word("\u00B7", dot);
                    space = true;
                    spaceInh = in;
                }
                first = false;
                walk(child, in);
                space = true;
                spaceInh = in;
            }
        }

        void pre(Html.Node node) {
            endLine();
            gap(5);
            String text = node.allText();
            int inner = ctx.mode == Mode.MAX ? HUGE : Math.max(8, width - 10);
            Box content = new Box();
            int y0 = 0;
            Inh inh = new Inh();
            inh.color = 0xFF000000;
            int widest = 0;
            for (String raw : text.split("\n", -1)) {
                String rest = raw.replace("\t", "    ");
                do {
                    String part = ctx.mode == Mode.MAX ? rest : font().plainSubstrByWidth(rest, inner);
                    if (part.isEmpty() && !rest.isEmpty()) {
                        part = rest.substring(0, 1);
                    }
                    int partWidth = font().width(part);
                    widest = Math.max(widest, partWidth);
                    if (!measuring() && !part.isBlank()) {
                        Op op = new Op(Kind.TEXT, 0, y0 + 1, partWidth, 8);
                        op.string = part;
                        op.style = Style.EMPTY;
                        op.text = FormattedCharSequence.forward(part, Style.EMPTY);
                        op.color = inh.color;
                        content.ops.add(op);
                    }
                    y0 += 10;
                    rest = rest.substring(part.length());
                } while (!rest.isEmpty());
            }
            content.height = y0;
            content.width = ctx.mode == Mode.MIN ? Math.min(widest, 60) : widest;
            Box frame = new Box();
            int w = ctx.mode == Mode.LAYOUT ? width : content.width + 10;
            if (!measuring()) {
                frame.fill(0, 0, w, content.height + 8, 0xFFEAECF0);
                frame.fill(1, 1, w - 2, content.height + 6, 0xFFF8F9FA);
            }
            frame.put(content, 5, 4);
            frame.width = w;
            frame.height = content.height + 8;
            block(frame, 0);
            gap(5);
        }

        // --- pictures ----------------------------------------------------------------------------------------------

        Op picture(Html.Node img, Inh in) {
            int w = number(img.attr("width"));
            int h = number(img.attr("height"));
            int fileWidth = number(img.attr("data-file-width"));
            if (w <= 0 || h <= 0) {
                int fileHeight = number(img.attr("data-file-height"));
                if (fileWidth > 0 && fileHeight > 0) {
                    w = fileWidth;
                    h = fileHeight;
                } else {
                    w = 16;
                    h = 16;
                }
            }
            float scale = 1.0F;
            int capWidth = in.capWidth;
            if (ctx.mode == Mode.LAYOUT) {
                capWidth = Math.min(capWidth, Math.max(16, width));
            }
            if (w > capWidth) {
                scale = capWidth / (float) w;
            }
            if (h * scale > in.capHeight) {
                scale = in.capHeight / (float) h;
            }
            Op op = new Op(Kind.PICTURE, 0, 0, Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)));
            String src = img.attr("src");
            op.texels = op.w * TEXELS;
            op.path = WikiImages.pathFor(src, img.attr("srcset"), number(img.attr("width")), fileWidth, op.texels);
            String original = WikiImages.original(src);
            op.fallback = op.path != null && original != null && original.toLowerCase(Locale.ROOT).endsWith(".png") ? original : null;
            String alt = img.attr("alt");
            int dot = alt.lastIndexOf('.');
            op.alt = dot > 0 && alt.length() - dot <= 5 ? alt.substring(0, dot) : alt;
            op.link = in.link;
            if (src.startsWith("pc:")) {
                op.path = src;
            }
            return op;
        }

        /** Pictures that take turns in one place, as the wiki's own script turns them. */
        void sequence(Html.Node node, Inh in) {
            List<Html.Node> frames = new ArrayList<>();
            for (Html.Node child : node.children) {
                if (!child.isText() && !hidden(child)) {
                    frames.add(child);
                }
            }
            if (frames.size() <= 1) {
                endLine();
                Flow single = new Flow(ctx, width);
                single.children(node, in);
                single.finish();
                block(single.box, in);
                return;
            }
            int seq = ctx.sequence(node, frames.size());
            List<Box> boxes = new ArrayList<>();
            int w = 0;
            int h = 0;
            for (Html.Node frame : frames) {
                Flow one = new Flow(ctx, width);
                one.walk(frame, in);
                one.finish();
                boxes.add(one.box);
                w = Math.max(w, one.box.width);
                h = Math.max(h, one.box.height);
            }
            Box all = new Box();
            for (int i = 0; i < boxes.size(); i++) {
                Box one = boxes.get(i);
                one.tag(seq, i);
                all.put(one, (w - one.width) / 2, (h - one.height) / 2);
            }
            all.width = w;
            all.height = h;
            endLine();
            block(all, in);
        }

        /** One of the wiki's item slots: a slot of the game's look, its item (or items in turn), its name on hover. */
        Box slot(Html.Node node, Inh in) {
            int size = node.hasClass("item-slot-output") ? 26 : 18;
            Box slot = new Box();
            slot.width = size;
            slot.height = size;
            if (!measuring()) {
                slot.ops.add(new Op(Kind.SLOT, 0, 0, size, size));
            }
            Inh inner = in.copy();
            inner.capWidth = 16;
            inner.capHeight = 16;
            Flow content = new Flow(ctx, 16);
            content.children(node, inner);
            content.finish();
            content.box.leadingGap = 0;
            int dx = (size - content.box.width) / 2;
            int dy = (size - content.box.height) / 2;
            slot.put(content.box, Math.max(0, dx), Math.max(0, dy));
            slot.width = size;
            slot.height = size;
            String name = tooltip(node);
            if (!name.isEmpty() && !measuring()) {
                slot.tips.add(new Area(0, 0, size, size, ctx.tip(name)));
            }
            return slot;
        }

        static String tooltip(Html.Node node) {
            for (Html.Node child : node.children) {
                if (!child.isText()) {
                    if (child.hasClass("item-tooltip")) {
                        return child.allText().trim().replaceAll("\\s+", " ");
                    }
                    String inner = tooltip(child);
                    if (!inner.isEmpty()) {
                        return inner;
                    }
                }
            }
            return "";
        }

        /** Children side by side, wrapped to the width: the wiki's grids, crafting rows, galleries and tiles. */
        void row(Html.Node node, Inh in) {
            endLine();
            boolean slots = node.hasClass("item-slot-row");
            boolean crafting = node.hasClass("crafting-interface") || node.hasClass("interface");
            int gapX = slots ? 0 : crafting ? 6 : 6;
            int gapY = slots ? 0 : 6;
            gap(slots ? 0 : 5);
            Inh item = in.copy();
            if (!crafting && !slots) {
                item.capWidth = Math.min(item.capWidth, node.hasClass("main-footer") ? 20 : 64);
                item.capHeight = Math.min(item.capHeight, node.hasClass("main-footer") ? 20 : 64);
                item.align = 1;
            }
            List<Box> boxes = new ArrayList<>();
            for (Html.Node child : node.children) {
                if (child.isText()) {
                    if (!child.text.isBlank()) {
                        Flow text = new Flow(ctx, ctx.mode == Mode.LAYOUT ? width : HUGE);
                        text.words(child.text, item);
                        text.finish();
                        boxes.add(text.box);
                    }
                    continue;
                }
                if (hidden(child)) {
                    continue;
                }
                if (crafting && child.hasClass("crafting-interface-result")) {
                    Box arrow = new Box();
                    arrow.width = 16;
                    arrow.height = 12;
                    if (!measuring()) {
                        arrow.ops.add(new Op(Kind.ARROW, 0, 0, 16, 12));
                    }
                    boxes.add(arrow);
                }
                if (child.hasClass("item-slot")) {
                    boxes.add(slot(child, styled(child, item)));
                    continue;
                }
                int w;
                if (ctx.mode == Mode.MIN) {
                    w = measure(child, item, Mode.MIN);
                } else {
                    w = Math.min(measure(child, item, Mode.MAX), ctx.mode == Mode.MAX ? HUGE : width);
                }
                Flow one = new Flow(ctx, w);
                one.walk(child, item);
                one.finish();
                one.box.width = Math.max(one.box.width, w);
                boxes.add(one.box);
            }
            if (ctx.mode == Mode.MIN) {
                int widest = 0;
                int h = 0;
                for (Box one : boxes) {
                    widest = Math.max(widest, one.width);
                    h += one.height;
                }
                Box out = new Box();
                out.width = widest;
                out.height = h;
                block(out, 0);
                return;
            }
            int limit = ctx.mode == Mode.MAX ? HUGE : width;
            int from = 0;
            while (from < boxes.size()) {
                int to = from;
                int rowWidth = 0;
                int rowHeight = 0;
                while (to < boxes.size()) {
                    Box one = boxes.get(to);
                    int add = (to > from ? gapX : 0) + one.width;
                    if (to > from && rowWidth + add > limit) {
                        break;
                    }
                    rowWidth += add;
                    rowHeight = Math.max(rowHeight, one.height);
                    to++;
                }
                Box line = new Box();
                int x = 0;
                for (int i = from; i < to; i++) {
                    Box one = boxes.get(i);
                    one.leadingGap = 0;
                    line.put(one, x, (rowHeight - one.height) / 2);
                    x += one.width + gapX;
                }
                line.width = rowWidth;
                line.height = rowHeight;
                if (from > 0) {
                    gap(gapY);
                }
                Inh align = in.copy();
                align.align = slots || crafting ? 0 : 1;
                block(line, align);
                from = to;
            }
            gap(slots ? 0 : 5);
        }

        // --- tables ------------------------------------------------------------------------------------------------

        private static final class Cell {
            final Html.Node node;
            final int row;
            final int col;
            final int colspan;
            final int rowspan;
            final boolean header;
            int min;
            int max;
            Box box;

            Cell(Html.Node node, int row, int col, int colspan, int rowspan) {
                this.node = node;
                this.row = row;
                this.col = col;
                this.colspan = colspan;
                this.rowspan = rowspan;
                this.header = node.tag.equals("th");
            }
        }

        Box table(Html.Node table, Inh in, int available) {
            boolean bordered = table.hasClass("wikitable") || !table.attr("border").isEmpty() && !table.attr("border").equals("0");
            int pad = bordered ? 3 : 2;
            int border = bordered ? 1 : 0;
            List<Html.Node> rows = new ArrayList<>();
            Html.Node caption = null;
            for (Html.Node child : table.children) {
                if (child.isText()) {
                    continue;
                }
                switch (child.tag) {
                    case "tr" -> rows.add(child);
                    case "thead", "tbody", "tfoot" -> {
                        for (Html.Node row : child.children) {
                            if (!row.isText() && row.tag.equals("tr")) {
                                rows.add(row);
                            }
                        }
                    }
                    case "caption" -> caption = child;
                    default -> {
                    }
                }
            }
            List<Cell> cells = new ArrayList<>();
            List<boolean[]> taken = new ArrayList<>();
            int columns = 0;
            for (int r = 0; r < rows.size(); r++) {
                int col = 0;
                for (Html.Node node : rows.get(r).children) {
                    if (node.isText() || !(node.tag.equals("td") || node.tag.equals("th")) || hidden(node)) {
                        continue;
                    }
                    while (isTaken(taken, r, col)) {
                        col++;
                    }
                    int colspan = Math.max(1, Math.min(20, number(node.attr("colspan"))));
                    int rowspan = Math.max(1, Math.min(rows.size() - r, number(node.attr("rowspan"))));
                    for (int dr = 0; dr < rowspan; dr++) {
                        for (int dc = 0; dc < colspan; dc++) {
                            take(taken, r + dr, col + dc);
                        }
                    }
                    cells.add(new Cell(node, r, col, colspan, rowspan));
                    col += colspan;
                    columns = Math.max(columns, col);
                }
            }
            Box out = new Box();
            if (cells.isEmpty()) {
                return out;
            }
            int[] min = new int[columns];
            int[] max = new int[columns];
            for (Cell cell : cells) {
                Inh cellInh = cellInh(cell, in);
                cell.min = measure(cell.node, cellInh, Mode.MIN) + 2 * pad;
                cell.max = Math.max(cell.min, measure(cell.node, cellInh, Mode.MAX) + 2 * pad);
                if (cell.colspan == 1) {
                    min[cell.col] = Math.max(min[cell.col], cell.min);
                    max[cell.col] = Math.max(max[cell.col], cell.max);
                }
            }
            for (Cell cell : cells) {
                if (cell.colspan > 1) {
                    spread(min, cell.col, cell.colspan, cell.min - border * (cell.colspan - 1));
                    spread(max, cell.col, cell.colspan, cell.max - border * (cell.colspan - 1));
                }
            }
            for (int c = 0; c < columns; c++) {
                max[c] = Math.max(max[c], min[c]);
            }
            int sumMin = 0;
            int sumMax = 0;
            for (int c = 0; c < columns; c++) {
                sumMin += min[c];
                sumMax += max[c];
            }
            int borders = border * (columns + 1);
            if (ctx.mode != Mode.LAYOUT) {
                out.width = (ctx.mode == Mode.MIN ? Math.min(sumMin, 120) : sumMax) + borders;
                out.height = LINE;
                return out;
            }
            int room = available - borders;
            if (sumMin > room && columns > 2 && rows.size() > 1) {
                return stacked(cells, rows.size(), in, available);
            }
            int[] widths = new int[columns];
            if (sumMax <= room) {
                System.arraycopy(max, 0, widths, 0, columns);
            } else if (sumMin <= room) {
                int spare = room - sumMin;
                int stretch = Math.max(1, sumMax - sumMin);
                int given = 0;
                for (int c = 0; c < columns; c++) {
                    widths[c] = min[c] + (int) ((long) spare * (max[c] - min[c]) / stretch);
                    given += widths[c];
                }
                widths[columns - 1] += room - given;
            } else {
                int given = 0;
                for (int c = 0; c < columns; c++) {
                    widths[c] = Math.max(8, (int) ((long) room * min[c] / Math.max(1, sumMin)));
                    given += widths[c];
                }
                widths[columns - 1] = Math.max(8, widths[columns - 1] + room - given);
            }
            int[] colX = new int[columns + 1];
            colX[0] = border;
            for (int c = 0; c < columns; c++) {
                colX[c + 1] = colX[c] + widths[c] + border;
            }
            int[] rowHeights = new int[rows.size()];
            for (Cell cell : cells) {
                int w = colX[cell.col + cell.colspan] - colX[cell.col] - border;
                Flow flow = new Flow(ctx, w - 2 * pad);
                flow.children(cell.node, cellInh(cell, in));
                flow.finish();
                cell.box = flow.box;
                if (cell.rowspan == 1) {
                    rowHeights[cell.row] = Math.max(rowHeights[cell.row], flow.box.height + 2 * pad);
                }
            }
            for (Cell cell : cells) {
                if (cell.rowspan > 1) {
                    int spanned = border * (cell.rowspan - 1);
                    for (int r = cell.row; r < cell.row + cell.rowspan; r++) {
                        spanned += rowHeights[r];
                    }
                    int need = cell.box.height + 2 * pad;
                    if (need > spanned) {
                        rowHeights[cell.row + cell.rowspan - 1] += need - spanned;
                    }
                }
            }
            int top = 0;
            if (caption != null) {
                Flow title = new Flow(ctx, colX[columns]);
                Inh bold = center(in);
                bold.bold = true;
                title.children(caption, bold);
                title.finish();
                out.put(title.box, 0, 0);
                top = title.box.height + 2;
            }
            int[] rowY = new int[rows.size() + 1];
            rowY[0] = top + border;
            for (int r = 0; r < rows.size(); r++) {
                rowY[r + 1] = rowY[r] + Math.max(rowHeights[r], 4) + border;
            }
            int tableWidth = colX[columns];
            int tableHeight = rowY[rows.size()] - top;
            if (bordered) {
                out.fill(0, top, tableWidth, tableHeight, RULE);
            }
            for (Cell cell : cells) {
                int x = colX[cell.col];
                int yy = rowY[cell.row];
                int w = colX[cell.col + cell.colspan] - x - border;
                int h = rowY[cell.row + cell.rowspan] - yy - border;
                int background = cellBackground(cell, bordered);
                if (background != 0) {
                    out.fill(x, yy, w, h, background);
                }
                Box content = cell.box;
                content.leadingGap = 0;
                int dy = pad + Math.max(0, (h - 2 * pad - content.height) / 2);
                if (cell.node.style("vertical-align").equals("top") || cell.node.attr("valign").equals("top")) {
                    dy = pad;
                }
                out.put(content, x + pad, yy + dy);
            }
            out.width = tableWidth;
            out.height = rowY[rows.size()];
            return out;
        }

        /** A table too wide for the screen, told row by row: the header's words before each value. */
        Box stacked(List<Cell> cells, int rowCount, Inh in, int available) {
            Map<Integer, String> headers = new HashMap<>();
            int firstData = 0;
            boolean headerRow = true;
            for (Cell cell : cells) {
                if (cell.row == 0 && !cell.header) {
                    headerRow = false;
                }
            }
            if (headerRow) {
                for (Cell cell : cells) {
                    if (cell.row == 0) {
                        headers.put(cell.col, cell.node.allText().trim().replaceAll("\\s+", " "));
                    }
                }
                firstData = 1;
            }
            Flow flow = new Flow(ctx, available - 8);
            for (int r = firstData; r < rowCount; r++) {
                boolean first = true;
                for (Cell cell : cells) {
                    if (cell.row != r) {
                        continue;
                    }
                    String header = headers.getOrDefault(cell.col, "");
                    Inh value = in.copy();
                    if (first) {
                        value.bold = true;
                    }
                    if (!header.isEmpty() && !first) {
                        Inh bold = in.copy();
                        bold.bold = true;
                        bold.color = GRAY;
                        flow.words(header + ":", bold);
                        flow.space = true;
                        flow.spaceInh = in;
                    }
                    flow.children(cell.node, value);
                    flow.endLine();
                    first = false;
                }
                if (r < rowCount - 1) {
                    flow.gap(2);
                    flow.rule(BORDER);
                    flow.gap(2);
                }
            }
            flow.finish();
            Box out = new Box();
            out.fill(0, 0, available, flow.box.height + 8, RULE);
            out.fill(1, 1, available - 2, flow.box.height + 6, CELL);
            flow.box.leadingGap = 0;
            out.put(flow.box, 4, 4);
            out.width = available;
            out.height = flow.box.height + 8;
            return out;
        }

        static int cellBackground(Cell cell, boolean bordered) {
            if (!bordered) {
                return cell.header ? HEAD : 0;
            }
            return cell.header ? HEAD : CELL;
        }

        Inh cellInh(Cell cell, Inh in) {
            Inh inh = styled(cell.node, in);
            if (cell.header) {
                inh.bold = true;
                if (cell.node.style("text-align").isEmpty() && cell.node.attr("align").isEmpty()) {
                    inh.align = 1;
                }
            }
            return inh;
        }

        static void spread(int[] values, int from, int count, int need) {
            int have = 0;
            for (int c = from; c < from + count && c < values.length; c++) {
                have += values[c];
            }
            if (need <= have) {
                return;
            }
            int extra = need - have;
            for (int c = from; c < from + count && c < values.length; c++) {
                values[c] += extra / count + (c == from ? extra % count : 0);
            }
        }

        static boolean isTaken(List<boolean[]> taken, int row, int col) {
            return row < taken.size() && col < taken.get(row).length && taken.get(row)[col];
        }

        static void take(List<boolean[]> taken, int row, int col) {
            while (taken.size() <= row) {
                taken.add(new boolean[8]);
            }
            boolean[] cols = taken.get(row);
            if (col >= cols.length) {
                cols = java.util.Arrays.copyOf(cols, Math.max(col + 1, cols.length * 2));
                taken.set(row, cols);
            }
            cols[col] = true;
        }

        /** How wide {@code node}'s content is at its narrowest ({@link Mode#MIN}) or on one line ({@link Mode#MAX}). */
        int measure(Html.Node node, Inh in, Mode mode) {
            Mode before = ctx.mode;
            ctx.mode = mode;
            try {
                Flow flow = new Flow(ctx, mode == Mode.MAX ? HUGE : 0);
                flow.children(node, in);
                flow.finish();
                return flow.box.width;
            } finally {
                ctx.mode = before;
            }
        }

        // --- styles ------------------------------------------------------------------------------------------------

        /** What {@code node} changes in the text style and alignment. */
        Inh styled(Html.Node node, Inh inh) {
            Inh in = inh;
            String tag = node.tag;
            switch (tag) {
                case "b", "strong", "th", "dt" -> {
                    in = in.copy();
                    in.bold = true;
                }
                case "i", "em", "cite", "var", "dfn" -> {
                    in = in.copy();
                    in.italic = true;
                }
                case "u", "ins" -> {
                    in = in.copy();
                    in.underline = true;
                }
                case "s", "del", "strike" -> {
                    in = in.copy();
                    in.strike = true;
                }
                case "small", "sup", "sub" -> {
                    in = in.copy();
                    in.color = in.link >= 0 ? in.color : GRAY;
                }
                case "code", "tt", "kbd", "samp" -> {
                    in = in.copy();
                    in.color = in.link >= 0 ? in.color : 0xFF7A3E00;
                }
                case "center" -> {
                    in = in.copy();
                    in.align = 1;
                }
                case "a" -> {
                    String href = node.attr("href");
                    if (!href.isEmpty()) {
                        in = in.copy();
                        in.link = ctx.href(href);
                        in.color = node.hasClass("new") ? NEW
                                : node.hasClass("external") || node.hasClass("extiw") || isExternal(href) ? EXTERNAL : LINK;
                    }
                }
                default -> {
                }
            }
            if (node.hasClass("hlist") || node.hasClass("hlist-separated")) {
                in = in == inh ? in.copy() : in;
                in.inline = true;
            }
            if (node.hasClass("toc")) {
                in = in == inh ? in.copy() : in;
                in.noMarkers = true;
            }
            String align = node.style("text-align");
            if (align.isEmpty()) {
                align = node.attr("align").toLowerCase(Locale.ROOT);
            }
            if (!align.isEmpty()) {
                int value = align.startsWith("center") ? 1 : align.startsWith("right") ? 2 : align.startsWith("left") ? 0 : -1;
                if (value >= 0 && !tag.equals("table") && !tag.equals("img")) {
                    in = in == inh ? in.copy() : in;
                    in.align = value;
                }
            }
            if (node.style("font-weight").startsWith("bold") || node.style("font-weight").startsWith("7")) {
                in = in == inh ? in.copy() : in;
                in.bold = true;
            }
            if (node.style("font-style").startsWith("italic")) {
                in = in == inh ? in.copy() : in;
                in.italic = true;
            }
            if (in.link < 0) {
                int color = color(node.style("color"));
                if (color == 0 && tag.equals("font")) {
                    color = color(node.attr("color"));
                }
                if (color != 0) {
                    in = in == inh ? in.copy() : in;
                    in.color = color;
                }
            }
            return in;
        }

        static boolean isExternal(String href) {
            String lower = href.toLowerCase(Locale.ROOT);
            if (lower.startsWith("//")) {
                lower = "https:" + lower;
            }
            return (lower.startsWith("http://") || lower.startsWith("https://")) && !lower.startsWith(WikiNet.BASE)
                    && !lower.startsWith("http://" + WikiNet.HOST);
        }

        static boolean hidden(Html.Node node) {
            String tag = node.tag;
            if (tag.equals("input") || tag.equals("select") || tag.equals("textarea") || tag.equals("button")
                    || tag.equals("link") || tag.equals("meta") || tag.equals("map") || tag.equals("audio")
                    || tag.equals("video") || tag.equals("iframe") || tag.equals("svg")) {
                return true;
            }
            if (node.style("display").equals("none") || node.style("visibility").equals("hidden")) {
                return true;
            }
            return node.hasClass("item-tooltip") || node.hasClass("mw-empty-elt") || node.hasClass("toctogglespan")
                    || node.hasClass("mw-editsection") || node.hasClass("navbar") || node.hasClass("mw-cite-backlink")
                    || node.hasClass("printfooter") || node.hasClass("catlinks");
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Small helpers
    // ---------------------------------------------------------------------------------------------------------------

    static int number(String value) {
        if (value == null || value.isEmpty()) {
            return 0;
        }
        int end = 0;
        String trimmed = value.trim();
        while (end < trimmed.length() && Character.isDigit(trimmed.charAt(end))) {
            end++;
        }
        if (end == 0 || end > 6) {
            return 0;
        }
        return Integer.parseInt(trimmed.substring(0, end));
    }

    /** A CSS colour the wiki writes ({@code #rgb}, {@code #rrggbb}, a few names), opaque, or 0. */
    static int color(String value) {
        if (value == null || value.isEmpty()) {
            return 0;
        }
        String v = value.trim().toLowerCase(Locale.ROOT).replace("!important", "").trim();
        try {
            if (v.startsWith("#") && v.length() == 7) {
                return readable(0xFF000000 | Integer.parseInt(v.substring(1), 16));
            }
            if (v.startsWith("#") && v.length() == 4) {
                int r = Integer.parseInt(v.substring(1, 2), 16);
                int g = Integer.parseInt(v.substring(2, 3), 16);
                int b = Integer.parseInt(v.substring(3, 4), 16);
                return readable(0xFF000000 | r * 0x11 << 16 | g * 0x11 << 8 | b * 0x11);
            }
        } catch (NumberFormatException e) {
            return 0;
        }
        return switch (v) {
            case "red" -> 0xFFCC0000;
            case "green" -> 0xFF007F00;
            case "blue" -> 0xFF0000CC;
            case "gray", "grey" -> GRAY;
            case "orange" -> 0xFFCC6600;
            case "purple" -> 0xFF7F007F;
            case "black" -> TEXT;
            default -> 0;
        };
    }

    /** Colours meant for a dark page made dark enough to read on white. */
    private static int readable(int color) {
        int r = color >> 16 & 0xFF;
        int g = color >> 8 & 0xFF;
        int b = color & 0xFF;
        int light = (r * 299 + g * 587 + b * 114) / 1000;
        if (light <= 170) {
            return color;
        }
        float k = 170.0F / light;
        return 0xFF000000 | Math.round(r * k) << 16 | Math.round(g * k) << 8 | Math.round(b * k);
    }
}
