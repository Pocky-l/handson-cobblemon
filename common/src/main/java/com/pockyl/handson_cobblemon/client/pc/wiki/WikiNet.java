package com.pockyl.handson_cobblemon.client.pc.wiki;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPInputStream;

/**
 * The PC's line to the official Cobblemon wiki: plain HTTPS requests to {@value #HOST} and nowhere else, with a User-Agent
 * naming this mod and nothing about the player, short timeouts, run on a small pool of its own threads. Requests are only
 * made for what the player opened or clicked in the Wiki window.
 */
public final class WikiNet {
    public static final String HOST = "wiki.cobblemon.com";
    public static final String BASE = "https://" + HOST;
    public static final String MAIN_PAGE = "Main Page";
    private static final String USER_AGENT =
            "HandsOnCobblemon-PC-Wiki/1.0 (Minecraft mod Hands-On Cobblemon; +https://github.com/Pocky-l/handson-cobblemon)";
    private static final int CONNECT_TIMEOUT = 8000;
    private static final int READ_TIMEOUT = 15000;
    private static final int PAGE_CAP = 4 << 20;
    private static final AtomicInteger THREADS = new AtomicInteger();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3, runnable -> {
        Thread thread = new Thread(runnable, "Hands-On Cobblemon wiki " + THREADS.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });

    private WikiNet() {
    }

    /** Why a request failed, as the error page tells it. */
    public enum Problem {
        /** No answer: offline, refused, timed out. */
        OFFLINE,
        /** An answer that was not what the wiki gives: an HTTP error, broken JSON, too big. */
        SERVER
    }

    public static final class Failure extends IOException {
        public final Problem problem;

        Failure(Problem problem, String message, Throwable cause) {
            super(message, cause);
            this.problem = problem;
        }
    }

    public record Response(byte[] body, String type) {
    }

    /** An article as the wiki's parser gives it; {@code missing} when there is no such page. */
    public record Page(String title, String displayTitle, String html, boolean missing) {
    }

    public record Hit(String title, String snippet) {
    }

    /** What the address bar's words found: a page of exactly that name, if any, and the search's hits. */
    public record Search(String query, String exact, List<Hit> hits, int total, String suggestion) {
    }

    public record Members(List<String> subcategories, List<String> pages, List<String> files) {
    }

    public record FileInfo(String title, String path, int width, int height, String mime) {
    }

    public static <T> CompletableFuture<T> async(Callable<T> work) {
        CompletableFuture<T> future = new CompletableFuture<>();
        POOL.execute(() -> {
            try {
                future.complete(work.call());
            } catch (Throwable e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    /** The problem behind a failed future's exception. */
    public static Problem problemOf(Throwable error) {
        Throwable cause = error;
        while (cause != null) {
            if (cause instanceof Failure failure) {
                return failure.problem;
            }
            if (cause instanceof UnknownHostException || cause instanceof SocketTimeoutException
                    || cause instanceof java.net.ConnectException || cause instanceof java.net.NoRouteToHostException) {
                return Problem.OFFLINE;
            }
            cause = cause.getCause();
        }
        return error instanceof IOException ? Problem.OFFLINE : Problem.SERVER;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The API
    // ---------------------------------------------------------------------------------------------------------------

    public static Page parse(String title) throws IOException {
        JsonObject json = api("action=parse&page=" + encode(title) + "&prop=text%7Cdisplaytitle&redirects=1"
                + "&disableeditsection=1&disablelimitreport=1");
        JsonObject error = object(json, "error");
        if (error != null) {
            String code = string(error, "code");
            if (code.equals("missingtitle") || code.equals("invalidtitle") || code.equals("nosuchpageid")) {
                return new Page(title, title, "", true);
            }
            throw new Failure(Problem.SERVER, "Wiki error " + code, null);
        }
        JsonObject parse = object(json, "parse");
        if (parse == null) {
            throw new Failure(Problem.SERVER, "No parse in the answer", null);
        }
        String found = string(parse, "title");
        return new Page(found.isEmpty() ? title : found, Html.parse(string(parse, "displaytitle")).allText(),
                string(parse, "text"), false);
    }

    public static Search search(String query) throws IOException {
        JsonObject json = api("action=query&list=search&srsearch=" + encode(query) + "&srlimit=20&srprop=snippet"
                + "&srinfo=totalhits%7Csuggestion&titles=" + encode(query) + "&redirects=1");
        JsonObject result = object(json, "query");
        if (result == null) {
            throw new Failure(Problem.SERVER, "No query in the answer", null);
        }
        String exact = null;
        JsonArray pages = array(result, "pages");
        if (pages != null && !pages.isEmpty() && pages.get(0).isJsonObject()) {
            JsonObject page = pages.get(0).getAsJsonObject();
            if (!page.has("missing") && !page.has("invalid") && !page.has("special") && page.has("title")) {
                exact = string(page, "title");
            }
        }
        List<Hit> hits = new ArrayList<>();
        JsonArray search = array(result, "search");
        if (search != null) {
            for (JsonElement element : search) {
                if (element.isJsonObject()) {
                    JsonObject hit = element.getAsJsonObject();
                    hits.add(new Hit(string(hit, "title"), string(hit, "snippet")));
                }
            }
        }
        JsonObject info = object(result, "searchinfo");
        int total = info != null && info.has("totalhits") ? info.get("totalhits").getAsInt() : hits.size();
        String suggestion = info != null ? string(info, "suggestion") : "";
        return new Search(query, exact, hits, total, suggestion);
    }

    public static Members members(String category) throws IOException {
        JsonObject json = api("action=query&list=categorymembers&cmtitle=" + encode(category)
                + "&cmlimit=500&cmprop=title%7Ctype");
        List<String> subcategories = new ArrayList<>();
        List<String> pages = new ArrayList<>();
        List<String> files = new ArrayList<>();
        JsonObject result = object(json, "query");
        JsonArray members = result == null ? null : array(result, "categorymembers");
        if (members != null) {
            for (JsonElement element : members) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject member = element.getAsJsonObject();
                String title = string(member, "title");
                switch (string(member, "type")) {
                    case "subcat" -> subcategories.add(title);
                    case "file" -> files.add(title);
                    default -> pages.add(title);
                }
            }
        }
        return new Members(subcategories, pages, files);
    }

    /** A file's picture, or null when the wiki has none under that name. */
    public static FileInfo file(String title) throws IOException {
        JsonObject json = api("action=query&titles=" + encode(title) + "&prop=imageinfo&iiprop=url%7Csize%7Cmime&redirects=1");
        JsonObject result = object(json, "query");
        JsonArray pages = result == null ? null : array(result, "pages");
        if (pages == null || pages.isEmpty() || !pages.get(0).isJsonObject()) {
            return null;
        }
        JsonObject page = pages.get(0).getAsJsonObject();
        JsonArray infos = array(page, "imageinfo");
        if (infos == null || infos.isEmpty() || !infos.get(0).isJsonObject()) {
            return null;
        }
        JsonObject info = infos.get(0).getAsJsonObject();
        String url = string(info, "url");
        String path = url.startsWith(BASE) ? url.substring(BASE.length()) : url.startsWith("/") ? url : "";
        if (path.isEmpty()) {
            return null;
        }
        return new FileInfo(string(page, "title"), path, info.has("width") ? info.get("width").getAsInt() : 0,
                info.has("height") ? info.get("height").getAsInt() : 0, string(info, "mime"));
    }

    private static JsonObject api(String query) throws IOException {
        Response response = get("/api.php?" + query + "&format=json&formatversion=2", PAGE_CAP);
        try {
            JsonElement json = JsonParser.parseString(new String(response.body(), StandardCharsets.UTF_8));
            if (!json.isJsonObject()) {
                throw new Failure(Problem.SERVER, "The answer is not a JSON object", null);
            }
            return json.getAsJsonObject();
        } catch (RuntimeException e) {
            throw new Failure(Problem.SERVER, "The answer is not JSON", e);
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // HTTP
    // ---------------------------------------------------------------------------------------------------------------

    /** A GET of {@code path} (from the wiki's root) on the wiki, at most {@code cap} bytes; redirects only within the wiki. */
    public static Response get(String path, int cap) throws IOException {
        URI uri = wikiUri(path);
        for (int hop = 0; hop < 4; hop++) {
            HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(CONNECT_TIMEOUT);
            connection.setReadTimeout(READ_TIMEOUT);
            connection.setUseCaches(false);
            connection.setRequestProperty("User-Agent", USER_AGENT);
            connection.setRequestProperty("Accept-Encoding", "gzip");
            try {
                int status = connection.getResponseCode();
                if (status >= 300 && status < 400) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) {
                        throw new Failure(Problem.SERVER, "Redirect without a place", null);
                    }
                    uri = uri.resolve(location);
                    if (!"https".equals(uri.getScheme()) || !HOST.equalsIgnoreCase(uri.getHost())) {
                        throw new Failure(Problem.SERVER, "Redirect away from the wiki", null);
                    }
                    continue;
                }
                if (status != 200) {
                    throw new Failure(Problem.SERVER, "HTTP " + status, null);
                }
                long declared = connection.getContentLengthLong();
                if (declared > cap) {
                    throw new Failure(Problem.SERVER, "Too big: " + declared, null);
                }
                InputStream stream = connection.getInputStream();
                if ("gzip".equalsIgnoreCase(connection.getContentEncoding())) {
                    stream = new GZIPInputStream(stream);
                }
                try (InputStream in = stream) {
                    return new Response(read(in, cap), String.valueOf(connection.getContentType()));
                }
            } finally {
                connection.disconnect();
            }
        }
        throw new Failure(Problem.SERVER, "Too many redirects", null);
    }

    private static byte[] read(InputStream in, int cap) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        int total = 0;
        int count;
        while ((count = in.read(buffer)) >= 0) {
            total += count;
            if (total > cap) {
                throw new Failure(Problem.SERVER, "Too big", null);
            }
            out.write(buffer, 0, count);
        }
        return out.toByteArray();
    }

    private static URI wikiUri(String path) throws IOException {
        if (!path.startsWith("/") || path.startsWith("//")) {
            throw new Failure(Problem.SERVER, "Not a wiki path: " + path, null);
        }
        try {
            URI uri = new URI(BASE + path);
            if (!HOST.equalsIgnoreCase(uri.getHost())) {
                throw new Failure(Problem.SERVER, "Not the wiki: " + path, null);
            }
            return uri;
        } catch (URISyntaxException e) {
            throw new Failure(Problem.SERVER, "Bad path: " + path, e);
        }
    }

    public static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static JsonObject object(JsonObject json, String key) {
        JsonElement element = json.get(key);
        return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
    }

    private static JsonArray array(JsonObject json, String key) {
        JsonElement element = json.get(key);
        return element != null && element.isJsonArray() ? element.getAsJsonArray() : null;
    }

    private static String string(JsonObject json, String key) {
        JsonElement element = json.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
    }
}
