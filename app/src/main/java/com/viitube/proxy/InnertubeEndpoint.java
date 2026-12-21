package com.viitube.proxy;

import android.util.Base64;
import android.content.Context;
import fi.iki.elonen.NanoHTTPD;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public class InnertubeEndpoint implements Endpoint {

    private static final String YOUTUBEI = "https://www.youtube.com/youtubei/v1/";
    private static final String YT2009_CLIENT_VERSION = "2.20230206.06.00";
    private static final String YT2009_VISITOR_DATA = "CgtaUVZYcmNmQXlIUSjtuZ-fBg%3D%3D";
    private static final String DEFAULT_WEB_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; "
            + "rv:102.0) Gecko/20100101 Firefox/102.0";
    private static final int MAX_RESULTS = 20;
    private final String mode;

    public InnertubeEndpoint(String mode) {
        this.mode = mode;
    }

    /**
     * The language for the requests sent to YouTube: the one set in the settings, or, when none is
     * set, the phone's own language (the proxy runs on the phone). This is why, with the proxy on,
     * the feeds and the data no longer come back in English on a non-English phone.
     */
    static String hl(Config config) {
        String configured = config.getString("hl", "").trim();
        if (!configured.isEmpty()) return configured;
        String device = java.util.Locale.getDefault().getLanguage();
        return device == null || device.isEmpty() ? "en" : device;
    }

    public static JSONObject context(Config config) throws JSONException {
        String userAgent = configuredUserAgent(config);
        JSONObject client = new JSONObject()
                .put("clientName", "WEB")
                .put("clientVersion", YT2009_CLIENT_VERSION)
                .put("hl", hl(config))
                .put("gl", config.getString("gl", "PL"))
                .put("visitorData", config.getString("visitor_data", YT2009_VISITOR_DATA))
                .put("osName", "Windows")
                .put("osVersion", "10.0")
                .put("platform", "DESKTOP")
                .put("clientFormFactor", "UNKNOWN_FORM_FACTOR")
                .put("browserName", "Firefox")
                .put("browserVersion", "102.0")
                .put("originalUrl", "https://www.youtube.com/")
                .put("userAgent", userAgent);
        return new JSONObject().put("context", new JSONObject().put("client", client));
    }

    @Override
    public NanoHTTPD.Response handle(NanoHTTPD.IHTTPSession session, String[] params,
                                     Config config, Context context) throws Exception {
        if ("search".equals(mode)) {
            String query = session.getParms().get("q");
            if (query == null || query.trim().isEmpty()) {
                return text(NanoHTTPD.Response.Status.BAD_REQUEST, "Missing 'q' parameter");
            }
            String normalizedQuery = query.trim();
            // gdata uses max-results/start-index; "limit" is kept for older callers.
            String maxParam = session.getParms().get("max-results");
            int limit = parseLimit(maxParam != null ? maxParam : session.getParms().get("limit"));
            int startIndex = parseStartIndex(session.getParms().get("start-index"));
            String requestHost = requestHost(session);
            java.io.File cache = HttpClient.cacheFile(context.getCacheDir(), "search",
                    "v7_" + requestHost + "_" + normalizedQuery + "_" + startIndex + "_" + limit);
            if (HttpClient.isFresh(cache, SEARCH_MAX_AGE_MS)) return atom(HttpClient.readFile(cache));
            boolean[] complete = {false};
            String feed = searchFeed(normalizedQuery, startIndex, limit, session, config, context,
                    complete);
            HttpClient.writeFeedCache(cache, feed, complete[0], SEARCH_MAX_AGE_MS);
            return atom(feed);
        }
        if ("suggestions".equals(mode)) {
            String query = session.getParms().get("q");
            if (query == null || query.trim().isEmpty()) {
                return text(NanoHTTPD.Response.Status.BAD_REQUEST, "Missing 'q' parameter");
            }
            return xml(suggestions(query.trim(), config), "application/xml; charset=utf-8");
        }
        String videoId = params.length > 0 ? params[0] : "";
        if ("related".equals(mode)) return atom(relatedFeed(videoId, session, config, context));
        if ("comments".equals(mode)) return atom(commentsFeed(videoId, session, config, context));
        return text(NanoHTTPD.Response.Status.NOT_FOUND, "not found");
    }

    public static String fetchPopularFeed(String region, Config config, String baseUrl,
                                          Context context) throws Exception {
        return fetchPopularFeed(region, "", config, baseUrl, context);
    }

    public static String fetchPopularFeed(String region, String category, Config config,
                                          String baseUrl, Context context) throws Exception {
        return fetchPopularFeed(region, category, MAX_RESULTS, config, baseUrl, context);
    }

    /** Search filter: sort by view count, uploaded this week, videos only. */
    private static final String POPULAR_THIS_WEEK = "CAMSBAgDEAE=";
    /** Search filter: sort by view count, uploaded this month, videos only. */
    private static final String POPULAR_THIS_MONTH = "CAMSBAgEEAE=";
    private static final int MAX_SHORTS_SECONDS = 60;
    /** Regular videos between two chart music videos in the general popular feed. */
    private static final int MUSIC_VIDEO_EVERY = 4;

    /**
     * Most popular videos from Innertube. YouTube removed the Trending page (FEtrending now
     * answers HTTP 400), so the feed is built the way the page was ranked: the most viewed
     * videos uploaded this week in the region (an empty search sorted by view count). Music
     * uses the region's "Top 100 Music Videos" chart; other categories search the category
     * name among the most viewed videos of this month.
     */
    public static String fetchPopularFeed(String region, String category, int resultLimit,
                                          Config config, String baseUrl, Context context) throws Exception {
        String gl = popularRegion(region, config);
        boolean hasCategory = category != null && !category.isEmpty();
        List<Video> videos = popularVideos(gl, category, resultLimit, config);
        if (videos.isEmpty()) throw new IOException("YouTube returned no popular videos");
        enrichVideos(videos, config, context);
        String title = "YouTube Most Popular " + (hasCategory ? category : "Videos") + " in " + gl;
        String feedId = baseUrl + "/feeds/api/standardfeeds/" + gl + "/most_popular"
                + (hasCategory ? "?category=" + URLEncoder.encode(category, "UTF-8") : "");
        return buildFeed(videos, title, feedId, baseUrl);
    }

    static String popularRegion(String region, Config config) {
        return region == null || region.length() != 2 ? config.getString("gl", "US")
                : region.toUpperCase(Locale.US);
    }

    /** The videos of the popular feed, without the extra metadata lookups. */
    static List<Video> popularVideos(String region, String category, int resultLimit,
                                     Config config) throws Exception {
        String gl = popularRegion(region, config);
        boolean hasCategory = category != null && !category.isEmpty();
        boolean music = hasCategory && category.toLowerCase(Locale.US).contains("music");
        List<Video> videos = new ArrayList<Video>();
        if (music) {
            videos.addAll(chartVideos(gl, "Top 100 Music Videos", resultLimit, config));
        }
        // Without a category the feed mixes the most viewed videos with the region's music
        // chart. They are two independent lookups, so the chart is started here and collected
        // below: the home feed then waits for the slower of the two instead of for both.
        final String chartRegion = gl;
        final Config chartConfig = config;
        final int chartLimit = resultLimit / (MUSIC_VIDEO_EVERY + 1) + 1;
        Future<List<Video>> localChart = hasCategory ? null
                : ENRICH_POOL.submit(new java.util.concurrent.Callable<List<Video>>() {
                    @Override
                    public List<Video> call() {
                        return chartVideos(chartRegion, "Trending 20", chartLimit, chartConfig);
                    }
                });
        if (videos.size() < resultLimit) {
            List<Video> found = new ArrayList<Video>();
            collectPopular(hasCategory ? category : "", hasCategory ? POPULAR_THIS_MONTH : POPULAR_THIS_WEEK,
                    gl, resultLimit, config, found);
            if (found.size() < resultLimit && !hasCategory) {
                // Quiet weeks: widen to this month.
                collectPopular("", POPULAR_THIS_MONTH, gl, resultLimit, config, found);
            }
            // Left in the order YouTube answered in. Sorted by view count instead, the list
            // stopped being the region's: a search this wide also returns what the rest of the
            // world watched, and those videos have the view counts that sort to the top - which
            // is how a feed in Poland filled up with Indian serials.
            if (hasCategory) {
                for (Video video : found) if (!containsVideo(videos, video.id)) videos.add(video);
            } else {
                // Mostly regular videos; every fifth entry is a music video from the region's
                // trending chart, which also gives the global view-count ranking a local touch.
                List<Video> local = awaitVideos(localChart, "Trending 20 chart");
                int nextLocal = 0;
                for (Video video : found) {
                    if (videos.size() % (MUSIC_VIDEO_EVERY + 1) == MUSIC_VIDEO_EVERY) {
                        while (nextLocal < local.size()
                                && containsVideo(videos, local.get(nextLocal).id)) nextLocal++;
                        if (nextLocal < local.size()) videos.add(local.get(nextLocal++));
                    }
                    if (!containsVideo(videos, video.id)) videos.add(video);
                }
                // Too few regular videos: fill up with the chart.
                for (; nextLocal < local.size() && videos.size() < resultLimit; nextLocal++) {
                    if (!containsVideo(videos, local.get(nextLocal).id)) videos.add(local.get(nextLocal));
                }
            }
        }
        if (videos.size() > resultLimit) {
            videos = new ArrayList<Video>(videos.subList(0, resultLimit));
        }
        if (hasCategory) for (Video video : videos) video.category = category;
        return videos;
    }

    /** The result of a lookup started earlier; an empty list when it failed or took too long. */
    private static List<Video> awaitVideos(Future<List<Video>> pending, String what) {
        if (pending == null) return new ArrayList<Video>();
        try {
            return pending.get(15, TimeUnit.SECONDS);
        } catch (Exception e) {
            android.util.Log.w("InnertubeEndpoint", what + " unavailable: " + e);
            return new ArrayList<Video>();
        }
    }

    private static List<Video> chartVideos(String gl, String chartTitle, int limit, Config config) {
        List<Video> videos = new ArrayList<Video>();
        try {
            String chart = musicChartPlaylist(gl, chartTitle, config);
            if (!chart.isEmpty()) {
                for (Video video : PlaylistEndpoint.fetchPlaylist(chart, limit, config).videos) {
                    if (isPopularCandidate(video, gl)) videos.add(video);
                }
            }
        } catch (Exception e) {
            android.util.Log.w("InnertubeEndpoint", chartTitle + " chart unavailable: " + e);
        }
        return videos;
    }

    /** Adds search results (with continuations) until {@code limit} candidates are known. */
    private static void collectPopular(String query, String params, String gl, int limit,
                                       Config config, List<Video> videos) throws Exception {
        JSONObject payload = context(config).put("query", query).put("params", params);
        payload.getJSONObject("context").getJSONObject("client").put("gl", gl);
        JSONObject response = post("search", payload, config);
        for (int page = 0; page < 3; page++) {
            List<Video> found = new ArrayList<Video>();
            collectVideoObjects(response, found, Integer.MAX_VALUE);
            for (Video video : found) {
                if (isPopularCandidate(video, gl) && !containsVideo(videos, video.id)) videos.add(video);
            }
            String continuation = PlaylistEndpoint.findContinuation(response);
            if (videos.size() >= limit || continuation.isEmpty()) break;
            JSONObject next = context(config).put("continuation", continuation);
            next.getJSONObject("context").getJSONObject("client").put("gl", gl);
            response = post("search", next, config);
        }
    }

    /**
     * Skips live streams, premieres and Shorts, like the old most_popular chart, and videos
     * written in a script nobody in this region reads: the chart of the most viewed videos of a
     * week is a worldwide one, so without this the feed fills up with videos in languages the
     * phone was never set to.
     */
    private static boolean isPopularCandidate(Video video, String region) {
        return isPopularCandidate(video) && fitsRegion(region, video.title);
    }

    /** Scripts of the regions whose own videos are not written in the Latin alphabet. */
    private static final java.util.Map<String, String> REGION_SCRIPTS = regionScripts();

    private static java.util.Map<String, String> regionScripts() {
        java.util.Map<String, String> scripts = new java.util.HashMap<String, String>();
        for (String region : "SA AE EG MA DZ IQ JO KW LB LY OM QA SY TN YE BH PS SD".split(" ")) {
            scripts.put(region, "arabic");
        }
        for (String region : "RU UA BY BG RS MK KZ KG MN".split(" ")) {
            scripts.put(region, "cyrillic");
        }
        for (String region : "JP CN TW HK MO KR SG".split(" ")) scripts.put(region, "cjk");
        for (String region : "IN PK BD LK NP".split(" ")) scripts.put(region, "indic");
        scripts.put("TH", "thai");
        scripts.put("IL", "hebrew");
        scripts.put("GR", "greek");
        scripts.put("CY", "greek");
        return scripts;
    }

    /** Below this share of letters in a foreign script a title still counts as readable. */
    private static final int FOREIGN_LETTERS_PERCENT = 25;

    /**
     * Whether a title can be read in {@code region}: its own script and the Latin alphabet, which
     * titles everywhere borrow from, are allowed; a title mostly in a third script is not.
     */
    static boolean fitsRegion(String region, String title) {
        if (title == null || title.isEmpty()) return true;
        String own = region == null ? "latin"
                : REGION_SCRIPTS.get(region.toUpperCase(Locale.US));
        if (own == null) own = "latin";
        int letters = 0;
        int foreign = 0;
        for (int i = 0; i < title.length(); i++) {
            char letter = title.charAt(i);
            if (!Character.isLetter(letter)) continue;
            letters++;
            String script = scriptOf(letter);
            if (!script.equals(own) && !script.equals("latin")) foreign++;
        }
        // A title of two words says too little to judge; emoji and numbers say nothing at all.
        if (letters < 4) return true;
        return foreign * 100 / letters < FOREIGN_LETTERS_PERCENT;
    }

    /** Which alphabet a letter belongs to; everything not listed counts as Latin. */
    private static String scriptOf(char letter) {
        if (letter >= 0x0600 && letter <= 0x06FF) return "arabic";
        if (letter >= 0x0750 && letter <= 0x077F) return "arabic";
        if (letter >= 0xFB50 && letter <= 0xFDFF) return "arabic";
        if (letter >= 0xFE70 && letter <= 0xFEFF) return "arabic";
        if (letter >= 0x0590 && letter <= 0x05FF) return "hebrew";
        if (letter >= 0x0900 && letter <= 0x0DFF) return "indic";
        if (letter >= 0x0E00 && letter <= 0x0E7F) return "thai";
        if (letter >= 0x0400 && letter <= 0x052F) return "cyrillic";
        if (letter >= 0x0370 && letter <= 0x03FF) return "greek";
        if (letter >= 0x3040 && letter <= 0x30FF) return "cjk";
        if (letter >= 0x3400 && letter <= 0x9FFF) return "cjk";
        if (letter >= 0xAC00 && letter <= 0xD7AF) return "cjk";
        return "latin";
    }

    /** Skips live streams, premieres and Shorts, like the old most_popular chart. */
    private static boolean isPopularCandidate(Video video) {
        if (!isValidVideoId(video.id) || video.duration.isEmpty()) return false;
        String views = video.views.toLowerCase(Locale.US);
        if (views.contains("watching") || views.contains("waiting")) return false;
        int seconds = durationSecondsPublic(video.duration);
        return seconds == 0 || seconds > MAX_SHORTS_SECONDS;
    }

    private static final java.util.Map<String, String[]> MUSIC_CHARTS =
            java.util.Collections.synchronizedMap(new java.util.HashMap<String, String[]>());

    /**
     * Id of a YouTube Music chart playlist for a region, by title prefix ("Top 100 Music Videos"
     * or "Trending 20"); chart pages are cached for a day.
     */
    private static String musicChartPlaylist(String gl, String titlePrefix, Config config)
            throws Exception {
        String[] cached = MUSIC_CHARTS.get(gl + "|" + titlePrefix);
        if (cached != null && System.currentTimeMillis() - Long.parseLong(cached[1])
                < TimeUnit.DAYS.toMillis(1)) {
            return cached[0];
        }
        JSONObject payload = new JSONObject()
                .put("context", new JSONObject().put("client", new JSONObject()
                        .put("clientName", "WEB_REMIX")
                        .put("clientVersion", "1.20260720.01.00")
                        .put("hl", hl(config))
                        .put("gl", gl)))
                .put("browseId", "FEmusic_charts")
                .put("formData", new JSONObject().put("selectedValues", new JSONArray().put(gl)));
        java.util.Map<String, String> headers = new java.util.HashMap<String, String>();
        headers.put("Origin", "https://music.youtube.com");
        headers.put("X-YouTube-Client-Name", "67");
        headers.put("X-YouTube-Client-Version", "1.20260720.01.00");
        JSONObject response = new JSONObject(HttpClient.postJson(
                "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
                payload.toString(), DEFAULT_WEB_USER_AGENT, headers, 5000, 8000));
        String now = Long.toString(System.currentTimeMillis());
        for (String prefix : new String[]{"Top 100 Music Videos", "Trending 20"}) {
            MUSIC_CHARTS.put(gl + "|" + prefix, new String[]{findChartPlaylist(response, prefix), now});
        }
        return MUSIC_CHARTS.get(gl + "|" + titlePrefix)[0];
    }

    private static String findChartPlaylist(Object node, String titlePrefix) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            JSONObject item = object.optJSONObject("musicTwoRowItemRenderer");
            if (item != null && runs(item.optJSONObject("title")).startsWith(titlePrefix)) {
                String browseId = findFirst(item.optJSONObject("navigationEndpoint"), "browseId");
                if (browseId.startsWith("VL")) return browseId.substring(2);
            }
            java.util.Iterator<String> names = object.keys();
            if (names != null) for (int i = 0; names.hasNext(); i++) {
                String found = findChartPlaylist(object.opt(names.next()), titlePrefix);
                if (!found.isEmpty()) return found;
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                String found = findChartPlaylist(array.opt(i), titlePrefix);
                if (!found.isEmpty()) return found;
            }
        }
        return "";
    }

    static String fetchLiveEventsFeed(int resultLimit, Config config, String baseUrl)
            throws Exception {
        JSONObject payload = context(config)
                .put("query", "live")
                .put("params", "EgJAAQ==");
        JSONObject response = post("search", payload, config);
        List<Video> videos = collectVideos(response, resultLimit);
        videos = completeFeedVideos(videos);
        String feedId = baseUrl + "/feeds/api/charts/live/events/live_now";
        return buildFeed(videos, "Live now", feedId, baseUrl);
    }

    private static final long SEARCH_MAX_AGE_MS = 30L * 60 * 1000;

    /** Search results loaded so far for a query, so later pages continue from the stored token. */
    /** A playlist among the search results. */
    static final class SearchPlaylist {
        String id = "";
        String title = "";
        String author = "";
        String authorId = "";
        /** Number of videos as YouTube wrote it, empty when the card does not say. */
        String count = "";
        String firstVideoId = "";
        String thumbnail = "";
    }

    /** A channel among the search results. */
    static final class SearchChannel {
        String id = "";
        String name = "";
        String handle = "";
        String subscribers = "";
        String videos = "";
        String avatar = "";
        final List<Video> latest = new ArrayList<Video>();

        SearchChannel copy() {
            SearchChannel copy = new SearchChannel();
            copy.id = id;
            copy.name = name;
            copy.handle = handle;
            copy.subscribers = subscribers;
            copy.videos = videos;
            copy.avatar = avatar;
            return copy;
        }
    }

    private static final class LoadedSearch {
        final List<Video> videos = new ArrayList<Video>();
        final List<SearchPlaylist> playlists = new ArrayList<SearchPlaylist>();
        final List<SearchChannel> channels = new ArrayList<SearchChannel>();
        String continuation = "";
        long estimatedResults;
        long loadedAt;
    }

    private static final java.util.Map<String, LoadedSearch> SEARCHES =
            new java.util.LinkedHashMap<String, LoadedSearch>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, LoadedSearch> eldest) {
                    return size() > MemoryBudget.entries(16);
                }
            };

    private String searchFeed(String query, int startIndex, int limit,
                              NanoHTTPD.IHTTPSession session, Config config, Context context,
                              boolean[] complete) throws Exception {
        SearchPage page = searchPage(query, startIndex, limit, config, context);
        List<Video> videos = page.videos;
        int count = videos.size();
        complete[0] = enrichVideos(videos, config, context);
        String baseUrl = "http://" + requestHost(session);
        String feedUrl = baseUrl + "/feeds/api/videos?q=" + URLEncoder.encode(query, "UTF-8");
        String nextLink = page.hasMore ? feedUrl + "&start-index=" + (startIndex + count)
                + "&max-results=" + limit : "";
        return buildFeed(videos, "Search results: " + query, feedUrl, baseUrl, startIndex,
                nextLink, "", (int) page.total, false);
    }

    /** One page of search results (videos only), without the extra metadata lookups. */
    static final class SearchPage {
        List<Video> videos;
        /** Channels and playlists YouTube mixed into the results; only on the first page. */
        List<SearchChannel> channels = new ArrayList<SearchChannel>();
        List<SearchPlaylist> playlists = new ArrayList<SearchPlaylist>();
        boolean hasMore;
        long total;
    }

    static List<Video> recentlyUploaded(int limit, Config config) throws Exception {
        JSONObject response = post("search", context(config).put("query", "").put("params", "CAI="), config);
        return collectVideos(response, limit);
    }

    /**
     * Results {@code startIndex} (1-based) to {@code startIndex + limit - 1} of a search. Pages
     * already loaded are reused and the following page is prefetched in the background.
     */
    static SearchPage searchPage(String query, int startIndex, int limit, Config config,
                                 Context context) throws Exception {
        int endIndex = startIndex + limit - 1;
        LoadedSearch loaded;
        synchronized (SEARCHES) {
            loaded = SEARCHES.get(query);
            if (loaded == null || (loaded.loadedAt != 0
                    && System.currentTimeMillis() - loaded.loadedAt > SEARCH_MAX_AGE_MS)) {
                loaded = new LoadedSearch();
                SEARCHES.put(query, loaded);
            }
        }
        // Waits for a prefetch of the same query that is still running.
        synchronized (loaded) {
            loadSearchPages(query, loaded, endIndex, config);
        }
        if (!loaded.continuation.isEmpty()) {
            PREFETCH.execute(new SearchPrefetch(query, loaded, endIndex, limit, config, context));
        }

        int offset;
        int count;
        List<Video> videos;
        boolean hasContinuation;
        int loadedCount;
        synchronized (loaded) {
            offset = Math.min(startIndex - 1, loaded.videos.size());
            count = Math.min(limit, loaded.videos.size() - offset);
            videos = new ArrayList<Video>(count);
            for (int i = offset; i < offset + count; i++) videos.add(loaded.videos.get(i).copy());
            hasContinuation = !loaded.continuation.isEmpty();
            loadedCount = loaded.videos.size();
        }
        SearchPage page = new SearchPage();
        page.videos = videos;
        // The cards YouTube puts between the first results; later pages are videos only.
        if (startIndex <= 1) {
            synchronized (loaded) {
                for (SearchChannel channel : loaded.channels) page.channels.add(channel.copy());
                page.playlists = new ArrayList<SearchPlaylist>(loaded.playlists);
            }
        }
        page.hasMore = count > 0 && (hasContinuation || loadedCount > offset + count);
        long known = loadedCount + (hasContinuation ? limit : 0);
        page.total = !hasContinuation ? loadedCount
                : Math.max(known, Math.min(loaded.estimatedResults, 1000));
        return page;
    }

    /** Loads result pages until {@code endIndex} results are known. Caller holds the lock. */
    private static void loadSearchPages(String query, LoadedSearch loaded, int endIndex,
                                        Config config) throws Exception {
        if (loaded.loadedAt == 0) {
            JSONObject response = post("search", InnertubeEndpoint.context(config).put("query", query), config);
            loaded.estimatedResults = parseLong(response.optString("estimatedResults", ""));
            addSearchPage(response, loaded);
            loaded.loadedAt = System.currentTimeMillis();
        }
        // About 20 results per page; follow continuations until the requested page is covered.
        for (int page = 0; page < 10 && loaded.videos.size() < endIndex
                && !loaded.continuation.isEmpty(); page++) {
            JSONObject next = post("search", InnertubeEndpoint.context(config)
                    .put("continuation", loaded.continuation), config);
            int before = loaded.videos.size();
            addSearchPage(next, loaded);
            if (loaded.videos.size() == before) loaded.continuation = "";
        }
    }

    private static final ExecutorService PREFETCH = Executors.newSingleThreadExecutor(
            new java.util.concurrent.ThreadFactory() {
                @Override
                public Thread newThread(Runnable task) {
                    Thread thread = new Thread(task, "search-prefetch");
                    thread.setDaemon(true);
                    thread.setPriority(Thread.MIN_PRIORITY);
                    return thread;
                }
            });

    /**
     * YouTube takes one to three seconds to answer a continuation, so the next page and its
     * metadata are loaded while the current page is shown; scrolling to it is then fast.
     */
    private static final class SearchPrefetch implements Runnable {
        private final String query;
        private final LoadedSearch loaded;
        private final int shownEnd;
        private final int limit;
        private final Config config;
        private final Context context;

        SearchPrefetch(String query, LoadedSearch loaded, int shownEnd, int limit, Config config,
                       Context context) {
            this.query = query;
            this.loaded = loaded;
            this.shownEnd = shownEnd;
            this.limit = limit;
            this.config = config;
            this.context = context;
        }

        @Override
        public void run() {
            List<Video> next = new ArrayList<Video>();
            synchronized (loaded) {
                try {
                    loadSearchPages(query, loaded, shownEnd + limit, config);
                } catch (Exception e) {
                    android.util.Log.w("InnertubeEndpoint", "Search prefetch failed: " + e);
                }
                for (int i = shownEnd; i < loaded.videos.size() && i < shownEnd + limit; i++) {
                    next.add(loaded.videos.get(i).copy());
                }
            }
            // Warm the metadata caches only; nothing waits for these lookups.
            for (Video video : next) {
                if (!isValidVideoId(video.id)) continue;
                ENRICH_POOL.submit(new MetadataTask(video, config, context));
                if (config.getYouTubeApiKey().isEmpty()) ENRICH_POOL.submit(new LikesTask(video, context, config.getBool("ryd_enabled", true)));
            }
        }
    }

    private static void addSearchPage(JSONObject page, LoadedSearch loaded) {
        List<Video> found = new ArrayList<Video>(loaded.videos);
        collectVideoObjects(page, found, Integer.MAX_VALUE);
        for (int i = loaded.videos.size(); i < found.size(); i++) loaded.videos.add(found.get(i));
        // Only the first answer is searched for channel and playlist cards: they are shown with
        // the first page of results, and walking every later answer for them would be wasted.
        if (loaded.loadedAt == 0) collectSearchCards(page, loaded);
        loaded.continuation = PlaylistEndpoint.findContinuation(page);
    }

    /**
     * The channel and playlist cards of a search answer. YouTube sends channels as
     * channelRenderer and playlists either as playlistRenderer or, since the move to view
     * models, as a lockupViewModel of type LOCKUP_CONTENT_TYPE_PLAYLIST.
     */
    private static void collectSearchCards(Object node, LoadedSearch loaded) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            java.util.Iterator<String> names = object.keys();
            if (names == null) return;
            for (int i = 0; names.hasNext(); i++) {
                String key = names.next();
                Object value = object.opt(key);
                if (value instanceof JSONObject) {
                    JSONObject renderer = (JSONObject) value;
                    if ("channelRenderer".equals(key) || "gridChannelRenderer".equals(key)) {
                        addSearchChannel(renderer, loaded);
                        continue;
                    }
                    if ("playlistRenderer".equals(key) || "gridPlaylistRenderer".equals(key)
                            || "radioRenderer".equals(key)) {
                        addSearchPlaylist(parsePlaylistRenderer(renderer), loaded);
                        continue;
                    }
                    if ("lockupViewModel".equals(key)
                            && "LOCKUP_CONTENT_TYPE_PLAYLIST".equals(renderer.optString("contentType", ""))) {
                        addSearchPlaylist(parseLockupPlaylist(renderer), loaded);
                        continue;
                    }
                }
                collectSearchCards(value, loaded);
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) collectSearchCards(array.opt(i), loaded);
        }
    }

    private static void addSearchChannel(JSONObject renderer, LoadedSearch loaded) {
        SearchChannel channel = new SearchChannel();
        channel.id = renderer.optString("channelId", "");
        if (channel.id.isEmpty()) channel.id = findFirst(renderer, "browseId");
        if (!channel.id.matches("UC[A-Za-z0-9_-]{22}")) return;
        for (SearchChannel known : loaded.channels) {
            if (known.id.equals(channel.id)) return;
        }
        channel.name = text(renderer.optJSONObject("title"));
        if (channel.name.isEmpty()) channel.name = runs(renderer.optJSONObject("title"));
        // YouTube fills these cards by position: the handle and the subscriber count swap places,
        // so each value is sorted by what it contains.
        for (String key : new String[]{"subscriberCountText", "videoCountText", "shortBylineText"}) {
            String value = text(renderer.optJSONObject(key)).trim();
            if (value.isEmpty()) value = runs(renderer.optJSONObject(key)).trim();
            if (value.isEmpty()) continue;
            if (value.startsWith("@")) {
                if (channel.handle.isEmpty()) channel.handle = value;
            } else if (value.toLowerCase(Locale.US).contains("subscriber")) {
                if (channel.subscribers.isEmpty()) channel.subscribers = value;
            } else if (value.toLowerCase(Locale.US).contains("video")) {
                if (channel.videos.isEmpty()) channel.videos = value;
            }
        }
        channel.avatar = absoluteUrl(thumbnail(renderer));
        if (channel.name.isEmpty()) return;
        loaded.channels.add(channel);
    }

    private static void addSearchPlaylist(SearchPlaylist playlist, LoadedSearch loaded) {
        if (playlist == null || playlist.id.isEmpty() || playlist.title.isEmpty()) return;
        // A mix (RD...) is not a playlist: asking YouTube to browse it answers with an alert and
        // no videos, so such a card would lead nowhere.
        if (playlist.id.startsWith("RD")) return;
        for (SearchPlaylist known : loaded.playlists) {
            if (known.id.equals(playlist.id)) return;
        }
        loaded.playlists.add(playlist);
    }

    private static SearchPlaylist parsePlaylistRenderer(JSONObject renderer) {
        SearchPlaylist playlist = new SearchPlaylist();
        playlist.id = renderer.optString("playlistId", "");
        playlist.title = text(renderer.optJSONObject("title"));
        if (playlist.title.isEmpty()) playlist.title = runs(renderer.optJSONObject("title"));
        playlist.author = runs(renderer.optJSONObject("shortBylineText"));
        if (playlist.author.isEmpty()) playlist.author = runs(renderer.optJSONObject("longBylineText"));
        playlist.authorId = findFirst(renderer.optJSONObject("shortBylineText"), "browseId");
        playlist.count = numericCount(text(renderer.optJSONObject("videoCountText")));
        if (playlist.count.isEmpty()) playlist.count = renderer.optString("videoCount", "");
        playlist.thumbnail = absoluteUrl(thumbnail(renderer));
        playlist.firstVideoId = findFirst(renderer.opt("navigationEndpoint"), "videoId");
        return playlist;
    }

    private static SearchPlaylist parseLockupPlaylist(JSONObject renderer) {
        SearchPlaylist playlist = new SearchPlaylist();
        playlist.id = renderer.optString("contentId", "");
        JSONObject metadata = renderer.optJSONObject("metadata");
        JSONObject lockupMetadata = metadata == null
                ? null : metadata.optJSONObject("lockupMetadataViewModel");
        JSONObject titleModel = lockupMetadata == null ? null : lockupMetadata.optJSONObject("title");
        playlist.title = titleModel == null ? "" : titleModel.optString("content", "");
        JSONObject contentMetadata = lockupMetadata == null
                ? null : lockupMetadata.optJSONObject("metadata");
        JSONObject metadataView = contentMetadata == null
                ? null : contentMetadata.optJSONObject("contentMetadataViewModel");
        JSONArray rows = metadataView == null ? null : metadataView.optJSONArray("metadataRows");
        if (rows != null) {
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                JSONArray parts = row == null ? null : row.optJSONArray("metadataParts");
                if (parts == null) continue;
                for (int j = 0; j < parts.length(); j++) {
                    JSONObject part = parts.optJSONObject(j);
                    JSONObject textModel = part == null ? null : part.optJSONObject("text");
                    if (textModel == null) continue;
                    String value = textModel.optString("content", "");
                    if (value.isEmpty()) continue;
                    String linkedChannel = findFirst(textModel.opt("commandRuns"), "browseId");
                    if (playlist.author.isEmpty() && linkedChannel.startsWith("UC")) {
                        playlist.author = value;
                        playlist.authorId = linkedChannel;
                    } else if (playlist.author.isEmpty() && !value.equalsIgnoreCase("Playlist")
                            && !value.equalsIgnoreCase("Mix")) {
                        playlist.author = value;
                    }
                }
            }
        }
        playlist.firstVideoId = findFirst(renderer.opt("rendererContext"), "videoId");
        if (playlist.firstVideoId.isEmpty()) playlist.firstVideoId = findFirst(renderer, "videoId");
        JSONObject contentImage = renderer.optJSONObject("contentImage");
        JSONObject collection = contentImage == null
                ? null : contentImage.optJSONObject("collectionThumbnailViewModel");
        JSONObject primary = collection == null ? null : collection.optJSONObject("primaryThumbnail");
        JSONObject thumbnailModel = primary == null
                ? null : primary.optJSONObject("thumbnailViewModel");
        if (thumbnailModel == null && contentImage != null) {
            thumbnailModel = contentImage.optJSONObject("thumbnailViewModel");
        }
        JSONObject image = thumbnailModel == null ? null : thumbnailModel.optJSONObject("image");
        JSONArray sources = image == null ? null : image.optJSONArray("sources");
        if (sources != null && sources.length() > 0) {
            JSONObject last = sources.optJSONObject(sources.length() - 1);
            if (last != null) playlist.thumbnail = absoluteUrl(last.optString("url", ""));
        }
        playlist.count = lockupBadgeCount(thumbnailModel);
        return playlist;
    }

    /** "186 videos" from the badge over a playlist card, as the number alone. */
    private static String lockupBadgeCount(JSONObject thumbnailModel) {
        JSONArray overlays = thumbnailModel == null ? null : thumbnailModel.optJSONArray("overlays");
        if (overlays == null) return "";
        for (int i = 0; i < overlays.length(); i++) {
            JSONObject overlay = overlays.optJSONObject(i);
            JSONObject badgeModel = overlay == null
                    ? null : overlay.optJSONObject("thumbnailOverlayBadgeViewModel");
            JSONArray badges = badgeModel == null ? null : badgeModel.optJSONArray("thumbnailBadges");
            if (badges == null) continue;
            for (int j = 0; j < badges.length(); j++) {
                JSONObject badge = badges.optJSONObject(j);
                JSONObject view = badge == null ? null : badge.optJSONObject("thumbnailBadgeViewModel");
                String text = view == null ? "" : view.optString("text", "");
                if (text.toLowerCase(Locale.US).contains("video")) {
                    String count = numericCount(text);
                    if (!count.isEmpty() && !"0".equals(count)) return count;
                }
            }
        }
        return "";
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static int parseStartIndex(String value) {
        try {
            int start = Integer.parseInt(value.trim());
            return start < 1 ? 1 : Math.min(start, 1000);
        } catch (Exception ignored) {
            return 1;
        }
    }

    private String relatedFeed(String videoId, NanoHTTPD.IHTTPSession session,
                               Config config, Context context) throws Exception {
        JSONObject payload = InnertubeEndpoint.context(config)
                .put("videoId", videoId)
                .put("autonavState", "STATE_OFF")
                .put("captionsRequested", false)
                .put("contentCheckOk", true)
                .put("playbackContext", new JSONObject()
                        .put("vis", 0)
                        .put("lactMilliseconds", "1"))
                .put("racyCheckOk", true);
        JSONObject client = payload.getJSONObject("context").getJSONObject("client");
        client.put("clientScreen", "WATCH")
                .put("originalUrl", "https://www.youtube.com/watch?v=" + videoId);
        JSONObject response = post("next", payload, config);
        List<Video> candidates = collectVideos(response, 50);
        List<Video> videos = new ArrayList<Video>();
        for (Video candidate : candidates) {
            if (!videoId.equals(candidate.id)) videos.add(candidate);
        }
        if (videos.size() > 12) videos = new ArrayList<Video>(videos.subList(0, 12));
        enrichVideos(videos, config, context);
        String baseUrl = "http://" + requestHost(session);
        return buildFeed(videos, "Related videos",
            baseUrl + "/feeds/api/videos/" + videoId + "/related", baseUrl);
    }

    /** What the watch page shows: the video, its channel and the related videos. */
    static final class WatchPage {
        final Video video = new Video();
        String ownerAvatar = "";
        String subscribers = "";
        /** YouTube's own date label, for example "Oct 3, 2024". */
        String dateText = "";
        /** The signed-in account's rating of the video: LIKE, DISLIKE or INDIFFERENT ("" signed out). */
        String likeStatus = "";
        boolean metadataReady;
        final List<Video> related = new ArrayList<Video>();
    }

    private static final java.util.Map<String, String[]> COMMENT_CREATORS =
            new java.util.LinkedHashMap<String, String[]>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, String[]> eldest) {
                    return size() > MemoryBudget.entries(32);
                }
            };

    static void completeCommentCreatorAvatars(String videoId, List<Comment> comments) {
        String[] creator;
        synchronized (COMMENT_CREATORS) {
            creator = COMMENT_CREATORS.get(videoId);
        }
        if (creator == null) return;
        for (Comment comment : comments) {
            if (comment.creatorHearted && comment.creatorThumbnail.isEmpty()) {
                comment.creatorThumbnail = creator[0];
            }
            if (!creator[1].isEmpty() && !creator[1].startsWith("@")) {
                comment.pinnedText = replacePinnedHandle(comment.pinnedText, creator[1]);
            }
        }
    }

    static String pinnedHandle(String text) {
        java.util.regex.Matcher match = java.util.regex.Pattern.compile(
                "@[\\p{L}\\p{M}\\p{N}](?:[\\p{L}\\p{M}\\p{N}_.-]*[\\p{L}\\p{M}\\p{N}])?")
                .matcher(text);
        return match.find() ? match.group() : "";
    }

    static String replacePinnedHandle(String text, String name) {
        String handle = pinnedHandle(text);
        if (handle.isEmpty() || name == null || name.isEmpty() || name.startsWith("@")) return text;
        int start = text.indexOf(handle);
        return text.substring(0, start) + name + text.substring(start + handle.length());
    }

    /**
     * Loads the watch page of a video: /next gives the channel (with its avatar) and the related
     * videos, while the description, exact counts and likes come from the cached metadata
     * lookups, which run in parallel.
     */
    static WatchPage watchPage(String videoId, int relatedLimit, Config config, Context context)
            throws Exception {
        WatchPage page = new WatchPage();
        page.video.id = videoId;
        Future<Runnable> metadata = ENRICH_POOL.submit(new MetadataTask(page.video, config, context));
        Future<Runnable> likes = config.getYouTubeApiKey().isEmpty()
                ? ENRICH_POOL.submit(new LikesTask(page.video, context, config.getBool("ryd_enabled", true))) : null;

        JSONObject response = post("next", watchNextPayload(videoId, config), config);

        JSONObject primary = firstObject(response, "videoPrimaryInfoRenderer");
        if (primary != null) {
            page.video.title = runs(primary.optJSONObject("title"));
            JSONObject viewCount = primary.optJSONObject("viewCount");
            JSONObject viewRenderer = viewCount == null
                    ? null : viewCount.optJSONObject("videoViewCountRenderer");
            if (viewRenderer != null) {
                String views = runs(viewRenderer.optJSONObject("viewCount"));
                if (!views.isEmpty()) page.video.views = numericCount(views);
            }
            page.dateText = runs(primary.optJSONObject("dateText"));
        }
        if (YouTubeAuth.signedIn()) page.likeStatus = findFirst(response, "likeStatus");
        JSONObject owner = firstObject(response, "videoOwnerRenderer");
        if (owner != null) {
            page.video.channel = runs(owner.optJSONObject("title"));
            page.video.channelId = findFirst(owner.optJSONObject("navigationEndpoint"), "browseId");
            page.ownerAvatar = absoluteUrl(thumbnail(owner));
            page.subscribers = runs(owner.optJSONObject("subscriberCountText"));
        }
        // The list next to the player, found once: walking the whole answer again for the
        // continuation token would cost as much as collecting the videos did.
        JSONObject secondary = firstObject(response, "secondaryResults");
        for (Video candidate : collectVideos(secondary != null ? secondary : response, relatedLimit + 1)) {
            if (!videoId.equals(candidate.id) && page.related.size() < relatedLimit) {
                page.related.add(candidate);
            }
        }
        // The same answer holds the token for the videos after them, so a later page costs one
        // request instead of two.
        rememberRelated(videoId, secondary, page.related);

        // Applied here, on the request thread; a lookup that is too slow keeps filling the cache.
        try {
            metadata.get(4, TimeUnit.SECONDS).run();
            page.metadataReady = true;
        } catch (Exception e) {
            android.util.Log.w("InnertubeEndpoint", "Watch metadata unavailable for " + videoId + ": " + e);
        }
        if (likes != null) {
            try {
                likes.get(2, TimeUnit.SECONDS).run();
            } catch (Exception e) {
                android.util.Log.w("InnertubeEndpoint", "Likes unavailable for " + videoId + ": " + e);
            }
        }
        if (page.video.thumbnail.isEmpty()) {
            page.video.thumbnail = "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg";
        }
        String creatorName = page.video.channel.equals(page.video.channelId) ? "" : page.video.channel;
        synchronized (COMMENT_CREATORS) {
            COMMENT_CREATORS.put(videoId, new String[]{page.ownerAvatar, creatorName});
        }
        return page;
    }

    private static JSONObject watchNextPayload(String videoId, Config config) throws Exception {
        JSONObject payload = InnertubeEndpoint.context(config)
                .put("videoId", videoId)
                .put("autonavState", "STATE_OFF")
                .put("captionsRequested", false)
                .put("contentCheckOk", true)
                .put("racyCheckOk", true);
        payload.getJSONObject("context").getJSONObject("client")
                .put("clientScreen", "WATCH")
                .put("originalUrl", "https://www.youtube.com/watch?v=" + videoId);
        return payload;
    }

    // ------------------------------------------------------------------ related videos, by page

    private static final long RELATED_MAX_AGE_MS = 15L * 60 * 1000;

    private static final class LoadedRelated {
        final List<Video> videos = new ArrayList<Video>();
        String continuation = "";
        long loadedAt;
    }

    private static final java.util.Map<String, LoadedRelated> RELATED =
            new java.util.LinkedHashMap<String, LoadedRelated>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, LoadedRelated> eldest) {
                    return size() > MemoryBudget.entries(16);
                }
            };

    static final class RelatedPage {
        List<Video> videos = new ArrayList<Video>();
        boolean hasMore;
    }

    private static LoadedRelated relatedEntry(String videoId) {
        synchronized (RELATED) {
            LoadedRelated loaded = RELATED.get(videoId);
            if (loaded == null || System.currentTimeMillis() - loaded.loadedAt > RELATED_MAX_AGE_MS) {
                loaded = new LoadedRelated();
                RELATED.put(videoId, loaded);
            }
            return loaded;
        }
    }

    /**
     * Keeps the related videos of a watch page, with YouTube's token for the ones after them.
     * The token is looked for in the list next to the player only, so the continuation of the
     * comments is not mistaken for it.
     */
    private static void rememberRelated(String videoId, JSONObject secondaryResults, List<Video> related) {
        if (secondaryResults == null) return;
        LoadedRelated loaded = relatedEntry(videoId);
        synchronized (loaded) {
            if (loaded.loadedAt != 0) return;
            for (Video video : related) loaded.videos.add(video.copy());
            loaded.continuation = PlaylistEndpoint.findContinuation(secondaryResults);
            loaded.loadedAt = System.currentTimeMillis();
        }
    }

    /**
     * Related videos {@code offset} and after, following YouTube's continuations when the page
     * reaches past what is loaded. Used for the endless list under a video.
     */
    static RelatedPage relatedPage(String videoId, int offset, int limit, Config config)
            throws Exception {
        LoadedRelated loaded = relatedEntry(videoId);
        RelatedPage page = new RelatedPage();
        synchronized (loaded) {
            if (loaded.loadedAt == 0) {
                JSONObject response = post("next", watchNextPayload(videoId, config), config);
                JSONObject secondary = firstObject(response, "secondaryResults");
                JSONObject list = secondary != null ? secondary : response;
                for (Video candidate : collectVideos(list, limit + offset + 1)) {
                    if (!videoId.equals(candidate.id)) loaded.videos.add(candidate);
                }
                loaded.continuation = PlaylistEndpoint.findContinuation(list);
                loaded.loadedAt = System.currentTimeMillis();
            }
            for (int request = 0; request < 5 && loaded.videos.size() < offset + limit
                    && !loaded.continuation.isEmpty(); request++) {
                JSONObject next = post("next", InnertubeEndpoint.context(config)
                        .put("continuation", loaded.continuation), config);
                int before = loaded.videos.size();
                for (Video candidate : collectVideos(next, offset + limit + 1)) {
                    if (!videoId.equals(candidate.id) && !containsVideo(loaded.videos, candidate.id)) {
                        loaded.videos.add(candidate);
                    }
                }
                loaded.continuation = PlaylistEndpoint.findContinuation(next);
                if (loaded.videos.size() == before) loaded.continuation = "";
            }
            int start = Math.min(offset, loaded.videos.size());
            int count = Math.min(limit, loaded.videos.size() - start);
            for (int i = start; i < start + count; i++) page.videos.add(loaded.videos.get(i).copy());
            page.hasMore = count > 0
                    && (!loaded.continuation.isEmpty() || loaded.videos.size() > start + count);
        }
        return page;
    }

    private static JSONObject firstObject(Object node, String key) {
        List<JSONObject> found = new ArrayList<JSONObject>(1);
        collectObjects(node, key, found, 1);
        return found.isEmpty() ? null : found.get(0);
    }

    /** Image URLs on YouTube pages are often protocol-relative ("//yt3.ggpht.com/..."). */
    static String absoluteUrl(String url) {
        if (url == null) return "";
        return url.startsWith("//") ? "https:" + url : url;
    }

    /** One comment as the feeds and the protobuf answers need it. */
    static final class Comment {
        String id = "";
        String videoId = "";
        String postId = "";
        String author = "";
        String authorId = "";
        String avatar = "";
        String text = "";
        /** The time as an Atom date, which the feeds print and the apps turn into "3 days ago". */
        String published = "";
        /** The like count as YouTube wrote it ("1.2K"), empty when none. */
        String likeCount = "";
        /** The number of replies as YouTube wrote it, empty when none. */
        String replyCount = "";
        /** The continuation for this comment's replies, as returned by YouTube. */
        String replyToken = "";
        /** youtube.com's performCommentActionEndpoint tokens of the comment's toolbar. */
        String likeAction = "";
        String unlikeAction = "";
        String dislikeAction = "";
        String undislikeAction = "";
        /** "LIKE", "DISLIKE" or "INDIFFERENT", for the signed-in account. */
        String voteStatus = "";
        /** The like count with the account's like in it ("likeCountLiked"). */
        String likeCountLiked = "";
        /** "Pinned by Creator" when the creator pinned the comment, else empty. */
        String pinnedText = "";
        boolean creatorHearted;
        boolean authorIsCreator;
        boolean authorVerified;
        String creatorThumbnail = "";
        String heartTooltip = "";

        Comment copy() {
            Comment result = new Comment();
            result.id = id;
            result.videoId = videoId;
            result.postId = postId;
            result.author = author;
            result.authorId = authorId;
            result.avatar = avatar;
            result.text = text;
            result.published = published;
            result.likeCount = likeCount;
            result.replyCount = replyCount;
            result.replyToken = replyToken;
            result.likeAction = likeAction;
            result.unlikeAction = unlikeAction;
            result.dislikeAction = dislikeAction;
            result.undislikeAction = undislikeAction;
            result.voteStatus = voteStatus;
            result.likeCountLiked = likeCountLiked;
            result.pinnedText = pinnedText;
            result.creatorHearted = creatorHearted;
            result.authorIsCreator = authorIsCreator;
            result.authorVerified = authorVerified;
            result.creatorThumbnail = creatorThumbnail;
            result.heartTooltip = heartTooltip;
            return result;
        }
    }

    /**
     * Adds the toolbar of each comment entity: today's answers keep the like/dislike tokens in
     * engagementToolbarSurfaceEntityPayload and the like state in
     * engagementToolbarStateEntityPayload, both found through the commentViewModel's keys.
     */
    private static void attachToolbars(JSONObject response, List<JSONObject> threads) {
        try {
            java.util.Map<String, JSONObject> entities = new java.util.HashMap<String, JSONObject>();
            JSONObject updates = response.optJSONObject("frameworkUpdates");
            JSONObject batch = updates == null ? null : updates.optJSONObject("entityBatchUpdate");
            JSONArray mutations = batch == null ? null : batch.optJSONArray("mutations");
            for (int i = 0; mutations != null && i < mutations.length(); i++) {
                JSONObject mutation = mutations.optJSONObject(i);
                JSONObject payload = mutation == null ? null : mutation.optJSONObject("payload");
                if (payload == null) continue;
                String key = mutation.optString("entityKey", "");
                if (!key.isEmpty()) entities.put(key, payload);
                JSONObject statePayload = payload.optJSONObject("engagementToolbarStateEntityPayload");
                if (statePayload != null) {
                    String payloadKey = statePayload.optString("key", "");
                    if (!payloadKey.isEmpty()) entities.put(payloadKey, payload);
                }
            }
            List<JSONObject> views = new ArrayList<JSONObject>();
            collectObjects(response, "commentViewModel", views, 500);
            java.util.Map<String, JSONObject> byId = new java.util.HashMap<String, JSONObject>();
            for (JSONObject view : views) {
                JSONObject model = view.optJSONObject("commentViewModel");
                if (model == null) model = view;
                String id = model.optString("commentId", "");
                if (!id.isEmpty()) byId.put(id, model);
            }
            List<JSONObject> commentThreads = new ArrayList<JSONObject>();
            collectObjects(response, "commentThreadRenderer", commentThreads, 500);
            java.util.Map<String, JSONObject> repliesById = new java.util.HashMap<String, JSONObject>();
            for (JSONObject commentThread : commentThreads) {
                JSONObject view = commentThread.optJSONObject("commentViewModel");
                JSONObject model = view == null ? null : view.optJSONObject("commentViewModel");
                if (model == null) model = view;
                String id = model == null ? "" : model.optString("commentId", "");
                JSONObject replies = commentThread.optJSONObject("replies");
                JSONObject replyRenderer = replies == null ? null : replies.optJSONObject("commentRepliesRenderer");
                if (!id.isEmpty() && replyRenderer != null) repliesById.put(id, replyRenderer);
            }
            for (JSONObject thread : threads) {
                JSONObject model = byId.get(thread.optString("commentId", ""));
                String surfaceKey = model == null ? "" : model.optString("toolbarSurfaceKey", "");
                JSONObject surface = entities.get(surfaceKey);
                surface = surface == null ? null : surface.optJSONObject("engagementToolbarSurfaceEntityPayload");
                if (surface != null) {
                    thread.put("likeAction", commandAction(surface, "likeCommand"));
                    thread.put("unlikeAction", commandAction(surface, "unlikeCommand"));
                    thread.put("dislikeAction", commandAction(surface, "dislikeCommand"));
                    thread.put("undislikeAction", commandAction(surface, "undislikeCommand"));
                }
                if (model != null && model.opt("pinnedText") instanceof String) {
                    thread.put("pinnedText", model.optString("pinnedText", ""));
                }
                if (thread.optString("replyCount", "").isEmpty()) {
                    JSONObject replies = repliesById.get(thread.optString("commentId", ""));
                    if (replies != null) {
                        String count = commentCountLabel(runs(replies.optJSONObject("moreText")));
                        JSONObject viewReplies = replies.optJSONObject("viewReplies");
                        JSONObject button = viewReplies == null ? null : viewReplies.optJSONObject("buttonRenderer");
                        if (count.isEmpty() && button != null) {
                            count = commentCountLabel(runs(button.optJSONObject("text")));
                        }
                        if (!count.isEmpty()) thread.put("replyCount", count);
                    }
                }
                String stateKey = model == null ? "" : model.optString("toolbarStateKey", "");
                JSONObject state = entities.get(stateKey);
                state = state == null ? null : state.optJSONObject("engagementToolbarStateEntityPayload");
                if (state == null) {
                    state = entities.get(thread.optString("toolbarStateKey", ""));
                    state = state == null ? null : state.optJSONObject("engagementToolbarStateEntityPayload");
                }
                if (state != null) {
                    String like = state.optString("likeState", "");
                    thread.put("voteStatus", like.endsWith("_LIKED") ? "LIKE"
                            : like.endsWith("_DISLIKED") ? "DISLIKE" : "INDIFFERENT");
                    String heart = state.optString("heartState", "");
                    if (!heart.isEmpty()) {
                        thread.put("creatorHearted", heart.endsWith("_HEARTED") && !heart.endsWith("UNHEARTED"));
                    }
                }
                // Signed-in responses can omit heartState; the toolbar's creator avatar then marks a heart.
                if (!thread.has("creatorHearted")
                        && (!thread.optString("creatorThumbnailUrl", "").isEmpty()
                        || !thread.optString("heartActiveTooltip", "").isEmpty()
                        || thread.optString("heartState", "").endsWith("_HEARTED"))) {
                    thread.put("creatorHearted", true);
                }
            }
        } catch (JSONException e) {
            android.util.Log.w("InnertubeEndpoint", "Could not attach comment toolbar state", e);
        }
    }

    private static String commandAction(JSONObject surface, String name) {
        JSONObject command = surface.optJSONObject(name);
        JSONObject inner = command == null ? null : command.optJSONObject("innertubeCommand");
        JSONObject endpoint = inner == null ? null : inner.optJSONObject("performCommentActionEndpoint");
        return endpoint == null ? "" : endpoint.optString("action", "");
    }

    private static JSONObject findLabel(JSONObject badge) {
        JSONObject inner = badge.optJSONObject("pinnedCommentBadgeRenderer");
        JSONObject label = inner == null ? null : inner.optJSONObject("label");
        return label;
    }

    private static boolean verifiedAuthorBadge(Object node) {
        if (node instanceof JSONArray) {
            JSONArray badges = (JSONArray) node;
            for (int i = 0; i < badges.length(); i++) {
                if (verifiedAuthorBadge(badges.opt(i))) return true;
            }
        } else if (node instanceof JSONObject) {
            JSONObject badge = (JSONObject) node;
            String style = badge.optString("style", "");
            String icon = badge.optString("iconType", "");
            if ("BADGE_STYLE_TYPE_VERIFIED".equals(style)
                    || "BADGE_STYLE_TYPE_VERIFIED_ARTIST".equals(style)
                    || "VERIFIED".equals(icon) || "OFFICIAL_ARTIST_BADGE".equals(icon)
                    || "CHECK_CIRCLE_THICK".equals(icon)) return true;
            java.util.Iterator<String> keys = badge.keys();
            while (keys.hasNext()) {
                if (verifiedAuthorBadge(badge.opt(keys.next()))) return true;
            }
        }
        return false;
    }

    /** The fields of one thread, whichever of the three shapes YouTube used for it. */
    private static Comment parseComment(JSONObject thread) {
        Comment comment = new Comment();
            JSONObject renderer = thread.optJSONObject("comment");
            if (renderer == null && thread.has("commentId")) renderer = thread;
            if (renderer == null) renderer = thread.optJSONObject("commentViewModel");
            if (renderer == null) return comment;
            JSONObject commentRenderer = renderer.optJSONObject("commentRenderer");
            if (commentRenderer != null) renderer = commentRenderer;
            JSONObject commentViewModel = renderer.optJSONObject("commentViewModel");
            if (commentViewModel != null) renderer = commentViewModel;
            JSONObject properties = renderer.optJSONObject("properties");
            String id = renderer.optString("commentId", "");
            if (id.isEmpty() && properties != null) id = properties.optString("commentId", "");
            JSONObject authorText = renderer.optJSONObject("authorText");
            if (authorText == null) authorText = renderer.optJSONObject("authorName");
            JSONObject authorData = renderer.optJSONObject("author");
            String author = runs(authorText);
            if (author.isEmpty() && authorData != null) author = authorData.optString("displayName", "");
            JSONObject contentText = renderer.optJSONObject("contentText");
            if (contentText == null) contentText = renderer.optJSONObject("content");
            String body = runs(contentText);
            if (body.isEmpty() && properties != null) {
                JSONObject propertyContent = properties.optJSONObject("content");
                body = propertyContent == null ? "" : propertyContent.optString("content", "");
            }
            JSONObject publishedText = renderer.optJSONObject("publishedTimeText");
            if (publishedText == null) publishedText = renderer.optJSONObject("publishedTime");
            JSONObject authorEndpoint = renderer.optJSONObject("authorEndpoint");
            JSONObject browseEndpoint = authorEndpoint == null ? null : authorEndpoint.optJSONObject("browseEndpoint");
            String authorId = browseEndpoint == null ? "" : browseEndpoint.optString("browseId", "");
            if (authorId.isEmpty() && authorData != null) authorId = authorData.optString("channelId", "");
            if (authorId.isEmpty() && authorData != null) authorId = findFirst(authorData, "browseId");
            String publishedAt = renderer.optString("publishedAt", "");
            if (publishedAt.isEmpty()) publishedAt = runs(publishedText);
            publishedAt = toAtomDate(publishedAt);
            if (id.isEmpty()) id = authorId;
        comment.id = id;
        comment.author = author;
        comment.authorId = authorId;
        comment.text = body;
        comment.published = publishedAt;
        comment.avatar = absoluteUrl(thumbnail(renderer));
        if (comment.avatar.isEmpty() && authorData != null) {
            // The entities of today's answers keep the picture as a plain link.
            String direct = authorData.optString("avatarThumbnailUrl", "");
            comment.avatar = direct.isEmpty() ? absoluteUrl(thumbnail(authorData)) : absoluteUrl(direct);
        }
        if (comment.avatar.isEmpty()) {
            comment.avatar = absoluteUrl(thumbnailUrl(renderer.optJSONObject("authorThumbnail")));
        }
        // Like and reply counts: from the normalized entity fields, or the classic renderer's own.
        comment.likeCount = renderer.optString("likeCount", "");
        if (comment.likeCount.isEmpty()) comment.likeCount = runs(renderer.optJSONObject("voteCount"));
        if (comment.likeCount.isEmpty()) {
            comment.likeCount = commentCountLabel(renderer.optString("likeCountA11y", ""));
        }
        comment.likeAction = renderer.optString("likeAction", "");
        comment.unlikeAction = renderer.optString("unlikeAction", "");
        comment.dislikeAction = renderer.optString("dislikeAction", "");
        comment.undislikeAction = renderer.optString("undislikeAction", "");
        comment.voteStatus = renderer.optString("voteStatus", "");
        comment.likeCountLiked = renderer.optString("likeCountLiked", "");
        comment.creatorHearted = renderer.optBoolean("creatorHearted", false);
        comment.authorIsCreator = renderer.optBoolean("authorIsChannelOwner", false)
                || (authorData != null && authorData.optBoolean("isCreator", false));
        comment.authorVerified = renderer.optBoolean("authorIsVerified", false)
                || (authorData != null && (authorData.optBoolean("isVerified", false)
                    || authorData.optBoolean("isVerifiedArtist", false)
                    || verifiedAuthorBadge(authorData.opt("badges"))))
                || verifiedAuthorBadge(renderer.opt("authorCommentBadge"))
                || verifiedAuthorBadge(renderer.opt("authorBadges"));
        comment.creatorThumbnail = absoluteUrl(renderer.optString("creatorThumbnailUrl", ""));
        comment.heartTooltip = renderer.optString("heartActiveTooltip", "");
        JSONObject buttons = renderer.optJSONObject("actionButtons");
        JSONObject actionRenderer = buttons == null ? null : buttons.optJSONObject("commentActionButtonsRenderer");
        JSONObject heart = actionRenderer == null ? null : actionRenderer.optJSONObject("creatorHeart");
        JSONObject heartRenderer = heart == null ? null : heart.optJSONObject("creatorHeartRenderer");
        if (heartRenderer != null) {
            comment.creatorHearted = heartRenderer.optBoolean("isHearted", false);
            comment.creatorThumbnail = absoluteUrl(thumbnailUrl(heartRenderer.optJSONObject("creatorThumbnail")));
            comment.heartTooltip = heartRenderer.optString("heartedTooltip", "");
        }
        comment.pinnedText = renderer.optString("pinnedText", "");
        if (comment.pinnedText.isEmpty()) {
            JSONObject badge = renderer.optJSONObject("pinnedCommentBadge");
            comment.pinnedText = badge == null ? findFirst(renderer, "pinnedText")
                    : runs(findLabel(badge));
        }
        comment.replyCount = renderer.optString("replyCount", "");
        if (comment.replyCount.isEmpty()) {
            JSONObject replies = thread.optJSONObject("replies");
            JSONObject repliesRenderer = replies == null ? null
                    : replies.optJSONObject("commentRepliesRenderer");
            if (repliesRenderer != null) {
                comment.replyCount = runs(repliesRenderer.optJSONObject("moreText"));
            }
        }
        return comment;
    }

    /** The comments of a video, for the protobuf API of the 2015-2017 apps. */
    private static final class LoadedComments {
        final List<Comment> comments = new ArrayList<Comment>();
        /** YouTube's token for the comments after the ones loaded; empty when there are none. */
        String continuation = "";
        boolean started;
        long loadedAt;
        volatile boolean disabled;
        /** youtube.com's short comment count ("2.4M"), from the first page's header. */
        volatile String count = "";
        volatile String createParams = "";
    }

    /** The short comment count of a video ("9 tys."), "" when its comments are not read yet. */
    static String commentsCount(String videoId) {
        return commentsEntry(videoId, false).count;
    }

    static boolean commentsDisabled(String videoId, boolean newest) {
        return commentsEntry(videoId, newest).disabled;
    }

    static String createCommentParams(String videoId) {
        return YouTubeAuth.signedIn() ? commentsEntry(videoId, false).createParams : "";
    }

    static void invalidateComments(String videoId) {
        synchronized (COMMENTS) {
            COMMENTS.remove(videoId);
            COMMENTS.remove(videoId + "_n");
            COMMENTS.remove(videoId + "_a");
            COMMENTS.remove(videoId + "_n_a");
        }
        synchronized (REPLIES) {
            REPLIES.clear();
        }
    }

    static void clearCommentMemory() {
        synchronized (COMMENTS) {
            COMMENTS.clear();
        }
        synchronized (REPLIES) {
            REPLIES.clear();
        }
        synchronized (REPLY_TOKENS) {
            REPLY_TOKENS.clear();
        }
    }

    private static String commentCountLabel(String text) {
        java.util.regex.Matcher number = java.util.regex.Pattern
                .compile("[0-9][0-9,.]*(?:\\s*[KMB])?", java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(text);
        return number.find() ? number.group().trim() : "";
    }

    private static boolean disabledCommentsResponse(JSONObject response) {
        List<JSONObject> messages = new ArrayList<JSONObject>();
        collectObjects(response, "messageRenderer", messages, 50);
        for (JSONObject message : messages) {
            String text = runs(message.optJSONObject("text")).trim().toLowerCase(Locale.US);
            if (text.startsWith("comments are turned off")
                    || text.startsWith("comments are disabled for this video")) return true;
        }
        return false;
    }

    private static final long COMMENTS_MAX_AGE_MS = 15L * 60 * 1000;
    private static final java.util.Map<String, LoadedComments> COMMENTS =
            new java.util.LinkedHashMap<String, LoadedComments>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, LoadedComments> eldest) {
                    return size() > MemoryBudget.entries(8);
                }
            };

    private static LoadedComments commentsEntry(String videoId, boolean newest) {
        synchronized (COMMENTS) {
            // The account's like state is in the answer, so signed-in and anonymous lists differ.
            String key = videoId + (newest ? "_n" : "") + (YouTubeAuth.signedIn() ? "_a" : "");
            LoadedComments loaded = COMMENTS.get(key);
            if (loaded == null || System.currentTimeMillis() - loaded.loadedAt > COMMENTS_MAX_AGE_MS) {
                loaded = new LoadedComments();
                COMMENTS.put(key, loaded);
            }
            return loaded;
        }
    }

    /** How many pages of comments one request may ask YouTube for before answering. */
    private static final int COMMENT_REQUESTS = 3;

    /**
     * The comments of a video, for the protobuf API of the 2015-2017 apps. What has been read is
     * kept with YouTube's token for the comments after it, so the next page of the endless list
     * is one request instead of reading every page from the first one again - which is what made
     * the phone stutter the moment the list reached the comments.
     */
    static List<Comment> comments(String videoId, int limit, Config config) throws Exception {
        return comments(videoId, limit, config, false);
    }

    /** With {@code newest} the comments come newest first, as youtube.com's "Newest" sorts them. */
    static List<Comment> comments(String videoId, int limit, Config config, boolean newest)
            throws Exception {
        return comments(videoId, limit, config, newest, false);
    }

    static List<Comment> comments(String videoId, int limit, Config config, boolean newest,
                                  boolean anonymousHearts)
            throws Exception {
        boolean signedIn = anonymousHearts && YouTubeAuth.signedIn();
        LoadedComments loaded = commentsEntry(videoId, newest);
        List<Comment> out = new ArrayList<Comment>();
        synchronized (loaded) {
            JSONObject requestContext = commentRequestContext(config, videoId).getJSONObject("context");
            for (int request = 0; request < COMMENT_REQUESTS && loaded.comments.size() < limit; request++) {
                if (loaded.started && loaded.continuation.isEmpty()) break;
                String token = loaded.started ? loaded.continuation
                        : initialCommentsContinuation(videoId, newest);
                JSONObject response = post("next", new JSONObject()
                        .put("context", requestContext).put("continuation", token), config);
                if (!loaded.started) loaded.disabled = disabledCommentsResponse(response);
                loaded.started = true;
                loaded.loadedAt = System.currentTimeMillis();
                int before = loaded.comments.size();
                if (loaded.count.isEmpty()) {
                    List<JSONObject> headers = new ArrayList<JSONObject>(1);
                    collectObjects(response, "commentsHeaderRenderer", headers, 1);
                    if (!headers.isEmpty()) {
                        JSONObject header = headers.get(0);
                        if (YouTubeAuth.signedIn()) {
                            loaded.createParams = findFirst(header.optJSONObject("createRenderer"),
                                    "createCommentParams");
                        }
                        String count = commentCountLabel(runs(header.optJSONObject("countText")));
                        if (count.isEmpty()) {
                            count = commentCountLabel(runs(header.optJSONObject("commentsCount")));
                        }
                        loaded.count = count;
                    }
                }
                addComments(response, loaded, limit + COMMENT_PAGE);
                if (!loaded.comments.isEmpty()) loaded.disabled = false;
                String next = findCommentsContinuation(response);
                // A page that brings nothing new, or points at itself, is the end of the list.
                loaded.continuation = next.equals(token) || loaded.comments.size() == before ? "" : next;
            }
            for (int i = 0; i < loaded.comments.size() && i < limit; i++) {
                Comment comment = loaded.comments.get(i).copy();
                comment.videoId = videoId;
                out.add(comment);
            }
        }
        if (signedIn && !out.isEmpty()) {
            try {
                YouTubeAuth.setAnonymous(true);
                mergeCreatorHearts(out, comments(videoId, limit, config, newest));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } catch (Exception e) {
                android.util.Log.w("InnertubeEndpoint", "Could not load anonymous creator hearts", e);
            } finally {
                YouTubeAuth.setAnonymous(false);
            }
        }
        completeCommentCreatorAvatars(videoId, out);
        return out;
    }

    private static void mergeCreatorHearts(List<Comment> signed, List<Comment> anonymous) {
        java.util.Map<String, Comment> hearts = new java.util.HashMap<String, Comment>();
        for (Comment comment : anonymous) {
            if (comment.creatorHearted && !comment.id.isEmpty()) hearts.put(comment.id, comment);
        }
        for (Comment comment : signed) {
            Comment heart = hearts.get(comment.id);
            if (heart == null) continue;
            comment.creatorHearted = true;
            if (comment.creatorThumbnail.isEmpty()) comment.creatorThumbnail = heart.creatorThumbnail;
            if (comment.heartTooltip.isEmpty()) comment.heartTooltip = heart.heartTooltip;
        }
    }

    /** Whether YouTube has more comments than the ones already read. */
    static boolean hasMoreComments(String videoId, int shown, boolean newest) {
        LoadedComments loaded = commentsEntry(videoId, newest);
        synchronized (loaded) {
            return loaded.comments.size() > shown || !loaded.continuation.isEmpty();
        }
    }

    // ------------------------------------------------------------------ replies

    /** commentId -> youtube.com's token for the thread's replies (commentRepliesRenderer). */
    private static final java.util.Map<String, String> REPLY_TOKENS =
            new java.util.LinkedHashMap<String, String>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, String> eldest) {
                    return size() > 600;
                }
            };

    /** The replies read so far of one comment, with the token for the ones after them. */
    private static final class LoadedReplies {
        final List<Comment> replies = new ArrayList<Comment>();
        String continuation = "";
        boolean started;
        long loadedAt;
    }

    private static final java.util.Map<String, LoadedReplies> REPLIES =
            new java.util.LinkedHashMap<String, LoadedReplies>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, LoadedReplies> eldest) {
                    return size() > MemoryBudget.entries(16);
                }
            };

    /** Notes the replies token of every thread of a comments page. */
    private static void rememberReplyTokens(JSONObject response) {
        List<JSONObject> threads = new ArrayList<JSONObject>();
        collectObjects(response, "commentThreadRenderer", threads, 200);
        for (JSONObject thread : threads) {
            String id = findFirst(thread, "commentId");
            JSONObject replies = thread.optJSONObject("replies");
            JSONObject renderer = replies == null ? null : replies.optJSONObject("commentRepliesRenderer");
            if (id.isEmpty() || renderer == null) continue;
            String token = replyContinuation(renderer);
            if (!token.isEmpty()) {
                synchronized (REPLY_TOKENS) {
                    REPLY_TOKENS.put(replyCacheKey(id), token);
                }
            }
        }
    }

    /** The replies continuation, either in a continuation item or the view-replies button. */
    private static String replyContinuation(Object node) {
        List<JSONObject> items = new ArrayList<JSONObject>();
        collectObjects(node, "continuationItemRenderer", items, 4);
        for (JSONObject item : items) {
            JSONObject endpoint = item.optJSONObject("continuationEndpoint");
            JSONObject command = endpoint == null ? null : endpoint.optJSONObject("continuationCommand");
            if (command == null) {
                JSONObject button = item.optJSONObject("button");
                JSONObject renderer = button == null ? null : button.optJSONObject("buttonRenderer");
                JSONObject wrapper = renderer == null ? null : renderer.optJSONObject("command");
                command = wrapper == null ? null : wrapper.optJSONObject("continuationCommand");
            }
            String token = command == null ? "" : command.optString("token", "");
            if (!token.isEmpty()) return token;
        }
        List<JSONObject> buttons = new ArrayList<JSONObject>();
        collectObjects(node, "viewReplies", buttons, 4);
        for (JSONObject button : buttons) {
            List<JSONObject> commands = new ArrayList<JSONObject>();
            collectObjects(button, "continuationCommand", commands, 4);
            for (JSONObject command : commands) {
                String token = command.optString("token", "");
                if (!token.isEmpty()) return token;
            }
        }
        return "";
    }

    /** Whether the comment has replies this tweak can read (its comments page was read first). */
    static boolean hasReplies(String commentId) {
        synchronized (REPLY_TOKENS) {
            return REPLY_TOKENS.containsKey(replyCacheKey(commentId));
        }
    }

    private static String replyCacheKey(String commentId) {
        return commentId + (YouTubeAuth.signedIn() ? "_a" : "_anonymous");
    }

    /** Up to {@code limit} replies of a comment, oldest first, as youtube.com lists them. */
    static List<Comment> replies(String commentId, int limit, Config config) throws Exception {
        return replies(commentId, "", limit, config);
    }

    static List<Comment> replies(String commentId, String replyToken, int limit, Config config)
            throws Exception {
        return replies(commentId, replyToken, limit, config, false);
    }

    static List<Comment> replies(String commentId, String replyToken, int limit, Config config, boolean postReplies)
            throws Exception {
        String first;
        synchronized (REPLY_TOKENS) {
            first = REPLY_TOKENS.get(replyCacheKey(commentId));
            if ((first == null || first.isEmpty()) && !replyToken.isEmpty()) {
                first = replyToken;
                REPLY_TOKENS.put(replyCacheKey(commentId), first);
            }
        }
        List<Comment> out = new ArrayList<Comment>();
        if (first == null) return out;
        LoadedReplies loaded;
        synchronized (REPLIES) {
            loaded = REPLIES.get(replyCacheKey(commentId));
            if (loaded == null || System.currentTimeMillis() - loaded.loadedAt > COMMENTS_MAX_AGE_MS) {
                loaded = new LoadedReplies();
                REPLIES.put(replyCacheKey(commentId), loaded);
            }
        }
        synchronized (loaded) {
            for (int request = 0; request < COMMENT_REQUESTS && loaded.replies.size() < limit; request++) {
                if (loaded.started && loaded.continuation.isEmpty()) break;
                String token = loaded.started ? loaded.continuation : first;
                JSONObject response = post(postReplies ? "browse" : "next", new JSONObject()
                        .put("context", context(config).getJSONObject("context")).put("continuation", token), config);
                loaded.started = true;
                loaded.loadedAt = System.currentTimeMillis();
                int before = loaded.replies.size();
                List<JSONObject> threads = new ArrayList<JSONObject>();
                collectCommentEntities(response, threads, 200);
                if (threads.isEmpty()) collectObjects(response, "commentViewModel", threads, 200);
                attachToolbars(response, threads);
                for (JSONObject thread : threads) {
                    Comment reply = parseComment(thread);
                    if (reply.text.isEmpty() && reply.author.isEmpty()) continue;
                    boolean known = reply.id.equals(commentId);
                    for (Comment seen : loaded.replies) known |= !reply.id.isEmpty() && reply.id.equals(seen.id);
                    if (!known) loaded.replies.add(reply);
                }
                String next = replyContinuation(response);
                loaded.continuation = next.equals(token) || loaded.replies.size() == before ? "" : next;
            }
            for (int i = 0; i < loaded.replies.size() && i < limit; i++) out.add(loaded.replies.get(i));
            return out;
        }
    }

    /** Whether YouTube has more replies than {@code shown}. */
    static boolean hasMoreReplies(String commentId, int shown) {
        LoadedReplies loaded;
        synchronized (REPLIES) {
            loaded = REPLIES.get(replyCacheKey(commentId));
        }
        if (loaded == null) return hasReplies(commentId);
        synchronized (loaded) {
            return loaded.replies.size() > shown || !loaded.continuation.isEmpty();
        }
    }

    /** One page's worth of threads, in whichever of the three shapes YouTube answered with. */
    private static void addComments(JSONObject response, LoadedComments loaded, int limit)
            throws JSONException {
        rememberReplyTokens(response);
        List<JSONObject> threads = new ArrayList<JSONObject>();
        collectCommentEntities(response, threads, limit);
        attachToolbars(response, threads);
        if (threads.isEmpty()) collectObjects(response, "commentThreadRenderer", threads, limit);
        if (threads.isEmpty()) collectObjects(response, "commentViewModel", threads, limit);
        for (JSONObject thread : threads) {
            Comment comment = parseComment(thread);
            if (comment.text.isEmpty() && comment.author.isEmpty()) continue;
            synchronized (REPLY_TOKENS) {
                String token = REPLY_TOKENS.get(replyCacheKey(comment.id));
                if (token != null) comment.replyToken = token;
            }
            boolean known = false;
            for (Comment seen : loaded.comments) {
                if (!comment.id.isEmpty() && comment.id.equals(seen.id)) {
                    known = true;
                    break;
                }
            }
            if (!known) loaded.comments.add(comment);
        }
    }

    /** Comments YouTube answers with on one page. */
    private static final int COMMENT_PAGE = 20;

    /**
     * The GData comments feed, a page at a time (start-index, max-results) with a "next" link
     * while YouTube has more: the apps load the next page when the list is scrolled to its end.
     * The pages come from the same kept list as the protobuf apps' endless comments, so a page
     * is one request to YouTube, not every page from the first one again.
     */
    private String commentsFeed(String videoId, NanoHTTPD.IHTTPSession session,
                                Config config, Context context) throws Exception {
        int start = parseStartIndex(session.getParms().get("start-index"));
        int max = 25;
        try {
            max = Math.max(1, Math.min(50, Integer.parseInt(session.getParms().get("max-results"))));
        } catch (Exception ignored) {
            // The default page.
        }
        List<Comment> all = comments(videoId, start - 1 + max, config, false);
        int from = Math.min(start - 1, all.size());
        List<Comment> comments = all.subList(from, Math.min(all.size(), from + max));
        boolean more = hasMoreComments(videoId, from + comments.size(), false);
        String host = requestHost(session);
        String baseUrl = "http://" + host;
        String videoUrl = baseUrl + "/feeds/api/videos/" + videoId;
        String timestamp = utcNow();
        String count = numericCount(commentsCount(videoId));
        long total = Math.max(from + comments.size() + (more ? 1 : 0), parseLong(count));
        StringBuilder xml = new StringBuilder("<?xml version='1.0' encoding='UTF-8'?>")
                .append("<feed xmlns='http://www.w3.org/2005/Atom'")
                .append(" xmlns:yt='http://gdata.youtube.com/schemas/2007'")
                .append(" xmlns:gd='http://schemas.google.com/g/2005'")
                .append(" xmlns:openSearch='http://a9.com/-/spec/opensearch/1.1/'>")
                .append("<id>").append(XmlUtil.escape(videoUrl)).append("/comments</id>")
                .append("<updated>").append(timestamp).append("</updated>")
                .append("<title type='text'>Comments on Video</title>")
                .append("<openSearch:totalResults>").append(total).append("</openSearch:totalResults>")
                .append("<openSearch:startIndex>").append(start).append("</openSearch:startIndex>")
                .append("<openSearch:itemsPerPage>").append(max).append("</openSearch:itemsPerPage>");
        if (more && !comments.isEmpty()) {
            xml.append("<link rel='next' type='application/atom+xml' href='")
                    .append(XmlUtil.escape(videoUrl + "/comments?start-index=" + (from + comments.size() + 1)
                            + "&max-results=" + max)).append("'/>");
        }
        for (Comment comment : comments) {
            String id = comment.id;
            String shownAuthor = comment.author.startsWith("@") ? comment.author : "@" + comment.author;
            xml.append("<entry><id>tag:youtube.com,2008:comment:")
                    .append(XmlUtil.escape(videoId)).append(":").append(XmlUtil.escape(id)).append("</id>")
                    .append("<published>").append(XmlUtil.escape(comment.published)).append("</published>")
                    .append("<updated>").append(XmlUtil.escape(comment.published)).append("</updated>")
                    .append("<title type='text'>Comment by ").append(XmlUtil.escape(shownAuthor)).append("</title>")
                    .append("<content type='text'>").append(XmlUtil.escape(comment.text)).append("</content>")
                    .append("<author><name>").append(XmlUtil.escape(shownAuthor)).append("</name>")
                    .append("<uri>").append(XmlUtil.escape(baseUrl)).append("/feeds/api/users/")
                    .append(XmlUtil.escape(comment.authorId)).append("</uri></author>")
                    .append("<yt:videoid>").append(XmlUtil.escape(videoId)).append("</yt:videoid></entry>");
        }
        return xml.append("</feed>").toString();
    }

    /**
     * The Atom date format, one per thread: SimpleDateFormat is not thread-safe, and making one
     * for every date of every feed entry was a measurable part of building a feed.
     */
    static final ThreadLocal<SimpleDateFormat> ATOM_DATE = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            return format;
        }
    };

    static String utcNow() {
        return ATOM_DATE.get().format(new java.util.Date());
    }

    private String suggestions(String query, Config config) throws Exception {
        JSONObject response = post("search", InnertubeEndpoint.context(config).put("query", query), config);
        List<Video> videos = collectVideos(response, 8);
        StringBuilder xml = new StringBuilder("<?xml version='1.0' encoding='UTF-8'?><toplevel><CompleteSuggestion>");
        for (Video video : videos) {
            xml.append("<suggestion data='").append(XmlUtil.escape(video.title)).append("'/>");
        }
        return xml.append("</CompleteSuggestion></toplevel>").toString();
    }

    private static JSONObject post(String endpoint, JSONObject payload, Config config)
            throws IOException, JSONException {
        return post(endpoint, payload, config, null, 10000, 15000);
    }

    private static JSONObject post(String endpoint, JSONObject payload, Config config, String userAgent)
            throws IOException, JSONException {
        return post(endpoint, payload, config, userAgent, 10000, 15000);
    }

    private static JSONObject post(String endpoint, JSONObject payload, Config config, String userAgent,
                                   int connectTimeout, int readTimeout)
            throws IOException, JSONException {
        return post(endpoint, payload, config, userAgent, connectTimeout, readTimeout, null);
    }

    private static JSONObject post(String endpoint, JSONObject payload, Config config, String userAgent,
                                   java.util.Map<String, String> extraHeaders)
            throws IOException, JSONException {
        return post(endpoint, payload, config, userAgent, 10000, 15000, extraHeaders);
    }

    private static JSONObject post(String endpoint, JSONObject payload, Config config, String userAgent,
                                   int connectTimeout, int readTimeout,
                                   java.util.Map<String, String> extraHeaders)
            throws IOException, JSONException {
        JSONObject requestContext = payload.optJSONObject("context");
        JSONObject client = requestContext == null ? null : requestContext.optJSONObject("client");
        String clientName = client == null ? "" : client.optString("clientName", "");
        String version = client == null ? "" : client.optString("clientVersion", "");
        if (version.isEmpty() && client != null) {
            version = YT2009_CLIENT_VERSION;
            client.put("clientVersion", version);
        }

        StringBuilder url = new StringBuilder(YOUTUBEI).append(endpoint).append("?alt=json&prettyPrint=false");
        String apiKey = config.getInnertubeApiKey();
        if (!apiKey.isEmpty()) url.append("&key=").append(URLEncoder.encode(apiKey, "UTF-8"));

        java.util.Map<String, String> headers = new java.util.HashMap<String, String>();
        headers.put("X-Goog-Api-Format-Version", "1");
        String clientId = clientId(clientName);
        if (!clientId.isEmpty()) headers.put("X-YouTube-Client-Name", clientId);
        if (!version.isEmpty()) headers.put("X-YouTube-Client-Version", version);
        String language = client == null ? "en" : client.optString("hl", "en");
        headers.put("Accept-Language", language + ",en;q=0.9");
        headers.put("X-YouTube-Bootstrap-Logged-In", "false");
        String visitorData = client == null ? "" : client.optString("visitorData", "");
        if (!visitorData.isEmpty()) headers.put("X-Goog-EOM-Visitor-Id", visitorData);
        String defaultReferer = "MWEB".equals(clientName)
                ? "https://m.youtube.com/" : "https://www.youtube.com/";
        headers.put("Referer", client == null
                ? defaultReferer : client.optString("originalUrl", defaultReferer));
        headers.put("Accept", "*/*");
        // A signed-in session (see YouTubeAuth) goes with the web clients, the ones a browser
        // signs in with; the app clients (ANDROID, IOS...) would need an OAuth token instead.
        // Not the player of a stream to play: a signed-in answer's links want a PO token
        // (403 without one), the anonymous one's 360p file plays as it is.
        if (YouTubeAuth.signedIn() && ("WEB".equals(clientName) || "MWEB".equals(clientName))
                && !"player".equals(endpoint)) {
            // The origin has to be the host the request goes to (www.youtube.com) for both;
            // m.youtube.com was refused with "Origin doesn't match Host for XD3".
            YouTubeAuth.sign(headers, "https://www.youtube.com");
        }
        if (extraHeaders != null) headers.putAll(extraHeaders);

        if (userAgent == null || userAgent.trim().isEmpty()) {
            userAgent = configuredUserAgent(config);
        }
        if ("Mozilla/5.0".equals(userAgent.trim())) {
            userAgent = "ANDROID".equals(clientName)
                    ? "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 "
                            + "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                    : DEFAULT_WEB_USER_AGENT;
        }

        String response = HttpClient.postJson(url.toString(), payload.toString(), userAgent, headers,
                connectTimeout, readTimeout);
        JSONObject result = new JSONObject(response);
        if (result.has("error")) {
            throw new IOException("YouTube Innertube " + endpoint + " returned an error: "
                    + result.opt("error"));
        }
        return result;
    }

    private static String configuredUserAgent(Config config) {
        String userAgent = config.getString("user_agent", DEFAULT_WEB_USER_AGENT);
        return userAgent.trim().isEmpty() || "Mozilla/5.0".equals(userAgent.trim())
                || userAgent.contains("Chrome/131.0.0.0")
                ? DEFAULT_WEB_USER_AGENT : userAgent;
    }

    private static String clientId(String clientName) {
        if ("WEB".equals(clientName)) return "1";
        if ("MWEB".equals(clientName)) return "2";
        if ("ANDROID".equals(clientName)) return "3";
        return "";
    }

    /**
     * A feed of the signed-in account (FEwhat_to_watch: its recommendations, FEsubscriptions: the
     * newest uploads of its channels); empty when not signed in or when YouTube gave nothing.
     */
    static List<Video> accountFeed(String browseId, int limit, Config config) {
        if (!YouTubeAuth.signedIn()) return new ArrayList<Video>();
        // Kept for two minutes: the next page of a feed, and the same feed asked by two screens
        // (the 4.x guide and its "On channels" list), need no second request.
        synchronized (ACCOUNT_FEEDS) {
            Object[] kept = ACCOUNT_FEEDS.get(browseId);
            if (kept != null && System.currentTimeMillis() - (Long) kept[1] < ACCOUNT_FEED_TTL
                    && ((Integer) kept[2] >= limit || ((List<?>) kept[0]).size() < (Integer) kept[2])) {
                return copies((List<Video>) kept[0], limit);
            }
        }
        try {
            JSONObject response = post("browse", context(config).put("browseId", browseId), config);
            List<Video> videos = collectVideos(response, Math.max(limit, 50));
            synchronized (ACCOUNT_FEEDS) {
                ACCOUNT_FEEDS.put(browseId, new Object[]{videos, System.currentTimeMillis(), Math.max(limit, 50)});
            }
            synchronized (FEED_CONTINUATIONS) {
                FEED_CONTINUATIONS.put(browseId, new Object[]{lastContinuation(response),
                        System.currentTimeMillis()});
            }
            return copies(videos, limit);
        } catch (Exception e) {
            android.util.Log.w("YouTubeAuth", "feed " + browseId + " failed: " + e);
            return new ArrayList<Video>();
        }
    }

    /** One page of an account feed and YouTube's token for the page after it ("" at the end). */
    static final class FeedPage {
        final List<Video> videos = new ArrayList<Video>();
        String next = "";
    }

    /**
     * The page of an account feed that YouTube's continuation token points at, so a feed can be
     * scrolled past its first page (the home feed of youtube.com goes on for hundreds of videos).
     */
    static FeedPage accountFeedPage(String continuation, Config config) {
        FeedPage page = new FeedPage();
        if (!YouTubeAuth.signedIn() || continuation == null || continuation.isEmpty()) return page;
        try {
            JSONObject response = post("browse", context(config).put("continuation", continuation), config);
            page.videos.addAll(collectVideos(response, 100));
            page.next = lastContinuation(response);
        } catch (Exception e) {
            android.util.Log.w("YouTubeAuth", "feed page failed: " + e);
        }
        return page;
    }

    /** YouTube's token for the next page of the account feed, read along with its first page. */
    static String accountFeedContinuation(String browseId, Config config) {
        if (!YouTubeAuth.signedIn()) return "";
        synchronized (FEED_CONTINUATIONS) {
            Object[] kept = FEED_CONTINUATIONS.get(browseId);
            if (kept != null && System.currentTimeMillis() - (Long) kept[1] < ACCOUNT_FEED_TTL) {
                return (String) kept[0];
            }
        }
        return "";
    }

    private static final java.util.Map<String, Object[]> FEED_CONTINUATIONS =
            new java.util.HashMap<String, Object[]>();

    /** The token of the last "load more" item in an answer, wherever it is nested. */
    static String lastContinuation(Object node) {
        String found = "";
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            JSONObject renderer = object.optJSONObject("continuationItemRenderer");
            if (renderer != null) {
                JSONObject endpoint = renderer.optJSONObject("continuationEndpoint");
                JSONObject command = endpoint == null ? null : endpoint.optJSONObject("continuationCommand");
                String token = command == null ? "" : command.optString("token", "");
                if (!token.isEmpty()) return token;
            }
            java.util.Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String token = lastContinuation(object.opt(keys.next()));
                if (!token.isEmpty()) found = token;
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                String token = lastContinuation(array.opt(i));
                if (!token.isEmpty()) found = token;
            }
        }
        return found;
    }

    static final class Notification {
        String id = "", message = "", time = "", avatar = "", thumbnail = "";
        String videoId = "", browseId = "", postParams = "", commentId = "";
        String key = "";
        boolean unread;
    }

    static List<Notification> notifications(Config config) throws Exception {
        List<Notification> notifications = new ArrayList<Notification>();
        if (!YouTubeAuth.signedIn()) return notifications;
        JSONObject response = post("notification/get_notification_menu", context(config)
                .put("notificationsMenuRequestType", "NOTIFICATIONS_MENU_REQUEST_TYPE_INBOX"), config);
        collectNotifications(response, notifications, new java.util.HashSet<String>());
        return notifications;
    }

    private static void collectNotifications(Object node, List<Notification> out, java.util.Set<String> seen) {
        if (out.size() >= 40) return;
        if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length() && out.size() < 40; i++)
                collectNotifications(array.opt(i), out, seen);
            return;
        }
        if (!(node instanceof JSONObject)) return;
        JSONObject object = (JSONObject) node;
        JSONObject renderer = object.optJSONObject("notificationRenderer");
        if (renderer != null) {
            Notification item = new Notification();
            item.id = renderer.optString("notificationId", "");
            item.unread = !renderer.optBoolean("read", false);
            item.message = text(renderer.optJSONObject("shortMessage"));
            item.time = text(renderer.optJSONObject("sentTimeText"));
            item.avatar = thumbnailUrl(renderer.optJSONObject("thumbnail"));
            item.thumbnail = thumbnailUrl(renderer.optJSONObject("videoThumbnail"));
            JSONObject endpoint = renderer.optJSONObject("navigationEndpoint");
            if (endpoint != null) {
                JSONObject wrapped = endpoint.optJSONObject("innertubeCommand");
                if (wrapped == null) wrapped = endpoint.optJSONObject("command");
                if (wrapped == null) wrapped = endpoint.optJSONObject("performOnceCommand");
                if (wrapped != null) endpoint = wrapped;
                JSONObject inbox = endpoint.optJSONObject("getCommentsFromInboxCommand");
                JSONObject watch = endpoint.optJSONObject("watchEndpoint");
                if (watch == null) watch = endpoint.optJSONObject("reelWatchEndpoint");
                if (watch != null) {
                    item.videoId = watch.optString("videoId", "");
                    item.commentId = watch.optString("linkedCommentId", "");
                }
                if (inbox != null) {
                    item.videoId = inbox.optString("videoId", item.videoId);
                    item.commentId = inbox.optString("linkedCommentId", item.commentId);
                    if (!isValidVideoId(item.videoId)) {
                        item.postParams = NotificationCommentPage.postParams(
                                inbox.optString("externalChannelId", ""), inbox.optString("postId", ""));
                    }
                }
                JSONObject browse = endpoint.optJSONObject("browseEndpoint");
                if (browse != null) item.browseId = browse.optString("browseId", "");
                if ("FEpost_detail".equals(item.browseId))
                    item.postParams = browse.optString("params", "");
                JSONObject metadata = endpoint.optJSONObject("commandMetadata");
                JSONObject web = metadata == null ? null : metadata.optJSONObject("webCommandMetadata");
                String url = web == null ? "" : web.optString("url", "");
                java.util.regex.Matcher comment = java.util.regex.Pattern
                        .compile("[?&]lc=([A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+)?)(?=[&#]|$)").matcher(url);
                if (item.commentId.isEmpty() && comment.find()) item.commentId = comment.group(1);
                if (!isValidVideoId(item.videoId)) {
                    java.util.regex.Matcher match = java.util.regex.Pattern
                            .compile("(?:[?&]v=|/shorts/)([A-Za-z0-9_-]{11})").matcher(url);
                    item.videoId = match.find() ? match.group(1) : "";
                }
                if (item.browseId.isEmpty()) {
                    java.util.regex.Matcher match = java.util.regex.Pattern
                            .compile("/channel/(UC[A-Za-z0-9_-]{22})").matcher(url);
                    if (match.find()) item.browseId = match.group(1);
                }
            }
            if (!item.browseId.matches("(UC[A-Za-z0-9_-]{22}|VL[A-Za-z0-9_-]+)")) item.browseId = "";
            String key = item.id.isEmpty() ? item.message + "|" + item.time : item.id;
            item.key = key;
            if (!item.message.isEmpty() && seen.add(key)) out.add(item);
            return;
        }
        java.util.Iterator<String> keys = object.keys();
        while (keys.hasNext() && out.size() < 40) collectNotifications(object.opt(keys.next()), out, seen);
    }

    static final class HighlightedComment {
        Comment comment;
        String title = "";
    }

    static final class NotificationPostComments {
        final List<Comment> comments = new ArrayList<Comment>();
        String continuation = "";
        String createParams = "";
        String count = "";
        final List<String[]> sorts = new ArrayList<String[]>();
    }

    static NotificationPostComments notificationPostComments(NotificationCommentPage page, String continuation,
                                                               Config config) throws Exception {
        if (!page.valid() || page.postParams.isEmpty()) throw new IOException("Invalid post comment page");
        return postComments(page.postParams, continuation, config);
    }

    static NotificationPostComments postComments(String postParams, String continuation, Config config)
            throws Exception {
        boolean newest = "vtp-post-newest".equals(continuation);
        String token = continuation.isEmpty() || newest || "vtp-post-top".equals(continuation)
                ? postCommentsContinuation(postParams, "", newest) : continuation;
        JSONObject response = post("browse", context(config).put("continuation", token), config);
        LoadedComments loaded = new LoadedComments();
        addComments(response, loaded, 200);
        NotificationPostComments result = new NotificationPostComments();
        result.comments.addAll(loaded.comments);
        JSONObject header = firstObject(response, "commentsHeaderRenderer");
        if (header != null) {
            result.count = commentCountLabel(runs(header.optJSONObject("countText")));
            if (result.count.isEmpty()) result.count = commentCountLabel(runs(header.optJSONObject("commentsCount")));
            List<JSONObject> choices = new ArrayList<JSONObject>();
            collectObjects(header, "sortFilterSubMenuRenderer", choices, 1);
            JSONArray items = choices.isEmpty() ? null : choices.get(0).optJSONArray("subMenuItems");
            for (int i = 0; items != null && i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                String sortToken = findFirst(item.optJSONObject("serviceEndpoint"), "token");
                if (!sortToken.isEmpty()) result.sorts.add(new String[]{item.optString("title", ""), sortToken,
                        item.optBoolean("selected", false) ? "1" : "0"});
            }
        }
        if (header != null && YouTubeAuth.signedIn()) {
            result.createParams = findFirst(header.optJSONObject("createRenderer"), "createCommentParams");
        }
        if (result.sorts.isEmpty()) {
            result.sorts.add(new String[]{"Top comments", "vtp-post-top", newest ? "0" : "1"});
            result.sorts.add(new String[]{"Newest first", "vtp-post-newest", newest ? "1" : "0"});
        }
        String next = findCommentsContinuation(response);
        if (!next.equals(token)) result.continuation = next;
        return result;
    }

    static HighlightedComment notificationComment(NotificationCommentPage page, Config config)
            throws Exception {
        if (!page.valid()) throw new IOException("Invalid notification comment");
        HighlightedComment result = new HighlightedComment();
        JSONObject response;
        if (!page.videoId.isEmpty()) {
            JSONObject requestContext = commentRequestContext(config, page.videoId).getJSONObject("context");
            JSONObject watch = null;
            try {
                watch = post("next", new JSONObject().put("context", requestContext)
                        .put("videoId", page.videoId).put("params", linkedVideoParams(page.commentId)), config);
            } catch (IOException e) {
                android.util.Log.w("InnertubeEndpoint", "Could not load linked comment watch page", e);
            }
            String continuation = "";
            if (watch != null) {
                JSONObject primary = firstObject(watch, "videoPrimaryInfoRenderer");
                if (primary != null) result.title = text(primary.optJSONObject("title"));
                result.comment = findHighlightedComment(watch, page.commentId, page.videoId);
                continuation = findCommentsContinuation(watch);
            }
            if (result.title.isEmpty()) {
                try {
                    JSONObject details = PlayerLookup.fetchUploadMetadata(page.videoId, config, null)
                            .optJSONObject("videoDetails");
                    if (details != null) result.title = details.optString("title", "");
                } catch (Exception e) {
                    android.util.Log.w("InnertubeEndpoint", "Could not load comment video title", e);
                }
            }
            if (result.comment == null && !continuation.isEmpty()) {
                response = post("next", new JSONObject().put("context", requestContext)
                        .put("continuation", continuation), config);
                result.comment = findHighlightedComment(response, page.commentId, page.videoId);
            }
            if (result.comment == null) {
                response = post("next", new JSONObject().put("context", requestContext)
                        .put("continuation", initialCommentsContinuation(page.videoId, false, page.commentId)), config);
                result.comment = findHighlightedComment(response, page.commentId, page.videoId);
            }
        } else {
            response = post("browse", context(config).put("browseId", "FEpost_detail")
                    .put("params", page.postParams), config);
            JSONObject post = firstObject(response, "backstagePostRenderer");
            if (post != null) result.title = text(post.optJSONObject("contentText"));
            result.comment = findHighlightedComment(response, page.commentId, "");
        }
        if (result.comment == null && !page.postParams.isEmpty()) {
            String continuation = highlightedPostContinuation(page.postParams, page.commentId);
            response = post("browse", context(config).put("continuation", continuation), config);
            result.comment = findHighlightedComment(response, page.commentId, "");
        }
        if (result.comment == null) throw new IOException("Highlighted comment was not returned by YouTube");
        return result;
    }

    private static String linkedVideoParams(String commentId) {
        com.viitube.proxy.proto.ProtoWriter options = new com.viitube.proxy.proto.ProtoWriter();
        options.writeInt32(24, 0);
        com.viitube.proxy.proto.ProtoWriter params = new com.viitube.proxy.proto.ProtoWriter();
        params.writeString(15, commentId);
        params.writeBytes(36, options.toByteArray());
        return Base64.encodeToString(params.toByteArray(), Base64.URL_SAFE | Base64.NO_WRAP);
    }

    private static Comment findHighlightedComment(JSONObject response, String commentId, String videoId)
            throws JSONException {
        LoadedComments loaded = new LoadedComments();
        addComments(response, loaded, 200);
        for (Comment comment : loaded.comments) {
            if (commentId.equals(comment.id)) {
                comment.videoId = videoId;
                return comment;
            }
        }
        List<JSONObject> renderers = new ArrayList<JSONObject>();
        collectObjects(response, "commentRenderer", renderers, 200);
        collectObjects(response, "commentViewModel", renderers, 200);
        attachToolbars(response, renderers);
        for (JSONObject renderer : renderers) {
            Comment comment = parseComment(renderer);
            if (commentId.equals(comment.id) && (!comment.text.isEmpty() || !comment.author.isEmpty())) {
                comment.videoId = videoId;
                return comment;
            }
        }
        return null;
    }

    private static String highlightedPostContinuation(String params, String commentId) throws IOException {
        return postCommentsContinuation(params, commentId, false);
    }

    private static String postCommentsContinuation(String params, String commentId, boolean newest) throws IOException {
        String[] target = NotificationCommentPage.postContext(params);
        String channel = target[0], post = target[1];
        ByteArrayOutputStream options = new ByteArrayOutputStream();
        writeProtoVarintField(options, 6, newest ? 1 : 0);
        writeProtoVarintField(options, 15, 2);
        if (!commentId.isEmpty()) writeProtoString(options, 16, commentId);
        writeProtoVarintField(options, 25, 0);
        writeProtoString(options, 29, post);
        writeProtoString(options, 30, channel);
        ByteArrayOutputStream section = new ByteArrayOutputStream();
        writeProtoMessage(section, 4, options.toByteArray());
        writeProtoVarintField(section, 7, 0);
        writeProtoString(section, 8, "comments-section");
        ByteArrayOutputStream postParams = new ByteArrayOutputStream();
        writeProtoString(postParams, 2, "posts");
        writeProtoMessage(postParams, 53, section.toByteArray());
        return browseContinuation("FEcomment_post_detail_page_web_top_level",
                Base64.encodeToString(postParams.toByteArray(), Base64.URL_SAFE | Base64.NO_WRAP));
    }

    private static final long ACCOUNT_FEED_TTL = 2L * 60 * 1000;
    /** browseId -> {videos, time, limit asked}. */
    private static final java.util.Map<String, Object[]> ACCOUNT_FEEDS = new java.util.HashMap<String, Object[]>();

    private static List<Video> copies(List<Video> videos, int limit) {
        List<Video> out = new ArrayList<Video>(Math.min(limit, videos.size()));
        for (int i = 0; i < videos.size() && i < limit; i++) out.add(videos.get(i).copy());
        return out;
    }

    /**
     * The channels the signed-in account subscribes to, as youtube.com's guide lists them (every
     * guideEntryRenderer that opens a UC... channel): {id, name, avatar}, guide order.
     */
    static List<String[]> subscribedChannels(Config config) {
        List<String[]> channels = new ArrayList<String[]>();
        if (!YouTubeAuth.signedIn()) return channels;
        List<String[]> cached = subscribedCache;
        if (cached != null && System.currentTimeMillis() - subscribedAt < ACCOUNT_LISTS_TTL) {
            return new ArrayList<String[]>(cached);
        }
        try {
            JSONObject guide = post("guide", context(config), config);
            // Only the Subscriptions section: the guide also links the account's own channel
            // ("Your channel") and YouTube's channels under Explore (Music, Live, Gaming...).
            List<JSONObject> sections = new ArrayList<JSONObject>();
            collectKey(guide, "guideSubscriptionsSectionRenderer", sections);
            java.util.Set<String> seen = new java.util.HashSet<String>();
            seen.add(YouTubeAuth.ownChannel());
            if (sections.isEmpty()) {
                collectGuideChannels(guide, channels, seen);
            } else {
                for (JSONObject section : sections) collectGuideChannels(section, channels, seen);
            }
            AccountActions.setSubscriptions(channels);
            if (!channels.isEmpty()) {
                subscribedCache = new ArrayList<String[]>(channels);
                subscribedAt = System.currentTimeMillis();
            }
        } catch (Exception e) {
            android.util.Log.w("YouTubeAuth", "subscribed channels failed: " + e);
        }
        return channels;
    }

    /**
     * The account's channel list and playlists are kept for a few minutes: the Subscriptions
     * feed, the channel pages and the Library each asked youtube.com for them again. Subscribing,
     * unsubscribing and changing a playlist drop them (forgetAccountLists).
     */
    private static final long ACCOUNT_LISTS_TTL = 5L * 60 * 1000;
    private static volatile List<String[]> subscribedCache;
    private static volatile long subscribedAt;
    private static volatile List<String[]> playlistsCache;
    private static volatile long playlistsAt;

    static void forgetAccountLists() {
        subscribedCache = null;
        playlistsCache = null;
        synchronized (ACCOUNT_FEEDS) {
            ACCOUNT_FEEDS.clear();
        }
    }

    private static final java.util.regex.Pattern LOCKUP_VIDEO_COUNT =
            // "12 videos", "12 filmów": the count badge of the thumbnail, in any language.
            java.util.regex.Pattern.compile("\"text\":\"(\\d[\\d,.\\s\u00a0]*)\\s*[^\"\\d:]+\"");
    private static final java.util.regex.Pattern LOCKUP_THUMBNAIL =
            java.util.regex.Pattern.compile("\"url\":\"(https:[^\"]+)\"");

    private static void collectGuideChannels(Object node, List<String[]> out, java.util.Set<String> seen) {
        if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) collectGuideChannels(array.opt(i), out, seen);
            return;
        }
        if (!(node instanceof JSONObject)) return;
        JSONObject object = (JSONObject) node;
        JSONObject entry = object.optJSONObject("guideEntryRenderer");
        if (entry != null) {
            String id = entry.optJSONObject("navigationEndpoint") == null ? ""
                    : entry.optJSONObject("navigationEndpoint").optJSONObject("browseEndpoint") == null ? ""
                    : entry.optJSONObject("navigationEndpoint").optJSONObject("browseEndpoint").optString("browseId", "");
            if (id.startsWith("UC") && seen.add(id)) {
                String name = entry.optJSONObject("formattedTitle") != null
                        ? entry.optJSONObject("formattedTitle").optString("simpleText", "") : "";
                if (name.isEmpty()) name = entry.optString("title", "");
                String avatar = "";
                JSONObject thumbnail = entry.optJSONObject("thumbnail");
                JSONArray thumbs = thumbnail == null ? null : thumbnail.optJSONArray("thumbnails");
                if (thumbs != null && thumbs.length() > 0) {
                    avatar = thumbs.optJSONObject(thumbs.length() - 1).optString("url", "");
                    if (avatar.startsWith("//")) avatar = "https:" + avatar;
                }
                out.add(new String[]{id, name, avatar,
                        entry.optBoolean("hasNewContent", false) ? "1" : "0"});
            }
        }
        java.util.Iterator<String> keys = object.keys();
        while (keys.hasNext()) collectGuideChannels(object.opt(keys.next()), out, seen);
    }

    /**
     * The signed-in account's playlists as youtube.com's Playlists page lists them
     * (FEplaylist_aggregation, lockupViewModel entries): {id, title, video count, thumbnail}, with
     * Watch later and Liked videos first.
     */
    static List<String[]> accountPlaylists(Config config) {
        List<String[]> playlists = new ArrayList<String[]>();
        if (!YouTubeAuth.signedIn()) return playlists;
        List<String[]> cached = playlistsCache;
        if (cached != null && System.currentTimeMillis() - playlistsAt < ACCOUNT_LISTS_TTL) {
            return new ArrayList<String[]>(cached);
        }
        try {
            JSONObject page = post("browse", context(config).put("browseId", "FEplaylist_aggregation"), config);
            List<JSONObject> lockups = new ArrayList<JSONObject>();
            collectKey(page, "lockupViewModel", lockups);
            for (JSONObject lockup : lockups) {
                String id = lockup.optString("contentId", "");
                if (id.isEmpty() || !"LOCKUP_CONTENT_TYPE_PLAYLIST".equals(lockup.optString("contentType"))) continue;
                JSONObject metadata = lockup.optJSONObject("metadata");
                JSONObject lockupMetadata = metadata == null ? null : metadata.optJSONObject("lockupMetadataViewModel");
                JSONObject title = lockupMetadata == null ? null : lockupMetadata.optJSONObject("title");
                String image = String.valueOf(lockup.optJSONObject("contentImage"));
                java.util.regex.Matcher count = LOCKUP_VIDEO_COUNT.matcher(image);
                java.util.regex.Matcher thumb = LOCKUP_THUMBNAIL.matcher(image);
                String[] entry = {id, title == null ? id : title.optString("content", id),
                        count.find() ? count.group(1).replaceAll("[^0-9]", "") : "",
                        thumb.find() ? thumb.group(1).replace("\\/", "/") : ""};
                if (id.equals("WL") || id.equals("LL")) {
                    playlists.add(id.equals("WL") ? 0 : Math.min(1, playlists.size()), entry);
                } else {
                    playlists.add(entry);
                }
            }
            if (!playlists.isEmpty()) {
                playlistsCache = new ArrayList<String[]>(playlists);
                playlistsAt = System.currentTimeMillis();
            }
        } catch (Exception e) {
            android.util.Log.w("YouTubeAuth", "playlists failed: " + e);
        }
        return playlists;
    }

    private static void collectKey(Object node, String key, List<JSONObject> out) {
        if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) collectKey(array.opt(i), key, out);
        } else if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            JSONObject found = object.optJSONObject(key);
            if (found != null) out.add(found);
            java.util.Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String name = keys.next();
                if (!name.equals(key)) collectKey(object.opt(name), key, out);
            }
        }
    }

    static JSONObject request(String endpoint, JSONObject payload, Config config) throws Exception {
        return post(endpoint, payload, config);
    }

    static JSONObject request(String endpoint, JSONObject payload, Config config, String userAgent)
            throws Exception {
        return post(endpoint, payload, config, userAgent);
    }

    static JSONObject request(String endpoint, JSONObject payload, Config config, String userAgent,
                              java.util.Map<String, String> headers) throws Exception {
        return post(endpoint, payload, config, userAgent, headers);
    }

    static JSONObject requestFast(String endpoint, JSONObject payload, Config config) throws Exception {
        return post(endpoint, payload, config, null, 1200, 2500);
    }

    static String browseContinuation(String browseId, String params) throws IOException {
        ByteArrayOutputStream browseNavigation = new ByteArrayOutputStream();
        writeProtoString(browseNavigation, 2, browseId);
        writeProtoString(browseNavigation, 3, params);

        ByteArrayOutputStream continuation = new ByteArrayOutputStream();
        writeProtoMessage(continuation, 80226972, browseNavigation.toByteArray());
        String base64 = Base64.encodeToString(continuation.toByteArray(), Base64.NO_WRAP);
        return URLEncoder.encode(base64, "UTF-8");
    }

    private static JSONObject commentRequestContext(Config config, String videoId) throws JSONException {
        JSONObject requestContext = InnertubeEndpoint.context(config);
        JSONObject client = requestContext.getJSONObject("context").getJSONObject("client")
                .put("clientScreen", "WATCH")
                .put("originalUrl", "https://www.youtube.com/watch?v=" + videoId)
                // English, so "3 days ago" can be turned into a date (toAtomDate); in other
                // languages every comment ended up dated now.
                .put("hl", "en");
        return requestContext;
    }

    private static String initialCommentsContinuation(String videoId, boolean newest) throws IOException {
        return initialCommentsContinuation(videoId, newest, "");
    }

    private static String initialCommentsContinuation(String videoId, boolean newest, String commentId)
            throws IOException {
        ByteArrayOutputStream commentsRequest = new ByteArrayOutputStream();

        ByteArrayOutputStream videoMessage = new ByteArrayOutputStream();
        writeProtoString(videoMessage, 2, videoId);
        writeProtoMessage(commentsRequest, 2, videoMessage.toByteArray());
        writeProtoVarintField(commentsRequest, 3, 6);

        ByteArrayOutputStream commentsData = new ByteArrayOutputStream();
        writeProtoString(commentsData, 4, videoId);
        // Field 6 is the order: 0 top comments, 1 newest first.
        if (newest) writeProtoVarintField(commentsData, 6, 1);
        writeProtoVarintField(commentsData, 15, 2);
        if (!commentId.isEmpty()) writeProtoString(commentsData, 16, commentId);

        ByteArrayOutputStream commentsSection = new ByteArrayOutputStream();
        writeProtoMessage(commentsSection, 4, commentsData.toByteArray());
        writeProtoString(commentsSection, 8, "comments-section");
        writeProtoMessage(commentsRequest, 6, commentsSection.toByteArray());

        String base64 = Base64.encodeToString(commentsRequest.toByteArray(), Base64.NO_WRAP);
        return URLEncoder.encode(base64, "UTF-8");
    }

    private static void writeProtoString(ByteArrayOutputStream output, int field, String value)
            throws IOException {
        writeProtoMessage(output, field, value.getBytes("UTF-8"));
    }

    private static void writeProtoMessage(ByteArrayOutputStream output, int field, byte[] value)
            throws IOException {
        writeProtoVarint(output, ((long) field << 3) | 2);
        writeProtoVarint(output, value.length);
        output.write(value);
    }

    private static void writeProtoVarintField(ByteArrayOutputStream output, int field, long value)
            throws IOException {
        writeProtoVarint(output, (long) field << 3);
        writeProtoVarint(output, value);
    }

    private static void writeProtoVarint(ByteArrayOutputStream output, long value) throws IOException {
        while ((value & ~0x7fL) != 0) {
            output.write((int) ((value & 0x7f) | 0x80));
            value >>>= 7;
        }
        output.write((int) value);
    }

    private static String findCommentsContinuation(JSONObject response) {
        JSONArray endpoints = response.optJSONArray("onResponseReceivedEndpoints");
        if (endpoints != null) {
            for (int i = 0; i < endpoints.length(); i++) {
                JSONObject endpoint = endpoints.optJSONObject(i);
                if (endpoint == null) continue;
                JSONObject command = endpoint.optJSONObject("reloadContinuationItemsCommand");
                if (command == null) command = endpoint.optJSONObject("appendContinuationItemsAction");
                JSONArray items = command == null ? null : command.optJSONArray("continuationItems");
                String token = continuationFromItems(items);
                if (!token.isEmpty()) return token;
            }
        }
        return findCommentContinuation(response, "");
    }

    private static String continuationFromItems(JSONArray items) {
        if (items == null) return "";
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            JSONObject renderer = item == null ? null : item.optJSONObject("continuationItemRenderer");
            JSONObject endpoint = renderer == null ? null : renderer.optJSONObject("continuationEndpoint");
            JSONObject command = endpoint == null ? null : endpoint.optJSONObject("continuationCommand");
            if (command != null) {
                String token = command.optString("token", "");
                if (!token.isEmpty()) return token;
            }
        }
        return "";
    }

    /** Time a feed request waits for extra metadata before it is answered. */
    private static final long ENRICH_BUDGET_MS = 2000;
    /**
     * Shared pool for metadata lookups. Lookups that miss the budget keep running here and fill
     * the caches, so the next request for the same videos is answered with full data at once
     * (the same idea as yt2009's video cache).
     */
    private static final ExecutorService ENRICH_POOL =
            MemoryBudget.pool("metadata", 10, Thread.NORM_PRIORITY - 1, 128);

    /**
     * Fills in metadata within {@link #ENRICH_BUDGET_MS}.
     *
     * @return true when every lookup finished in time, so the finished feed may be cached
     */
    static boolean enrichVideos(List<Video> videos, Config config, Context context) {
        if (videos.isEmpty()) return true;

        String apiKey = config.getYouTubeApiKey();
        if (!apiKey.isEmpty()) enrichVideosFromDataApi(videos, config, apiKey);
        boolean fetchFullMetadata = apiKey.isEmpty();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ENRICH_BUDGET_MS);

        // Each task returns the change to apply; changes are applied on this thread only.
        CompletionService<Runnable> completion = new ExecutorCompletionService<Runnable>(ENRICH_POOL);
        List<Future<Runnable>> futures = new ArrayList<Future<Runnable>>();
        int submitted = 0;
        for (Video video : videos) {
            if (!isValidVideoId(video.id)) continue;
            if (fetchFullMetadata || video.description.isEmpty()
                    || "0".equals(numericCount(video.views)) || video.channel.isEmpty()) {
                futures.add(completion.submit(new MetadataTask(video, config, context)));
                submitted++;
            }
            boolean ryd = config.getBool("ryd_enabled", true);
            if (fetchFullMetadata || ryd) {
                // With a Data API key the likes are YouTube's own; Return YouTube Dislike then
                // only adds the dislikes.
                futures.add(completion.submit(new LikesTask(video, context, ryd, fetchFullMetadata)));
                submitted++;
            }
        }

        int completed = 0;
        try {
            for (; completed < submitted; completed++) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) break;
                Future<Runnable> future = completion.poll(remaining, TimeUnit.NANOSECONDS);
                if (future == null) break;
                try {
                    future.get().run();
                } catch (ExecutionException e) {
                    android.util.Log.w("InnertubeEndpoint", "Could not load video metadata: "
                            + e.getCause());
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        // Lookups already running finish in the background and fill the caches; queued ones are
        // dropped so they do not hold up the next page or feed.
        for (Future<Runnable> future : futures) future.cancel(false);
        return completed >= submitted;
    }

    private static void enrichVideosFromDataApi(List<Video> videos, Config config, String apiKey) {
        try {
            StringBuilder ids = new StringBuilder();
            for (Video video : videos) {
                if (video.id.isEmpty()) continue;
                if (ids.length() > 0) ids.append(',');
                ids.append(video.id);
            }
            if (ids.length() == 0) return;
            String url = "https://www.googleapis.com/youtube/v3/videos?part=snippet,statistics&id="
                    + URLEncoder.encode(ids.toString(), "UTF-8")
                    + "&key=" + URLEncoder.encode(apiKey, "UTF-8");
            JSONObject response = new JSONObject(HttpClient.getUrl(url, DEFAULT_WEB_USER_AGENT,
                    1000, 1500));
            JSONArray items = response.optJSONArray("items");
            if (items == null) return;
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                String id = item.optString("id", "");
                JSONObject snippet = item.optJSONObject("snippet");
                JSONObject statistics = item.optJSONObject("statistics");
                for (Video video : videos) {
                    if (!id.equals(video.id)) continue;
                    if (snippet != null) {
                        video.title = snippet.optString("title", video.title);
                        video.description = snippet.optString("description", video.description);
                        video.channel = snippet.optString("channelTitle", video.channel);
                        video.channelId = snippet.optString("channelId", video.channelId);
                        video.published = snippet.optString("publishedAt", video.published);
                    }
                    if (statistics != null) {
                        video.views = statistics.optString("viewCount", video.views);
                        video.likes = statistics.optString("likeCount", video.likes);
                    }
                    break;
                }
            }
        } catch (Exception e) {
            android.util.Log.w("InnertubeEndpoint", "Could not enrich videos with YouTube Data API", e);
        }
    }

    static void applyPlayerMetadata(Video video, JSONObject player) {
        JSONObject details = player.optJSONObject("videoDetails");
        if (details == null) return;

        String title = details.optString("title", "");
        if (!title.isEmpty()) video.title = title;
        String description = details.optString("shortDescription", "");
        JSONObject microformat = player.optJSONObject("microformat");
        JSONObject playerMetadata = microformat == null
                ? null : microformat.optJSONObject("playerMicroformatRenderer");
        if (description.isEmpty() && playerMetadata != null) {
            description = text(playerMetadata.optJSONObject("description"));
        }
        if (!description.isEmpty()) video.description = description;

        String views = details.optString("viewCount", "");
        if (!views.isEmpty()) video.views = views;
        String duration = details.optString("lengthSeconds", "");
        if (!duration.isEmpty()) video.duration = duration;
        video.channel = details.optString("author", video.channel);
        video.channelId = details.optString("channelId", video.channelId);
        if (playerMetadata != null && video.category.isEmpty()) {
            video.category = playerMetadata.optString("category", "");
        }
        if (playerMetadata != null && !hasAbsoluteDate(video.published)) {
            String published = playerMetadata.optString("publishDate",
                    playerMetadata.optString("uploadDate", ""));
            if (!published.isEmpty()) video.published = published;
        }
    }

    private static boolean hasAbsoluteDate(String value) {
        return value != null && value.matches("\\d{4}-\\d{2}-\\d{2}.*");
    }

    /** Loads feed metadata in the background; the returned change is applied by the caller. */
    private static final class MetadataTask implements Callable<Runnable> {
        private final Video video;
        private final Config config;
        private final Context context;

        MetadataTask(Video video, Config config, Context context) {
            this.video = video;
            this.config = config;
            this.context = context;
        }

        @Override
        public Runnable call() throws Exception {
            return new ApplyMetadata(video, PlayerLookup.fetchUploadMetadata(video.id, config, context));
        }
    }

    private static final class ApplyMetadata implements Runnable {
        private final Video video;
        private final JSONObject metadata;

        ApplyMetadata(Video video, JSONObject metadata) {
            this.video = video;
            this.metadata = metadata;
        }

        @Override
        public void run() {
            applyPlayerMetadata(video, metadata);
        }
    }

    private static final class LikesTask implements Callable<Runnable> {
        private final Video video;
        private final Context context;
        private final boolean ryd;
        private final boolean likes;

        LikesTask(Video video, Context context, boolean ryd) {
            this(video, context, ryd, true);
        }

        /** {@code likes} false: only the dislikes are wanted (the likes came from the Data API). */
        LikesTask(Video video, Context context, boolean ryd, boolean likes) {
            this.video = video;
            this.context = context;
            this.ryd = ryd;
            this.likes = likes;
        }

        @Override
        public Runnable call() throws Exception {
            return new ApplyLikes(video, fetchRydLikes(video.id, context), ryd, likes);
        }
    }

    private static final class ApplyLikes implements Runnable {
        private final Video video;
        private final String counts;
        private final boolean ryd;
        private final boolean likes;

        ApplyLikes(Video video, String counts, boolean ryd, boolean likes) {
            this.video = video;
            this.counts = counts;
            this.ryd = ryd;
            this.likes = likes;
        }

        @Override
        public void run() {
            if (counts.isEmpty()) return;
            String[] parts = counts.split("\t", -1);
            if (likes && !parts[0].isEmpty()) video.likes = parts[0];
            // Dislikes only when the Return YouTube Dislike option is on; off means zero.
            if (ryd && parts.length > 1 && !parts[1].isEmpty()) video.dislikes = parts[1];
        }
    }

    private static final java.util.Map<String, String> RYD_MEMORY =
            java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<String, String>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, String> eldest) {
                    return size() > MemoryBudget.entries(512);
                }
            });

    /**
     * gd:rating from likes and dislikes, the way the old site turned them into stars: a like is
     * 5, a dislike 1. The apps of 2009-2012 draw the stars (or the like bar) from it.
     */
    static String gdRating(String likesText, String dislikesText) {
        long likes = 0;
        long dislikes = 0;
        try { likes = Long.parseLong(numericCount(likesText)); } catch (NumberFormatException ignored) { }
        try { dislikes = Long.parseLong(numericCount(dislikesText)); } catch (NumberFormatException ignored) { }
        long raters = likes + dislikes;
        double average = raters == 0 ? 5 : 1 + 4.0 * likes / raters;
        return "<gd:rating average='" + String.format(Locale.US, "%.2f", average)
                + "' max='5' min='1' numRaters='" + raters
                + "' rel='http://schemas.google.com/g/2005#overall'/>";
    }

    /** The dislike counts of some videos from Return YouTube Dislike, read side by side. */
    static java.util.Map<String, String> rydDislikes(List<String> videoIds, final Context context,
                                                     long budgetMs) {
        java.util.Map<String, String> result = new java.util.HashMap<String, String>();
        java.util.Map<String, Future<String>> pending = new java.util.LinkedHashMap<String, Future<String>>();
        for (final String id : videoIds) {
            if (!isValidVideoId(id) || pending.containsKey(id)) continue;
            pending.put(id, ENRICH_POOL.submit(new RydTask(id, context)));
        }
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(budgetMs);
        for (java.util.Map.Entry<String, Future<String>> entry : pending.entrySet()) {
            try {
                long left = Math.max(1, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()));
                String counts = entry.getValue().get(left, TimeUnit.MILLISECONDS);
                String[] parts = counts.split("\t", -1);
                if (parts.length > 1 && !parts[1].isEmpty()) result.put(entry.getKey(), parts[1]);
            } catch (Exception ignored) {
            }
        }
        return result;
    }

    private static final class RydTask implements Callable<String> {
        private final String videoId;
        private final Context context;

        RydTask(String videoId, Context context) {
            this.videoId = videoId;
            this.context = context;
        }

        @Override
        public String call() throws Exception {
            return fetchRydLikes(videoId, context);
        }
    }

    /** The like and dislike counts from Return YouTube Dislike, as "likes\tdislikes". */
    private static String fetchRydLikes(String videoId, Context context) throws Exception {
        String remembered = RYD_MEMORY.get(videoId);
        if (remembered != null) return remembered;
        String counts = fetchRydLikesUncached(videoId, context);
        RYD_MEMORY.put(videoId, counts);
        return counts;
    }

    private static String fetchRydLikesUncached(String videoId, Context context) throws Exception {
        java.io.File cache = HttpClient.cacheFile(context.getCacheDir(), "ryd_likes_v1", videoId);
        if (HttpClient.isFresh(cache, TimeUnit.HOURS.toMillis(24))) {
            JSONObject cached = new JSONObject(HttpClient.readFile(cache));
            return cached.optString("likes", "") + "\t" + cached.optString("dislikes", "");
        }
        String url = "https://returnyoutubedislikeapi.com/votes?videoId="
                + URLEncoder.encode(videoId, "UTF-8");
        JSONObject response = new JSONObject(HttpClient.getUrl(url, "ViitubeProxy/1.0",
                1000, 1500));
        if (!response.has("likes") || response.isNull("likes")) return "";
        String likes = response.optString("likes", "");
        String dislikes = response.isNull("dislikes") ? "" : response.optString("dislikes", "");
        HttpClient.writeFile(cache, new JSONObject().put("likes", likes)
                .put("dislikes", dislikes).toString());
        return likes + "\t" + dislikes;
    }

    private static boolean isTruncated(String text) {
        if (text == null) return false;
        String trimmed = text.trim();
        return trimmed.endsWith("...") || trimmed.endsWith("…");
    }

    private static List<Video> collectVideos(JSONObject root, int limit) {
        List<Video> result = new ArrayList<Video>();
        collectVideoObjects(root, result, limit);
        return result;
    }

    private static void collectVideoObjects(Object node, List<Video> result, int limit) {
        if (result.size() >= limit) return;
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            String[] keys = {"videoRenderer", "compactVideoRenderer", "gridVideoRenderer",
                    "playlistVideoRenderer", "lockupViewModel"};
            for (String key : keys) {
                JSONObject renderer = object.optJSONObject(key);
                if (renderer != null) {
                    String id = renderer.optString("videoId", renderer.optString("contentId", ""));
                    if (isValidVideoId(id) && !containsVideo(result, id)) result.add(parseVideo(renderer));
                }
            }
            java.util.Iterator<String> names = object.keys();
            if (names != null) {
                for (int i = 0; names.hasNext() && result.size() < limit; i++) {
                    collectVideoObjects(object.opt(names.next()), result, limit);
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length() && result.size() < limit; i++) {
                collectVideoObjects(array.opt(i), result, limit);
            }
        }
    }

    /** Forgets the lists and lookups kept in memory (the Clear cache button). */
    static void clearMemory() {
        synchronized (SEARCHES) {
            SEARCHES.clear();
        }
        synchronized (RELATED) {
            RELATED.clear();
        }
        synchronized (COMMENTS) {
            COMMENTS.clear();
        }
        MUSIC_CHARTS.clear();
        RYD_MEMORY.clear();
    }

    static Video parseVideo(JSONObject renderer) {
        return parseVideo(renderer, true);
    }

    static Video parseVideo(JSONObject renderer, boolean defaultViewCount) {
        Video video = new Video();
        JSONObject lockup = renderer.optJSONObject("lockupViewModel");
        if (lockup == null && "LOCKUP_CONTENT_TYPE_VIDEO".equals(renderer.optString("contentType", ""))) {
            lockup = renderer;
        }
        if (lockup != null) return parseLockupVideo(lockup);

        video.id = renderer.optString("videoId", renderer.optString("contentId", ""));
        video.title = text(renderer.optJSONObject("title"));
        if (video.title.isEmpty()) video.title = runs(renderer.optJSONObject("title"));
        video.description = runs(renderer.optJSONObject("descriptionSnippet"));
        if (video.description.isEmpty()) video.description = renderer.optString("description", "");
        if (isTruncated(video.description)) video.description = "";
        video.channel = runs(renderer.optJSONObject("ownerText"));
        if (video.channel.isEmpty()) video.channel = runs(renderer.optJSONObject("shortBylineText"));
        video.channelId = findFirst(renderer, "browseId");
        video.views = text(renderer.optJSONObject("viewCountText"));
        if (video.views.isEmpty()) video.views = text(renderer.optJSONObject("shortViewCountText"));
        video.duration = text(renderer.optJSONObject("lengthText"));
        if (video.duration.isEmpty()) video.duration = renderer.optString("lengthSeconds", "");
        video.published = text(renderer.optJSONObject("publishedTimeText"));
        JSONArray videoInfo = renderer.optJSONObject("videoInfo") == null
                ? null : renderer.optJSONObject("videoInfo").optJSONArray("runs");
        if (videoInfo != null) {
            for (int i = 0; i < videoInfo.length(); i++) {
                JSONObject run = videoInfo.optJSONObject(i);
                String part = run == null ? "" : run.optString("text", "").trim();
                String normalized = part.toLowerCase(Locale.US);
                if (video.views.isEmpty() && normalized.contains("view")) video.views = part;
                else if (video.published.isEmpty() && normalized.endsWith(" ago")) video.published = part;
            }
        }
        if (video.views.isEmpty() && defaultViewCount) video.views = "0";
        video.channelAvatar = channelAvatar(renderer);
        video.thumbnail = thumbnail(renderer);
        video.description = video.description.replace("\n", " ");
        return video;
    }

    /**
     * The channel picture a feed item carries: next to the video renderers as
     * channelThumbnailWithLinkRenderer, and in the newer view models as an avatarViewModel. It
     * is already in the answer, so the feeds need no lookup of their own for it.
     */
    private static String channelAvatar(JSONObject renderer) {
        JSONObject link = firstObject(renderer, "channelThumbnailWithLinkRenderer");
        String url = thumbnailUrl(link != null ? link.optJSONObject("thumbnail")
                : renderer.optJSONObject("channelThumbnail"));
        if (!url.isEmpty()) return url;
        JSONObject avatar = firstObject(renderer, "avatarViewModel");
        JSONObject image = avatar == null ? null : avatar.optJSONObject("image");
        JSONArray sources = image == null ? null : image.optJSONArray("sources");
        if (sources != null && sources.length() > 0) {
            JSONObject last = sources.optJSONObject(sources.length() - 1);
            if (last != null) return absoluteUrl(last.optString("url", ""));
        }
        return "";
    }

    private static String thumbnailUrl(JSONObject container) {
        JSONArray list = container == null ? null : container.optJSONArray("thumbnails");
        if (list == null || list.length() == 0) return "";
        JSONObject last = list.optJSONObject(list.length() - 1);
        return last == null ? "" : absoluteUrl(last.optString("url", ""));
    }

    static boolean isValidVideoId(String id) {
        return id != null && id.matches("[A-Za-z0-9_-]{11}");
    }

    static List<Video> completeFeedVideos(List<Video> videos) {
        List<Video> complete = new ArrayList<Video>(videos.size());
        int dropped = 0;
        for (Video video : videos) {
            if (video == null || !isValidVideoId(video.id)
                    || video.title.trim().isEmpty()
                    || video.channel.trim().isEmpty()
                    || video.channelId.trim().isEmpty()
                    || video.channel.trim().equals(video.channelId.trim())) {
                dropped++;
                continue;
            }
            if (video.thumbnail.trim().isEmpty()) {
                video.thumbnail = "https://i.ytimg.com/vi/" + video.id + "/hqdefault.jpg";
            }
            complete.add(video);
        }
        if (dropped > 0) {
            android.util.Log.w("InnertubeEndpoint", "Dropped " + dropped
                    + " incomplete or malformed video feed entr" + (dropped == 1 ? "y" : "ies"));
        }
        return complete;
    }

    private static final java.util.regex.Pattern COMPACT_COUNT =
            java.util.regex.Pattern.compile("[0-9][0-9.,]*\\s*[kmb]?");

    private static Video parseLockupVideo(JSONObject renderer) {
        Video video = new Video();
        video.id = renderer.optString("contentId", "");
        JSONObject metadata = renderer.optJSONObject("metadata");
        JSONObject lockupMetadata = metadata == null
                ? null : metadata.optJSONObject("lockupMetadataViewModel");
        JSONObject titleModel = lockupMetadata == null ? null : lockupMetadata.optJSONObject("title");
        video.title = titleModel == null ? "" : titleModel.optString("content", "");
        JSONObject contentMetadata = lockupMetadata == null
                ? null : lockupMetadata.optJSONObject("metadata");
        JSONObject metadataView = contentMetadata == null
                ? null : contentMetadata.optJSONObject("contentMetadataViewModel");
        JSONArray rows = metadataView == null ? null : metadataView.optJSONArray("metadataRows");
        List<String> metadataParts = new ArrayList<String>();
        if (rows != null) {
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                JSONArray parts = row == null ? null : row.optJSONArray("metadataParts");
                if (parts == null) continue;
                for (int j = 0; j < parts.length(); j++) {
                    JSONObject part = parts.optJSONObject(j);
                    JSONObject text = part == null ? null : part.optJSONObject("text");
                    if (text != null) {
                        String value = text.optString("content", "");
                        String linkedChannel = findFirst(text.opt("commandRuns"), "browseId");
                        if (video.channel.isEmpty() && !value.isEmpty()
                                && linkedChannel.startsWith("UC")) {
                            video.channel = value;
                            video.channelId = linkedChannel;
                        } else if (!value.isEmpty()) {
                            metadataParts.add(value);
                        }
                    }
                }
            }
        }
        if (video.channel.isEmpty() && !metadataParts.isEmpty()) {
            // Collaborations list "Channel A and Channel B" without a channel link.
            String first = metadataParts.get(0).toLowerCase(Locale.US);
            if (!first.contains(" view") && !first.contains(" ago")) video.channel = metadataParts.get(0);
        }
        for (String part : metadataParts) {
            String normalized = part.toLowerCase(Locale.US);
            if (normalized.contains(" view") || COMPACT_COUNT.matcher(normalized).matches()) {
                // "1.2M views", or the compact "207M" used for related videos
                video.views = numericCount(part);
            } else if (normalized.contains(" ago")) {
                video.published = part;
            }
        }
        if (video.channelId.isEmpty()) video.channelId = findFirst(renderer, "browseId");
        video.channelAvatar = channelAvatar(renderer);
        video.description = "";
        JSONObject contentImage = renderer.optJSONObject("contentImage");
        JSONObject thumbnailModel = contentImage == null
                ? null : contentImage.optJSONObject("thumbnailViewModel");
        JSONObject image = thumbnailModel == null ? null : thumbnailModel.optJSONObject("image");
        JSONArray sources = image == null ? null : image.optJSONArray("sources");
        if (sources != null && sources.length() > 0) {
            JSONObject last = sources.optJSONObject(sources.length() - 1);
            if (last != null) video.thumbnail = last.optString("url", "");
        }
        JSONArray overlayItems = thumbnailModel == null ? null : thumbnailModel.optJSONArray("overlays");
        if (overlayItems != null && overlayItems.length() > 0) {
            for (int i = 0; i < overlayItems.length(); i++) {
                JSONObject overlay = overlayItems.optJSONObject(i);
                if (overlay == null) continue;
                JSONObject badgeModel = overlay.optJSONObject("thumbnailOverlayBadgeViewModel");
                if (badgeModel == null) {
                    JSONObject bottomOverlay = overlay.optJSONObject("thumbnailBottomOverlayViewModel");
                    JSONArray badges = bottomOverlay == null ? null : bottomOverlay.optJSONArray("badges");
                    badgeModel = badges == null ? null : badges.optJSONObject(0);
                }
                JSONArray badges = badgeModel == null ? null : badgeModel.optJSONArray("thumbnailBadges");
                JSONObject badge = badges == null ? null : badges.optJSONObject(0);
                JSONObject badgeView = badge == null ? null : badge.optJSONObject("thumbnailBadgeViewModel");
                if (badgeView == null && badgeModel != null) {
                    badgeView = badgeModel.optJSONObject("thumbnailBadgeViewModel");
                }
                if (badgeView == null && overlay.optJSONObject("thumbnailBottomOverlayViewModel") != null) {
                    JSONObject bottomOverlay = overlay.optJSONObject("thumbnailBottomOverlayViewModel");
                    JSONArray bottomBadges = bottomOverlay.optJSONArray("badges");
                    JSONObject bottomBadge = bottomBadges == null ? null : bottomBadges.optJSONObject(0);
                    badgeView = bottomBadge == null ? null : bottomBadge.optJSONObject("thumbnailBadgeViewModel");
                }
                if (badgeView != null) {
                    video.duration = badgeView.optString("text", "");
                    break;
                }
            }
        }
        return video;
    }

    private static void collectCommentEntities(Object node, List<JSONObject> result, int limit)
            throws JSONException {
        // Today's answers keep the entities in one list; reading it directly spares a walk
        // through the whole answer (a megabyte of JSON) on every page of comments.
        if (node instanceof JSONObject) {
            JSONObject updates = ((JSONObject) node).optJSONObject("frameworkUpdates");
            JSONObject batch = updates == null ? null : updates.optJSONObject("entityBatchUpdate");
            JSONArray mutations = batch == null ? null : batch.optJSONArray("mutations");
            if (mutations != null) {
                for (int i = 0; i < mutations.length() && result.size() < limit; i++) {
                    JSONObject mutation = mutations.optJSONObject(i);
                    JSONObject payload = mutation == null ? null : mutation.optJSONObject("payload");
                    if (payload != null && payload.has("commentEntityPayload")) {
                        walkCommentEntities(payload, result, limit);
                    }
                }
                if (!result.isEmpty()) return;
            }
        }
        walkCommentEntities(node, result, limit);
    }

    private static void walkCommentEntities(Object node, List<JSONObject> result, int limit)
            throws JSONException {
        if (result.size() >= limit) return;
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            JSONObject entity = object.optJSONObject("commentEntityPayload");
            if (entity != null) {
                JSONObject properties = entity.optJSONObject("properties");
                JSONObject author = entity.optJSONObject("author");
                JSONObject toolbar = entity.optJSONObject("toolbar");
                JSONObject content = properties == null ? null : properties.optJSONObject("content");
                String commentId = properties == null ? "" : properties.optString("commentId", "");
                if (!commentId.isEmpty() && !containsComment(result, commentId)) {
                    JSONObject normalized = new JSONObject()
                            .put("commentId", commentId)
                            .put("authorText", new JSONObject().put("simpleText",
                                    author == null ? "" : author.optString("displayName", "")))
                            .put("contentText", new JSONObject().put("simpleText",
                                    content == null ? "" : content.optString("content", "")))
                            .put("publishedAt", properties.optString("publishedTime", ""))
                            .put("author", author == null ? new JSONObject() : author)
                            .put("toolbarStateKey", properties.optString("toolbarStateKey", ""))
                            .put("creatorThumbnailUrl", toolbar == null ? "" : toolbar.optString("creatorThumbnailUrl", ""))
                            .put("heartState", toolbar == null ? "" : toolbar.optString("heartState", ""))
                            .put("heartActiveTooltip", toolbar == null ? "" : toolbar.optString("heartActiveTooltip", ""))
                            .put("likeCountA11y", toolbar == null ? "" : toolbar.optString("likeCountA11y", ""))
                            .put("likeCount", toolbar == null ? "" : toolbar.optString("likeCountNotliked", ""))
                            .put("likeCountLiked", toolbar == null ? "" : toolbar.optString("likeCountLiked", ""))
                            .put("replyCount", toolbar == null ? "" : toolbar.optString("replyCount", ""));
                    result.add(normalized);
                }
            }
            java.util.Iterator<String> names = object.keys();
            if (names != null) {
                for (int i = 0; names.hasNext() && result.size() < limit; i++) {
                    walkCommentEntities(object.opt(names.next()), result, limit);
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length() && result.size() < limit; i++) {
                walkCommentEntities(array.opt(i), result, limit);
            }
        }
    }

    private static boolean containsComment(List<JSONObject> comments, String id) {
        for (JSONObject comment : comments) {
            if (id.equals(comment.optString("commentId", ""))) return true;
        }
        return false;
    }

    static String buildFeed(List<Video> videos, String title, String feedId, String baseUrl) {
        return buildFeed(videos, title, feedId, baseUrl, 1, "");
    }

    static String buildFeed(List<Video> videos, String title, String feedId, String baseUrl,
                            int startIndex, String nextLink) {
        return buildFeed(videos, title, feedId, baseUrl, startIndex, nextLink, "", -1, false);
    }

    /**
     * @param extraHeader  raw XML inserted after the feed metadata (for example playlist details)
     * @param totalResults total number of results, or -1 to use the number of entries
     * @param positions    whether to add yt:position elements (playlist feeds)
     */
    static String buildFeed(List<Video> videos, String title, String feedId, String baseUrl,
                            int startIndex, String nextLink, String extraHeader,
                            int totalResults, boolean positions) {
        videos = completeFeedVideos(videos);
        StringBuilder xml = feedStart(title, feedId);
        String feedUrl = feedId;
        String basePath = feedUrl.contains("/feeds/api/videos")
            ? feedUrl.substring(0, feedUrl.indexOf("/feeds/api/videos")) + "/feeds/api/videos"
            : feedUrl;
        xml.append("<category scheme='http://schemas.google.com/g/2005#kind' term='http://gdata.youtube.com/schemas/2007#video'/>")
            .append("<logo>http://www.youtube.com/img/pic_youtubelogo_123x63.gif</logo>")
            .append("<link rel='alternate' type='text/html' href='http://www.youtube.com'/>")
            .append("<link rel='http://schemas.google.com/g/2005#feed' type='application/atom+xml' href='")
                .append(XmlUtil.escape(basePath)).append("'/>")
            .append("<link rel='http://schemas.google.com/g/2005#batch' type='application/atom+xml' href='")
                .append(XmlUtil.escape(basePath + "/batch")).append("'/>")
            .append("<author><name>YouTube/yt2009</name><uri>http://www.youtube.com/</uri></author>")
            .append("<generator version='2.0' uri='").append(XmlUtil.escape(baseUrl))
            .append("'>YouTube data API</generator>");
        xml.append("<openSearch:totalResults>")
                .append(totalResults >= 0 ? totalResults : videos.size()).append("</openSearch:totalResults>")
                .append("<openSearch:startIndex>").append(startIndex).append("</openSearch:startIndex>")
                .append("<openSearch:itemsPerPage>").append(videos.size()).append("</openSearch:itemsPerPage>");
        if (!nextLink.isEmpty()) {
            xml.append("<link rel='next' type='application/atom+xml' href='")
                    .append(XmlUtil.escape(nextLink)).append("'/>");
        }
        xml.append(extraHeader);
        int position = startIndex;
        for (Video video : videos) {
            appendVideoEntry(xml, video, baseUrl, positions ? position++ : 0);
        }
        return xml.append("</feed>").toString();
    }

    static String videoEntry(Video video, String baseUrl) {
        StringBuilder xml = new StringBuilder();
        appendVideoEntry(xml, video, baseUrl, 0);
        return xml.toString();
    }

    private static void appendVideoEntry(StringBuilder xml, Video video, String baseUrl, int position) {
        String videoUrl = baseUrl + "/feeds/api/videos/" + video.id;
        String safeId = XmlUtil.escape(video.id);
        String safeChannelId = XmlUtil.escape(video.channelId);
        String safeTitle = XmlUtil.escape(video.title);
        String safeDescription = XmlUtil.escape(video.description);
        String safeChannel = XmlUtil.escape(video.channel);
        String category = XmlUtil.escape(video.category);
        xml.append("<entry><id>").append(XmlUtil.escape(videoUrl)).append("</id>")
            .append("<youTubeId id='").append(safeId).append("'>").append(safeId).append("</youTubeId>")
            .append("<published>").append(XmlUtil.escape(toAtomDate(video.published))).append("</published>")
            .append("<updated>").append(XmlUtil.escape(toAtomDate(video.published))).append("</updated>")
            .append("<title type='text'>").append(safeTitle).append("</title>")
                .append("<content type='text'>").append(safeDescription).append("</content>")
            .append("<link rel='http://gdata.youtube.com/schemas/2007#video.related' href='")
            .append(XmlUtil.escape(videoUrl)).append("/related'/>")
            // Where a like or a dislike is posted; the 4.x/5.x apps enable their buttons by it.
            .append("<link rel='http://gdata.youtube.com/schemas/2007#video.ratings' href='")
            .append(XmlUtil.escape(videoUrl)).append("/ratings'/>")
            .append("<author><name>").append(safeChannel).append("</name><uri>")
            .append(XmlUtil.escape(baseUrl)).append("/feeds/api/users/").append(safeChannelId)
            .append("</uri><yt:userId>").append(safeChannelId).append("</yt:userId></author>")
            .append("<gd:comments><gd:feedLink href='").append(XmlUtil.escape(videoUrl))
            .append("/comments' countHint='0'/></gd:comments><media:group>")
            .append("<media:title>").append(safeTitle).append("</media:title>")
                .append(category.isEmpty() ? "" : "<category scheme='http://gdata.youtube.com/schemas/2007/categories.cat' label='" + category + "' term='" + category + "'/>")
                .append(category.isEmpty() ? "" : "<media:category label='" + category + "' scheme='http://gdata.youtube.com/schemas/2007/categories.cat'>" + category + "</media:category>")
            .append("<media:content url='").append(XmlUtil.escape(baseUrl)).append("/video/")
            .append(safeId).append("' type='video/3gpp' medium='video' expression='full' duration='")
            .append(durationSecondsPublic(video.duration)).append("' yt:format='3'/>")
            .append("<media:description type='plain'>").append(safeDescription).append("</media:description>")
            .append("<media:keywords>").append(safeTitle).append("</media:keywords>")
            .append("<media:player url='http://www.youtube.com/watch?v=").append(safeId).append("'/>")
                .append("<media:thumbnail yt:name='hqdefault' url='").append(XmlUtil.escape(video.thumbnail))
                .append("' height='240' width='320' time='00:00:00'/>")
            .append("<media:thumbnail yt:name='poster' url='http://i.ytimg.com/vi/").append(safeId)
            .append("/0.jpg' height='240' width='320' time='00:00:00'/>")
            .append("<media:thumbnail yt:name='default' url='http://i.ytimg.com/vi/").append(safeId)
            .append("/0.jpg' height='240' width='320' time='00:00:00'/>")
            .append("<yt:duration seconds='").append(durationSecondsPublic(video.duration)).append("'/>")
            .append("<yt:uploaded>").append(XmlUtil.escape(toAtomDate(video.published))).append("</yt:uploaded>")
            .append("<yt:uploaderId>").append(safeChannelId).append("</yt:uploaderId>")
            .append("<yt:videoid id='").append(safeId).append("'>").append(safeId).append("</yt:videoid>")
            .append("<youTubeId id='").append(safeId).append("'>").append(safeId).append("</youTubeId>")
            .append("<media:credit role='uploader' yt:display='").append(safeChannel)
            .append("' name='").append(safeChannelId).append("'>").append(safeChannelId)
            .append("</media:credit></media:group>").append(gdRating(video.likes, video.dislikes))
            .append("<yt:statistics favoriteCount='0' viewCount='").append(numericCount(video.views)).append("'/>")
            .append("<yt:rating numLikes='").append(numericCount(video.likes))
            .append("' numDislikes='").append(numericCount(video.dislikes)).append("'/>");
        if (position > 0) xml.append("<yt:position>").append(position).append("</yt:position>");
        xml.append("</entry>");
    }

    private static StringBuilder feedStart(String title, String id) {
        return new StringBuilder("<?xml version='1.0' encoding='UTF-8'?><feed xmlns='http://www.w3.org/2005/Atom'")
            .append(" xmlns:openSearch='http://a9.com/-/spec/opensearch/1.1/'")
            .append(" xmlns:media='http://search.yahoo.com/mrss/' xmlns:gd='http://schemas.google.com/g/2005'")
            .append(" xmlns:yt='http://gdata.youtube.com/schemas/2007'>")
            .append("<id>").append(XmlUtil.escape(id)).append("</id><title type='text'>")
            .append(XmlUtil.escape(title)).append("</title>");
    }

        static String numericCount(String value) {
            if (value == null) return "0";
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile("([0-9]+(?:[.,][0-9]+)?)\\s*([kmb]?)",
                            java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(value.replace(",", ""));
            if (!matcher.find()) return "0";
            try {
                double count = Double.parseDouble(matcher.group(1));
                String suffix = matcher.group(2).toLowerCase(Locale.US);
                if ("k".equals(suffix)) count *= 1_000d;
                else if ("m".equals(suffix)) count *= 1_000_000d;
                else if ("b".equals(suffix)) count *= 1_000_000_000d;
                return Long.toString(Math.round(count));
            } catch (NumberFormatException ignored) {
                return "0";
            }
        }

        private static long viewCount(String value) {
            try {
                return Long.parseLong(numericCount(value));
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }

        private static String requestHost(NanoHTTPD.IHTTPSession session) {
            String host = session.getHeaders().get("host");
            return host == null || host.isEmpty() ? "127.0.0.1" : host;
        }

        private static void collectObjects(Object node, String key, List<JSONObject> result, int limit) {
        if (result.size() >= limit) return;
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            JSONObject found = object.optJSONObject(key);
            if (found != null) result.add(found);
            java.util.Iterator<String> names = object.keys();
            if (names != null) for (int i = 0; names.hasNext() && result.size() < limit; i++)
                collectObjects(object.opt(names.next()), key, result, limit);
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length() && result.size() < limit; i++) collectObjects(array.opt(i), key, result, limit);
        }
    }

    private static boolean containsVideo(List<Video> videos, String id) {
        for (Video video : videos) if (id.equals(video.id)) return true;
        return false;
    }

    private static String text(JSONObject value) {
        return runs(value);
    }

    private static String runs(JSONObject value) {
        if (value == null) return "";
        JSONArray runs = value.optJSONArray("runs");
        if (runs == null) return value.optString("simpleText", "");
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < runs.length(); i++) text.append(runs.optJSONObject(i) == null ? "" : runs.optJSONObject(i).optString("text", ""));
        return text.toString();
    }

    private static String thumbnail(JSONObject renderer) {
        JSONObject thumbnail = renderer.optJSONObject("thumbnail");
        JSONArray thumbs = thumbnail == null ? null : thumbnail.optJSONArray("thumbnails");
        if (thumbs == null || thumbs.length() == 0) return "";
        JSONObject last = thumbs.optJSONObject(thumbs.length() - 1);
        return last == null ? "" : last.optString("url", "");
    }

    private static String findFirst(Object node, String key) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            if (object.has(key)) return object.optString(key, "");
            java.util.Iterator<String> names = object.keys();
            if (names != null) for (int i = 0; names.hasNext(); i++) {
                String found = findFirst(object.opt(names.next()), key);
                if (!found.isEmpty()) return found;
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                String found = findFirst(array.opt(i), key);
                if (!found.isEmpty()) return found;
            }
        }
        return "";
    }

    private static final java.util.regex.Pattern ISO_DURATION =
            java.util.regex.Pattern.compile("(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?");
    private static final java.util.regex.Pattern RELATIVE_AGE = java.util.regex.Pattern.compile(
            "(\\d+)\\s*(seconds?|minutes?|hours?|days?|weeks?|months?|years?|s|m|h|d|w|mo|y)\\s+ago",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    static int durationSecondsPublic(String duration) {
        if (duration == null || duration.isEmpty()) return 0;
        try { return Integer.parseInt(duration); } catch (NumberFormatException ignored) { }
        int total = 0;
        java.util.regex.Matcher matcher = ISO_DURATION.matcher(duration);
        if (duration.startsWith("PT") && matcher.matches()) {
            try { total += Integer.parseInt(matcher.group(1)) * 3600; } catch (Exception ignored) { }
            try { total += Integer.parseInt(matcher.group(2)) * 60; } catch (Exception ignored) { }
            try { total += Integer.parseInt(matcher.group(3)); } catch (Exception ignored) { }
            if (total > 0) return total;
        }
        String[] parts = duration.split(":");
        try {
            if (parts.length == 3) return Integer.parseInt(parts[0]) * 3600 + Integer.parseInt(parts[1]) * 60 + Integer.parseInt(parts[2]);
            if (parts.length == 2) return Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]);
        } catch (NumberFormatException ignored) { }
        return 0;
    }

    private static NanoHTTPD.Response atom(String body) {
        return xml(body, "application/atom+xml; charset=utf-8");
    }

    private static NanoHTTPD.Response xml(String body, String mimeType) {
        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, mimeType, body);
    }

    private static NanoHTTPD.Response text(NanoHTTPD.Response.IStatus status, String body) {
        return NanoHTTPD.newFixedLengthResponse(status, "text/plain; charset=utf-8", body);
    }

    private static int parseLimit(String value) {
        try {
            int limit = Integer.parseInt(value);
            return limit >= 1 && limit <= 50 ? limit : MAX_RESULTS;
        } catch (Exception ignored) {
            return MAX_RESULTS;
        }
    }

    private static String findCommentContinuation(Object node, String parentKey) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            String panel = object.optString("panelIdentifier", "").toLowerCase(Locale.US);
            boolean commentSection = (parentKey != null && parentKey.toLowerCase(Locale.US).contains("comment"))
                    || object.has("commentSectionRenderer")
                    || object.has("commentThreadRenderer")
                    || object.optString("sectionIdentifier", "").toLowerCase(Locale.US).contains("comment")
                    || panel.contains("comment");
            if (commentSection) {
                String token = object.optString("continuation", "");
                JSONObject endpoint = object.optJSONObject("continuationEndpoint");
                JSONObject command = endpoint == null ? null : endpoint.optJSONObject("continuationCommand");
                if (token.isEmpty() && command != null) token = command.optString("token", "");
                JSONObject button = object.optJSONObject("button");
                JSONObject buttonRenderer = button == null ? null : button.optJSONObject("buttonRenderer");
                JSONObject commandWrapper = buttonRenderer == null ? null : buttonRenderer.optJSONObject("command");
                JSONObject buttonContinuation = commandWrapper == null ? null : commandWrapper.optJSONObject("continuationCommand");
                if (token.isEmpty() && buttonContinuation != null) token = buttonContinuation.optString("token", "");
                if (token.isEmpty()) token = findFirst(object, "token");
                if (!token.isEmpty()) return token;
            }
            java.util.Iterator<String> names = object.keys();
            if (names != null) for (int i = 0; names.hasNext(); i++) {
                String key = names.next();
                String found = findCommentContinuation(object.opt(key), key);
                if (!found.isEmpty()) return found;
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                String found = findCommentContinuation(array.opt(i), parentKey);
                if (!found.isEmpty()) return found;
            }
        }
        return "";
    }

    private static final java.util.regex.Pattern ISO_DATE = java.util.regex.Pattern.compile(
            "(\\d{4})-(\\d{2})-(\\d{2})(?:[T ](\\d{2}):(\\d{2})(?::(\\d{2})(?:\\.(\\d{1,9}))?)?)?"
                    + "\\s*(Z|[+-]\\d{2}:?\\d{2})?");

    /**
     * Returns a date in the exact form the legacy apps parse, like yt2009's toISOString():
     * "2024-05-01T15:00:00.000Z" (UTC, milliseconds, 'Z'). YouTube's own dates such as
     * "2024-05-01T08:00:00-07:00" or "2024-05-01T15:00:00Z" are converted; relative texts
     * ("3 years ago") are approximated.
     */
    static String toAtomDate(String source) {
        java.util.regex.Matcher iso = ISO_DATE.matcher(source == null ? "" : source.trim());
        if (iso.matches()) {
            java.util.Calendar calendar = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US);
            calendar.clear();
            calendar.set(Integer.parseInt(iso.group(1)), Integer.parseInt(iso.group(2)) - 1,
                    Integer.parseInt(iso.group(3)),
                    iso.group(4) == null ? 0 : Integer.parseInt(iso.group(4)),
                    iso.group(5) == null ? 0 : Integer.parseInt(iso.group(5)),
                    iso.group(6) == null ? 0 : Integer.parseInt(iso.group(6)));
            String fraction = iso.group(7);
            if (fraction != null) {
                calendar.set(java.util.Calendar.MILLISECOND,
                        Integer.parseInt((fraction + "00").substring(0, 3)));
            }
            long time = calendar.getTimeInMillis();
            String zone = iso.group(8);
            if (zone != null && !"Z".equals(zone)) {
                String digits = zone.substring(1).replace(":", "");
                long offset = (Integer.parseInt(digits.substring(0, 2)) * 60L
                        + Integer.parseInt(digits.substring(2, 4))) * 60_000L;
                time -= zone.charAt(0) == '-' ? -offset : offset;
            }
            return ATOM_DATE.get().format(new java.util.Date(time));
        }
        long age = 0;
        java.util.regex.Matcher matcher = RELATIVE_AGE.matcher(source == null ? "" : source);
        if (matcher.find()) {
            long amount = Long.parseLong(matcher.group(1));
            String unit = matcher.group(2).toLowerCase(Locale.US);
            if (unit.startsWith("second") || "s".equals(unit)) age = amount * 1000L;
            else if (unit.startsWith("minute") || "m".equals(unit)) age = amount * 60_000L;
            else if (unit.startsWith("hour") || "h".equals(unit)) age = amount * 3_600_000L;
            else if (unit.startsWith("day") || "d".equals(unit)) age = amount * 86_400_000L;
            else if (unit.startsWith("week") || "w".equals(unit)) age = amount * 604_800_000L;
            else if (unit.startsWith("month") || "mo".equals(unit)) age = amount * 2_592_000_000L;
            else if (unit.startsWith("year") || "y".equals(unit)) age = amount * 31_536_000_000L;
        }
        return ATOM_DATE.get().format(new java.util.Date(System.currentTimeMillis() - age));
    }

    static class Video {
        String id = "";
        String title = "";
        String description = "";
        String channel = "";
        String channelId = "";
        String views = "0";
        String likes = "0";
        String dislikes = "0";
        String duration = "";
        String published = "";
        String thumbnail = "";
        String category = "";
        /** Picture of the channel, as the feed answer carried it. */
        String channelAvatar = "";

        Video copy() {
            Video copy = new Video();
            copy.id = id;
            copy.title = title;
            copy.description = description;
            copy.channel = channel;
            copy.channelId = channelId;
            copy.views = views;
            copy.channelAvatar = channelAvatar;
            copy.likes = likes;
            copy.dislikes = dislikes;
            copy.duration = duration;
            copy.published = published;
            copy.thumbnail = thumbnail;
            copy.category = category;
            return copy;
        }
    }
}
