package com.viitube.proxy;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stream links from an Invidious instance. YouTube itself only offers 720p as separate video and
 * audio streams, which the 2010s apps cannot play; an Invidious instance answers with the
 * progressive files (itag 22 is 720p with sound), so one URL is enough and nothing has to be
 * muxed on the phone. The instance is entered in the app and is used for playback whenever it is
 * set; without it nothing changes.
 */
final class InvidiousLookup {

    private static final String TAG = "Invidious";
    /**
     * What this app says it is to the instance list and to the instances. They are run by
     * volunteers, who asked to be able to tell this app's traffic apart (issue #29), so it is
     * never a browser's name, and the user agent setting (meant for YouTube) does not apply.
     */
    static final String USER_AGENT = "YoutubeLocalProxy/" + BuildConfig.VERSION_NAME
            + " (https://github.com/Basket5125/YoutubeLocalProxy)";
    private static final long MAX_AGE_MS = 10L * 60 * 1000;
    /** Progressive formats, best first: 720p, 360p, 240p, 144p. */
    private static final int[] WANTED_ITAGS = {22, 18, 59, 133};

    /** The list of instances is fetched from here by default; a different URL can be set. */
    static final String DEFAULT_LIST_URL = "http://144.31.189.129/notPipe.json";
    private static final long LIST_MAX_AGE_MS = 60L * 60 * 1000;
    /** Short per-instance timeouts, so a dead instance is given up on quickly and the next tried. */
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int READ_TIMEOUT_MS = 7000;

    /** Picks the order of the listed instances anew for every lookup. */
    private static final java.util.Random RANDOM = new java.util.Random();
    /** {url, List<String> instances, timestamp} - the parsed instance list, cached. */
    private static Object[] listCache;

    private InvidiousLookup() { }

    /** A host as "scheme://host" with no trailing slash; "https" is assumed when none is given. */
    private static String normalize(String host) {
        String value = host == null ? "" : host.trim();
        if (value.isEmpty()) return "";
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            value = "https://" + value;
        }
        while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
        return value;
    }

    /** The first instance to try, or "" when none is configured or listed. */
    static String instance(Config config) {
        List<String> all = instances(config);
        return all.isEmpty() ? "" : all.get(0);
    }

    /** True when there is somewhere to get streams from: a manual instance or a list URL. */
    static boolean hasInstance(Config config) {
        return !config.getString("invidious_instance", "").trim().isEmpty()
                || !config.getString("invidious_list_url", DEFAULT_LIST_URL).trim().isEmpty();
    }

    /**
     * The instances to try, in order: the manually entered one, then the fetched list in a random
     * order, new for every lookup. Spreading the requests over the whole list keeps any single
     * instance from carrying all of this app's traffic, so Google is less likely to block it.
     * Duplicates are dropped.
     */
    static List<String> instances(Config config) {
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<String>();
        String manual = normalize(config.getString("invidious_instance", ""));
        if (!manual.isEmpty()) set.add(manual);
        List<String> listed = new ArrayList<String>();
        for (String url : fetchList(config)) {
            String n = normalize(url);
            if (!n.isEmpty() && !n.equals(manual) && !listed.contains(n)) listed.add(n);
        }
        synchronized (RANDOM) {
            java.util.Collections.shuffle(listed, RANDOM);
        }
        set.addAll(listed);
        // Instances whose video links were refused lately go last, not first.
        List<String> ordered = new ArrayList<String>();
        List<String> refused = new ArrayList<String>();
        long now = System.currentTimeMillis();
        for (String instance : set) {
            Long at;
            synchronized (REFUSED) {
                at = REFUSED.get(instance);
            }
            if (at != null && now - at.longValue() < REFUSED_MS) refused.add(instance); else ordered.add(instance);
        }
        ordered.addAll(refused);
        return ordered;
    }

    /** The instance list at the configured URL (key "invidious"), cached for an hour. */
    @SuppressWarnings("unchecked")
    private static List<String> fetchList(Config config) {
        String url = config.getString("invidious_list_url", DEFAULT_LIST_URL).trim();
        if (url.isEmpty()) return java.util.Collections.emptyList();
        synchronized (InvidiousLookup.class) {
            if (listCache != null && url.equals(listCache[0])
                    && System.currentTimeMillis() - (Long) listCache[2] < LIST_MAX_AGE_MS) {
                return (List<String>) listCache[1];
            }
        }
        List<String> list = new ArrayList<String>();
        try {
            String userAgent = USER_AGENT;
            JSONObject root = new JSONObject(HttpClient.getUrl(url, userAgent,
                    CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS));
            JSONArray array = root.optJSONArray("invidious");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    String host = array.optString(i, "").trim();
                    if (!host.isEmpty()) list.add(host);
                }
            }
        } catch (Exception e) {
            android.util.Log.w(TAG, "instance list " + url + " failed: " + e);
        }
        if (!list.isEmpty()) {
            synchronized (InvidiousLookup.class) {
                listCache = new Object[]{url, list, System.currentTimeMillis()};
            }
        }
        return list;
    }

    /**
     * The single file with sound the instance has for the video (itag 22 when it still exists,
     * otherwise 360p), or null. Comes out of the same answer as the 720p streams.
     */
    /** Drops the streams kept for a video, after its links stopped working. */
    static void forget(String videoId) {
        synchronized (OWN) {
            OWN.remove(videoId);
        }
        synchronized (STREAMS) {
            STREAMS.remove(videoId);
        }
    }

    /**
     * The media links of a video were refused (401/403): its instance answers lookups but not
     * the files, so it is asked last for a while, and the video's streams are looked up again.
     */
    static void mediaRefused(String videoId) {
        Streams streams = null;
        synchronized (OWN) {
            Object[] cached = OWN.remove(videoId);
            if (cached != null && cached[0] != null) streams = (Streams) cached[0];
        }
        synchronized (STREAMS) {
            Object[] cached = STREAMS.remove(videoId);
            if (streams == null && cached != null) streams = (Streams) cached[0];
        }
        if (streams == null || streams.instance.isEmpty()) return;
        // YouTube refusing one video's links says nothing about the next video's.
        String key = YOUTUBE.equals(streams.instance) ? YOUTUBE + ":" + videoId : streams.instance;
        synchronized (REFUSED) {
            REFUSED.put(key, Long.valueOf(System.currentTimeMillis()));
        }
        android.util.Log.w(TAG, streams.instance + " refused the media of " + videoId + "; asked last for now");
    }

    private static final long REFUSED_MS = 10L * 60 * 1000;
    private static final Map<String, Long> REFUSED = new java.util.HashMap<String, Long>();

    static String progressiveUrl(String videoId, Config config) {
        // YouTube's own streams have no single file; that one comes from an instance.
        Streams streams = instanceStreams(videoId, config);
        return streams == null || streams.progressive.isEmpty() ? null : streams.progressive;
    }

    /** The video and audio of one quality, ready for the muxer of this proxy. */
    static final class Pair {
        JSONObject video;
        JSONObject audio;
        String videoUrl = "";
        String audioUrl = "";
    }

    /** What an instance can play for one video. */
    static final class Streams {
        /** The instance that answered, for marking it when its media links are refused. */
        String instance = "";
        /** One file with sound (itag 22 or 18), as the old apps like it. */
        String progressive = "";
        JSONObject progressiveFormat;
        /** The original audio track, not a dub, for muxing and for background playback. */
        JSONObject audio;
        String audioUrl = "";
        /** Heights of the H.264 streams the instance has, highest first. */
        final java.util.List<Integer> heights = new java.util.ArrayList<Integer>();
        private JSONArray adaptive;

        /** Said by YouTube's own answer (its formats carry no projection the instance way). */
        boolean equirectangular;

        boolean isEquirectangular() {
            return equirectangular || PlayerLookup.isEquirectangular(progressiveFormat)
                    || PlayerLookup.hasEquirectangularFormats(adaptive);
        }

        /** The best video not above {@code maxHeight}, with the audio next to it. */
        Pair pair(int maxHeight) {
            if (adaptive == null || audio == null || audioUrl.isEmpty()) return null;
            JSONObject video = pickAdaptive(adaptive, "video/mp4", "avc1", maxHeight);
            if (video == null) return null;
            Pair pair = new Pair();
            try {
                pair.video = toPlayerFormat(video);
            } catch (Exception e) {
                return null;
            }
            pair.audio = audio;
            pair.videoUrl = video.optString("url", "");
            pair.audioUrl = audioUrl;
            return pair.videoUrl.isEmpty() ? null : pair;
        }

        boolean has720() {
            return pair(720) != null;
        }

        /**
         * Bytes per second of the muxed file at {@code height}: the H.264 video stream's bitrate
         * plus the audio's, as the instance reports them; 0 when it does not say.
         */
        long bytesPerSecond(int height) {
            JSONObject video = pickAdaptive(adaptive, "video/mp4", "avc1", height);
            if (video == null) return 0;
            long bits = parseBits(video.optString("bitrate", "0"));
            if (bits <= 0) return 0;
            long audioBits = audio == null ? 0 : parseBits(audio.optString("bitrate", "0"));
            return (bits + audioBits) / 8;
        }

        private static long parseBits(String value) {
            try {
                return Long.parseLong(value.trim());
            } catch (NumberFormatException e) {
                return 0;
            }
        }
    }

    private static final Map<String, Object[]> STREAMS =
            new LinkedHashMap<String, Object[]>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Object[]> eldest) {
                    return size() > 8;
                }
            };

    /**
     * Everything the instance offers for a video. The request asks for local links, so the files
     * are served by the instance itself: those do not stop after a minute the way YouTube's own
     * adaptive links do without a PO token, which is what makes 720p work here at all.
     */
    /** Marks streams that come from YouTube itself (see fromYouTube), not from an instance. */
    static final String YOUTUBE = "youtube";

    private static final Map<String, Object[]> OWN = new java.util.HashMap<String, Object[]>();

    /**
     * What can be played for a video: YouTube's own streams first (the IOS_PRODUCER client
     * hands out H.264 up to 1080p whose links play to the end without a token), an Invidious
     * instance only when YouTube has none or its links were just refused.
     */
    static Streams streams(String videoId, Config config) {
        if (!InnertubeEndpoint.isValidVideoId(videoId)) return null;
        boolean refused;
        synchronized (REFUSED) {
            Long at = REFUSED.get(YOUTUBE + ":" + videoId);
            refused = at != null && System.currentTimeMillis() - at.longValue() < REFUSED_MS;
        }
        if (!refused && config.getBool("youtube_streams", true)) {
            Streams own = fromYouTube(videoId, config);
            if (own != null) return own;
        }
        return instanceStreams(videoId, config);
    }

    private static Streams fromYouTube(String videoId, Config config) {
        synchronized (OWN) {
            Object[] cached = OWN.get(videoId);
            if (cached != null && System.currentTimeMillis() - (Long) cached[1] < OWN_MAX_AGE_MS) {
                return (Streams) cached[0];
            }
        }
        Streams streams = null;
        try {
            JSONObject player = PlayerLookup.fetchProducerPlayer(videoId, config);
            JSONObject data = player.optJSONObject("streamingData");
            JSONArray formats = data == null ? null : data.optJSONArray("adaptiveFormats");
            if (formats != null) {
                JSONArray adaptive = new JSONArray();
                for (int i = 0; i < formats.length(); i++) {
                    JSONObject format = formats.optJSONObject(i);
                    if (format == null || format.optString("url", "").isEmpty()) continue;
                    adaptive.put(fromPlayerFormat(format));
                }
                streams = parse(new JSONObject().put("adaptiveFormats", adaptive), config);
            }
            if (streams != null) {
                streams.instance = YOUTUBE;
                streams.equirectangular = PlayerLookup.isEquirectangularPlayer(player);
                // Without a token YouTube may stop a link after its first minute: the ends of
                // the best pair are tried before the streams are used.
                Pair best = streams.pair(1080);
                if (best == null || !endReachable(best.videoUrl, best.video)
                        || !endReachable(best.audioUrl, best.audio)) {
                    android.util.Log.i(TAG, "YouTube's own streams of " + videoId + " stop early");
                    streams = null;
                }
            }
        } catch (Exception e) {
            android.util.Log.i(TAG, "No streams of " + videoId + " from YouTube: " + e);
            streams = null;
        }
        if (streams != null) android.util.Log.i(TAG, "streams of " + videoId + " from YouTube");
        synchronized (OWN) {
            OWN.put(videoId, new Object[]{streams, Long.valueOf(System.currentTimeMillis())});
            if (OWN.size() > 64) OWN.clear();
        }
        return streams;
    }

    /** YouTube's links are good for hours; an answer is kept for a while. */
    private static final long OWN_MAX_AGE_MS = 60L * 60 * 1000;

    private static boolean endReachable(String url, JSONObject format) {
        long length = format.optLong("contentLength", 0);
        if (length <= 0) {
            try {
                length = Long.parseLong(format.optString("contentLength", "0"));
            } catch (NumberFormatException e) {
                return false;
            }
        }
        if (length <= 1024) return false;
        try {
            HttpClient.getRange(url, length - 1024, length - 1, "Mozilla/5.0");
            return true;
        } catch (java.io.IOException e) {
            return false;
        }
    }

    /** A format of a YouTube player answer, written the way an instance writes it. */
    private static JSONObject fromPlayerFormat(JSONObject format) throws org.json.JSONException {
        JSONObject out = new JSONObject()
                .put("itag", String.valueOf(format.optInt("itag")))
                .put("type", format.optString("mimeType", ""))
                .put("url", format.optString("url", ""))
                .put("clen", format.optString("contentLength", ""))
                .put("bitrate", String.valueOf(format.optInt("bitrate", 0)));
        JSONObject init = format.optJSONObject("initRange");
        JSONObject index = format.optJSONObject("indexRange");
        if (init != null) out.put("init", init.optString("start") + "-" + init.optString("end"));
        if (index != null) out.put("index", index.optString("start") + "-" + index.optString("end"));
        if (format.has("qualityLabel")) out.put("qualityLabel", format.optString("qualityLabel"));
        if (format.has("width")) out.put("width", format.optInt("width"));
        if (format.has("height")) out.put("height", format.optInt("height"));
        if (format.has("fps")) out.put("fps", String.valueOf(format.optInt("fps")));
        if (format.has("projectionType")) out.put("projectionType", format.optString("projectionType"));
        return out;
    }

    /** The answer of an Invidious instance (the old behaviour; see streams). */
    static Streams instanceStreams(String videoId, Config config) {
        if (!InnertubeEndpoint.isValidVideoId(videoId)) return null;
        synchronized (STREAMS) {
            Object[] cached = STREAMS.get(videoId);
            if (cached != null && System.currentTimeMillis() - (Long) cached[1] < MAX_AGE_MS) {
                return (Streams) cached[0];
            }
        }
        synchronized (FAILED) {
            Long failedAt = FAILED.get(videoId);
            if (failedAt != null && System.currentTimeMillis() - failedAt.longValue() < FAILED_RETRY_MS) {
                return null;
            }
        }
        // The instances are raced: the first (manual, else a random listed one) gets a head start, then the others
        // are asked a few at a time, and the first usable answer wins. Asked one after another,
        // every dead instance on the list cost its whole timeout before the next was tried.
        List<String> list = instances(config);
        java.util.concurrent.ExecutorCompletionService<Object[]> race =
                new java.util.concurrent.ExecutorCompletionService<Object[]>(LOOKUPS);
        List<java.util.concurrent.Future<Object[]>> started =
                new ArrayList<java.util.concurrent.Future<Object[]>>();
        int next = 0;
        int pending = 0;
        boolean failure = false;
        long now = System.currentTimeMillis();
        long headStartEnd = now + HEAD_START_MS;
        long deadline = now + RACE_TIMEOUT_MS;
        try {
            while (true) {
                now = System.currentTimeMillis();
                if (next == 0 && !list.isEmpty()) {
                    started.add(race.submit(new Lookup(list.get(next++), videoId, config)));
                    pending++;
                }
                // The first instance is alone until its head start is over or it has failed.
                boolean alone = !failure && now < headStartEnd;
                while (!alone && pending < RACE_WIDTH && next < list.size()) {
                    started.add(race.submit(new Lookup(list.get(next++), videoId, config)));
                    pending++;
                }
                if (pending == 0 || now >= deadline) break;
                long wait = (alone ? headStartEnd : deadline) - now;
                java.util.concurrent.Future<Object[]> done =
                        race.poll(Math.max(1, wait), java.util.concurrent.TimeUnit.MILLISECONDS);
                if (done == null) continue;   // the head start or the deadline is over
                pending--;
                Object[] result = done.get();
                if (result[1] == null) {
                    failure = true;
                    continue;
                }
                Streams streams = (Streams) result[1];
                streams.instance = (String) result[0];
                android.util.Log.i(TAG, "streams of " + videoId + " from " + streams.instance);
                synchronized (STREAMS) {
                    STREAMS.put(videoId, new Object[]{streams, System.currentTimeMillis()});
                }
                return streams;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException e) {
            android.util.Log.i(TAG, "Streams lookup of " + videoId + " failed: " + e);
        } finally {
            for (java.util.concurrent.Future<Object[]> future : started) future.cancel(true);
        }
        synchronized (FAILED) {
            FAILED.put(videoId, Long.valueOf(System.currentTimeMillis()));
        }
        return null;
    }

    /** Instances asked at the same time, and how long the race may take in all. */
    private static final int RACE_WIDTH = 3;
    private static final long HEAD_START_MS = 1000;
    private static final long RACE_TIMEOUT_MS = 20000;
    /** A video no instance could play is not asked for again for a while. */
    private static final long FAILED_RETRY_MS = 3L * 60 * 1000;
    private static final Map<String, Long> FAILED = new LinkedHashMap<String, Long>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
            return size() > 32;
        }
    };

    private static final java.util.concurrent.ExecutorService LOOKUPS =
            java.util.concurrent.Executors.newCachedThreadPool(new java.util.concurrent.ThreadFactory() {
                private int count;

                @Override
                public synchronized Thread newThread(Runnable task) {
                    Thread thread = new Thread(task, "invidious-" + (++count));
                    thread.setDaemon(true);
                    return thread;
                }
            });

    /** One instance's answer: {instance, Streams or null}. */
    private static final class Lookup implements java.util.concurrent.Callable<Object[]> {
        private final String instance;
        private final String videoId;
        private final Config config;

        Lookup(String instance, String videoId, Config config) {
            this.instance = instance;
            this.videoId = videoId;
            this.config = config;
        }

        @Override
        public Object[] call() {
            try {
                return new Object[]{instance, fetchFrom(instance, videoId, config)};
            } catch (Exception e) {
                android.util.Log.i(TAG, "Streams of " + videoId + " at " + instance + " failed: " + e);
                return new Object[]{instance, null};
            }
        }
    }

    /**
     * One instance's answer for a video, or null when it has nothing playable (so the caller moves
     * on to the next). Throws on a network error or a timeout, which the caller also treats as a
     * reason to try the next instance.
     */
    private static Streams fetchFrom(String instance, String videoId, Config config) throws Exception {
        String userAgent = USER_AGENT;
        JSONObject answer = new JSONObject(HttpClient.getUrl(
                instance + "/api/v1/videos/" + videoId + "?local=true", userAgent,
                CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS));
        // Some instances return the stream links relative to their own host (e.g. "/latest_version"
        // or "/videoplayback..."); make every link absolute so it can be opened and muxed.
        absolutize(answer.optJSONArray("formatStreams"), instance);
        absolutize(answer.optJSONArray("adaptiveFormats"), instance);
        return parse(answer, config);
    }

    /** Streams out of an answer in the instances' format, or null when nothing plays. */
    private static Streams parse(JSONObject answer, Config config) throws org.json.JSONException {
        Streams streams = new Streams();
        JSONArray adaptive = answer.optJSONArray("adaptiveFormats");
        JSONObject progressive = bestFormat(answer.optJSONArray("formatStreams"));
        if (progressive != null) {
            streams.progressiveFormat = progressive;
            streams.progressive = progressive.optString("url", "");
        }
        streams.adaptive = adaptive;
        JSONObject audio = pickAudio(adaptive, config.getString("audio_quality", "high"));
        if (audio != null) {
            streams.audio = toPlayerFormat(audio);
            streams.audioUrl = audio.optString("url", "");
        }
        // Which qualities the instance has, so the apps can offer them.
        if (adaptive != null) {
            for (int i = 0; i < adaptive.length(); i++) {
                JSONObject format = adaptive.optJSONObject(i);
                if (format == null) continue;
                String type = format.optString("type", "");
                if (!type.startsWith("video/mp4") || !type.contains("avc1")) continue;
                if (format.optString("url", "").isEmpty()
                        || format.optString("init", "").isEmpty()
                        || format.optString("index", "").isEmpty()) {
                    continue;
                }
                Integer height = Integer.valueOf(heightOf(format));
                if (height.intValue() > 0 && !streams.heights.contains(height)) {
                    streams.heights.add(height);
                }
            }
            java.util.Collections.sort(streams.heights, java.util.Collections.reverseOrder());
        }
        // Nothing here to play or mux - treat the instance as a miss.
        if (streams.progressive.isEmpty() && streams.audioUrl.isEmpty() && streams.heights.isEmpty()) {
            return null;
        }
        return streams;
    }

    /** Rewrites each format's "url" so a link the instance gave relative to itself becomes absolute. */
    private static void absolutize(JSONArray formats, String instance) {
        if (formats == null) return;
        for (int i = 0; i < formats.length(); i++) {
            JSONObject format = formats.optJSONObject(i);
            if (format == null) continue;
            String url = format.optString("url", "");
            if (url.isEmpty()) continue;
            String fixed = absolute(instance, url);
            if (!fixed.equals(url)) {
                try {
                    format.put("url", fixed);
                } catch (Exception ignored) {
                }
            }
        }
    }

    /**
     * An instance's absolute media link, pointed back at the address the instance was reached at.
     * With local=true the instance serves the media itself, but some name themselves wrongly in
     * the links: their internal port ("host:3000"), a LAN address ("192.168.x.x"), or another
     * domain of theirs. The phone cannot reach those, while the address the answer came from
     * serves the same path (checked on the whole list, Dec 2026). Links to YouTube's own servers
     * are left alone.
     *
     * <p>A link that differs only by https on the same host keeps https on Android 7.1 and later.
     * Older Android does not trust Let's Encrypt's newer roots, which most instances use, so the
     * phone's player and this proxy's downloads would fail on the certificate; they get the
     * plain http address the instance was listed with.
     */
    private static String ownOrigin(String instance, String url) {
        int schemeEnd = url.indexOf("://") + 3;
        int pathStart = url.indexOf('/', schemeEnd);
        if (pathStart < 0) return url;
        String origin = url.substring(0, pathStart);
        String host = url.substring(schemeEnd, pathStart);
        if (origin.equals(instance) || host.endsWith(".googlevideo.com")) return url;
        String instanceHost = instance.substring(instance.indexOf("://") + 3);
        if (host.equals(instanceHost) && url.startsWith("https://")
                && android.os.Build.VERSION.SDK_INT >= 25) {
            return url;
        }
        return instance + url.substring(pathStart);
    }

    /** A link made absolute against the instance host; an already absolute one is left as is. */
    private static String absolute(String instance, String url) {
        if (url == null || url.isEmpty()) return url;
        if (url.startsWith("http://") || url.startsWith("https://")) return ownOrigin(instance, url);
        if (url.startsWith("//")) {
            int scheme = instance.indexOf("://");
            return (scheme < 0 ? "http:" : instance.substring(0, scheme) + ":") + url;
        }
        return url.startsWith("/") ? instance + url : instance + "/" + url;
    }

    /** The single file with sound, best first: 720p, 360p, then whatever the instance has. */
    private static JSONObject bestFormat(JSONArray formats) {
        if (formats == null) return null;
        for (int itag : WANTED_ITAGS) {
            for (int i = 0; i < formats.length(); i++) {
                JSONObject format = formats.optJSONObject(i);
                if (format == null) continue;
                // Invidious writes the itag as a string, forks of it as a number.
                if (String.valueOf(itag).equals(format.optString("itag", "").trim())
                        || itag == format.optInt("itag", -1)) {
                    String url = format.optString("url", "");
                    if (!url.isEmpty()) return format;
                }
            }
        }
        for (int i = 0; i < formats.length(); i++) {
            JSONObject format = formats.optJSONObject(i);
            String url = format == null ? "" : format.optString("url", "");
            if (!url.isEmpty()) return format;
        }
        return null;
    }

    /** The best entry of a kind, not above {@code maxHeight} when one is given. */
    private static JSONObject pickAdaptive(JSONArray formats, String mime, String codec, int maxHeight) {
        if (formats == null) return null;
        JSONObject best = null;
        int bestScore = -1;
        for (int i = 0; i < formats.length(); i++) {
            JSONObject format = formats.optJSONObject(i);
            if (format == null) continue;
            String type = format.optString("type", "");
            if (!type.startsWith(mime) || !type.contains(codec)) continue;
            if (format.optString("url", "").isEmpty()) continue;
            // Ranges of the file header and of its index; without them nothing can be muxed.
            if (format.optString("init", "").isEmpty() || format.optString("index", "").isEmpty()) continue;
            int height = heightOf(format);
            if (maxHeight > 0 && (height <= 0 || height > maxHeight)) continue;
            int score = maxHeight > 0 ? height : audioScore(format);
            if (score > bestScore) {
                bestScore = score;
                best = format;
            }
        }
        return best;
    }

    /**
     * The audio stream to serve, at the quality the settings ask for. The original (non-dubbed,
     * non-loudness-normalised) track always wins; among the originals, "high" takes the highest
     * bitrate (itag 140, ~128 kbps), "normal" the one nearest 128 kbps, "low" the smallest
     * (itag 139, ~48 kbps) to save data.
     */
    private static JSONObject pickAudio(JSONArray formats, String quality) {
        if (formats == null) return null;
        JSONObject best = null;
        long bestScore = Long.MIN_VALUE;
        for (int i = 0; i < formats.length(); i++) {
            JSONObject format = formats.optJSONObject(i);
            if (format == null) continue;
            String type = format.optString("type", "");
            if (!type.startsWith("audio/mp4") || !type.contains("mp4a")) continue;
            if (format.optString("url", "").isEmpty()) continue;
            if (format.optString("init", "").isEmpty() || format.optString("index", "").isEmpty()) continue;
            String tags = tagsOf(format.optString("url", ""));
            long score = 0;
            if (tags.contains("acont=original")) score += 1000000000L;
            else if (tags.contains("acont=dubbed")) score -= 1000000000L;
            if (tags.contains("drc=1")) score -= 1000000L;
            int kbps = parseInt(format.optString("bitrate", ""), 0) / 1000;
            if ("low".equals(quality)) score += 1000 - kbps;
            else if ("normal".equals(quality)) score += 1000 - Math.abs(kbps - 128);
            else score += kbps;
            if (score > bestScore) {
                bestScore = score;
                best = format;
            }
        }
        return best;
    }

    /**
     * Which audio stream to take. A video with dubbed tracks offers one entry per language and
     * the answer does not name them, but the link does: its "xtags" says acont=original or
     * acont=dubbed:lang=xx, and drc=1 marks the loudness-normalised copy. The original track
     * wins, so a Polish video is not played with its English AI dub.
     */
    private static int audioScore(JSONObject format) {
        String tags = tagsOf(format.optString("url", ""));
        int score = parseInt(format.optString("bitrate", ""), 0) / 1000;
        if (tags.contains("acont=original")) score += 1000000;
        else if (tags.contains("acont=dubbed")) score -= 1000000;
        if (tags.contains("drc=1")) score -= 1000;
        return score;
    }

    /** The "xtags" parameter of a stream link, which carries the track it belongs to. */
    private static String tagsOf(String url) {
        int at = url.indexOf("xtags=");
        if (at < 0) return "";
        int end = url.indexOf('&', at);
        String value = end < 0 ? url.substring(at + 6) : url.substring(at + 6, end);
        try {
            return java.net.URLDecoder.decode(value, "UTF-8");
        } catch (Exception e) {
            return value;
        }
    }

    private static int heightOf(JSONObject format) {
        String label = format.optString("qualityLabel", format.optString("resolution", ""));
        int quality = parseInt(label.replaceAll("[^0-9].*$", ""), 0);
        if (quality > 0) return quality;
        int[] dimensions = dimensions(format);
        return dimensions == null ? 0 : Math.min(dimensions[0], dimensions[1]);
    }

    static int[] dimensions(JSONObject format) {
        if (format == null) return null;
        int width = format.optInt("width", 0);
        int height = format.optInt("height", 0);
        if (width <= 0 || height <= 0) {
            String size = format.optString("size", "");
            int cross = size.indexOf('x');
            if (cross <= 0) return null;
            width = parseInt(size.substring(0, cross), 0);
            height = parseInt(size.substring(cross + 1), 0);
        }
        return width > 0 && height > 0 ? new int[]{width, height} : null;
    }

    /**
     * An Invidious format written the way the player answers write it, so the muxer of this
     * proxy can use it unchanged: "init": "0-739" becomes initRange {start, end} and so on.
     */
    private static JSONObject toPlayerFormat(JSONObject format) throws org.json.JSONException {
        JSONObject out = new JSONObject()
                .put("itag", parseInt(format.optString("itag", ""), 0))
                .put("mimeType", format.optString("type", ""))
                .put("contentLength", format.optString("clen", ""))
                .put("bitrate", parseInt(format.optString("bitrate", ""), 0))
                .put("initRange", range(format.optString("init", "")))
                .put("indexRange", range(format.optString("index", "")));
        int height = heightOf(format);
        if (height > 0) {
            int[] dimensions = dimensions(format);
            if (dimensions != null) {
                out.put("width", dimensions[0]);
                out.put("height", dimensions[1]);
            }
            out.put("qualityLabel", format.optString("qualityLabel", height + "p"));
            out.put("fps", parseInt(format.optString("fps", ""), 30));
        }
        return out;
    }

    private static JSONObject range(String value) throws org.json.JSONException {
        int dash = value.indexOf('-');
        if (dash < 0) return new JSONObject().put("start", "0").put("end", "0");
        return new JSONObject()
                .put("start", value.substring(0, dash).trim())
                .put("end", value.substring(dash + 1).trim());
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    static void clearMemory() {
        synchronized (STREAMS) {
            STREAMS.clear();
        }
    }
}
