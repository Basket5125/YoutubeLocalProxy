#!/usr/bin/env python3
"""Verify the channel search card's 2019 wire format without Gradle."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
proto_dir = root / "app/src/main/java/com/viitube/proxy/proto"
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiResponses.java").read_text()


def extract(signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


java = """
import com.viitube.proxy.proto.*;
import java.util.*;
class SearchChannelCardCheck {
    static final int ICON_SHARE = 100, SHELF_MAX = 9, VERTICAL_LIST = 51431404, SHELF_VIDEO = 60373625;
    static class InnertubeEndpoint {
        static class Video {
            String id, title = "Video", channel = "Channel", views = "123", published = "", duration = "1:23";
            Video(String id) { this.id = id; }
        }
        static class SearchPlaylist {}
        static class SearchChannel {
            String id = "UCabcdefghijklmnopqrstuv", name = "Channel", avatar = "";
            String handle = "@channel", subscribers = "688", videos = "270 videos";
            List<Video> latest = new ArrayList<Video>();
        }
    }
    static boolean modern = true;
    static boolean isClient143853() { return modern; }
    static class YouTubeAuth {
        static boolean signed;
        static String own = "";
        static boolean signedIn() { return signed; }
        static String ownChannel() { return own; }
    }
    static class AccountActions {
        static boolean subscribed;
        static boolean isSubscribed(String id) { return subscribed; }
    }
    static String avatarOrDefault(String avatar) { return "avatar"; }
    static String subscriberText(String subscribers) {
        return subscribers.isEmpty() ? "" : subscribers + " subscribers";
    }
    static String videoCount(String count) { return count + " videos"; }
    static VideoListProto.TextRuns browseRunsBold(String value) {
        return new VideoListProto.TextRuns().addRun(new VideoListProto.TextRuns.TextRun()
                .setText(value));
    }
    static String tr(String s) { return s; }
    static long parseCount(String value) { return Long.parseLong(value); }
    static String shortCount(long count, String unit) { return count + " " + unit; }
    static String relativeTime(String published, long now) { return published; }
    static String lengthText(String duration) { return duration; }
    static String hqThumbnail(String id) { return "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg"; }
    static byte[] videoMenu(String id, String title) { return null; }
    static VideoListProto.Thumbnails browseThumbnails(String url, int width, int height) {
        return new VideoListProto.Thumbnails().addThumb(
                new VideoListProto.Thumbnails.Thumbnail().setUrl(url).setWidth(width).setHeight(height));
    }
    static VideoListProto.TextRuns browseRuns(String text) {
        return new VideoListProto.TextRuns().addRun(new VideoListProto.TextRuns.TextRun().setText(text));
    }
    static AndroidSearchProto.PlaylistRenderer searchPlaylist(InnertubeEndpoint.SearchPlaylist p) {
        return new AndroidSearchProto.PlaylistRenderer();
    }
    static AndroidSearchProto.CompactVideoRenderer searchVideo(InnertubeEndpoint.Video v, long now) {
        return new AndroidSearchProto.CompactVideoRenderer().setVideoId(v.id);
    }
""" + "\n".join(extract(s) for s in (
    "    private static byte[] rawField(",
    "    private static byte[] formattedBytes(",
    "    private static byte[] iconBytes(",
    "    private static byte[] notificationBell(",
    "    private static void channelNotificationBell(",
    "    private static VideoListProto.SubscribeButtonData browseSubscribeButton(",
    "    private static byte[] shareMenu(",
    "    private static AndroidFullNextProto.ButtonEndpoint nativeShareEndpoint(",
    "    private static AndroidSearchProto.TextRuns searchRuns(",
    "    private static AndroidSearchProto.Thumbnails searchThumbnails(",
    "    private static AndroidSearchProto.ChannelRenderer searchChannel(",
    "    private static AndroidSearchProto.Continuations searchContinuations(",
    "    private static AndroidSearchProto.Root.Contents.SearchResults.SearchResultsContents\n            .ItemSectionRender.ItemSectionRenderContents searchItem() {",
    "    private static byte[] shelfVideo(",
    "    private static byte[] searchLatestShelf(",
    "    private static AndroidSearchProto.Root.Contents.SearchResults searchResults(",
)) + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static AndroidSearchProto.ChannelRenderer card(InnertubeEndpoint.SearchChannel channel)
            throws Exception {
        return AndroidSearchProto.ChannelRenderer.parseFrom(searchChannel(channel).toByteArray());
    }
    static VideoListProto.SubscribeButtonData.SubContents button(AndroidSearchProto.ChannelRenderer c)
            throws Exception {
        return VideoListProto.SubscribeButtonData.parseFrom(c.getSubscribeButton()).getContent(0);
    }
    static ProtoReader field(ProtoReader reader, int number) throws Exception {
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if ((tag >>> 3) == number) return reader.readMessage();
            reader.skip(tag);
        }
        throw new AssertionError("missing field " + number);
    }
    static String string(ProtoReader reader, int number) throws Exception {
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if ((tag >>> 3) == number) return reader.readString();
            reader.skip(tag);
        }
        throw new AssertionError("missing string " + number);
    }
    static ProtoReader reader(byte[] bytes) { return new ProtoReader(bytes, 0, bytes.length); }
    static int integer(ProtoReader reader, int number) throws Exception {
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if ((tag >>> 3) == number) return reader.readInt32();
            reader.skip(tag);
        }
        throw new AssertionError("missing integer " + number);
    }
    static void checkBell(VideoListProto.SubscribeButtonData.SubContents button) throws Exception {
        check(button.getInt8() == 1 && button.hasNotificationPreferenceButton(), "native bell enabled");
        byte[] encoded = button.toByteArray();
        check(Arrays.equals(encoded, VideoListProto.SubscribeButtonData.SubContents.parseFrom(encoded)
                .toByteArray()), "bell survives proto round trip");
        ProtoReader toggle = field(reader(button.getNotificationPreferenceButton()), 136076983);
        ProtoReader state = field(toggle, 1);
        check(integer(state, 1) == 1 && integer(state, 2) == 1, "state ids");
        ProtoReader bell = field(field(state, 3), 65153809);
        check(integer(bell, 3) == 1, "dummy is disabled");
        check(integer(field(bell, 8), 1) == 269 && !bell.hasMore(), "outline icon without action");
        check(integer(toggle, 2) == 1 && !toggle.hasMore(), "selected state without command");
    }
    public static void main(String[] args) throws Exception {
        InnertubeEndpoint.SearchChannel channel = new InnertubeEndpoint.SearchChannel();
        AndroidSearchProto.ChannelRenderer card = card(channel);
        check(card.getSubCount().getRun(0).getText().equals("688 subscribers · 270 videos"),
                "combined counts");
        check(!card.hasHandle() && card.hasSearchMenu() && !card.hasMenu(),
                "2019 menu is in search-channel field 19");
        ProtoReader menu = field(reader(card.getSearchMenu()), 66439850);
        ProtoReader item = field(field(menu, 1), 66441108);
        check(string(field(field(item, 1), 1), 1).equals("Share"), "share menu label");
        field(item, 2);
        String encoded = string(field(field(item, 3), 85383280), 2);
        ProtoReader panel = field(field(reader(java.util.Base64.getUrlDecoder().decode(encoded)), 2), 64907033);
        check(string(panel, 2).equals("https://www.youtube.com/channel/" + channel.id),
                "channel share target");
        check(button(card).getInt3() == 0 && button(card).getChannelId().equals(channel.id),
                "red subscribe button and channel target");
        check(button(card).getActionCount() == 2, "subscribe and unsubscribe actions");
        checkBell(button(card));
        YouTubeAuth.signed = true;
        AccountActions.subscribed = true;
        check(button(card(channel)).getInt3() == 1, "preserve real subscription state");
        checkBell(button(card(channel)));
        YouTubeAuth.own = channel.id;
        check(!card(channel).hasSubscribeButton(), "own channel has no subscribe button");
        YouTubeAuth.own = "";
        channel.subscribers = "";
        check(card(channel).getSubCount().getRun(0).getText().equals("270 videos"), "videos only");
        channel.videos = "270";
        check(card(channel).getSubCount().getRun(0).getText().equals("270 videos"), "numeric video count");
        channel.videos = "";
        check(!card(channel).hasSubCount(), "missing counts remain absent");
        List<InnertubeEndpoint.SearchChannel> channels = Arrays.asList(channel);
        List<InnertubeEndpoint.Video> videos = new ArrayList<InnertubeEndpoint.Video>();
        List<InnertubeEndpoint.SearchPlaylist> playlists = new ArrayList<InnertubeEndpoint.SearchPlaylist>();
        check(searchResults(videos, channels, playlists, 0, "").getContentCount() == 1,
                "no empty shelf");
        channel.latest.add(new InnertubeEndpoint.Video("first"));
        check(searchResults(videos, channels, playlists, 0, "").getContentCount() == 2,
                "one available upload is not discarded");
        channel.latest.add(new InnertubeEndpoint.Video("second"));
        channel.latest.add(new InnertubeEndpoint.Video("third"));
        AndroidSearchProto.Root.Contents.SearchResults results =
                AndroidSearchProto.Root.Contents.SearchResults.parseFrom(
                        searchResults(videos, channels, playlists, 0, "").toByteArray());
        check(results.getContentCount() == 2 && results.getContent(0).getSection(0).getContent(0)
                .getChannel(0).hasSearchMenu(), "channel precedes shelf");
        check(results.getContent(1).hasShelf(), "shelf is in supported section-list container");
        byte[] shelf = results.getContent(1).getShelf();
        check(string(field(field(reader(shelf), 1), 1), 1).equals("Latest from Channel"), "shelf title");
        ProtoReader list = field(field(reader(shelf), 5), VERTICAL_LIST);
        for (String id : new String[]{"first", "second", "third"}) {
            ProtoReader video = field(field(list, 1), SHELF_VIDEO);
            check(string(video, 1).equals(id), "upload order");
            check(string(field(field(video, 2), 1), 1).contains(id), "upload thumbnail");
            check(string(field(field(video, 3), 1), 1).equals("Video"), "upload title");
            check(string(field(field(video, 8), 48687757), 1).equals(id), "upload watch navigation");
        }
        check(list.readTag() == 48 && list.readInt32() == 2 && !list.hasMore(), "two initially visible");
        modern = false;
        check(card(channel).hasHandle() && !card(channel).hasSubscribeButton(), "older client");
        check(searchResults(videos, channels, playlists, 0, "").getContentCount() == 1,
                "no shelf for older clients");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "SearchChannelCardCheck.java"
    test.write_text(java)
    base64 = directory / "Base64.java"
    base64.write_text("""package android.util;
public class Base64 {
    public static final int URL_SAFE = 8, NO_WRAP = 2;
    public static String encodeToString(byte[] data, int flags) {
        return java.util.Base64.getUrlEncoder().encodeToString(data);
    }
}
""")
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")),
                    str(test), str(base64)], check=True)
    subprocess.run(["java", "-cp", str(directory), "SearchChannelCardCheck"], check=True)
print("Search channel card checks passed")
