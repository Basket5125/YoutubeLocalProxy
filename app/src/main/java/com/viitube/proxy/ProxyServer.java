package com.viitube.proxy;

import android.content.Context;
import fi.iki.elonen.NanoHTTPD;

import java.util.ArrayList;
import java.util.List;

/**
 * Router HTTP. Ścieżki rejestrujesz jak we Flasku, "*" = jeden dowolny segment (odpowiednik <param>).
 * Priorytet: registerDevice i most_popular muszą działać, żeby appka w ogóle wystartowała.
 */
public class ProxyServer extends NanoHTTPD {

    private final Context context;
    private final Config config;
    private final List<Route> routes = new ArrayList<Route>();

    /** Named, because the dexer of this build fails on an anonymous class that captures. */
    private static final class RequestThreads implements java.util.concurrent.ThreadFactory {
        private int count;

        @Override
        public synchronized Thread newThread(Runnable task) {
            Thread thread = new Thread(task, "proxy-request-" + (++count));
            thread.setDaemon(true);
            return thread;
        }
    }

    private static class Route {
        final String[] pattern;
        final Endpoint endpoint;

        Route(String path, Endpoint e) {
            pattern = path.replaceAll("^/", "").split("/");
            endpoint = e;
        }
    }

    public ProxyServer(int port, Context context, Config config) {
        super(port);
        this.context = context;
        this.config = config;
        // One thread per request is what NanoHTTPD does on its own, and the apps make a lot of
        // them; the threads are kept and reused here instead of being created and thrown away.
        setAsyncRunner(new PooledRunner());
        registerRoutes();
    }

    /**
     * Runs the connections on threads that are kept between them. The pool cannot be bounded:
     * a kept-alive connection holds its thread until the app closes it, so a limit would leave
     * the next request waiting for a connection that is only idle.
     */
    private static final class PooledRunner implements AsyncRunner {
        private final java.util.concurrent.ExecutorService threads =
                java.util.concurrent.Executors.newCachedThreadPool(new RequestThreads());
        private final java.util.List<ClientHandler> running =
                java.util.Collections.synchronizedList(new ArrayList<ClientHandler>());

        @Override
        public void closeAll() {
            for (ClientHandler handler : new ArrayList<ClientHandler>(running)) handler.close();
        }

        @Override
        public void closed(ClientHandler handler) {
            running.remove(handler);
        }

        @Override
        public void exec(ClientHandler handler) {
            running.add(handler);
            threads.execute(handler);
        }
    }

    public void register(String path, Endpoint endpoint) {
        routes.add(new Route(path, endpoint));
    }

    private void registerRoutes() {
        // --- priorytet: appka musi z tym wystartować ---
        // Google Play Music (the old skyjam API and its audio stream), backed by YouTube Music.
        register("/sj/**", new GpmEndpoint());
        register("/music/**", new GpmEndpoint());
        register("/art/**", new GpmEndpoint());
        register("/youtube/accounts/registerDevice", new RegisterDeviceEndpoint());
        register("/proxy/ytbt", new RegisterDeviceEndpoint());
        register("/proxy/token", new ProxyLoginEndpoint());
        register("/proxy/account", new ProxyLoginEndpoint());
        register("/proxy/signedin", new ProxyLoginEndpoint());
        register("/proxy/raw", new RawEndpoint());
        register("/proxy/icon/*", new IconEndpoint());
        register("/feeds/api/standardfeeds/*/most_popular", new MostPopularEndpoint());
        register("/feeds/api/standardfeeds/*/most_popular/*", new MostPopularEndpoint());
        register("/feeds/api/standardfeeds/*/*", new MostPopularEndpoint());
        register("/feeds/api/standardfeeds/*", new MostPopularEndpoint());
        register("/feeds/api/charts/live/events/live_now", new LiveEventsEndpoint());
        register("/feeds/api/videoCategories", new VideoCategoriesEndpoint());
        register("/feeds/api/videos/categories", new VideoCategoriesEndpoint());
        // The account of the patched GData apps (they sign in with the proxy's account); before
        // the generic users/* routes, which would take "default" for a channel name.
        register("/feeds/api/users", new GDataAccountEndpoint("users"));
        register("/feeds/api/users/default", new GDataAccountEndpoint("profile"));
        register("/feeds/api/users/default/*", new GDataAccountEndpoint("feed"));
        register("/feeds/api/users/default/*/*", new GDataAccountEndpoint("feed"));
        register("/feeds/api/users/*/favorites", new GDataAccountEndpoint("favorites"));
        register("/feeds/api/videos/*/ratings", new GDataAccountEndpoint("ratings"));
        register("/feeds/api/playlists/*/*", new GDataAccountEndpoint("playlist"));
        // YouTube 5.x's "What to watch": the Data API v3 in protobuf form.
        register("/youtube/v3/*", new DataApiV3Endpoint());
        register("/feeds/api/channels", new ChannelSearchEndpoint());
        register("/feeds/api/channels/*", new ChannelEndpoint("channel"));
        register("/feeds/api/videos", new InnertubeEndpoint("search"));
        register("/complete/search", new InnertubeEndpoint("suggestions"));
        register("/feeds/api/videos/*/comments", new InnertubeEndpoint("comments"));
        // Subtitles: the list of tracks of a video and the tracks themselves.
        register("/api/timedtext", new CaptionsEndpoint());
        register("/timedtext", new CaptionsEndpoint());
        register("/feeds/api/videos/*/captions", new CaptionsEndpoint("gdata"));
        register("/feeds/api/videos/*/related", new InnertubeEndpoint("related"));
        register("/feeds/api/users/*/uploads", new ChannelEndpoint("uploads"));
        register("/feeds/api/users/*/playlists", new ChannelEndpoint("playlists"));
        register("/feeds/api/users/*/playlists/*", new PlaylistEndpoint(true));
        register("/feeds/api/users/*/activity", new ChannelEndpoint("activity"));
        register("/feeds/api/users/*/events", new ChannelEndpoint("activity"));
        register("/feeds/api/events", new ChannelEndpoint("events"));
        register("/feeds/api/users/*", new ChannelEndpoint("channel"));
        register("/feeds/api/playlists/*", new PlaylistEndpoint());
        register("/video/*", new VideoRedirectEndpoint());

        // --- odtwarzanie: metadata + redirect na strumień (bez transkodowania) ---
        register("/feeds/api/videos/*", new VideoInfoEndpoint());
        // The signed-in 4.x/5.x apps ask the "player" projection of the same entry.
        register("/feeds/player/videos/*", new VideoInfoEndpoint());
        register("/get_video", new VideoRedirectEndpoint());
        register("/channel_fh264_getvideo", new VideoRedirectEndpoint());
        register("/get_480", new VideoRedirectEndpoint());
        register("/exp_hd", new VideoRedirectEndpoint());

        // --- second API: protobuf Innertube of the 2015-2016 YouTube apps (see YoutubeiEndpoint) ---
        register("/youtubei/v1/browse", new YoutubeiEndpoint("browse"));
        register("/youtubei/v1/next", new YoutubeiEndpoint("next"));
        register("/youtubei/v1/player", new YoutubeiEndpoint("player"));
        register("/youtubei/v1/search", new YoutubeiEndpoint("search"));
        register("/youtubei/v1/guide", new YoutubeiEndpoint("guide"));
        register("/youtubei/v1/navigation/resolve_url", new YoutubeiEndpoint("resolve_url"));
        register("/youtubei/v1/config", new YoutubeiEndpoint("config"));
        register("/youtubei/v1/account/accounts_list", new YoutubeiEndpoint("accounts_list"));
        register("/deviceregistration/v1/devices", new YoutubeiEndpoint("deviceregistration"));
        register("/c2dm/register3", new YoutubeiEndpoint("c2dm"));
        register("/device_204", new YoutubeiEndpoint("device_204"));
        // Everything else under /youtubei/v1 (liking, subscribing, notifications): answered with
        // an empty protobuf message rather than a 404, which the apps show as an error.
        // 10.x reads video comments from the Google+ API; answered from InnerTube comments.
        register("/plus/v1whitelisted/streams/http://www.youtube.com/*/activities/filtered", new PlusCommentsEndpoint());
        register("/plus/v1whitelisted/activities/*/comments", new PlusCommentsEndpoint());
        register("/youtubei/v1/*", new YoutubeiEndpoint("unknown"));
        register("/youtubei/v1/*/*", new YoutubeiEndpoint("unknown"));

        // --- reszta z oryginalnego skryptu: na razie "stub", dopisz wg wzorca z README ---
        StubEndpoint stub = new StubEndpoint();
        String[] notImplementedYet = {
                "/feeds/api/users/*/icon",
                "/feeds/tv/users/default",
                "/feeds/tv/users/default/subscriptions",
                "/feeds/tv/users/default/favorites",
                "/feeds/tv/users/default/playlists",
                "/feeds/tv/users/default/watch_later",
                "/feeds/tv/users/default/watch_history",
                "/feeds/api/users/default/watch_history"
        };
        for (String p : notImplementedYet) {
            register(p, stub);
        }
    }

    @Override
    public Response serve(IHTTPSession session) {
        String uri = session.getUri();
        String[] segments = uri.replaceAll("^/", "").split("/");

        // The GData apps sign in with the proxy's account and then send its token; a request
        // without it is the app signed out, and nothing of the account may be read for it. The
        // protobuf apps (/youtubei/) decide this themselves; the proxy's own pages and Play Music
        // have nothing to do with it.
        boolean gdata = !uri.startsWith("/youtubei/") && !uri.startsWith("/proxy/")
                && !uri.startsWith("/sj/") && !uri.startsWith("/music/") && !uri.startsWith("/art/");
        if (gdata) YouTubeAuth.setAnonymous(!GDataAccountEndpoint.authorized(session));
        try {
            return route(session, uri, segments);
        } finally {
            if (gdata) YouTubeAuth.setAnonymous(false);
        }
    }

    private Response route(IHTTPSession session, String uri, String[] segments) {
        for (Route r : routes) {
            String[] captured = match(r.pattern, segments);
            if (captured != null) {
                try {
                    return r.endpoint.handle(session, captured, config, context);
                } catch (Exception e) {
                    String error = safeErrorMessage(e);
                    android.util.Log.e("ProxyServer", "Request failed for " + uri + ": " + error);
                    return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain",
                            "error: " + error);
                }
            }
        }
        return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "not found: " + uri);
    }

    private String safeErrorMessage(Throwable error) {
        StringBuilder message = new StringBuilder();
        Throwable current = error;
        while (current != null) {
            if (message.length() > 0) message.append(" <- ");
            message.append(current.getClass().getSimpleName());
            String detail = current.getMessage();
            if (detail != null && !detail.isEmpty()) {
                detail = redact(detail, config.getInnertubeApiKey());
                detail = redact(detail, config.getYouTubeApiKey());
                message.append(": ").append(detail);
            }
            current = current.getCause();
        }
        return message.toString();
    }

    private static String redact(String value, String secret) {
        return secret == null || secret.isEmpty() ? value : value.replace(secret, "[redacted]");
    }

    private String[] match(String[] pattern, String[] segments) {
        // A trailing "**" matches the rest of the path, however deep: it is captured as one
        // joined segment, so a single endpoint can own a whole subtree (the Play Music API).
        boolean rest = pattern.length > 0 && pattern[pattern.length - 1].equals("**");
        if (rest ? segments.length < pattern.length - 1 : pattern.length != segments.length) {
            return null;
        }
        List<String> captured = new ArrayList<String>();
        int fixed = rest ? pattern.length - 1 : pattern.length;
        for (int i = 0; i < fixed; i++) {
            if (pattern[i].equals("*")) {
                captured.add(segments[i]);
            } else if (!pattern[i].equals(segments[i])) {
                return null;
            }
        }
        if (rest) {
            StringBuilder tail = new StringBuilder();
            for (int i = fixed; i < segments.length; i++) {
                if (tail.length() > 0) tail.append('/');
                tail.append(segments[i]);
            }
            captured.add(tail.toString());
        }
        return captured.toArray(new String[0]);
    }
}
