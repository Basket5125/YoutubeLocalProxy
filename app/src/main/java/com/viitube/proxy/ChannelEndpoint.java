package com.viitube.proxy;

import android.content.Context;
import fi.iki.elonen.NanoHTTPD;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class ChannelEndpoint implements Endpoint {

    private static final String UPLOADS_TAB_PARAMS = "EgZ2aWRlb3PyBgQKAjoA";
    private static final String PLAYLISTS_TAB_PARAMS = "EglwbGF5bGlzdHPyBgQKAkIA";
    /** The Posts (Community) tab, as the browse request selects it today. */
    private static final String POSTS_TAB_PARAMS = "EgVwb3N0c_IGBAoCSgA=";
    private final String mode;

    public ChannelEndpoint(String mode) {
        this.mode = mode;
    }

    @Override
    public NanoHTTPD.Response handle(NanoHTTPD.IHTTPSession session, String[] params,
                                    Config config, Context context) throws Exception {
        String baseUrl = "http://" + host(session);
        if ("events".equals(mode)) {
            // /feeds/api/events?author=NAME (yt2009: apkUserEvents)
            String author = session.getParms().get("author");
            if (author == null || author.trim().isEmpty()) return response(activityFeed(
                    new ArrayList<InnertubeEndpoint.Video>(), "", "", baseUrl));
            return cachedActivity(author.trim(), baseUrl, config, context);
        }

        String channelId = params.length > 0 ? params[0] : "";
        if (channelId.isEmpty()) {
            return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.BAD_REQUEST,
                    "text/plain", "missing channel id");
        }

        if ("uploads".equals(mode)) {
            int startIndex = parsePositiveInt(session.getParms().get("start-index"), 1, 1000);
            int maxResults = parsePositiveInt(session.getParms().get("max-results"), 25, 50);
            String cacheKey = channelId + "_" + startIndex + "_" + maxResults + "_" + host(session);
            java.io.File cache = HttpClient.cacheFile(context.getCacheDir(),
                    "uploads_metadata_v6", cacheKey);
            if (HttpClient.isFresh(cache, UPLOADS_MAX_AGE_MS)) {
                return response(HttpClient.readFile(cache));
            }
            try {
                boolean[] complete = {false};
                String feed = uploadsFeed(resolveChannelId(channelId, config), baseUrl,
                        startIndex, maxResults, config, context, complete);
                HttpClient.writeFeedCache(cache, feed, complete[0], UPLOADS_MAX_AGE_MS);
                return response(feed);
            } catch (Exception e) {
                if (cache.exists()) {
                    android.util.Log.w("ChannelEndpoint",
                            "Uploads refresh failed; serving cached feed for " + channelId, e);
                    return response(HttpClient.readFile(cache));
                }
                throw e;
            }
        }

        if ("activity".equals(mode)) {
            return cachedActivity(channelId, baseUrl, config, context);
        }

        if ("playlists".equals(mode)) {
            int startIndex = parsePositiveInt(session.getParms().get("start-index"), 1, 1000);
            int maxResults = parsePositiveInt(session.getParms().get("max-results"), 25, 50);
            java.io.File cache = HttpClient.cacheFile(context.getCacheDir(), "channel_playlists_v1",
                    channelId + "_" + startIndex + "_" + maxResults + "_" + host(session));
            if (HttpClient.isFresh(cache, 30L * 60 * 1000)) return response(HttpClient.readFile(cache));
            String resolvedId = resolveChannelId(channelId, config);
            String feed = playlistsFeed(resolvedId, baseUrl, startIndex, maxResults, config);
            HttpClient.writeFile(cache, feed);
            return response(feed);
        }

        if ("channel".equals(mode)) {
            // Profiles are requested often (search results, video pages) and change slowly;
            // the browse response behind them is large, so the finished entry is cached.
            java.io.File cache = HttpClient.cacheFile(context.getCacheDir(), "channel_entry_v4",
                    channelId + "_" + host(session));
            // Six hours: the 4.x/5.x guides ask for the profile of every subscription at start.
            if (HttpClient.isFresh(cache, 6L * 60 * 60 * 1000)) return response(HttpClient.readFile(cache));
            ChannelInfo info = fetchProfileInfo(resolveChannelId(channelId, config), config);
            String entry = channelEntry(info, baseUrl, false);
            HttpClient.writeFile(cache, entry);
            return response(entry);
        }
        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.NOT_FOUND, "text/plain", "not found");
    }

    private static boolean isChannelId(String id) {
        return id != null && id.matches("UC[A-Za-z0-9_-]{22}");
    }

    /** Resolves a legacy username or @handle to a UC channel id; returns the input when unknown. */
    static String resolveChannelId(String user, Config config) {
        if (user == null || isChannelId(user)) return user;
        String handle = user.startsWith("@") ? user : "@" + user;
        try {
            JSONObject payload = InnertubeEndpoint.context(config)
                    .put("url", "https://www.youtube.com/" + java.net.URLEncoder.encode(handle, "UTF-8"));
            JSONObject resolved = InnertubeEndpoint.request("navigation/resolve_url", payload, config);
            String browseId = findFirst(resolved, "browseId");
            if (isChannelId(browseId)) return browseId;
        } catch (Exception e) {
            android.util.Log.w("ChannelEndpoint", "Could not resolve channel " + user, e);
        }
        return user;
    }

    /** Forgets the channel profiles kept in memory (the Clear cache button). */
    static void clearMemory() {
        synchronized (COMMUNITY) {
            COMMUNITY.clear();
            COMMUNITY_AGE.clear();
        }
        synchronized (CHANNEL_INFO) {
            CHANNEL_INFO.clear();
        }
        synchronized (PROFILE_INFO) {
            PROFILE_INFO.clear();
        }
        synchronized (COMMENT_NAMES) {
            COMMENT_NAMES.clear();
        }
        synchronized (COMMENT_HANDLE_IDS) {
            COMMENT_HANDLE_IDS.clear();
        }
    }

    static final class Uploads {
        final List<InnertubeEndpoint.Video> videos = new ArrayList<InnertubeEndpoint.Video>();
        String channelName = "";
        boolean hasMore;
    }

    /**
     * Loads the newest {@code limit} uploads. The channel's "UU" uploads playlist lists every
     * public upload - regular videos, Shorts and past live streams - newest first, so it is
     * preferred over the Videos tab, which leaves Shorts out.
     */
    static Uploads loadUploads(String channelId, int limit, Config config) throws Exception {
        Uploads uploads = new Uploads();
        if (isChannelId(channelId)) {
            try {
                PlaylistEndpoint.Playlist playlist = PlaylistEndpoint.fetchPlaylist(
                        "UU" + channelId.substring(2), limit, config);
                for (InnertubeEndpoint.Video video : playlist.videos) {
                    if (!video.id.isEmpty() && !containsVideo(uploads.videos, video.id)) {
                        uploads.videos.add(video);
                    }
                }
                uploads.channelName = playlist.author;
                uploads.hasMore = playlist.hasMore;
            } catch (Exception e) {
                android.util.Log.w("ChannelEndpoint",
                        "Uploads playlist failed for " + channelId + "; using the Videos tab", e);
            }
        }
        if (uploads.videos.isEmpty()) loadUploadsTab(channelId, limit, config, uploads);
        for (InnertubeEndpoint.Video video : uploads.videos) {
            if (!uploads.channelName.isEmpty()) video.channel = uploads.channelName;
            if (isChannelId(channelId)) video.channelId = channelId;
        }
        return uploads;
    }

    /** The Videos tab's sort chips, in youtube.com's order: Latest, Popular, Oldest. */
    static final int SORT_POPULAR = 1;
    static final int SORT_OLDEST = 2;

    /**
     * The uploads in the order of one of the Videos tab's sort chips: the tab is loaded, the
     * chip's own continuation token fetched and paged like the tab itself.
     */
    static Uploads loadSortedUploads(String channelId, int sort, int limit, Config config)
            throws Exception {
        Uploads uploads = new Uploads();
        JSONObject tab = InnertubeEndpoint.request("browse", InnertubeEndpoint.context(config)
                .put("browseId", channelId).put("params", UPLOADS_TAB_PARAMS), config);
        List<JSONObject> chips = new ArrayList<JSONObject>();
        collectChips(tab, chips);
        String token = chips.size() > sort ? findFirst(chips.get(sort).opt("tapCommand"), "token") : "";
        if (token.isEmpty()) return sortLocally(channelId, sort, config);
        JSONObject first = InnertubeEndpoint.request("browse",
                InnertubeEndpoint.context(config).put("continuation", token), config);
        pageUploads(first, limit, config, uploads);
        for (InnertubeEndpoint.Video video : uploads.videos) {
            if (isChannelId(channelId)) video.channelId = channelId;
        }
        return uploads;
    }

    /**
     * Small channels get no sort chips from YouTube; their uploads (few enough to load at once)
     * are sorted here: oldest first, or by view count.
     */
    private static Uploads sortLocally(String channelId, int sort, Config config) throws Exception {
        Uploads uploads = loadUploads(channelId, 200, config);
        if (sort == SORT_OLDEST) {
            java.util.Collections.reverse(uploads.videos);
        } else {
            java.util.Collections.sort(uploads.videos, new ViewsDescending());
        }
        uploads.hasMore = false;
        return uploads;
    }

    private static final class ViewsDescending implements java.util.Comparator<InnertubeEndpoint.Video> {
        @Override
        public int compare(InnertubeEndpoint.Video a, InnertubeEndpoint.Video b) {
            long va = views(a.views);
            long vb = views(b.views);
            return va < vb ? 1 : va > vb ? -1 : 0;
        }

        private static long views(String text) {
            return text == null ? 0 : YoutubeiResponses.parseCount(text);
        }
    }

    private static void collectChips(Object node, List<JSONObject> out) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            JSONObject chip = object.optJSONObject("chipViewModel");
            if (chip == null) chip = object.optJSONObject("chipCloudChipRenderer");
            if (chip != null) {
                out.add(chip);
                return;
            }
            java.util.Iterator<String> names = object.keys();
            for (int i = 0; names != null && names.hasNext(); i++) {
                collectChips(object.opt(names.next()), out);
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) collectChips(array.opt(i), out);
        }
    }

    private static void loadUploadsTab(String channelId, int limit, Config config, Uploads uploads)
            throws Exception {
        String continuation = InnertubeEndpoint.browseContinuation(channelId, UPLOADS_TAB_PARAMS);
        JSONObject currentPage = InnertubeEndpoint.requestFast("browse",
                InnertubeEndpoint.context(config).put("continuation", continuation), config);
        pageUploads(currentPage, limit, config, uploads);
    }

    /** Reads the videos of a Videos tab answer and of its next pages, up to {@code limit}. */
    private static void pageUploads(JSONObject currentPage, int limit, Config config, Uploads uploads)
            throws Exception {
        String continuation = "";
        for (int page = 0; page < 40 && uploads.videos.size() < limit; page++) {
            JSONObject metadata = currentPage.optJSONObject("metadata");
            JSONObject channel = metadata == null ? null : metadata.optJSONObject("channelMetadataRenderer");
            if (channel != null) {
                String title = channel.optString("title", "");
                if (!title.isEmpty()) uploads.channelName = title;
            }

            Object items = uploadItems(currentPage);
            List<JSONObject> renderers = collectVideoRenderers(items, limit);
            for (JSONObject renderer : renderers) {
                InnertubeEndpoint.Video video = InnertubeEndpoint.parseVideo(renderer);
                if (video.id.isEmpty() || containsVideo(uploads.videos, video.id)) continue;
                uploads.videos.add(video);
            }

            continuation = findUploadContinuation(items);
            if (continuation.isEmpty() || uploads.videos.size() >= limit) break;
            JSONObject payload = InnertubeEndpoint.context(config).put("continuation", continuation);
            currentPage = InnertubeEndpoint.requestFast("browse", payload, config);
        }
        uploads.hasMore = !continuation.isEmpty();
    }

    private static JSONObject fetchBrowse(String channelId, String mode, Config config) throws Exception {
        JSONObject payload = InnertubeEndpoint.context(config).put("browseId", channelId);
        // "EglwbGF5bGlzdHM=" no longer selects the tab (YouTube answers with Home).
        if ("playlists".equals(mode)) payload.put("params", PLAYLISTS_TAB_PARAMS);
        return InnertubeEndpoint.request("browse", payload, config);
    }

    private static final long UPLOADS_MAX_AGE_MS = 10L * 60 * 1000;

    private static NanoHTTPD.Response cachedActivity(String author, String baseUrl, Config config,
                                                     Context context) throws Exception {
        java.io.File cache = HttpClient.cacheFile(context.getCacheDir(), "activity_v3",
                author + "_" + baseUrl);
        if (HttpClient.isFresh(cache, UPLOADS_MAX_AGE_MS)) return response(HttpClient.readFile(cache));
        boolean[] complete = {false};
        String feed = activity(author, resolveChannelId(author, config), baseUrl, config, context,
                complete);
        HttpClient.writeFeedCache(cache, feed, complete[0], UPLOADS_MAX_AGE_MS);
        return response(feed);
    }

    private static String activity(String author, String channelId, String baseUrl,
                                   Config config, Context context, boolean[] complete)
            throws Exception {
        Uploads uploads = loadUploads(channelId, 7, config);
        List<InnertubeEndpoint.Video> videos = uploads.videos.size() > 7
                ? new ArrayList<InnertubeEndpoint.Video>(uploads.videos.subList(0, 7)) : uploads.videos;
        complete[0] = InnertubeEndpoint.enrichVideos(videos, config, context);
        videos = InnertubeEndpoint.completeFeedVideos(videos);
        // The apps pass the channel id as "author"; show the channel's name instead.
        String name = uploads.channelName;
        if (name.isEmpty() && !videos.isEmpty()) name = videos.get(0).channel;
        if (name.isEmpty()) name = author;
        return activityFeed(videos, name, channelId, baseUrl);
    }

    /** Legacy user event feed, modelled on yt2009's gdata_activityEntry ("video_uploaded"). */
    static String activityFeed(List<InnertubeEndpoint.Video> videos, String author,
                                       String channelId, String baseUrl) {
        String safeBase = XmlUtil.escape(baseUrl);
        String safeAuthor = XmlUtil.escape(author);
        String feedId = safeBase + "/feeds/api/events?author="
                + XmlUtil.escape(channelId.isEmpty() ? author : channelId);
        StringBuilder xml = new StringBuilder("<?xml version='1.0' encoding='UTF-8'?>")
                .append("<feed xmlns='http://www.w3.org/2005/Atom'")
                .append(" xmlns:openSearch='http://a9.com/-/spec/opensearch/1.1/'")
                .append(" xmlns:gd='http://schemas.google.com/g/2005'")
                .append(" xmlns:yt='http://gdata.youtube.com/schemas/2007'")
                .append(" xmlns:media='http://search.yahoo.com/mrss/'>")
                .append("<id>").append(feedId).append("</id>")
                .append("<updated>").append(InnertubeEndpoint.utcNow()).append("</updated>")
                .append("<category scheme='http://schemas.google.com/g/2005#kind' term='http://gdata.youtube.com/schemas/2007#userEvent'/>")
                .append("<title type='text'>Activity of ").append(safeAuthor).append("</title>")
                .append("<logo>http://www.youtube.com/img/pic_youtubelogo_123x63.gif</logo>")
                .append("<author><name>YouTube</name><uri>http://www.youtube.com/</uri></author>")
                .append("<openSearch:totalResults>").append(videos.size()).append("</openSearch:totalResults>")
                .append("<openSearch:startIndex>1</openSearch:startIndex>")
                .append("<openSearch:itemsPerPage>").append(videos.size()).append("</openSearch:itemsPerPage>");
        for (InnertubeEndpoint.Video video : videos) {
            String id = XmlUtil.escape(video.id);
            String timestamp = XmlUtil.escape(InnertubeEndpoint.toAtomDate(video.published));
            String name = video.channel.isEmpty() ? author : video.channel;
            String userId = channelId.isEmpty() ? video.channelId : channelId;
            xml.append("<entry><id>tag:youtube.com,2008:video:").append(id).append("</id>")
                    .append("<updated>").append(timestamp).append("</updated>")
                    .append("<category scheme='http://schemas.google.com/g/2005#kind' term='")
                    .append("http://gdata.youtube.com/schemas/2007#userEvent'/>")
                    .append("<category scheme='http://gdata.youtube.com/schemas/2007/userevents.cat' term='video_uploaded'/>")
                    .append("<title>").append(XmlUtil.escape(video.title)).append("</title>")
                    .append("<yt:videoid>").append(id).append("</yt:videoid>")
                    // No yt:username: the apps read it as the event's target, like yt:videoid,
                    // and the later one won - tapping the video opened the channel's name.
                    // The apps fold events of one group into a single row: one group each.
                    .append("<yt:groupId>").append(id).append("</yt:groupId>")
                    .append("<author><name>").append(XmlUtil.escape(name)).append("</name><uri>")
                    .append(safeBase).append("/feeds/api/users/").append(XmlUtil.escape(userId))
                    .append("</uri><yt:userId>").append(XmlUtil.escape(userId)).append("</yt:userId></author>")
                    .append("<link rel='http://gdata.youtube.com/schemas/2007#video' href='")
                    .append(safeBase).append("/feeds/api/videos/").append(id).append("'>")
                    .append(InnertubeEndpoint.videoEntry(video, baseUrl))
                    .append("</link></entry>");
        }
        return xml.append("</feed>").toString();
    }

    /** Channel page details shared by the GData profile entry and the protobuf channel page. */
    static final class ChannelInfo {
        String id = "";
        String name = "";
        String description = "";
        String avatar = "";
        String banner = "";
        String subscribers = "";
        String uploads = "";
        /** From the channel's About panel; empty when YouTube did not give them. */
        String country = "";
        String views = "";
        String joined = "";
        /** Links of the About panel as {title, address}. */
        final List<String[]> links = new ArrayList<String[]>();
        /** YouTube's token for the About panel, read from the header's description. */
        String aboutToken = "";
        /** The Home tab's spotlight video (channelVideoPlayerRenderer), null when there is none. */
        InnertubeEndpoint.Video spotlight;
        /** The Home tab's shelves, in their order. */
        final List<HomeShelf> shelves = new ArrayList<HomeShelf>();
        boolean homeLoaded;
    }

    /** One shelf of a channel's Home tab: videos, playlists or channels under a title. */
    static final class HomeShelf {
        String title = "";
        final List<InnertubeEndpoint.Video> videos = new ArrayList<InnertubeEndpoint.Video>();
        final List<PlaylistSummary> playlists = new ArrayList<PlaylistSummary>();
        /** {channel id, name, avatar, subscribers, videos}. */
        final List<String[]> channels = new ArrayList<String[]>();

        boolean isEmpty() {
            return videos.isEmpty() && playlists.isEmpty() && channels.isEmpty();
        }
    }

    /**
     * The Home tab of youtube.com's channel page: the spotlight video and the shelves (New
     * uploads, Popular videos, the channel's playlists, featured channels). Post and Shorts
     * shelves are left out: the Community tab and the app have their own places for those.
     */
    private static void readHome(JSONObject root, ChannelInfo info) {
        JSONObject home = null;
        List<JSONObject> tabs = new ArrayList<JSONObject>();
        collectRenderers(root, new String[]{"tabRenderer"}, tabs, 20);
        for (JSONObject tab : tabs) {
            if (tab.optBoolean("selected", false) && tab.has("content")) {
                home = tab.optJSONObject("content");
                break;
            }
        }
        if (home == null) {
            android.util.Log.w("ChannelEndpoint", "Home tab unavailable for " + info.id);
            return;
        }
        JSONObject sectionList = home.optJSONObject("sectionListRenderer");
        if (sectionList == null) {
            android.util.Log.w("ChannelEndpoint", "Home sections unavailable for " + info.id);
            return;
        }
        JSONArray sections = sectionList.optJSONArray("contents");
        for (int i = 0; sections != null && i < sections.length(); i++) {
            JSONObject itemSection = sections.optJSONObject(i) == null
                    ? null : sections.optJSONObject(i).optJSONObject("itemSectionRenderer");
            JSONArray contents = itemSection == null ? null : itemSection.optJSONArray("contents");
            for (int j = 0; contents != null && j < contents.length(); j++) {
                JSONObject item = contents.optJSONObject(j);
                if (item == null) continue;
                JSONObject player = item.optJSONObject("channelVideoPlayerRenderer");
                if (player != null && info.spotlight == null) {
                    InnertubeEndpoint.Video video = new InnertubeEndpoint.Video();
                    video.id = player.optString("videoId", "");
                    video.title = text(player.optJSONObject("title"));
                    video.views = text(player.optJSONObject("viewCountText"));
                    video.published = text(player.optJSONObject("publishedTimeText"));
                    video.description = text(player.optJSONObject("description"));
                    video.channel = info.name;
                    video.channelId = info.id;
                    if (video.id.matches("[A-Za-z0-9_-]{11}")) info.spotlight = video;
                }
                info.homeLoaded = true;
                JSONObject shelf = item.optJSONObject("shelfRenderer");
                if (shelf != null) {
                    HomeShelf home1 = readShelf(shelf, info);
                    if (!home1.isEmpty()) info.shelves.add(home1);
                }
            }
        }
    }

    private static HomeShelf readShelf(JSONObject shelf, ChannelInfo info) {
        HomeShelf result = new HomeShelf();
        result.title = text(shelf.optJSONObject("title"));
        JSONObject content = shelf.optJSONObject("content");
        if (content == null) return result;
        List<JSONObject> channels = new ArrayList<JSONObject>();
        collectRenderers(content, new String[]{"gridChannelRenderer", "channelRenderer"}, channels, 30);
        for (JSONObject channel : channels) {
            String id = channel.optString("channelId", "");
            if (!id.matches("UC[A-Za-z0-9_-]{22}")) continue;
            String avatar = "";
            JSONObject thumbnail = channel.optJSONObject("thumbnail");
            JSONArray thumbnails = thumbnail == null ? null : thumbnail.optJSONArray("thumbnails");
            if (thumbnails != null && thumbnails.length() > 0) {
                avatar = InnertubeEndpoint.absoluteUrl(thumbnails.optJSONObject(thumbnails.length() - 1)
                        .optString("url", ""));
            }
            String subscribers = text(channel.optJSONObject("subscriberCountText"));
            String videos = text(channel.optJSONObject("videoCountText"));
            result.channels.add(new String[]{id, text(channel.optJSONObject("title")), avatar, subscribers, videos});
        }
        if (!result.channels.isEmpty()) return result;
        collectPlaylists(content, result.playlists);
        if (!result.playlists.isEmpty()) return result;
        for (JSONObject renderer : collectVideoRenderers(content, 30)) {
            // Lockups also stand for playlists and posts; only videos go in here.
            if (renderer.has("contentType")
                    && !"LOCKUP_CONTENT_TYPE_VIDEO".equals(renderer.optString("contentType"))) continue;
            InnertubeEndpoint.Video video = InnertubeEndpoint.parseVideo(renderer);
            if (video == null || video.id.isEmpty()) continue;
            if (video.channel.isEmpty()) video.channel = info.name;
            if (video.channelId.isEmpty()) video.channelId = info.id;
            result.videos.add(video);
        }
        return result;
    }

    /** Channel details from the channel's browse page (cached for an hour, like the profile). */
    static ChannelInfo fetchChannelInfo(String channelId, Config config) throws Exception {
        synchronized (CHANNEL_INFO) {
            Object[] cached = CHANNEL_INFO.get(channelId);
            if (cached != null && System.currentTimeMillis() - (Long) cached[1] < 60L * 60 * 1000) {
                return (ChannelInfo) cached[0];
            }
        }
        ChannelInfo info = readChannelInfo(fetchBrowse(channelId, "channel", config), channelId);
        loadAbout(info, config);
        if (info.homeLoaded) synchronized (CHANNEL_INFO) {
            CHANNEL_INFO.put(channelId, new Object[]{info, System.currentTimeMillis()});
        }
        return info;
    }

    /**
     * The details a GData profile shows: the header and the About panel, without the Home tab's
     * shelves, whose reading is most of the work. The apps ask for many profiles at once (the
     * 4.x guide one per subscription), so few are built at a time: a small heap holds two of
     * the large channel pages, not twenty.
     */
    static ChannelInfo fetchProfileInfo(String channelId, Config config) throws Exception {
        synchronized (CHANNEL_INFO) {
            Object[] cached = CHANNEL_INFO.get(channelId);
            if (cached != null && System.currentTimeMillis() - (Long) cached[1] < 60L * 60 * 1000) {
                return (ChannelInfo) cached[0];
            }
        }
        synchronized (PROFILE_INFO) {
            Object[] cached = PROFILE_INFO.get(channelId);
            if (cached != null && System.currentTimeMillis() - (Long) cached[1] < 60L * 60 * 1000) {
                return (ChannelInfo) cached[0];
            }
        }
        PROFILE_SLOTS.acquire();
        try {
            ChannelInfo info = readChannelInfo(fetchBrowse(channelId, "channel", config), channelId, false);
            loadAbout(info, config);
            synchronized (PROFILE_INFO) {
                PROFILE_INFO.put(channelId, new Object[]{info, System.currentTimeMillis()});
            }
            return info;
        } finally {
            PROFILE_SLOTS.release();
        }
    }

    /** A lightweight, cached public channel name for comments that only contain a handle. */
    static String commentAuthorName(String channelId, Config config) throws Exception {
        synchronized (COMMENT_NAMES) {
            String name = COMMENT_NAMES.get(channelId);
            if (name != null) return name;
        }
        PROFILE_SLOTS.acquire();
        try {
            ChannelInfo info = readChannelInfo(fetchBrowse(channelId, "channel", config), channelId, false);
            if (!info.name.isEmpty() && !info.name.startsWith("@")) {
                synchronized (COMMENT_NAMES) {
                    COMMENT_NAMES.put(channelId, info.name);
                }
            }
            return info.name;
        } finally {
            PROFILE_SLOTS.release();
        }
    }

    static String commentAuthorNameForHandle(String handle, Config config) throws Exception {
        String id;
        synchronized (COMMENT_HANDLE_IDS) {
            Object[] cached = COMMENT_HANDLE_IDS.get(handle);
            id = cached != null && System.currentTimeMillis() - (Long) cached[1] < 60L * 60 * 1000
                    ? (String) cached[0] : null;
        }
        if (id == null) {
            id = resolveChannelId(handle, config);
            if (!isChannelId(id)) return "";
            synchronized (COMMENT_HANDLE_IDS) {
                COMMENT_HANDLE_IDS.put(handle, new Object[]{id, System.currentTimeMillis()});
            }
        }
        return commentAuthorName(id, config);
    }

    private static final java.util.Map<String, Object[]> COMMENT_HANDLE_IDS =
            new java.util.LinkedHashMap<String, Object[]>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Object[]> eldest) {
                    return size() > MemoryBudget.entries(256);
                }
            };

    private static final java.util.Map<String, String> COMMENT_NAMES =
            new java.util.LinkedHashMap<String, String>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, String> eldest) {
                    return size() > MemoryBudget.entries(256);
                }
            };

    private static final java.util.concurrent.Semaphore PROFILE_SLOTS =
            new java.util.concurrent.Semaphore(MemoryBudget.SMALL_HEAP ? 2 : 4);

    private static final java.util.Map<String, Object[]> PROFILE_INFO =
            new java.util.LinkedHashMap<String, Object[]>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Object[]> eldest) {
                    return size() > MemoryBudget.entries(64);
                }
            };

    private static final java.util.Map<String, Object[]> CHANNEL_INFO =
            new java.util.LinkedHashMap<String, Object[]>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Object[]> eldest) {
                    return size() > MemoryBudget.entries(32);
                }
            };

    static ChannelInfo readChannelInfo(JSONObject root, String requestedId) {
        return readChannelInfo(root, requestedId, true);
    }

    /** @param withHome whether the Home tab's shelves are read too (the channel page needs them) */
    static ChannelInfo readChannelInfo(JSONObject root, String requestedId, boolean withHome) {
        JSONObject metadata = findObject(root, "channelMetadataRenderer");
        JSONObject header = findObject(root, "pageHeaderRenderer");
        if (header == null) header = findObject(root, "c4TabbedHeaderRenderer");
        JSONObject headerContent = header == null ? null : header.optJSONObject("content");
        JSONObject headerViewModel = headerContent == null
                ? null : headerContent.optJSONObject("pageHeaderViewModel");
        String id = metadata == null ? requestedId : metadata.optString("externalId", requestedId);
        String name = metadata == null ? "" : metadata.optString("title", "");
        if (name.isEmpty()) name = text(header == null ? null : header.optJSONObject("title"));
        if (name.isEmpty() && headerViewModel != null) {
            JSONObject title = headerViewModel.optJSONObject("title");
            JSONObject dynamicTitle = title == null ? null : title.optJSONObject("dynamicTextViewModel");
            name = text(dynamicTitle == null ? null : dynamicTitle.optJSONObject("text"));
        }
        String description = metadata == null ? "" : metadata.optString("description", "");
        if (description.isEmpty() && header != null) {
            description = text(header.optJSONObject("description"));
            if (description.isEmpty()) {
                JSONObject descriptionView = headerViewModel == null
                        ? null : headerViewModel.optJSONObject("description");
                description = text(descriptionView == null ? null : descriptionView.optJSONObject("descriptionPreviewViewModel"));
            }
        }
        String avatar = findAvatar(root);
        String subscriberCount = text(header == null ? null : header.optJSONObject("subscriberCountText"));
        String uploadsCount = text(header == null ? null : header.optJSONObject("videosCountText"));
        if (uploadsCount.isEmpty() && header != null) {
            uploadsCount = text(header.optJSONObject("videoCountText"));
        }
        if (headerViewModel != null) {
            JSONObject headerMetadata = headerViewModel.optJSONObject("metadata");
            JSONObject contentMetadata = headerMetadata == null
                    ? null : headerMetadata.optJSONObject("contentMetadataViewModel");
            JSONArray rows = contentMetadata == null ? null : contentMetadata.optJSONArray("metadataRows");
            if (rows != null) {
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.optJSONObject(i);
                    JSONArray parts = row == null ? null : row.optJSONArray("metadataParts");
                    if (parts == null) continue;
                    for (int j = 0; j < parts.length(); j++) {
                        JSONObject part = parts.optJSONObject(j);
                        JSONObject partText = part == null ? null : part.optJSONObject("text");
                        String value = partText == null ? "" : partText.optString("content", "");
                        String lower = value.toLowerCase(java.util.Locale.US);
                        if (subscriberCount.isEmpty() && lower.contains("subscriber")) {
                            subscriberCount = value;
                        }
                        if (uploadsCount.isEmpty() && lower.contains("video")) {
                            uploadsCount = value;
                        }
                    }
                }
            }
        }
        ChannelInfo info = new ChannelInfo();
        info.id = id;
        info.name = name;
        info.description = description;
        info.avatar = InnertubeEndpoint.absoluteUrl(avatar);
        info.banner = InnertubeEndpoint.absoluteUrl(findBanner(root));
        info.subscribers = subscriberCount;
        info.uploads = uploadsCount;
        // The "...more" of the header's description opens the About panel; its token loads it.
        if (headerViewModel != null) {
            info.aboutToken = findText(headerViewModel.optJSONObject("description"), "token");
        }
        if (withHome) try {
            readHome(root, info);
        } catch (RuntimeException e) {
            android.util.Log.w("ChannelEndpoint", "Home shelves unreadable for " + id + ": " + e);
        }
        return info;
    }

    /**
     * Fills in what the About panel has beyond the header: the full description, the country,
     * the view count, the date the channel was made and its links. One request, cached with the
     * rest of the channel's details; a failure leaves the header's data as it was.
     */
    private static void loadAbout(ChannelInfo info, Config config) {
        if (info.aboutToken.isEmpty()) return;
        try {
            JSONObject response = InnertubeEndpoint.requestFast("browse",
                    InnertubeEndpoint.context(config).put("continuation", info.aboutToken), config);
            JSONObject about = findObject(response, "aboutChannelViewModel");
            if (about == null) return;
            String description = about.optString("description", "");
            if (description.length() > info.description.length()) info.description = description;
            info.country = about.optString("country", "");
            info.views = about.optString("viewCountText", "");
            JSONObject joined = about.optJSONObject("joinedDateText");
            info.joined = joined == null ? "" : joined.optString("content", "");
            if (info.subscribers.isEmpty()) info.subscribers = about.optString("subscriberCountText", "");
            if (info.uploads.isEmpty()) info.uploads = about.optString("videoCountText", "");
            JSONArray links = about.optJSONArray("links");
            if (links != null) {
                for (int i = 0; i < links.length(); i++) {
                    JSONObject model = links.optJSONObject(i);
                    model = model == null ? null : model.optJSONObject("channelExternalLinkViewModel");
                    if (model == null) continue;
                    JSONObject title = model.optJSONObject("title");
                    JSONObject link = model.optJSONObject("link");
                    String address = link == null ? "" : link.optString("content", "");
                    if (address.isEmpty()) continue;
                    info.links.add(new String[]{title == null ? "" : title.optString("content", ""), address});
                }
            }
        } catch (Exception e) {
            android.util.Log.i("Channel", "about of " + info.id + " failed: " + e);
        }
    }

    /** Largest banner image (view-model header or the older c4TabbedHeaderRenderer). */
    private static String findBanner(JSONObject root) {
        JSONObject banner = findObject(root, "imageBannerViewModel");
        JSONObject image = banner == null ? null : banner.optJSONObject("image");
        JSONArray sources = image == null ? null : image.optJSONArray("sources");
        if (sources == null) {
            JSONObject header = findObject(root, "c4TabbedHeaderRenderer");
            JSONObject classic = header == null ? null : header.optJSONObject("banner");
            sources = classic == null ? null : classic.optJSONArray("thumbnails");
        }
        if (sources == null || sources.length() == 0) return "";
        JSONObject last = sources.optJSONObject(sources.length() - 1);
        return last == null ? "" : last.optString("url", "");
    }

    /**
     * The GData profile entry of a channel. {@code own} is the signed-in account's own profile
     * (users/default): it also links the feeds only the account itself has (watch later,
     * history, new subscription videos). The view count comes from the channel's About panel.
     */
    static String channelEntry(ChannelInfo info, String baseUrl, boolean own) {
        return channelEntry(info, baseUrl, own, true);
    }

    static String channelEntry(ChannelInfo info, String baseUrl, boolean own, boolean document) {
        String id = info.id;
        String now = InnertubeEndpoint.utcNow();
        String safeId = XmlUtil.escape(id);
        String safeName = XmlUtil.escape(info.name);
        String safeDescription = XmlUtil.escape(info.description);
        String safeUrl = XmlUtil.escape(baseUrl);
        String user = own ? "default" : safeId;
        String subscribers = XmlUtil.escape(numericCount(info.subscribers));
        // The About panel gives the full number ("1,234,567 views", "1 234 567 wyświetleń"):
        // its digits are the count, whatever the separators of the language.
        String views = info.views.replaceAll("[^0-9]", "");
        if (views.isEmpty()) views = "0";

        StringBuilder xml = new StringBuilder(document ? "<?xml version='1.0' encoding='UTF-8'?>" : "")
                .append("<entry");
        if (document) {
            xml.append(" xmlns='http://www.w3.org/2005/Atom'")
                    .append(" xmlns:media='http://search.yahoo.com/mrss/'")
                    .append(" xmlns:gd='http://schemas.google.com/g/2005'")
                    .append(" xmlns:yt='http://gdata.youtube.com/schemas/2007'");
        }
        xml.append(">")
                .append("<id>").append(safeUrl).append("/feeds/api/users/").append(safeId).append("</id>")
                .append("<published>2005-04-15T00:00:00.000Z</published>")
                .append("<updated>").append(now).append("</updated>")
                .append("<category scheme='http://schemas.google.com/g/2005#kind' term='http://gdata.youtube.com/schemas/2007#userProfile'/>")
                .append("<title type='text'>").append(safeName).append("</title>")
                .append("<summary>").append(safeDescription).append("</summary>")
                .append("<content type='text'>").append(safeDescription).append("</content>")
                .append("<link rel='alternate' type='text/html' href='https://www.youtube.com/channel/").append(safeId).append("'/>")
                .append("<link rel='self' type='application/atom+xml' href='").append(safeUrl)
                .append("/feeds/api/users/").append(user).append("?v=2'/>")
                .append("<author><name>").append(safeName).append("</name><uri>").append(safeUrl)
                .append("/feeds/api/users/").append(safeId).append("</uri></author>");
        appendFeedLink(xml, safeUrl, user, "contacts", "user.contacts", "0", true);
        appendFeedLink(xml, safeUrl, user, "inbox", "user.inbox", "", false);
        appendFeedLink(xml, safeUrl, user, "favorites", "user.favorites", "", false);
        appendFeedLink(xml, safeUrl, user, "playlists", "user.playlists", "", false);
        appendFeedLink(xml, safeUrl, user, "subscriptions", "user.subscriptions", "0", true);
        appendFeedLink(xml, safeUrl, user, "uploads", "user.uploads", numericCount(info.uploads), true);
        appendFeedLink(xml, safeUrl, user, "newsubscriptionvideos", "user.newsubscriptionvideos", "", false);
        // The 5.x channel page opens its Activity tab from this link (and crashes without it).
        xml.append("<gd:feedLink rel='http://gdata.youtube.com/schemas/2007#user.recentactivity' href='")
                .append(safeUrl).append("/feeds/api/events?author=").append(safeId).append("'/>");
        if (own) {
            appendFeedLink(xml, safeUrl, user, "watch_history", "user.watchhistory", "", false);
            appendFeedLink(xml, safeUrl, user, "watch_later", "user.watchlater", "", false);
        }
        xml.append("<yt:maxUploadDuration seconds='0'/>")
                .append("<yt:statistics lastWebAccess='").append(now)
                .append("' subscriberCount='").append(subscribers)
                .append("' videoWatchCount='0' viewCount='").append(views)
                .append("' totalUploadViews='").append(views).append("'/>")
                // 5.x apps read the channel id from the profile (subscribe button, channel page:
                // /feeds/api/channels/ID) and crash on an empty one; the channel parser reads
                // the subscriber count from yt:channelStatistics.
                .append("<yt:channelId>").append(safeId).append("</yt:channelId>")
                .append("<yt:channelStatistics subscriberCount='").append(subscribers)
                .append("' viewCount='").append(views).append("'/>");
        if (!info.avatar.isEmpty()) xml.append("<media:thumbnail url='").append(XmlUtil.escape(info.avatar)).append("'/>");
        xml.append("<yt:username display='").append(safeName).append("'>").append(safeId)
                .append("</yt:username></entry>");
        return xml.toString();
    }

    private static String uploadsFeed(String channelId, String baseUrl, int startIndex,
                                      int maxResults, Config config, Context context,
                                      boolean[] complete) throws Exception {
        int endIndex = startIndex + maxResults - 1;
        Uploads uploads = loadUploads(channelId, endIndex, config);
        List<InnertubeEndpoint.Video> allVideos = uploads.videos;
        int offset = Math.min(startIndex - 1, allVideos.size());
        int limit = Math.min(maxResults, allVideos.size() - offset);
        List<InnertubeEndpoint.Video> videos = new ArrayList<InnertubeEndpoint.Video>(
                allVideos.subList(offset, offset + limit));
        // Only the requested page is enriched; earlier entries are needed only for the offset.
        complete[0] = InnertubeEndpoint.enrichVideos(videos, config, context);
        String channelName = uploads.channelName;
        if (channelName.isEmpty()) {
            for (InnertubeEndpoint.Video video : videos) {
                if (!video.channel.isEmpty()) {
                    channelName = video.channel;
                    break;
                }
            }
        }
        videos = InnertubeEndpoint.completeFeedVideos(videos);
        if (channelName.isEmpty()) channelName = channelId;
        String feedUrl = baseUrl + "/feeds/api/users/" + channelId + "/uploads";
        boolean more = uploads.hasMore || allVideos.size() > offset + limit;
        String nextLink = !more || videos.isEmpty() ? ""
                : feedUrl + "?start-index=" + (startIndex + limit) + "&max-results=" + maxResults;
        return InnertubeEndpoint.buildFeed(videos, "Uploads from " + channelName, feedUrl, baseUrl,
                startIndex, nextLink);
    }

    private static Object uploadItems(JSONObject root) {
        JSONObject continuationContents = root.optJSONObject("continuationContents");
        JSONObject richGrid = continuationContents == null
                ? null : continuationContents.optJSONObject("richGridContinuation");
        Object items = richGrid == null ? null : richGrid.opt("contents");
        if (items == null) items = root.opt("onResponseReceivedActions");
        if (items == null) items = root.opt("onResponseReceivedEndpoints");
        return items == null ? root : items;
    }

    private static String findUploadContinuation(Object node) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            JSONObject renderer = object.optJSONObject("continuationItemRenderer");
            JSONObject endpoint = renderer == null ? null : renderer.optJSONObject("continuationEndpoint");
            JSONObject command = endpoint == null ? null : endpoint.optJSONObject("continuationCommand");
            if (command != null) {
                String token = command.optString("token", "");
                if (!token.isEmpty()) return token;
            }
            JSONObject viewModel = object.optJSONObject("continuationItemViewModel");
            if (viewModel != null) {
                String token = findFirst(viewModel.opt("continuationCommand"), "token");
                if (!token.isEmpty()) return token;
            }
            java.util.Iterator<String> names = object.keys();
            if (names != null) {
                for (int i = 0; names.hasNext(); i++) {
                    String token = findUploadContinuation(object.opt(names.next()));
                    if (!token.isEmpty()) return token;
                }
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                String token = findUploadContinuation(array.opt(i));
                if (!token.isEmpty()) return token;
            }
        }
        return "";
    }

    private static boolean containsVideo(List<InnertubeEndpoint.Video> videos, String id) {
        for (InnertubeEndpoint.Video video : videos) {
            if (id.equals(video.id)) return true;
        }
        return false;
    }

    private static int parsePositiveInt(String value, int fallback, int maximum) {
        if (value == null) return fallback;
        try {
            int parsed = Integer.parseInt(value.trim());
            if (parsed < 1) return fallback;
            return Math.min(parsed, maximum);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    /** One entry of a channel's Community tab. */
    static final class Post {
        String id = "";
        String author = "";
        String authorId = "";
        String avatar = "";
        String text = "";
        /** YouTube's own label, "1 month ago". */
        String published = "";
        String likes = "";
        /** How many comments the post has, as YouTube wrote it; empty when none. */
        String comments = "";
        /** The picture that goes with the post, when it has one. */
        String image = "";
        /** The same picture at full size, opened when it is tapped. */
        String imageFull = "";
        int imageWidth = 480;
        int imageHeight = 480;
        int imageFullWidth = 1440;
        int imageFullHeight = 1440;
        InnertubeEndpoint.Video video;
        DummyPoll poll;
        /** youtube.com's performCommentActionEndpoint tokens of the like and dislike toggles. */
        String likeAction = "";
        String unlikeAction = "";
        String dislikeAction = "";
        String undislikeAction = "";
        /** "LIKE", "DISLIKE" or "INDIFFERENT", for the signed-in account. */
        String voteStatus = "";
        /** The text as runs of {text, link address or null}. */
        final List<String[]> runs = new ArrayList<String[]>();
    }

    /** The action token of a like or dislike toggle: {default (do), toggled (undo)}. */
    private static String[] toggleActions(JSONObject buttons, String name) {
        JSONObject button = buttons == null ? null : buttons.optJSONObject(name);
        JSONObject toggle = button == null ? null : button.optJSONObject("toggleButtonRenderer");
        if (toggle == null) return new String[]{"", ""};
        return new String[]{
                findText(toggle.optJSONObject("defaultServiceEndpoint"), "action"),
                findText(toggle.optJSONObject("toggledServiceEndpoint"), "action")};
    }

    private static final java.util.regex.Pattern REDIRECT_TARGET = java.util.regex.Pattern.compile("[?&]q=([^&]+)");

    /** The address a run of youtube.com text links to, or null. */
    private static String runLink(JSONObject run) {
        JSONObject endpoint = run.optJSONObject("navigationEndpoint");
        if (endpoint == null) return null;
        JSONObject url = endpoint.optJSONObject("urlEndpoint");
        if (url != null) {
            String address = url.optString("url", "");
            // youtube.com/redirect?...&q=<the address>
            java.util.regex.Matcher target = REDIRECT_TARGET.matcher(address);
            if (address.contains("/redirect") && target.find()) {
                try {
                    return java.net.URLDecoder.decode(target.group(1), "UTF-8");
                } catch (java.io.UnsupportedEncodingException e) {
                    return address;
                }
            }
            return address.startsWith("/") ? "https://www.youtube.com" + address : address;
        }
        JSONObject watch = endpoint.optJSONObject("watchEndpoint");
        if (watch != null) return "https://www.youtube.com/watch?v=" + watch.optString("videoId", "");
        String path = findText(endpoint.optJSONObject("commandMetadata"), "url");
        return path.isEmpty() ? null : "https://www.youtube.com" + path;
    }

    /**
     * The posts of a channel's Community tab. They come as backstagePostThreadRenderer, each
     * holding a backstagePostRenderer with the text, who wrote it, when, and what is attached.
     */
    /** The posts of a channel, with YouTube's token for the ones after them. */
    static final class Posts {
        final List<Post> posts = new ArrayList<Post>();
        String continuation = "";
    }

    private static final long POSTS_MAX_AGE_MS = 15L * 60 * 1000;
    private static final java.util.Map<String, Posts> COMMUNITY =
            new java.util.LinkedHashMap<String, Posts>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Posts> eldest) {
                    return size() > MemoryBudget.entries(8);
                }
            };
    private static final java.util.Map<String, Long> COMMUNITY_AGE =
            new java.util.HashMap<String, Long>();

    static List<Post> loadCommunity(String channelId, int limit, Config config) throws Exception {
        return communityPage(channelId, limit, config).posts;
    }

    static Post postDetail(String params, Config config) throws Exception {
        if (params == null || !params.matches("[A-Za-z0-9_/%+=-]{1,8192}")) {
            throw new java.io.IOException("Invalid post parameters");
        }
        JSONObject response = InnertubeEndpoint.request("browse",
                InnertubeEndpoint.context(config).put("browseId", "FEpost_detail").put("params", params), config);
        JSONObject renderer = findObject(response, "backstagePostRenderer");
        if (renderer == null) throw new java.io.IOException("Community post not found");
        Post post = parsePost(renderer);
        String[] target = NotificationCommentPage.postContext(params);
        if (post.authorId.isEmpty()) post.authorId = target[0];
        if (post.id.isEmpty()) post.id = target[1];
        return post;
    }

    static void clearCommunity() {
        synchronized (COMMUNITY) {
            COMMUNITY.clear();
            COMMUNITY_AGE.clear();
        }
    }

    /**
     * At least {@code limit} posts of a channel, following YouTube's continuations. What has
     * been read is kept, so the next page of the endless list is one request.
     */
    static Posts communityPage(String channelId, int limit, Config config) throws Exception {
        Posts loaded;
        String cacheKey = channelId + (YouTubeAuth.signedIn() ? "_signed" : "_anonymous");
        synchronized (COMMUNITY) {
            Long age = COMMUNITY_AGE.get(cacheKey);
            loaded = COMMUNITY.get(cacheKey);
            if (loaded == null || age == null
                    || System.currentTimeMillis() - age.longValue() > POSTS_MAX_AGE_MS) {
                loaded = new Posts();
                COMMUNITY.put(cacheKey, loaded);
                COMMUNITY_AGE.put(cacheKey, Long.valueOf(System.currentTimeMillis()));
            }
        }
        synchronized (loaded) {
            boolean first = loaded.posts.isEmpty() && loaded.continuation.isEmpty();
            for (int request = 0; request < 5 && loaded.posts.size() < limit; request++) {
                if (!first && loaded.continuation.isEmpty()) break;
                JSONObject payload = first
                        ? InnertubeEndpoint.context(config).put("browseId", channelId)
                                .put("params", POSTS_TAB_PARAMS)
                        : InnertubeEndpoint.context(config).put("continuation", loaded.continuation);
                JSONObject page = InnertubeEndpoint.request("browse", payload, config);
                first = false;
                int before = loaded.posts.size();
                List<JSONObject> threads = new ArrayList<JSONObject>();
                collectRenderers(page, new String[]{"backstagePostRenderer"}, threads,
                        limit + POSTS_PER_PAGE);
                for (JSONObject renderer : threads) {
                    Post post = parsePost(renderer);
                    if (post.authorId.isEmpty()) post.authorId = channelId;
                    if (post.text.isEmpty() && post.image.isEmpty() && post.poll == null) continue;
                    if (containsPost(loaded.posts, post.id)) continue;
                    loaded.posts.add(post);
                }
                loaded.continuation = findUploadContinuation(page);
                if (loaded.posts.size() == before) {
                    loaded.continuation = "";
                    break;
                }
            }
            return loaded;
        }
    }

    /** Posts asked for at a time. */
    static final int POSTS_PER_PAGE = 10;

    private static boolean containsPost(List<Post> posts, String id) {
        if (id.isEmpty()) return false;
        for (Post post : posts) {
            if (id.equals(post.id)) return true;
        }
        return false;
    }

    private static Post parsePost(JSONObject renderer) {
        Post post = new Post();
        post.id = renderer.optString("postId", "");
        post.author = textOf(renderer.optJSONObject("authorText"));
        post.authorId = findText(renderer.optJSONObject("authorEndpoint"), "browseId");
        post.avatar = InnertubeEndpoint.absoluteUrl(firstThumbnail(renderer.optJSONObject("authorThumbnail")));
        post.text = textOf(renderer.optJSONObject("contentText"));
        post.published = textOf(renderer.optJSONObject("publishedTimeText"));
        if (post.published.isEmpty()) {
            post.published = textOf(renderer.optJSONObject("publishedTime"));
        }
        if (post.published.isEmpty()) {
            // The newer answers write it inside the line that also carries the author.
            post.published = findText(renderer.optJSONObject("publishedTimeText"), "simpleText");
        }
        post.likes = textOf(renderer.optJSONObject("voteCount"));
        JSONObject reply = findObject(renderer.optJSONObject("actionButtons"), "replyButton");
        JSONObject replyButton = reply == null ? null : reply.optJSONObject("buttonRenderer");
        post.comments = replyButton == null ? "" : textOf(replyButton.optJSONObject("text"));
        JSONObject attachment = renderer.optJSONObject("backstageAttachment");
        post.video = postVideo(attachment);
        JSONObject poll = attachment == null ? null : attachment.optJSONObject("pollRenderer");
        if (poll == null && attachment != null) poll = attachment.optJSONObject("backstagePollRenderer");
        if (poll != null) post.poll = parseDemoPoll(poll);
        JSONObject image = attachment == null ? null : attachment.optJSONObject("backstageImageRenderer");
        if (image != null) {
            // Not the largest copy: the apps draw a post at the width of the screen, and the
            // biggest one of these is a few thousand pixels wide for nothing.
            JSONObject preview = thumbnailAbout(image.optJSONObject("image"), 480);
            JSONObject full = thumbnailAbout(image.optJSONObject("image"), 1440);
            if (preview != null) {
                post.image = InnertubeEndpoint.absoluteUrl(preview.optString("url", ""));
                int width = preview.optInt("width", 0), height = preview.optInt("height", 0);
                if (width > 0 && height > 0) {
                    post.imageWidth = width;
                    post.imageHeight = height;
                }
            }
            if (full != null) {
                post.imageFull = InnertubeEndpoint.absoluteUrl(full.optString("url", ""));
                int width = full.optInt("width", 0), height = full.optInt("height", 0);
                if (width > 0 && height > 0) {
                    post.imageFullWidth = width;
                    post.imageFullHeight = height;
                }
            }
            if (preview != null && full != null) {
                if (preview.optInt("width", 0) <= 0 || preview.optInt("height", 0) <= 0) {
                    post.imageWidth = post.imageFullWidth;
                    post.imageHeight = post.imageFullHeight;
                }
                if (full.optInt("width", 0) <= 0 || full.optInt("height", 0) <= 0) {
                    post.imageFullWidth = post.imageWidth;
                    post.imageFullHeight = post.imageHeight;
                }
            }
        }
        JSONObject buttons = findObject(renderer.optJSONObject("actionButtons"), "commentActionButtonsRenderer");
        String[] like = toggleActions(buttons, "likeButton");
        String[] dislike = toggleActions(buttons, "dislikeButton");
        post.likeAction = like[0];
        post.unlikeAction = like[1];
        post.dislikeAction = dislike[0];
        post.undislikeAction = dislike[1];
        post.voteStatus = renderer.optString("voteStatus", "");
        JSONObject content = renderer.optJSONObject("contentText");
        JSONArray runs = content == null ? null : content.optJSONArray("runs");
        for (int i = 0; runs != null && i < runs.length(); i++) {
            JSONObject run = runs.optJSONObject(i);
            if (run != null) post.runs.add(new String[]{run.optString("text", ""), runLink(run)});
        }
        return post;
    }

    private static InnertubeEndpoint.Video postVideo(JSONObject attachment) {
        if (attachment == null) return null;
        JSONObject video = attachment.optJSONObject("videoRenderer");
        if (video == null) video = attachment.optJSONObject("compactVideoRenderer");
        if (video == null) return null;
        InnertubeEndpoint.Video parsed = InnertubeEndpoint.parseVideo(video, false);
        return InnertubeEndpoint.isValidVideoId(parsed.id) ? parsed : null;
    }

    private static DummyPoll parseDemoPoll(JSONObject poll) {
        DummyPoll parsed = new DummyPoll();
        parsed.totalVotes = textOf(poll.optJSONObject("totalVotes"));
        JSONArray choices = poll.optJSONArray("choices");
        for (int i = 0; choices != null && i < choices.length(); i++) {
            JSONObject item = choices.optJSONObject(i);
            if (item == null || textOf(item.optJSONObject("text")).isEmpty()) {
                android.util.Log.w("ChannelEndpoint", "Cannot display a poll without text choices");
                return null;
            }
            DummyPoll.Choice choice = new DummyPoll.Choice();
            choice.text = textOf(item.optJSONObject("text"));
            double current = pollRatio(item, "voteRatio", "votePercentage", Double.NaN);
            choice.selected = pollRatio(item, "voteRatioIfSelected", "votePercentageIfSelected", current);
            choice.notSelected = pollRatio(item, "voteRatioIfNotSelected", "votePercentageIfNotSelected", current);
            parsed.choices.add(choice);
        }
        if (parsed.choices.size() < 2) {
            android.util.Log.w("ChannelEndpoint", "Cannot display a poll with fewer than two choices");
            return null;
        }
        return parsed;
    }

    private static double pollRatio(JSONObject item, String ratioName, String percentageName,
                                    double fallback) {
        double ratio = item.optDouble(ratioName, Double.NaN);
        if (!Double.isNaN(ratio)) return ratio;
        String percentage = textOf(item.optJSONObject(percentageName)).trim();
        if (!percentage.endsWith("%")) return fallback;
        try {
            return Double.parseDouble(percentage.substring(0, percentage.length() - 1)
                    .trim().replace(',', '.')) / 100;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    /** "runs" or "simpleText", whichever the answer used. */
    private static String textOf(JSONObject value) {
        if (value == null) return "";
        JSONArray runs = value.optJSONArray("runs");
        if (runs == null) return value.optString("simpleText", "");
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < runs.length(); i++) {
            JSONObject run = runs.optJSONObject(i);
            if (run != null) text.append(run.optString("text", ""));
        }
        return text.toString();
    }

    private static String firstThumbnail(JSONObject holder) {
        JSONArray thumbs = holder == null ? null : holder.optJSONArray("thumbnails");
        JSONObject first = thumbs == null || thumbs.length() == 0 ? null : thumbs.optJSONObject(0);
        return first == null ? "" : first.optString("url", "");
    }

    /** The copy of a picture closest to {@code wanted} pixels wide. */
    private static JSONObject thumbnailAbout(JSONObject holder, int wanted) {
        JSONArray thumbs = holder == null ? null : holder.optJSONArray("thumbnails");
        if (thumbs == null || thumbs.length() == 0) return null;
        JSONObject best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (int i = 0; i < thumbs.length(); i++) {
            JSONObject thumb = thumbs.optJSONObject(i);
            if (thumb == null || thumb.optString("url", "").isEmpty()) continue;
            int width = thumb.optInt("width", 0);
            int distance = width <= 0 ? wanted : Math.abs(width - wanted);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = thumb;
            }
        }
        return best;
    }


    private static String findText(Object node, String key) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            if (object.has(key)) return object.optString(key, "");
            java.util.Iterator<String> names = object.keys();
            if (names != null) for (int i = 0; names.hasNext(); i++) {
                String found = findText(object.opt(names.next()), key);
                if (!found.isEmpty()) return found;
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                String found = findText(array.opt(i), key);
                if (!found.isEmpty()) return found;
            }
        }
        return "";
    }

    static final class ChannelPlaylists {
        final List<PlaylistSummary> playlists = new ArrayList<PlaylistSummary>();
        String channelName = "";
        String continuation = "";
    }

    /** At least {@code limit} playlists of the channel's Playlists tab (when it has that many). */
    static final int PLAYLISTS_PER_PAGE = 20;

    static ChannelPlaylists loadPlaylists(String channelId, int limit, Config config) throws Exception {
        ChannelPlaylists loaded = new ChannelPlaylists();
        JSONObject page = fetchBrowse(channelId, "playlists", config);
        JSONObject metadata = findObject(page, "channelMetadataRenderer");
        if (metadata != null) loaded.channelName = metadata.optString("title", "");
        for (int i = 0; i < 10; i++) {
            Object items = i == 0 ? page : uploadItems(page);
            collectPlaylists(items, loaded.playlists);
            loaded.continuation = findUploadContinuation(items);
            if (loaded.continuation.isEmpty() || loaded.playlists.size() >= limit) break;
            page = InnertubeEndpoint.request("browse",
                    InnertubeEndpoint.context(config).put("continuation", loaded.continuation), config);
        }
        return loaded;
    }

    static final class PlaylistSummary {
        String id = "";
        String title = "";
        String count = "0";
        String firstVideoId = "";
        String thumbnail = "";
    }

    /** Channel playlists, modelled on yt2009's userPlaylists / gdata_playlistEntry. */
    private static String playlistsFeed(String channelId, String baseUrl, int startIndex,
                                        int maxResults, Config config) throws Exception {
        int endIndex = startIndex + maxResults - 1;
        ChannelPlaylists loaded = loadPlaylists(channelId, endIndex, config);
        List<PlaylistSummary> all = loaded.playlists;
        String continuation = loaded.continuation;
        String channelName = loaded.channelName;
        if (channelName.isEmpty()) channelName = channelId;
        int offset = Math.min(startIndex - 1, all.size());
        int limit = Math.min(maxResults, all.size() - offset);
        List<PlaylistSummary> playlists = all.subList(offset, offset + limit);

        String safeBase = XmlUtil.escape(baseUrl);
        String safeChannel = XmlUtil.escape(channelId);
        String safeName = XmlUtil.escape(channelName);
        String userUrl = safeBase + "/feeds/api/users/" + safeChannel;
        StringBuilder xml = new StringBuilder("<?xml version='1.0' encoding='UTF-8'?>")
                .append("<feed xmlns='http://www.w3.org/2005/Atom' xmlns:media='http://search.yahoo.com/mrss/'")
                .append(" xmlns:openSearch='http://a9.com/-/spec/opensearch/1.1/'")
                .append(" xmlns:gd='http://schemas.google.com/g/2005' xmlns:yt='http://gdata.youtube.com/schemas/2007'>")
                .append("<id>").append(userUrl).append("/playlists</id>")
                .append("<updated>").append(InnertubeEndpoint.utcNow()).append("</updated>")
                .append("<category scheme='http://schemas.google.com/g/2005#kind' term='http://gdata.youtube.com/schemas/2007#playlistLink'/>")
                .append("<title type='text'>Playlists of ").append(safeName).append("</title>")
                .append("<logo>http://www.youtube.com/img/pic_youtubelogo_123x63.gif</logo>")
                .append("<link rel='related' type='application/atom+xml' href='").append(userUrl).append("'/>")
                .append("<author><name>").append(safeName).append("</name><uri>").append(userUrl).append("</uri></author>")
                .append("<openSearch:totalResults>")
                .append(continuation.isEmpty() ? all.size() : Math.max(all.size(), endIndex + 1))
                .append("</openSearch:totalResults>")
                .append("<openSearch:startIndex>").append(startIndex).append("</openSearch:startIndex>")
                .append("<openSearch:itemsPerPage>").append(maxResults).append("</openSearch:itemsPerPage>");
        if (!playlists.isEmpty() && (!continuation.isEmpty() || all.size() > offset + limit)) {
            xml.append("<link rel='next' type='application/atom+xml' href='").append(userUrl)
                    .append("/playlists?start-index=").append(startIndex + limit)
                    .append("&amp;max-results=").append(maxResults).append("'/>");
        }
        for (PlaylistSummary playlist : playlists) {
            String id = XmlUtil.escape(playlist.id);
            String count = XmlUtil.escape(playlist.count);
            String userPlaylistUrl = userUrl + "/playlists/" + id;
            String playlistUrl = safeBase + "/feeds/api/playlists/" + id;
            xml.append("<entry><id>").append(userPlaylistUrl).append("</id>")
                    .append("<playlistId>").append(id).append("</playlistId>")
                    .append("<yt:playlistId>").append(id).append("</yt:playlistId>")
                    .append("<published>2008-08-25T10:05:58.000-07:00</published>")
                    .append("<updated>").append(InnertubeEndpoint.utcNow()).append("</updated>")
                    .append("<category scheme='http://schemas.google.com/g/2005#kind' term='http://gdata.youtube.com/schemas/2007#playlistLink'/>")
                    .append("<title type='text'>").append(XmlUtil.escape(playlist.title)).append("</title>")
                    .append("<content type='text' src='").append(userPlaylistUrl).append("'>None</content>")
                    .append("<link rel='related' type='application/atom+xml' href='").append(userUrl).append("'/>")
                    .append("<link rel='alternate' type='text/html' href='https://www.youtube.com/playlist?list=")
                    .append(id).append("'/>")
                    .append("<link rel='self' type='application/atom+xml' href='").append(userPlaylistUrl).append("'/>")
                    .append("<author><name>").append(safeName).append("</name><uri>").append(userUrl)
                    .append("</uri><yt:userId>").append(safeChannel).append("</yt:userId></author>")
                    .append("<gd:feedLink rel='http://gdata.youtube.com/schemas/2007#playlist' href='")
                    .append(playlistUrl).append("' countHint='").append(count).append("'/>")
                    .append("<yt:description>None</yt:description><yt:countHint>").append(count)
                    .append("</yt:countHint><summary></summary><media:group>");
            if (!playlist.firstVideoId.isEmpty()) {
                for (String quality : new String[]{"default", "mqdefault", "hqdefault"}) {
                    xml.append("<media:thumbnail url='https://i.ytimg.com/vi/")
                            .append(XmlUtil.escape(playlist.firstVideoId)).append("/").append(quality)
                            .append(".jpg' yt:name='").append(quality).append("'/>");
                }
            } else if (!playlist.thumbnail.isEmpty()) {
                xml.append("<media:thumbnail url='").append(XmlUtil.escape(playlist.thumbnail))
                        .append("' yt:name='hqdefault'/>");
            }
            xml.append("<media:title type='plain'>").append(XmlUtil.escape(playlist.title)).append("</media:title>")
                    .append("</media:group></entry>");
        }
        return xml.append("</feed>").toString();
    }

    private static final java.util.regex.Pattern VIDEO_COUNT = java.util.regex.Pattern.compile(
            "([0-9][0-9,.]*)\\s*(?:videos?|episodes?|lessons?)", java.util.regex.Pattern.CASE_INSENSITIVE);

    /** Collects classic playlist renderers and the current lockupViewModel playlist cards. */
    private static void collectPlaylists(Object node, List<PlaylistSummary> result) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            for (String key : new String[]{"gridPlaylistRenderer", "playlistRenderer",
                    "compactPlaylistRenderer"}) {
                JSONObject renderer = object.optJSONObject(key);
                if (renderer == null) continue;
                PlaylistSummary playlist = new PlaylistSummary();
                playlist.id = renderer.optString("playlistId", "");
                playlist.title = text(renderer.optJSONObject("title"));
                String count = text(renderer.optJSONObject("videoCountText"));
                if (count.isEmpty()) count = text(renderer.optJSONObject("videoCountShortText"));
                if (count.isEmpty()) count = renderer.optString("videoCount", "");
                playlist.count = numericCount(count);
                playlist.firstVideoId = findFirst(renderer, "videoId");
                addPlaylist(result, playlist);
            }
            JSONObject lockup = object.optJSONObject("lockupViewModel");
            String type = lockup == null ? "" : lockup.optString("contentType", "");
            if ("LOCKUP_CONTENT_TYPE_PLAYLIST".equals(type) || "LOCKUP_CONTENT_TYPE_PODCAST".equals(type)
                    || "LOCKUP_CONTENT_TYPE_COURSE".equals(type)) {
                PlaylistSummary playlist = new PlaylistSummary();
                playlist.id = lockup.optString("contentId", "");
                JSONObject metadata = lockup.optJSONObject("metadata");
                JSONObject lockupMetadata = metadata == null
                        ? null : metadata.optJSONObject("lockupMetadataViewModel");
                JSONObject title = lockupMetadata == null ? null : lockupMetadata.optJSONObject("title");
                playlist.title = title == null ? "" : title.optString("content", "");
                // The "12 videos" badge sits on the thumbnail; search it before the title text.
                String count = findMatchingString(lockup.opt("contentImage"), VIDEO_COUNT);
                if (count.isEmpty()) count = findMatchingString(lockup.opt("metadata"), VIDEO_COUNT);
                playlist.count = numericCount(count);
                playlist.firstVideoId = findFirst(lockup, "videoId");
                JSONObject sources = findObject(lockup, "image");
                JSONArray images = sources == null ? null : sources.optJSONArray("sources");
                JSONObject image = images == null || images.length() == 0
                        ? null : images.optJSONObject(images.length() - 1);
                if (image != null) playlist.thumbnail = image.optString("url", "");
                addPlaylist(result, playlist);
            }
            java.util.Iterator<String> names = object.keys();
            if (names != null) for (int i = 0; names.hasNext(); i++) {
                String key = names.next();
                if ("lockupViewModel".equals(key)) continue;
                collectPlaylists(object.opt(key), result);
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) collectPlaylists(array.opt(i), result);
        }
    }

    private static void addPlaylist(List<PlaylistSummary> result, PlaylistSummary playlist) {
        if (playlist.id.startsWith("VL")) playlist.id = playlist.id.substring(2);
        if (playlist.id.isEmpty() || !playlist.id.matches("[A-Za-z0-9_-]+")) return;
        for (PlaylistSummary existing : result) if (existing.id.equals(playlist.id)) return;
        if (playlist.title.isEmpty()) playlist.title = "Playlist";
        result.add(playlist);
    }

    private static String findMatchingString(Object node, java.util.regex.Pattern pattern) {
        if (node instanceof String) {
            return pattern.matcher((String) node).find() ? (String) node : "";
        }
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            java.util.Iterator<String> names = object.keys();
            if (names != null) for (int i = 0; names.hasNext(); i++) {
                String found = findMatchingString(object.opt(names.next()), pattern);
                if (!found.isEmpty()) return found;
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                String found = findMatchingString(array.opt(i), pattern);
                if (!found.isEmpty()) return found;
            }
        }
        return "";
    }

    private static List<JSONObject> collectVideoRenderers(Object root, int limit) {
        List<JSONObject> result = new ArrayList<JSONObject>();
        collectRenderers(root, new String[]{"videoRenderer", "gridVideoRenderer", "compactVideoRenderer",
                "videoWithContextRenderer", "lockupViewModel"}, result, limit);
        return result;
    }

    private static void collectRenderers(Object node, String[] keys, List<JSONObject> result, int limit) {
        if (result.size() >= limit) return;
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            for (String key : keys) {
                JSONObject renderer = object.optJSONObject(key);
                if (renderer != null && !result.contains(renderer)) result.add(renderer);
            }
            java.util.Iterator<String> names = object.keys();
            if (names != null) for (int i = 0; names.hasNext() && result.size() < limit; i++)
                collectRenderers(object.opt(names.next()), keys, result, limit);
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length() && result.size() < limit; i++)
                collectRenderers(array.opt(i), keys, result, limit);
        }
    }

    private static JSONObject findObject(Object node, String key) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            JSONObject found = object.optJSONObject(key);
            if (found != null) return found;
            java.util.Iterator<String> names = object.keys();
            if (names != null) for (int i = 0; names.hasNext(); i++) {
                found = findObject(object.opt(names.next()), key);
                if (found != null) return found;
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                JSONObject found = findObject(array.opt(i), key);
                if (found != null) return found;
            }
        }
        return null;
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

    private static String findAvatar(Object node) {
        JSONObject avatarViewModel = findObject(node, "avatarViewModel");
        JSONObject avatarImage = avatarViewModel == null ? null : avatarViewModel.optJSONObject("image");
        JSONArray avatarSources = avatarImage == null ? null : avatarImage.optJSONArray("sources");
        if (avatarSources != null && avatarSources.length() > 0) {
            JSONObject last = avatarSources.optJSONObject(avatarSources.length() - 1);
            if (last != null) return last.optString("url", "");
        }
        JSONObject renderer = findObject(node, "avatar");
        if (renderer == null) return "";
        JSONArray sources = renderer.optJSONArray("sources");
        if (sources == null || sources.length() == 0) {
            JSONObject image = renderer.optJSONObject("image");
            sources = image == null ? null : image.optJSONArray("sources");
        }
        if (sources == null || sources.length() == 0) {
            JSONObject viewModel = renderer.optJSONObject("avatarViewModel");
            JSONObject image = viewModel == null ? null : viewModel.optJSONObject("image");
            sources = image == null ? null : image.optJSONArray("sources");
        }
        if (sources == null || sources.length() == 0) return "";
        JSONObject last = sources.optJSONObject(sources.length() - 1);
        return last == null ? "" : last.optString("url", "");
    }

    private static String text(JSONObject renderer) {
        if (renderer == null) return "";
        String simple = renderer.optString("simpleText", "");
        if (!simple.isEmpty()) return simple;
        JSONArray runs = renderer.optJSONArray("runs");
        if (runs == null) return "";
        StringBuilder value = new StringBuilder();
        for (int i = 0; i < runs.length(); i++) {
            JSONObject run = runs.optJSONObject(i);
            if (run != null) value.append(run.optString("text", ""));
        }
        return value.toString();
    }

    private static String numericCount(String text) {
        if (text == null || text.trim().isEmpty()) return "0";
        String value = text.trim().toLowerCase(java.util.Locale.US).replace(",", "");
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("([0-9]+(?:\\.[0-9]+)?)\\s*([kmb]?)")
                .matcher(value);
        if (!matcher.find()) return "0";
        try {
            double count = Double.parseDouble(matcher.group(1));
            String suffix = matcher.group(2);
            if ("k".equals(suffix)) count *= 1_000d;
            else if ("m".equals(suffix)) count *= 1_000_000d;
            else if ("b".equals(suffix)) count *= 1_000_000_000d;
            return Long.toString(Math.round(count));
        } catch (NumberFormatException ignored) {
            return "0";
        }
    }

    private static void appendFeedLink(StringBuilder xml, String baseUrl, String channelId,
                                       String path, String relation, String count, boolean countHint) {
        xml.append("<gd:feedLink rel='http://gdata.youtube.com/schemas/2007#")
                .append(relation).append("' href='").append(baseUrl).append("/feeds/api/users/")
                .append(channelId).append("/").append(path).append("'");
        if (countHint) xml.append(" countHint='").append(XmlUtil.escape(count)).append("'");
        xml.append("/>");
    }

    private static String host(NanoHTTPD.IHTTPSession session) {
        String host = session.getHeaders().get("host");
        return host == null || host.isEmpty() ? "127.0.0.1" : host;
    }

    private static NanoHTTPD.Response response(String body) {
        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK,
                "application/atom+xml; charset=utf-8", body);
    }
}
