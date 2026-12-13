package com.viitube.proxy;

import android.content.Context;
import fi.iki.elonen.NanoHTTPD;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * The GData entry of one video (/feeds/api/videos/ID, and the signed-in apps' /feeds/player/
 * projection): the same entry the feeds carry, with the likes and Return YouTube Dislike's
 * dislikes, plus the link to the video's subtitles when it has any - the 4.x and 5.x apps show
 * their subtitle button only for a video whose entry says so.
 */
public class VideoInfoEndpoint implements Endpoint {

    @Override
    public NanoHTTPD.Response handle(NanoHTTPD.IHTTPSession session, String[] params,
                                      Config config, Context context) throws Exception {
        String videoId = params[0];
        if (!InnertubeEndpoint.isValidVideoId(videoId)) {
            return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.BAD_REQUEST,
                    "text/plain", "invalid video id");
        }
        JSONObject player = PlayerLookup.fetch(videoId, config, context);
        if (player.optJSONObject("videoDetails") == null) {
            return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.NOT_FOUND,
                    "text/plain", "video not found");
        }
        String host = session.getHeaders().get("host");
        String baseUrl = "http://" + (host != null ? host : "127.0.0.1");

        InnertubeEndpoint.Video video = new InnertubeEndpoint.Video();
        video.id = videoId;
        InnertubeEndpoint.applyPlayerMetadata(video, player);
        List<InnertubeEndpoint.Video> one = new ArrayList<InnertubeEndpoint.Video>(1);
        one.add(video);
        // The metadata is there already; this adds the likes and dislikes.
        InnertubeEndpoint.enrichVideos(one, config, context);
        video = InnertubeEndpoint.completeFeedVideos(one).get(0);

        String entry = InnertubeEndpoint.videoEntry(video, baseUrl);
        List<CaptionsEndpoint.Track> tracks = CaptionsEndpoint.tracksOf(player);
        // The metadata answer may come without them; the playback answer (wanted next anyway,
        // and kept) has them.
        if (tracks.isEmpty() && config.getBool("show_captions", true)) {
            tracks = CaptionsEndpoint.tracks(videoId, config, context);
        }
        if (config.getBool("show_captions", true) && !tracks.isEmpty()) {
            entry = entry.replaceFirst("<media:group>", java.util.regex.Matcher.quoteReplacement(
                    "<link rel='http://gdata.youtube.com/schemas/2007#video.captionTracks' href='"
                            + XmlUtil.escape(baseUrl) + "/feeds/api/videos/" + videoId
                            + "/captions' yt:hasEntries='true'/><media:group>"));
        }
        String xml = "<?xml version='1.0' encoding='UTF-8'?>" + entry.replaceFirst("^<entry>",
                "<entry xmlns='http://www.w3.org/2005/Atom' xmlns:media='http://search.yahoo.com/mrss/'"
                        + " xmlns:gd='http://schemas.google.com/g/2005'"
                        + " xmlns:yt='http://gdata.youtube.com/schemas/2007'>");
        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK,
                "application/atom+xml; charset=utf-8", xml);
    }
}
