package com.viitube.proxy;

import android.content.Context;

import com.viitube.proxy.proto.ProtoWriter;

import fi.iki.elonen.NanoHTTPD;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The YouTube Data API v3 as YouTube 5.x asks it for "What to watch": /youtube/v3/activities
 * (home=true), then /youtube/v3/videos and /youtube/v3/channels for the ids in it, all with
 * alt=proto. The answers are the app's own micro-protobuf messages (com.google.a.b.p, bd and y
 * of 5.1.10); the field numbers below were read out of their parsers and of the code that shows
 * them:
 * <pre>
 * ListResponse    items 1007, pageInfo 1004 {totalResults 1, resultsPerPage 2},
 *                 nextPageToken 100602
 * Activity (c)    snippet 2 {type 3 (1 upload, 7 recommendation), channelId 101, groupId 401,
 *                 publishedAt 2}, contentDetails 3 {upload 10101 {videoId 10101},
 *                 recommendation 701 {resourceId 701 {kind 1, videoId 201}}}, id 101
 * Video (au)      id 101, snippet 2 {publishedAt 1, title 4, channelTitle 7, thumbnails 13},
 *                 contentDetails 3 {duration 1}, status 4 {uploadStatus 1, embeddable 7,
 *                 publicStatsViewable 8}, statistics 5 {views 1, likes 2, dislikes 3}
 * Channel (r)     id 101, snippet 2 {title 2, description 3, thumbnails 10}
 * Thumbnails      default 1, medium 2, high 3: {url 2, width 3, height 4}
 * </pre>
 * Signed in (the proxy's token) the list is the account's recommendations, shown as
 * "Recommended for you"; signed out it is today's popular videos, as uploads of their channels.
 */
public class DataApiV3Endpoint implements Endpoint {

    private static final String TAG = "DataApiV3";
    private static final int TYPE_UPLOAD = 1;
    private static final int TYPE_RECOMMENDATION = 7;

    /** The videos of the last lists, for the videos and channels requests that follow them. */
    private static final Map<String, InnertubeEndpoint.Video> SEEN =
            new LinkedHashMap<String, InnertubeEndpoint.Video>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, InnertubeEndpoint.Video> eldest) {
                    return size() > MemoryBudget.entries(200);
                }
            };

    @Override
    public NanoHTTPD.Response handle(NanoHTTPD.IHTTPSession session, String[] params, Config config,
                                     Context context) throws Exception {
        String resource = params.length > 0 ? params[0] : "";
        Map<String, String> query = session.getParms();
        byte[] body;
        if ("activities".equals(resource)) {
            body = activities(query, config, context);
        } else if ("videos".equals(resource)) {
            body = videos(ids(query.get("id")), config, context);
        } else if ("channels".equals(resource)) {
            body = channels(ids(query.get("id")), config);
        } else {
            body = new ProtoWriter().toByteArray();
        }
        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, "application/x-protobuf",
                new java.io.ByteArrayInputStream(body), body.length);
    }

    private static byte[] activities(Map<String, String> query, Config config, Context context) throws Exception {
        int max = number(query.get("maxResults"), 20, 50);
        int offset = number(query.get("pageToken"), 0, 500);
        boolean account = YouTubeAuth.signedIn();
        List<InnertubeEndpoint.Video> all = account
                ? InnertubeEndpoint.accountFeed("FEwhat_to_watch", offset + max, config)
                : new ArrayList<InnertubeEndpoint.Video>();
        if (all.isEmpty()) {
            account = false;
            all = InnertubeEndpoint.popularVideos(query.get("regionCode"), null, offset + max, config);
        }
        int from = Math.min(offset, all.size());
        List<InnertubeEndpoint.Video> page = new ArrayList<InnertubeEndpoint.Video>(
                all.subList(from, Math.min(all.size(), from + max)));
        InnertubeEndpoint.enrichVideos(page, config, context);
        page = InnertubeEndpoint.completeFeedVideos(page);

        ProtoWriter response = new ProtoWriter();
        for (InnertubeEndpoint.Video video : page) {
            synchronized (SEEN) {
                SEEN.put(video.id, video);
            }
            int type = account ? TYPE_RECOMMENDATION : TYPE_UPLOAD;
            ProtoWriter snippet = new ProtoWriter();
            snippet.writeString(2, InnertubeEndpoint.toAtomDate(video.published));
            snippet.writeInt32(3, type);
            snippet.writeString(101, video.channelId);
            snippet.writeString(401, video.id);
            ProtoWriter details = new ProtoWriter();
            if (type == TYPE_RECOMMENDATION) {
                ProtoWriter resourceId = new ProtoWriter();
                resourceId.writeString(1, "youtube#video");
                resourceId.writeString(201, video.id);
                ProtoWriter recommendation = new ProtoWriter();
                recommendation.writeBytes(701, resourceId.toByteArray());
                details.writeBytes(701, recommendation.toByteArray());
            } else {
                ProtoWriter upload = new ProtoWriter();
                upload.writeString(10101, video.id);
                details.writeBytes(10101, upload.toByteArray());
            }
            ProtoWriter activity = new ProtoWriter();
            activity.writeBytes(2, snippet.toByteArray());
            activity.writeBytes(3, details.toByteArray());
            activity.writeString(101, "a" + video.id);
            response.writeBytes(1007, activity.toByteArray());
        }
        response.writeBytes(1004, pageInfo(all.size(), page.size()));
        if (from + page.size() < all.size()) response.writeString(100602, String.valueOf(from + page.size()));
        android.util.Log.i(TAG, "activities: " + page.size() + (account ? " recommended" : " popular"));
        return response.toByteArray();
    }

    private static byte[] videos(List<String> ids, Config config, Context context) {
        List<InnertubeEndpoint.Video> videos = new ArrayList<InnertubeEndpoint.Video>();
        List<InnertubeEndpoint.Video> missing = new ArrayList<InnertubeEndpoint.Video>();
        for (String id : ids) {
            InnertubeEndpoint.Video video;
            synchronized (SEEN) {
                video = SEEN.get(id);
            }
            if (video == null) {
                video = new InnertubeEndpoint.Video();
                video.id = id;
                missing.add(video);
            }
            videos.add(video);
        }
        if (!missing.isEmpty()) InnertubeEndpoint.enrichVideos(missing, config, context);
        videos = InnertubeEndpoint.completeFeedVideos(videos);

        ProtoWriter response = new ProtoWriter();
        for (InnertubeEndpoint.Video video : videos) {
            ProtoWriter snippet = new ProtoWriter();
            snippet.writeString(1, InnertubeEndpoint.toAtomDate(video.published));
            snippet.writeString(4, video.title);
            snippet.writeString(7, video.channel);
            snippet.writeBytes(13, thumbnails("https://i.ytimg.com/vi/" + video.id + "/default.jpg",
                    "https://i.ytimg.com/vi/" + video.id + "/mqdefault.jpg",
                    "https://i.ytimg.com/vi/" + video.id + "/hqdefault.jpg"));
            ProtoWriter details = new ProtoWriter();
            details.writeString(1, isoDuration(InnertubeEndpoint.durationSecondsPublic(video.duration)));
            ProtoWriter statistics = new ProtoWriter();
            statistics.writeInt64(1, count(video.views));
            statistics.writeInt64(2, count(video.likes));
            statistics.writeInt64(3, count(video.dislikes));
            // The list reads the status of every video (processed, embeddable) and has no
            // default for a missing one.
            ProtoWriter status = new ProtoWriter();
            status.writeInt32(1, 1);
            status.writeBool(7, true);
            status.writeBool(8, true);
            ProtoWriter item = new ProtoWriter();
            item.writeBytes(2, snippet.toByteArray());
            item.writeBytes(3, details.toByteArray());
            item.writeBytes(4, status.toByteArray());
            item.writeBytes(5, statistics.toByteArray());
            item.writeString(101, video.id);
            response.writeBytes(1007, item.toByteArray());
        }
        response.writeBytes(1004, pageInfo(videos.size(), videos.size()));
        return response.toByteArray();
    }

    private static byte[] channels(List<String> ids, Config config) {
        ProtoWriter response = new ProtoWriter();
        int count = 0;
        for (String id : ids) {
            String name = "";
            String avatar = "";
            synchronized (SEEN) {
                for (InnertubeEndpoint.Video video : SEEN.values()) {
                    if (id.equals(video.channelId)) {
                        name = video.channel;
                        avatar = video.channelAvatar;
                        break;
                    }
                }
            }
            if (name.isEmpty()) {
                try {
                    ChannelEndpoint.ChannelInfo info = ChannelEndpoint.fetchProfileInfo(id, config);
                    name = info.name;
                    avatar = info.avatar;
                } catch (Exception e) {
                    android.util.Log.i(TAG, "channel " + id + ": " + e);
                }
            }
            ProtoWriter snippet = new ProtoWriter();
            snippet.writeString(2, name);
            if (avatar != null && !avatar.isEmpty()) snippet.writeBytes(10, thumbnails(avatar, avatar, avatar));
            ProtoWriter channel = new ProtoWriter();
            channel.writeBytes(2, snippet.toByteArray());
            channel.writeString(101, id);
            response.writeBytes(1007, channel.toByteArray());
            count++;
        }
        response.writeBytes(1004, pageInfo(count, count));
        return response.toByteArray();
    }

    private static byte[] thumbnails(String small, String medium, String high) {
        ProtoWriter thumbnails = new ProtoWriter();
        thumbnails.writeBytes(1, thumbnail(small, 120, 90));
        thumbnails.writeBytes(2, thumbnail(medium, 320, 180));
        thumbnails.writeBytes(3, thumbnail(high, 480, 360));
        return thumbnails.toByteArray();
    }

    private static byte[] thumbnail(String url, int width, int height) {
        ProtoWriter thumbnail = new ProtoWriter();
        thumbnail.writeString(2, url);
        thumbnail.writeUInt32(3, width);
        thumbnail.writeUInt32(4, height);
        return thumbnail.toByteArray();
    }

    private static byte[] pageInfo(int total, int perPage) {
        ProtoWriter info = new ProtoWriter();
        info.writeInt32(1, total);
        info.writeInt32(2, perPage);
        return info.toByteArray();
    }

    private static String isoDuration(int seconds) {
        return "PT" + (seconds / 3600 > 0 ? seconds / 3600 + "H" : "") + (seconds % 3600) / 60 + "M"
                + seconds % 60 + "S";
    }

    private static long count(String text) {
        try {
            return Long.parseLong(InnertubeEndpoint.numericCount(text));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static List<String> ids(String value) {
        List<String> ids = new ArrayList<String>();
        if (value == null) return ids;
        for (String id : value.split(",")) {
            id = id.trim();
            if (!id.isEmpty() && id.matches("[A-Za-z0-9_-]{6,40}") && !ids.contains(id)) ids.add(id);
        }
        return ids;
    }

    private static int number(String value, int fallback, int maximum) {
        try {
            int number = Integer.parseInt(value.trim());
            return number < 0 ? fallback : Math.min(number, maximum);
        } catch (Exception e) {
            return fallback;
        }
    }
}
