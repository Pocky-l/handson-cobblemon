package com.pockyl.handson_cobblemon.client.pc.wiki;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A small, forgiving HTML reader for the wiki's parser output: elements with attributes and text, comments and scripts left
 * out, entities decoded, unclosed elements closed where HTML closes them. Pure Java, safe off the render thread.
 */
public final class Html {
    private static final Set<String> VOID = Set.of("area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta",
            "source", "track", "wbr");
    /** Elements whose content is never shown. */
    private static final Set<String> RAW = Set.of("script", "style", "noscript", "template");
    /** Elements a new paragraph-level element closes an open {@code p} for. */
    private static final Set<String> CLOSES_P = Set.of("p", "div", "ul", "ol", "dl", "table", "h1", "h2", "h3", "h4", "h5",
            "h6", "pre", "blockquote", "hr", "center", "figure");
    private static final Map<String, String> ENTITIES = new HashMap<>();

    static {
        String[] pairs = {"amp", "&", "lt", "<", "gt", ">", "quot", "\"", "apos", "'", "nbsp", "\u00A0", "ndash", "\u2013",
                "mdash", "\u2014", "hellip", "\u2026", "laquo", "\u00AB", "raquo", "\u00BB", "copy", "\u00A9", "reg", "\u00AE",
                "trade", "\u2122", "times", "\u00D7", "middot", "\u00B7", "bull", "\u2022", "rarr", "\u2192", "larr", "\u2190",
                "uarr", "\u2191", "darr", "\u2193", "eacute", "\u00E9", "egrave", "\u00E8", "deg", "\u00B0", "frac12", "\u00BD",
                "lsquo", "\u2018", "rsquo", "\u2019", "ldquo", "\u201C", "rdquo", "\u201D", "thinsp", "\u2009", "ensp", "\u2002",
                "emsp", "\u2003", "shy", "", "zwj", "", "zwnj", "", "minus", "\u2212", "plusmn", "\u00B1", "sect", "\u00A7"};
        for (int i = 0; i < pairs.length; i += 2) {
            ENTITIES.put(pairs[i], pairs[i + 1]);
        }
    }

    private Html() {
    }

    /** An element (with a tag) or a piece of text (tag null). */
    public static final class Node {
        public final String tag;
        public final String text;
        public final Map<String, String> attrs;
        public final List<Node> children = new ArrayList<>();
        public Node parent;

        private Node(String tag, String text, Map<String, String> attrs) {
            this.tag = tag;
            this.text = text;
            this.attrs = attrs;
        }

        public static Node element(String tag, Map<String, String> attrs) {
            return new Node(tag, null, attrs);
        }

        public static Node text(String text) {
            return new Node(null, text, Map.of());
        }

        public boolean isText() {
            return tag == null;
        }

        public String attr(String name) {
            return attrs.getOrDefault(name, "");
        }

        public boolean hasClass(String name) {
            String classes = attrs.get("class");
            if (classes == null) {
                return false;
            }
            for (String one : classes.split("\\s+")) {
                if (one.equals(name)) {
                    return true;
                }
            }
            return false;
        }

        /** The inline style's value for {@code property}, lower case, or "". */
        public String style(String property) {
            String style = attrs.get("style");
            if (style == null) {
                return "";
            }
            for (String declaration : style.split(";")) {
                int colon = declaration.indexOf(':');
                if (colon > 0 && declaration.substring(0, colon).trim().equalsIgnoreCase(property)) {
                    return declaration.substring(colon + 1).trim().toLowerCase(Locale.ROOT);
                }
            }
            return "";
        }

        public void add(Node child) {
            child.parent = this;
            children.add(child);
        }

        /** All the text inside, whitespace as it stands. */
        public String allText() {
            if (isText()) {
                return text;
            }
            StringBuilder builder = new StringBuilder();
            collect(this, builder);
            return builder.toString();
        }

        private static void collect(Node node, StringBuilder builder) {
            for (Node child : node.children) {
                if (child.isText()) {
                    builder.append(child.text);
                } else {
                    collect(child, builder);
                }
            }
        }
    }

    /** Reads {@code html} into a tree under a {@code body} element. */
    public static Node parse(String html) {
        Node root = Node.element("body", Map.of());
        List<Node> open = new ArrayList<>();
        open.add(root);
        int length = html.length();
        int i = 0;
        StringBuilder text = new StringBuilder();
        while (i < length) {
            char c = html.charAt(i);
            if (c != '<' || i + 1 >= length) {
                text.append(c);
                i++;
                continue;
            }
            char next = html.charAt(i + 1);
            if (html.startsWith("<!--", i)) {
                int end = html.indexOf("-->", i + 4);
                i = end < 0 ? length : end + 3;
                continue;
            }
            if (next == '!' || next == '?') {
                int end = html.indexOf('>', i);
                i = end < 0 ? length : end + 1;
                continue;
            }
            if (next == '/') {
                int end = html.indexOf('>', i);
                if (end < 0) {
                    text.append(c);
                    i++;
                    continue;
                }
                flush(text, open);
                String name = html.substring(i + 2, end).trim().toLowerCase(Locale.ROOT);
                close(open, name);
                i = end + 1;
                continue;
            }
            if (!Character.isLetter(next)) {
                text.append(c);
                i++;
                continue;
            }
            int end = tagEnd(html, i + 1);
            if (end < 0) {
                text.append(c);
                i++;
                continue;
            }
            flush(text, open);
            boolean selfClosing = html.charAt(end - 1) == '/';
            String inside = html.substring(i + 1, selfClosing ? end - 1 : end);
            int nameEnd = 0;
            while (nameEnd < inside.length() && !Character.isWhitespace(inside.charAt(nameEnd))) {
                nameEnd++;
            }
            String name = inside.substring(0, nameEnd).toLowerCase(Locale.ROOT);
            Map<String, String> attrs = attributes(inside.substring(nameEnd));
            i = end + 1;
            if (RAW.contains(name)) {
                int close = html.toLowerCase(Locale.ROOT).indexOf("</" + name, i);
                if (close < 0) {
                    i = length;
                } else {
                    int closeEnd = html.indexOf('>', close);
                    i = closeEnd < 0 ? length : closeEnd + 1;
                }
                continue;
            }
            implicitlyClose(open, name);
            Node element = Node.element(name, attrs);
            open.get(open.size() - 1).add(element);
            if (!VOID.contains(name) && !selfClosing) {
                open.add(element);
            }
        }
        flush(text, open);
        return root;
    }

    /** Where the tag starting at {@code from} ends ({@code >} outside quotes), or -1. */
    private static int tagEnd(String html, int from) {
        char quote = 0;
        for (int i = from; i < html.length(); i++) {
            char c = html.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '>') {
                return i;
            }
        }
        return -1;
    }

    private static Map<String, String> attributes(String source) {
        Map<String, String> attrs = new HashMap<>();
        int i = 0;
        int length = source.length();
        while (i < length) {
            while (i < length && (Character.isWhitespace(source.charAt(i)) || source.charAt(i) == '/')) {
                i++;
            }
            int nameStart = i;
            while (i < length && !Character.isWhitespace(source.charAt(i)) && source.charAt(i) != '=' && source.charAt(i) != '/') {
                i++;
            }
            if (i == nameStart) {
                break;
            }
            String name = source.substring(nameStart, i).toLowerCase(Locale.ROOT);
            while (i < length && Character.isWhitespace(source.charAt(i))) {
                i++;
            }
            String value = "";
            if (i < length && source.charAt(i) == '=') {
                i++;
                while (i < length && Character.isWhitespace(source.charAt(i))) {
                    i++;
                }
                if (i < length && (source.charAt(i) == '"' || source.charAt(i) == '\'')) {
                    char quote = source.charAt(i);
                    int close = source.indexOf(quote, i + 1);
                    if (close < 0) {
                        close = length;
                    }
                    value = source.substring(i + 1, close);
                    i = Math.min(length, close + 1);
                } else {
                    int valueStart = i;
                    while (i < length && !Character.isWhitespace(source.charAt(i))) {
                        i++;
                    }
                    value = source.substring(valueStart, i);
                }
            }
            attrs.putIfAbsent(name, decode(value));
        }
        return attrs;
    }

    private static void flush(StringBuilder text, List<Node> open) {
        if (text.length() > 0) {
            open.get(open.size() - 1).add(Node.text(decode(text.toString())));
            text.setLength(0);
        }
    }

    private static void close(List<Node> open, String name) {
        for (int i = open.size() - 1; i > 0; i--) {
            if (open.get(i).tag.equals(name)) {
                while (open.size() > i) {
                    open.remove(open.size() - 1);
                }
                return;
            }
            // A closing tag never reaches past the table or list it stands in.
            if (isBoundary(open.get(i).tag) && !isBoundary(name)) {
                return;
            }
        }
    }

    private static boolean isBoundary(String tag) {
        return tag.equals("table") || tag.equals("td") || tag.equals("th");
    }

    /** Closes what HTML closes before {@code name} opens: a paragraph before a block, a list item before the next... */
    private static void implicitlyClose(List<Node> open, String name) {
        if (CLOSES_P.contains(name)) {
            closeNearest(open, "p", Set.of("td", "th", "div", "li", "table", "blockquote"));
        }
        switch (name) {
            case "li" -> closeNearest(open, "li", Set.of("ul", "ol"));
            case "dt", "dd" -> {
                closeNearest(open, "dt", Set.of("dl"));
                closeNearest(open, "dd", Set.of("dl"));
            }
            case "tr" -> {
                closeNearest(open, "td", Set.of("table"));
                closeNearest(open, "th", Set.of("table"));
                closeNearest(open, "tr", Set.of("table"));
            }
            case "td", "th" -> {
                closeNearest(open, "td", Set.of("tr", "table"));
                closeNearest(open, "th", Set.of("tr", "table"));
            }
            case "tbody", "thead", "tfoot" -> {
                closeNearest(open, "tr", Set.of("table"));
                closeNearest(open, "tbody", Set.of("table"));
                closeNearest(open, "thead", Set.of("table"));
                closeNearest(open, "tfoot", Set.of("table"));
            }
            default -> {
            }
        }
    }

    private static void closeNearest(List<Node> open, String tag, Set<String> stops) {
        for (int i = open.size() - 1; i > 0; i--) {
            String at = open.get(i).tag;
            if (at.equals(tag)) {
                while (open.size() > i) {
                    open.remove(open.size() - 1);
                }
                return;
            }
            if (stops.contains(at)) {
                return;
            }
        }
    }

    /** Entities to characters: named ones the wiki writes and every numeric one. */
    public static String decode(String text) {
        int amp = text.indexOf('&');
        if (amp < 0) {
            return text;
        }
        StringBuilder builder = new StringBuilder(text.length());
        int i = 0;
        while (amp >= 0) {
            builder.append(text, i, amp);
            int semi = text.indexOf(';', amp);
            String replaced = null;
            if (semi > amp + 1 && semi - amp <= 10) {
                String name = text.substring(amp + 1, semi);
                if (name.startsWith("#")) {
                    try {
                        int code = name.length() > 1 && (name.charAt(1) == 'x' || name.charAt(1) == 'X')
                                ? Integer.parseInt(name.substring(2), 16) : Integer.parseInt(name.substring(1));
                        if (code > 0 && code <= Character.MAX_CODE_POINT) {
                            replaced = new String(Character.toChars(code));
                        }
                    } catch (NumberFormatException ignored) {
                        // Left as written.
                    }
                } else {
                    replaced = ENTITIES.get(name);
                }
            }
            if (replaced != null) {
                builder.append(replaced);
                i = semi + 1;
            } else {
                builder.append('&');
                i = amp + 1;
            }
            amp = text.indexOf('&', i);
        }
        builder.append(text, i, text.length());
        return builder.toString();
    }

    /** {@code text} safe inside HTML. */
    public static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
