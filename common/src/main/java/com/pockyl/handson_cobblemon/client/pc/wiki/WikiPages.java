package com.pockyl.handson_cobblemon.client.pc.wiki;

import net.minecraft.network.chat.Component;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

/**
 * What the PC's browser can open: wiki pages by title, searches, and the pages it writes itself (search results, a
 * category's members, a file's picture, errors). Pages opened are kept while the game runs, so back, forward and a second
 * visit cost no request.
 */
public final class WikiPages {
    private static final String LANG = "handson_cobblemon.station.pc.wiki.";
    private static final int KEEP = 32;
    private static final Pattern WIKI_ADDRESS = Pattern.compile("^(https?://)?(www\\.)?wiki\\.cobblemon\\.com(/.*)?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern OTHER_ADDRESS = Pattern.compile(
            "^([a-z][a-z0-9+.-]*://\\S*|(www\\.)?[a-z0-9-]+(\\.[a-z0-9-]+)*\\.[a-z]{2,}(:\\d+)?(/\\S*)?)$", Pattern.CASE_INSENSITIVE);
    private static final Map<String, Doc> CACHE = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Doc> eldest) {
            return size() > KEEP;
        }
    };

    private WikiPages() {
    }

    /** A place to go: a page by title (with a section, maybe), or a search. */
    public record Location(String title, String query, String anchor) {
        public static Location page(String title, String anchor) {
            return new Location(title, null, anchor == null || anchor.isEmpty() ? null : anchor);
        }

        public static Location search(String query) {
            return new Location(null, query, null);
        }

        public static Location anchorOnly(String anchor) {
            return new Location(null, null, anchor);
        }

        public boolean isAnchorOnly() {
            return title == null && query == null;
        }

        /** The key pages are kept under. */
        public String key() {
            return title != null ? "page:" + title.replace('_', ' ') : "search:" + query;
        }

        public Location withoutAnchor() {
            return anchor == null ? this : new Location(title, query, null);
        }

        /** What the address bar shows. */
        public String address() {
            if (title != null) {
                return WikiNet.HOST + "/index.php/" + title.replace(' ', '_') + (anchor != null ? "#" + anchor : "");
            }
            if (query != null) {
                return WikiNet.HOST + "/index.php?search=" + query.replace(' ', '+');
            }
            return "#" + anchor;
        }

        public String namespace() {
            if (title == null) {
                return "";
            }
            int colon = title.indexOf(':');
            return colon > 0 ? title.substring(0, colon).toLowerCase(Locale.ROOT) : "";
        }
    }

    /**
     * A page ready to lay out; {@code location} is where it was found (null for an address of another site). An error page
     * has its title only on the window: its own heading stands beside the icon, as old browsers wrote them.
     */
    public record Doc(String title, String address, Html.Node content, boolean wiki, Location location, boolean error) {
    }

    /** What came back from the wiki, before it is made a page on the render thread. */
    public sealed interface Loaded permits Article, Results, Picture {
    }

    public record Article(String title, String displayTitle, Html.Node root, WikiNet.Members members, boolean missing)
            implements Loaded {
    }

    public record Results(WikiNet.Search search) implements Loaded {
    }

    public record Picture(String title, WikiNet.FileInfo info) implements Loaded {
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Addresses
    // ---------------------------------------------------------------------------------------------------------------

    /** Where a link of a page leads, or null when it leaves the wiki. */
    public static Location resolve(String href) {
        if (href.startsWith("search:")) {
            return Location.search(href.substring("search:".length()));
        }
        if (href.startsWith("#")) {
            return Location.anchorOnly(decode(href.substring(1), false));
        }
        String path = href;
        String lower = path.toLowerCase(Locale.ROOT);
        for (String prefix : new String[] {"https://" + WikiNet.HOST, "http://" + WikiNet.HOST, "//" + WikiNet.HOST}) {
            if (lower.startsWith(prefix)) {
                path = path.substring(prefix.length());
                break;
            }
        }
        if (!path.isEmpty() && !path.startsWith("/")) {
            return null;
        }
        String anchor = null;
        int hash = path.indexOf('#');
        if (hash >= 0) {
            anchor = decode(path.substring(hash + 1), false);
            path = path.substring(0, hash);
        }
        if (path.isEmpty() || path.equals("/") || path.equals("/index.php")) {
            return Location.page(WikiNet.MAIN_PAGE, anchor);
        }
        if (path.startsWith("/index.php/") || path.startsWith("/wiki/")) {
            String title = path.substring(path.indexOf('/', 1) + 1);
            int query = title.indexOf('?');
            if (query >= 0) {
                title = title.substring(0, query);
            }
            return title.isEmpty() ? Location.page(WikiNet.MAIN_PAGE, anchor) : Location.page(decode(title, true), anchor);
        }
        if (path.startsWith("/index.php?")) {
            String title = null;
            String search = null;
            for (String pair : path.substring("/index.php?".length()).split("&")) {
                int equals = pair.indexOf('=');
                if (equals <= 0) {
                    continue;
                }
                String key = pair.substring(0, equals);
                String value = decode(pair.substring(equals + 1).replace('+', ' '), true);
                if (key.equals("title")) {
                    title = value;
                } else if (key.equals("search")) {
                    search = value;
                }
            }
            if (search != null) {
                return Location.search(search);
            }
            return title == null ? null : Location.page(title, anchor);
        }
        if (path.startsWith("/images/")) {
            String name = path.substring(path.lastIndexOf('/') + 1);
            return name.isEmpty() ? null : Location.page("File:" + decode(name, true), null);
        }
        return null;
    }

    /** What the player typed in the address bar: a wiki address, or words to look for; null for another site. */
    public static Location typed(String text) {
        String typed = text.trim();
        if (WIKI_ADDRESS.matcher(typed).matches()) {
            int slash = typed.indexOf('/', typed.toLowerCase(Locale.ROOT).indexOf("cobblemon.com"));
            Location location = resolve(slash < 0 ? "/" : typed.substring(slash));
            return location != null ? location : Location.page(WikiNet.MAIN_PAGE, null);
        }
        if (OTHER_ADDRESS.matcher(typed).matches()) {
            return null;
        }
        return Location.search(typed);
    }

    private static String decode(String text, boolean title) {
        String decoded;
        try {
            decoded = URLDecoder.decode(text.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            decoded = text;
        }
        return title ? decoded.replace('_', ' ') : decoded;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Loading
    // ---------------------------------------------------------------------------------------------------------------

    public static Doc cached(Location location) {
        return CACHE.get(location.withoutAnchor().key());
    }

    public static void keep(Doc doc, Location asked) {
        CACHE.put(asked.withoutAnchor().key(), doc);
        CACHE.put(doc.location().withoutAnchor().key(), doc);
    }

    public static void forget(Location location) {
        CACHE.remove(location.withoutAnchor().key());
    }

    /** Fetches what {@code location} needs, off the render thread. */
    public static CompletableFuture<Loaded> load(Location location) {
        return WikiNet.async(() -> {
            if (location.query() != null) {
                WikiNet.Search search = WikiNet.search(location.query());
                String target = search.exact();
                if (target == null) {
                    for (WikiNet.Hit hit : search.hits()) {
                        if (hit.title().equalsIgnoreCase(location.query().trim())) {
                            target = hit.title();
                            break;
                        }
                    }
                }
                return target != null ? article(target) : new Results(search);
            }
            String namespace = location.namespace();
            if (namespace.equals("file") || namespace.equals("media")) {
                String name = location.title().substring(location.title().indexOf(':') + 1);
                return new Picture("File:" + name, WikiNet.file("File:" + name));
            }
            return article(location.title());
        });
    }

    private static Article article(String title) throws java.io.IOException {
        WikiNet.Page page = WikiNet.parse(title);
        boolean category = title.toLowerCase(Locale.ROOT).startsWith("category:");
        WikiNet.Members members = category ? WikiNet.members(page.title()) : null;
        boolean missing = page.missing() && (members == null || members.pages().isEmpty() && members.subcategories().isEmpty()
                && members.files().isEmpty());
        return new Article(page.title(), page.displayTitle(), Html.parse(page.html()), members, missing);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Pages, made on the render thread
    // ---------------------------------------------------------------------------------------------------------------

    public static Doc doc(Loaded loaded, Location asked) {
        if (loaded instanceof Article article) {
            if (article.missing()) {
                return missing(article.title(), asked);
            }
            Location location = Location.page(article.title(), null);
            Html.Node content = article.root();
            if (article.members() != null) {
                StringBuilder html = new StringBuilder();
                list(html, LANG + "category.subcategories", article.members().subcategories());
                list(html, LANG + "category.pages", article.members().pages());
                list(html, LANG + "category.files", article.members().files());
                Html.Node extra = Html.parse(html.toString());
                for (Html.Node child : extra.children) {
                    content.add(child);
                }
            }
            return new Doc(article.displayTitle().isBlank() ? article.title() : article.displayTitle(), location.address(),
                    content, true, location, false);
        }
        if (loaded instanceof Results results) {
            return results(results.search(), asked);
        }
        Picture picture = (Picture) loaded;
        if (picture.info() == null) {
            return missing(picture.title(), asked);
        }
        WikiNet.FileInfo info = picture.info();
        String name = info.title().isEmpty() ? picture.title() : info.title();
        Location location = Location.page(name, null);
        StringBuilder html = new StringBuilder("<div class=\"pc-file\" style=\"text-align:center\"><p>");
        if (info.mime().equals("image/png") || info.mime().equals("image/svg+xml")) {
            html.append("<img src=\"").append(Html.escape(info.path())).append("\" width=\"").append(info.width())
                    .append("\" height=\"").append(info.height()).append("\" data-file-width=\"").append(info.width())
                    .append("\" alt=\"").append(Html.escape(name)).append("\">");
        } else {
            html.append("<img src=\"none\" width=\"120\" height=\"90\" alt=\"").append(Html.escape(name)).append("\">");
        }
        html.append("</p><p><small>").append(info.width()).append(" \u00D7 ").append(info.height()).append(" px</small></p></div>");
        return new Doc(name, location.address(), Html.parse(html.toString()), true, location, false);
    }

    private static void list(StringBuilder html, String heading, java.util.List<String> titles) {
        if (titles.isEmpty()) {
            return;
        }
        html.append("<h2>").append(Html.escape(text(heading))).append("</h2><ul>");
        for (String title : titles) {
            html.append("<li>").append(link(title, title)).append("</li>");
        }
        html.append("</ul>");
    }

    private static String link(String title, String label) {
        return "<a href=\"/index.php/" + Html.escape(WikiNet.encode(title.replace(' ', '_')).replace("%2F", "/")
                .replace("%3A", ":")) + "\">" + Html.escape(label) + "</a>";
    }

    private static Doc results(WikiNet.Search search, Location asked) {
        StringBuilder html = new StringBuilder();
        String query = search.query();
        if (search.hits().isEmpty()) {
            html.append("<p>").append(Html.escape(text(LANG + "search.none", query))).append("</p>");
        } else {
            html.append("<p>").append(Html.escape(text(LANG + "search.found", query, search.total()))).append("</p>");
        }
        if (!search.suggestion().isEmpty()) {
            String suggest = text(LANG + "search.suggest", "\u0001");
            int at = suggest.indexOf('\u0001');
            html.append("<p>").append(Html.escape(suggest.substring(0, Math.max(0, at))))
                    .append("<a href=\"search:").append(Html.escape(search.suggestion())).append("\"><i>")
                    .append(Html.escape(search.suggestion())).append("</i></a>")
                    .append(Html.escape(at < 0 ? "" : suggest.substring(at + 1))).append("</p>");
        }
        if (!search.hits().isEmpty()) {
            html.append("<ol>");
            for (WikiNet.Hit hit : search.hits()) {
                html.append("<li><b>").append(link(hit.title(), hit.title())).append("</b>");
                String snippet = snippet(hit.snippet());
                if (!snippet.isEmpty()) {
                    html.append("<br><small>").append(snippet).append("</small>");
                }
                html.append("</li>");
            }
            html.append("</ol>");
        } else {
            html.append("<ul><li>").append(link(WikiNet.MAIN_PAGE, text(LANG + "home"))).append("</li></ul>");
        }
        return new Doc(text(LANG + "search.title"), asked.address(), Html.parse(html.toString()), false, asked, false);
    }

    /** A search hit's snippet without the wiki's markup: words kept, matches in bold, template lines dropped. */
    static String snippet(String raw) {
        StringBuilder kept = new StringBuilder();
        for (String line : raw.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("|") || trimmed.startsWith("{") || trimmed.startsWith("}")
                    || trimmed.startsWith("!") || trimmed.startsWith("<div") || trimmed.startsWith("[[Category")
                    || trimmed.startsWith("[[File")) {
                continue;
            }
            kept.append(trimmed).append(' ');
        }
        // The API escapes the wikitext as HTML: marks kept, tags dropped, entities read, then the wiki's markup cleaned.
        String text = Html.decode(kept.toString()
                .replaceAll("<span class=['\"]searchmatch['\"]>", "\u0002").replace("</span>", "\u0003")
                .replaceAll("<[^>]*>", ""))
                .replaceAll("<[^>\u0002\u0003]*>", "").replaceAll("(?i)#REDIRECT\\s*", "")
                .replaceAll("\\[\\[[^\\]|]*\\|([^\\]]*)]]", "$1")
                .replaceAll("\\[\\[([^\\]]*)]]", "$1")
                .replaceAll("\\[https?://\\S+ ([^\\]]*)]", "$1")
                .replace("'''", "").replace("''", "").replaceAll("={2,}", "")
                .replaceAll("\\{\\{[^}]*}}", "").replaceAll("\\s+", " ").trim();
        if (text.length() > 300) {
            text = text.substring(0, 300) + "\u2026";
        }
        String html = Html.escape(text).replace("\u0002", "<b>").replace("\u0003", "</b>");
        int opened = html.split("<b>", -1).length - html.split("</b>", -1).length;
        return opened > 0 ? html + "</b>" : html;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Errors, in the window's own style
    // ---------------------------------------------------------------------------------------------------------------

    public static Doc missing(String title, Location asked) {
        String html = "<ul><li><a href=\"search:" + Html.escape(title) + "\">" + Html.escape(text(LANG + "error.missing.search", title))
                + "</a></li><li>" + link(WikiNet.MAIN_PAGE, text(LANG + "home")) + "</li></ul>";
        return error(text(LANG + "error.missing.title", title), null, html, asked.address(), asked);
    }

    public static Doc failed(WikiNet.Problem problem, Location asked) {
        if (problem == WikiNet.Problem.OFFLINE) {
            return error(text(LANG + "error.offline.title"), text(LANG + "error.offline.text"), "", asked.address(), asked);
        }
        return error(text(LANG + "error.server.title"), text(LANG + "error.server.text"), "", asked.address(), asked);
    }

    public static Doc outside(String typed) {
        String html = "<ul><li>" + link(WikiNet.MAIN_PAGE, text(LANG + "home")) + "</li></ul>";
        return error(text(LANG + "error.outside.title"), text(LANG + "error.outside.text"), html, typed, null);
    }

    public static Doc special(Location asked) {
        String html = "<ul><li>" + link(WikiNet.MAIN_PAGE, text(LANG + "home")) + "</li></ul>";
        return error(text(LANG + "error.special.title"), null, html, asked.address(), asked);
    }

    /** An error page; {@code location} null when there is nothing to load again (another site typed). */
    private static Doc error(String heading, String line, String more, String address, Location location) {
        StringBuilder html = new StringBuilder("<table><tr><td valign=\"top\"><img src=\"pc:wiki\" width=\"32\" height=\"32\" alt=\"\">"
                + "</td><td valign=\"top\"><p><b>").append(Html.escape(heading)).append("</b></p>");
        if (line != null) {
            html.append("<p>").append(Html.escape(line)).append("</p>");
        }
        html.append("</td></tr></table><hr>").append(more);
        return new Doc(heading, address, Html.parse(html.toString()), false, location, true);
    }

    static String text(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }
}
