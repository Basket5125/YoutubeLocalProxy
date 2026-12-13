package com.viitube.proxy;

import android.content.Context;

import fi.iki.elonen.NanoHTTPD;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The signed-in account in the GData YouTube apps (versions 1 to 5): the patched apps sign in
 * with the proxy's account (net.truehosting.bridge.ProxyBridge in the app) and send the proxy's
 * token, and their users/default feeds and edits are answered here from the account's own
 * youtube.com data (see {@link YouTubeAuth}). A request without the token is answered as if
 * signed out: nothing of the account is read for it.
 *
 * <p>Ids the apps send back: a subscription is the channel's id, a playlist entry and a
 * favorite or Watch later entry are the video's id.
 */
public class GDataAccountEndpoint implements Endpoint {

    private static final String TAG = "GDataAccount";
    /** The token the patched apps get for the proxy's account (ProxyLoginEndpoint). */
    static final String TOKEN = "proxy-youtube-token";

    private static final Pattern VIDEO_IN_BODY = Pattern.compile(
            "<(?:id|yt:videoid|videoid)>(?:[^<]*[:/])?([A-Za-z0-9_-]{11})</");
    private static final Pattern RATING = Pattern.compile("<yt:rating[^>]*value=['\"](like|dislike)['\"]");
    private static final Pattern CHANNEL_IN_BODY = Pattern.compile(
            "<yt:(?:username|channelId)[^>]*>([^<]+)</yt:");
    private static final Pattern TITLE = Pattern.compile("<title[^>]*>([^<]*)</title>");
    private static final Pattern ENTRY_ID = Pattern.compile(
            "<entry><id>[^<]*/feeds/api/videos/([A-Za-z0-9_-]{11})</id>");

    private final String mode;

    public GDataAccountEndpoint(String mode) {
        this.mode = mode;
    }

    /** True when the request carries the proxy's token and the proxy holds a session. */
    static boolean authorized(NanoHTTPD.IHTTPSession session) {
        String auth = session.getHeaders().get("authorization");
        return auth != null && auth.contains(TOKEN);
    }

    @Override
    public NanoHTTPD.Response handle(NanoHTTPD.IHTTPSession session, String[] params, Config config,
                                     Context context) throws Exception {
        String baseUrl = "http://" + host(session);
        String method = method(session);
        int start = number(session.getParms().get("start-index"), 1, 1000);
        int max = number(session.getParms().get("max-results"), 25, 50);

        if ("favorites".equals(mode)) {
            // Another channel's Favorites tab: its old public "FL" playlist, when it has one.
            String channel = ChannelEndpoint.resolveChannelId(params[0], config);
            if ("default".equals(params[0])) return ownFeed("favorites", start, max, baseUrl, config, context);
            if (channel == null || !channel.startsWith("UC")) return atom(emptyFeed("Favorites", baseUrl));
            try {
                return atom(PlaylistEndpoint.feed("FL" + channel.substring(2), channel, start, max,
                        baseUrl, config, context));
            } catch (Exception e) {
                android.util.Log.i(TAG, "favorites of " + channel + ": " + e);
                return atom(emptyFeed("Favorites", baseUrl));
            }
        }
        if (!YouTubeAuth.signedIn()) {
            // Signed out in the app (or in the proxy): the account's feeds are empty.
            if ("users".equals(mode)) return atom(emptyFeed("Users", baseUrl));
            if ("GET".equals(method)) return atom(emptyFeed("", baseUrl));
            return status(NanoHTTPD.Response.Status.UNAUTHORIZED, "Token invalid");
        }

        if ("users".equals(mode)) return atom(managedChannels(baseUrl, config));
        if ("profile".equals(mode)) return atom(profile(baseUrl, config, true));
        if ("ratings".equals(mode)) return rate(params[0], GpmEndpoint.readBody(session), config);
        if ("playlist".equals(mode)) {
            return editPlaylist(params[0], params.length > 1 ? params[1] : null, method,
                    GpmEndpoint.readBody(session), baseUrl, config, context);
        }
        String feed = params[0];
        String item = params.length > 1 ? params[1] : null;
        if (!"GET".equals(method)) {
            return edit(feed, item, method, GpmEndpoint.readBody(session), baseUrl, config, context);
        }
        if ("playlists".equals(feed) && item != null) {
            return atom(withEditLinks(PlaylistEndpoint.feed(item, "default", start, max, baseUrl, config,
                    context), baseUrl + "/feeds/api/playlists/" + item));
        }
        return ownFeed(feed, start, max, baseUrl, config, context, session);
    }

    /**
     * The channel of a "fields=entry[yt:username='X']" filter: the apps ask whether the account
     * subscribes to a channel by filtering its subscriptions to that one; null without a filter.
     */
    private static String filteredUser(NanoHTTPD.IHTTPSession session) {
        String fields = session == null ? null : session.getParms().get("fields");
        if (fields == null) return null;
        Matcher user = FILTERED_USER.matcher(fields);
        return user.find() ? user.group(1) : null;
    }

    private static final Pattern FILTERED_USER = Pattern.compile("yt:username=['\"]([^'\"]+)['\"]");

    // ------------------------------------------------------------------ feeds

    private NanoHTTPD.Response ownFeed(String feed, int start, int max, String baseUrl, Config config,
                                       Context context) throws Exception {
        return ownFeed(feed, start, max, baseUrl, config, context, null);
    }

    private NanoHTTPD.Response ownFeed(String feed, int start, int max, String baseUrl, Config config,
                                       Context context, NanoHTTPD.IHTTPSession session) throws Exception {
        String self = baseUrl + "/feeds/api/users/default/" + feed;
        if ("subscriptions".equals(feed)) {
            return atom(subscriptions(start, max, baseUrl, config, filteredUser(session)));
        }
        if ("playlists".equals(feed)) return atom(playlists(start, max, baseUrl, config));
        if ("favorites".equals(feed)) {
            return atom(withEditLinks(PlaylistEndpoint.feed("LL", "default", start, max, baseUrl, config,
                    context), self));
        }
        if ("watch_later".equals(feed)) {
            return atom(withEditLinks(PlaylistEndpoint.feed("WL", "default", start, max, baseUrl, config,
                    context), self));
        }
        if ("uploads".equals(feed)) {
            String own = YoutubeiEndpoint.ownChannel(config);
            if (own.isEmpty()) return atom(emptyFeed("Uploads", baseUrl));
            ChannelEndpoint.Uploads uploads = ChannelEndpoint.loadUploads(own, start + max - 1, config);
            return atom(page(uploads.videos, "Uploads", self, start, max, uploads.hasMore, baseUrl,
                    config, context));
        }
        String browseId = "watch_history".equals(feed) ? "FEhistory"
                : "newsubscriptionvideos".equals(feed) || "river".equals(feed)
                        || "subtivity".equals(feed) || "events".equals(feed) ? "FEsubscriptions"
                : "FEwhat_to_watch";
        List<InnertubeEndpoint.Video> videos = InnertubeEndpoint.accountFeed(browseId, start + max - 1, config);
        if ("river".equals(feed) || "subtivity".equals(feed) || "events".equals(feed)) {
            // Activity feeds: each new video of a subscribed channel as its upload event.
            List<InnertubeEndpoint.Video> shown = slice(videos, start, max);
            InnertubeEndpoint.enrichVideos(shown, config, context);
            return atom(ChannelEndpoint.activityFeed(InnertubeEndpoint.completeFeedVideos(shown), "", "",
                    baseUrl));
        }
        String title = "watch_history".equals(feed) ? "Watch history"
                : "newsubscriptionvideos".equals(feed) ? "New subscription videos" : "Recommended";
        return atom(page(videos, title, self, start, max, false, baseUrl, config, context));
    }

    /** One page of a list of videos as a GData video feed. */
    private static String page(List<InnertubeEndpoint.Video> all, String title, String self, int start,
                               int max, boolean hasMore, String baseUrl, Config config, Context context) {
        List<InnertubeEndpoint.Video> shown = slice(all, start, max);
        InnertubeEndpoint.enrichVideos(shown, config, context);
        boolean more = hasMore || all.size() > start - 1 + shown.size();
        String next = more && !shown.isEmpty()
                ? self + "?start-index=" + (start + shown.size()) + "&max-results=" + max : "";
        return InnertubeEndpoint.buildFeed(shown, title, self, baseUrl, start, next);
    }

    private static List<InnertubeEndpoint.Video> slice(List<InnertubeEndpoint.Video> all, int start, int max) {
        int from = Math.min(start - 1, all.size());
        int to = Math.min(all.size(), from + max);
        return new ArrayList<InnertubeEndpoint.Video>(all.subList(from, to));
    }

    /** The account's profile (users/default), also the one entry of managedByMe. */
    private static String profile(String baseUrl, Config config, boolean document) throws Exception {
        String own = YoutubeiEndpoint.ownChannel(config);
        ChannelEndpoint.ChannelInfo info;
        if (own.isEmpty()) {
            info = new ChannelEndpoint.ChannelInfo();
            info.id = "default";
            info.name = YouTubeAuth.accountName();
            info.avatar = YouTubeAuth.accountPhoto();
        } else {
            info = ChannelEndpoint.fetchProfileInfo(own, config);
            if (info.name.isEmpty()) info.name = YouTubeAuth.accountName();
            if (info.avatar.isEmpty()) info.avatar = YouTubeAuth.accountPhoto();
        }
        return ChannelEndpoint.channelEntry(info, baseUrl, true, document);
    }

    /** /feeds/api/users?managedByMe=true: the channels the account can act as (just its own). */
    private static String managedChannels(String baseUrl, Config config) throws Exception {
        return feedStart("Users", baseUrl + "/feeds/api/users", "userProfile")
                .append("<openSearch:totalResults>1</openSearch:totalResults>")
                .append("<openSearch:startIndex>1</openSearch:startIndex>")
                .append("<openSearch:itemsPerPage>1</openSearch:itemsPerPage>")
                .append(profile(baseUrl, config, false))
                .append("</feed>").toString();
    }

    private static String subscriptions(int start, int max, String baseUrl, Config config, String only) {
        List<String[]> channels = InnertubeEndpoint.subscribedChannels(config);
        if (only != null) {
            List<String[]> matching = new ArrayList<String[]>();
            for (String[] channel : channels) {
                if (only.equalsIgnoreCase(channel[0]) || only.equalsIgnoreCase(channel[1])) matching.add(channel);
            }
            channels = matching;
        }
        String now = InnertubeEndpoint.utcNow();
        StringBuilder xml = feedStart("Subscriptions", baseUrl + "/feeds/api/users/default/subscriptions",
                "subscription");
        int from = Math.min(start - 1, channels.size());
        int to = Math.min(channels.size(), from + max);
        paging(xml, channels.size(), start, to - from,
                to < channels.size() ? baseUrl + "/feeds/api/users/default/subscriptions?start-index="
                        + (to + 1) + "&max-results=" + max : "");
        for (String[] channel : channels.subList(from, to)) {
            appendSubscription(xml, channel, baseUrl, now);
        }
        return xml.append("</feed>").toString();
    }

    /** One subscription entry: its id and edit link end in the channel's id. */
    private static void appendSubscription(StringBuilder xml, String[] channel, String baseUrl, String now) {
        String safeBase = XmlUtil.escape(baseUrl);
        String id = XmlUtil.escape(channel[0]);
        String name = XmlUtil.escape(channel[1]);
        String edit = safeBase + "/feeds/api/users/default/subscriptions/" + id;
        xml.append("<entry><id>").append(edit).append("</id>")
                .append("<published>").append(now).append("</published>")
                .append("<updated>").append(now).append("</updated>")
                .append("<category scheme='http://schemas.google.com/g/2005#kind' term='http://gdata.youtube.com/schemas/2007#subscription'/>")
                .append("<category scheme='http://gdata.youtube.com/schemas/2007/subscriptiontypes.cat' term='channel'/>")
                .append("<title>").append(name).append("</title>")
                .append("<content type='application/atom+xml;type=feed' src='").append(safeBase)
                .append("/feeds/api/users/").append(id).append("/uploads'/>")
                .append("<link rel='related' type='application/atom+xml' href='").append(safeBase)
                .append("/feeds/api/users/").append(id).append("'/>")
                .append("<link rel='alternate' type='text/html' href='http://www.youtube.com/channel/")
                .append(id).append("'/>")
                .append("<link rel='self' type='application/atom+xml' href='").append(edit).append("'/>")
                .append("<link rel='edit' type='application/atom+xml' href='").append(edit).append("'/>")
                .append("<author><name>").append(XmlUtil.escape(YouTubeAuth.accountName()))
                .append("</name><uri>").append(safeBase).append("/feeds/api/users/default</uri></author>")
                .append("<yt:channelId>").append(id).append("</yt:channelId>")
                .append("<yt:countHint>0</yt:countHint>");
        if (channel.length > 2 && channel[2] != null && !channel[2].isEmpty()) {
            xml.append("<media:thumbnail url='").append(XmlUtil.escape(channel[2])).append("'/>");
        }
        xml.append("<yt:username display='").append(name).append("'>").append(id).append("</yt:username>")
                .append("<yt:unreadCount>0</yt:unreadCount></entry>");
    }

    private static String playlists(int start, int max, String baseUrl, Config config) {
        List<String[]> all = new ArrayList<String[]>();
        for (String[] playlist : InnertubeEndpoint.accountPlaylists(config)) {
            // Watch later and Liked videos have feeds of their own in these apps.
            if (!"WL".equals(playlist[0]) && !"LL".equals(playlist[0])) all.add(playlist);
        }
        StringBuilder xml = feedStart("Playlists", baseUrl + "/feeds/api/users/default/playlists", "playlistLink");
        int from = Math.min(start - 1, all.size());
        int to = Math.min(all.size(), from + max);
        paging(xml, all.size(), start, to - from,
                to < all.size() ? baseUrl + "/feeds/api/users/default/playlists?start-index=" + (to + 1)
                        + "&max-results=" + max : "");
        for (String[] playlist : all.subList(from, to)) {
            xml.append(playlistEntry(playlist[0], playlist[1], playlist[2], playlist[3], baseUrl, config));
        }
        return xml.append("</feed>").toString();
    }

    private static String playlistEntry(String playlistId, String title, String count, String thumbnail,
                                        String baseUrl, Config config) {
        String safeBase = XmlUtil.escape(baseUrl);
        String id = XmlUtil.escape(playlistId);
        String own = XmlUtil.escape(YouTubeAuth.ownChannel());
        String edit = safeBase + "/feeds/api/users/default/playlists/" + id;
        String content = safeBase + "/feeds/api/playlists/" + id;
        String hint = count == null || count.isEmpty() ? "0" : XmlUtil.escape(count);
        String now = InnertubeEndpoint.utcNow();
        StringBuilder xml = new StringBuilder("<entry><id>").append(edit).append("</id>")
                .append("<published>").append(now).append("</published>")
                .append("<updated>").append(now).append("</updated>")
                .append("<category scheme='http://schemas.google.com/g/2005#kind' term='http://gdata.youtube.com/schemas/2007#playlistLink'/>")
                .append("<title type='text'>").append(XmlUtil.escape(title)).append("</title>")
                .append("<summary></summary>")
                .append("<content type='application/atom+xml;type=feed' src='").append(content).append("'/>")
                .append("<link rel='related' type='application/atom+xml' href='").append(safeBase)
                .append("/feeds/api/users/default'/>")
                .append("<link rel='alternate' type='text/html' href='https://www.youtube.com/playlist?list=")
                .append(id).append("'/>")
                .append("<link rel='self' type='application/atom+xml' href='").append(edit).append("'/>")
                .append("<link rel='edit' type='application/atom+xml' href='").append(edit).append("'/>")
                .append("<author><name>").append(XmlUtil.escape(YouTubeAuth.accountName())).append("</name><uri>")
                .append(safeBase).append("/feeds/api/users/").append(own.isEmpty() ? "default" : own)
                .append("</uri><yt:userId>").append(own).append("</yt:userId></author>")
                .append("<gd:feedLink rel='http://gdata.youtube.com/schemas/2007#playlist' href='")
                .append(content).append("' countHint='").append(hint).append("'/>")
                .append("<yt:countHint>").append(hint).append("</yt:countHint>")
                .append("<media:group><media:title type='plain'>").append(XmlUtil.escape(title))
                .append("</media:title>");
        if (thumbnail != null && !thumbnail.isEmpty()) {
            String thumb = XmlUtil.escape(thumbnail);
            xml.append("<media:thumbnail url='").append(thumb).append("' height='90' width='120' yt:name='default'/>")
                    .append("<media:thumbnail url='").append(thumb).append("' height='360' width='480' yt:name='hqdefault'/>");
        }
        return xml.append("</media:group><yt:playlistId>").append(id).append("</yt:playlistId></entry>")
                .toString();
    }

    // ------------------------------------------------------------------ edits

    /** POST, PUT or DELETE on a users/default feed or one of its entries. */
    private NanoHTTPD.Response edit(String feed, String item, String method, String body, String baseUrl,
                                    Config config, Context context) throws Exception {
        boolean delete = "DELETE".equals(method);
        if ("subscriptions".equals(feed)) {
            String channel = delete ? item : first(CHANNEL_IN_BODY, body);
            channel = ChannelEndpoint.resolveChannelId(channel, config);
            if (channel == null || !channel.startsWith("UC")) return status(NanoHTTPD.Response.Status.BAD_REQUEST, "no channel");
            JSONObject payload = InnertubeEndpoint.context(config).put("channelIds", new JSONArray().put(channel));
            call(delete ? "subscription/unsubscribe" : "subscription/subscribe", payload, config);
            InnertubeEndpoint.forgetAccountLists();
            AccountActions.refreshSubscriptions(config);
            if (delete) return status(NanoHTTPD.Response.Status.OK, "");
            return created(subscriptionEntry(channel, baseUrl, config));
        }
        if ("favorites".equals(feed)) {
            String video = delete ? item : first(VIDEO_IN_BODY, body);
            if (video == null) return status(NanoHTTPD.Response.Status.BAD_REQUEST, "no video");
            call(delete ? "like/removelike" : "like/like", InnertubeEndpoint.context(config)
                    .put("target", new JSONObject().put("videoId", video)), config);
            PlaylistEndpoint.forget("LL");
            return delete ? status(NanoHTTPD.Response.Status.OK, "")
                    : created(videoEntry(video, baseUrl + "/feeds/api/users/default/favorites", baseUrl, config, context));
        }
        if ("watch_later".equals(feed)) {
            return editPlaylist("WL", delete ? item : null, method, body, baseUrl, config, context);
        }
        if ("watch_history".equals(feed)) return status(NanoHTTPD.Response.Status.OK, "");
        if ("playlists".equals(feed)) {
            if (item == null && "POST".equals(method)) return createPlaylist(body, baseUrl, config);
            if (item == null) return status(NanoHTTPD.Response.Status.BAD_REQUEST, "no playlist");
            if (delete) {
                call("playlist/delete", InnertubeEndpoint.context(config).put("playlistId", item), config);
                InnertubeEndpoint.forgetAccountLists();
                return status(NanoHTTPD.Response.Status.OK, "");
            }
            if ("PUT".equals(method)) {
                String title = first(TITLE, body);
                if (title != null && !title.trim().isEmpty()) {
                    call("browse/edit_playlist", InnertubeEndpoint.context(config).put("playlistId", item)
                            .put("actions", new JSONArray().put(new JSONObject()
                                    .put("action", "ACTION_SET_PLAYLIST_NAME")
                                    .put("playlistName", XmlUtil.unescape(title.trim())))), config);
                    InnertubeEndpoint.forgetAccountLists();
                }
                return status(NanoHTTPD.Response.Status.OK, playlistEntry(item, title == null ? "" : title,
                        "", "", baseUrl, config));
            }
            // POST to users/default/playlists/ID adds a video, like a POST to playlists/ID.
            return editPlaylist(item, null, method, body, baseUrl, config, context);
        }
        return status(NanoHTTPD.Response.Status.OK, "");
    }

    /** Adds a video to a playlist (POST) or removes one by its video id (DELETE). */
    private static NanoHTTPD.Response editPlaylist(String playlistId, String entry, String method, String body,
                                                   String baseUrl, Config config, Context context)
            throws Exception {
        if (!YouTubeAuth.signedIn()) return status(NanoHTTPD.Response.Status.UNAUTHORIZED, "Token invalid");
        if ("GET".equals(method)) {
            return atom(PlaylistEndpoint.feed(playlistId, "", 1, 25, baseUrl, config, context));
        }
        boolean delete = "DELETE".equals(method);
        String video = delete ? entry : first(VIDEO_IN_BODY, body);
        if (video == null) return status(NanoHTTPD.Response.Status.BAD_REQUEST, "no video");
        JSONObject action = delete
                ? new JSONObject().put("action", "ACTION_REMOVE_VIDEO_BY_VIDEO_ID").put("removedVideoId", video)
                : new JSONObject().put("action", "ACTION_ADD_VIDEO").put("addedVideoId", video);
        call("browse/edit_playlist", InnertubeEndpoint.context(config).put("playlistId", playlistId)
                .put("actions", new JSONArray().put(action)), config);
        PlaylistEndpoint.forget(playlistId);
        InnertubeEndpoint.forgetAccountLists();
        if (delete) return status(NanoHTTPD.Response.Status.OK, "");
        String self = "WL".equals(playlistId) ? baseUrl + "/feeds/api/users/default/watch_later"
                : baseUrl + "/feeds/api/playlists/" + playlistId;
        return created(videoEntry(video, self, baseUrl, config, context));
    }

    private static NanoHTTPD.Response createPlaylist(String body, String baseUrl, Config config) throws Exception {
        String title = first(TITLE, body);
        if (title == null || title.trim().isEmpty()) return status(NanoHTTPD.Response.Status.BAD_REQUEST, "no title");
        title = XmlUtil.unescape(title.trim());
        JSONObject answer = call("playlist/create", InnertubeEndpoint.context(config)
                .put("title", title)
                .put("privacyStatus", body.contains("<yt:private") ? "PRIVATE" : "PUBLIC")
                .put("videoIds", new JSONArray()), config);
        InnertubeEndpoint.forgetAccountLists();
        String id = answer == null ? "" : answer.optString("playlistId", "");
        if (id.isEmpty()) return status(NanoHTTPD.Response.Status.INTERNAL_ERROR, "playlist not created");
        return created(feedNamespaces(playlistEntry(id, title, "0", "", baseUrl, config)));
    }

    /** A like or a dislike from the GData apps (POST videos/ID/ratings). */
    private static NanoHTTPD.Response rate(String videoId, String body, Config config) throws Exception {
        if (!InnertubeEndpoint.isValidVideoId(videoId)) return status(NanoHTTPD.Response.Status.BAD_REQUEST, "no video");
        String value = first(RATING, body);
        String path = "dislike".equals(value) ? "like/dislike" : "like".equals(value) ? "like/like" : "like/removelike";
        call(path, InnertubeEndpoint.context(config).put("target", new JSONObject().put("videoId", videoId)), config);
        PlaylistEndpoint.forget("LL");
        return created("<?xml version='1.0' encoding='UTF-8'?><entry xmlns='http://www.w3.org/2005/Atom'"
                + " xmlns:yt='http://gdata.youtube.com/schemas/2007'><yt:rating value='"
                + (value == null ? "none" : value) + "'/></entry>");
    }

    /** An account action on youtube.com; failures are logged and the app is told it worked. */
    private static JSONObject call(String path, JSONObject payload, Config config) {
        try {
            JSONObject answer = InnertubeEndpoint.request(path, payload, config);
            android.util.Log.i(TAG, path + ": done");
            return answer;
        } catch (Exception e) {
            android.util.Log.w(TAG, path + " failed: " + e);
            return null;
        }
    }

    private static String subscriptionEntry(String channel, String baseUrl, Config config) {
        String[] known = {channel, channel, ""};
        for (String[] subscribed : InnertubeEndpoint.subscribedChannels(config)) {
            if (subscribed[0].equals(channel)) known = subscribed;
        }
        StringBuilder xml = new StringBuilder();
        appendSubscription(xml, known, baseUrl, InnertubeEndpoint.utcNow());
        return feedNamespaces(xml.toString());
    }

    /** The entry of a video just added to a list, with the list's edit link for removing it. */
    private static String videoEntry(String videoId, String list, String baseUrl, Config config, Context context) {
        InnertubeEndpoint.Video video = new InnertubeEndpoint.Video();
        video.id = videoId;
        List<InnertubeEndpoint.Video> one = new ArrayList<InnertubeEndpoint.Video>();
        one.add(video);
        InnertubeEndpoint.enrichVideos(one, config, context);
        String entry = InnertubeEndpoint.videoEntry(InnertubeEndpoint.completeFeedVideos(one).get(0), baseUrl);
        return feedNamespaces(withEditLinks(entry, list));
    }

    /**
     * Adds an edit link to every video entry of a feed: {@code list}/VIDEO_ID, which is what the
     * apps send DELETE to when a video is taken out of the list.
     */
    static String withEditLinks(String xml, String list) {
        Matcher entry = ENTRY_ID.matcher(xml);
        StringBuffer out = new StringBuffer(xml.length() + 4096);
        while (entry.find()) {
            entry.appendReplacement(out, Matcher.quoteReplacement(entry.group()
                    + "<link rel='edit' type='application/atom+xml' href='" + XmlUtil.escape(list) + "/"
                    + entry.group(1) + "'/>"));
        }
        entry.appendTail(out);
        return out.toString();
    }

    /** An entry as a document of its own, with the namespaces it uses declared. */
    private static String feedNamespaces(String entry) {
        if (entry.startsWith("<?xml")) return entry;
        return "<?xml version='1.0' encoding='UTF-8'?>" + entry.replaceFirst("^<entry",
                "<entry xmlns='http://www.w3.org/2005/Atom' xmlns:media='http://search.yahoo.com/mrss/'"
                        + " xmlns:gd='http://schemas.google.com/g/2005'"
                        + " xmlns:yt='http://gdata.youtube.com/schemas/2007'");
    }

    // ------------------------------------------------------------------ helpers

    private static StringBuilder feedStart(String title, String id, String kind) {
        return new StringBuilder("<?xml version='1.0' encoding='UTF-8'?><feed xmlns='http://www.w3.org/2005/Atom'")
                .append(" xmlns:openSearch='http://a9.com/-/spec/opensearch/1.1/'")
                .append(" xmlns:media='http://search.yahoo.com/mrss/' xmlns:gd='http://schemas.google.com/g/2005'")
                .append(" xmlns:yt='http://gdata.youtube.com/schemas/2007'>")
                .append("<id>").append(XmlUtil.escape(id)).append("</id>")
                .append("<updated>").append(InnertubeEndpoint.utcNow()).append("</updated>")
                .append("<category scheme='http://schemas.google.com/g/2005#kind' term='http://gdata.youtube.com/schemas/2007#")
                .append(kind).append("'/>")
                .append("<title type='text'>").append(XmlUtil.escape(title)).append("</title>")
                .append("<author><name>").append(XmlUtil.escape(YouTubeAuth.accountName()))
                .append("</name></author>");
    }

    private static void paging(StringBuilder xml, int total, int start, int count, String next) {
        xml.append("<openSearch:totalResults>").append(total).append("</openSearch:totalResults>")
                .append("<openSearch:startIndex>").append(start).append("</openSearch:startIndex>")
                .append("<openSearch:itemsPerPage>").append(count).append("</openSearch:itemsPerPage>");
        if (!next.isEmpty()) {
            xml.append("<link rel='next' type='application/atom+xml' href='").append(XmlUtil.escape(next)).append("'/>");
        }
    }

    private static String emptyFeed(String title, String baseUrl) {
        StringBuilder xml = new StringBuilder("<?xml version='1.0' encoding='UTF-8'?><feed xmlns='http://www.w3.org/2005/Atom'")
                .append(" xmlns:openSearch='http://a9.com/-/spec/opensearch/1.1/'")
                .append(" xmlns:yt='http://gdata.youtube.com/schemas/2007'>")
                .append("<id>").append(XmlUtil.escape(baseUrl)).append("/feeds/api/users/default</id>")
                .append("<updated>").append(InnertubeEndpoint.utcNow()).append("</updated>")
                .append("<title type='text'>").append(XmlUtil.escape(title)).append("</title>");
        paging(xml, 0, 1, 0, "");
        return xml.append("</feed>").toString();
    }

    private static String first(Pattern pattern, String body) {
        if (body == null) return null;
        Matcher matcher = pattern.matcher(body);
        return matcher.find() ? matcher.group(1) : null;
    }

    /** The method, after GData's X-HTTP-Method-Override (the apps send DELETE and PUT as POST). */
    private static String method(NanoHTTPD.IHTTPSession session) {
        String override = session.getHeaders().get("x-http-method-override");
        if (override != null && !override.trim().isEmpty()) return override.trim().toUpperCase(java.util.Locale.US);
        return session.getMethod().name();
    }

    private static int number(String value, int fallback, int maximum) {
        try {
            int number = Integer.parseInt(value);
            return number < 1 ? fallback : Math.min(number, maximum);
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String host(NanoHTTPD.IHTTPSession session) {
        String host = session.getHeaders().get("host");
        return host == null || host.isEmpty() ? "127.0.0.1" : host;
    }

    private static NanoHTTPD.Response atom(String xml) {
        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK,
                "application/atom+xml; charset=utf-8", xml);
    }

    private static NanoHTTPD.Response created(String xml) {
        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.CREATED,
                "application/atom+xml; charset=utf-8", xml);
    }

    private static NanoHTTPD.Response status(NanoHTTPD.Response.Status status, String text) {
        return NanoHTTPD.newFixedLengthResponse(status, "application/atom+xml; charset=utf-8", text);
    }
}
