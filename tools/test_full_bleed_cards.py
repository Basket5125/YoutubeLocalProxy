#!/usr/bin/env python3
"""Check modern feed-card styles and preserved card fields without Gradle."""

from pathlib import Path
import subprocess
import tempfile


root = Path(__file__).resolve().parents[1]
proto_dir = root / "app/src/main/java/com/viitube/proxy/proto"
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiResponses.java").read_text()
endpoint = (root / "app/src/main/java/com/viitube/proxy/YoutubeiEndpoint.java").read_text()


def extract(signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


java = """
import com.viitube.proxy.proto.*;
class FullBleedCardsCheck {
    static final ThreadLocal<Integer> CLIENT_VERSION = new ThreadLocal<Integer>();
    static final ThreadLocal<String> CLIENT_VERSION_FULL = new ThreadLocal<String>();
    static final int ICON_SHARE = 100, ICON_ADDTO = 46, ADD_TO_PLAYLIST_ENDPOINT = 69487224;
    static class YouTubeAuth {
        static boolean signed;
        static boolean signedIn() { return signed; }
    }
    static class YoutubeiResponses {
        static boolean useModernFeedLayout() { return FullBleedCardsCheck.useModernFeedLayout(); }
        static boolean isClient143853() { return FullBleedCardsCheck.isClient143853(); }
        static String tr(String s) { return s; }
    }
    static String tr(String s) { return s; }
    static class InnertubeEndpoint {
        static class Video {
            String id = "video", title = "title", channel = "channel", channelId = "UC1";
            String views = "123", published = "date", channelAvatar = "", duration = "1:23";
        }
    }
    static long parseCount(String s) { return Long.parseLong(s); }
    static String shortCount(long n, String unit) { return n + " " + unit; }
    static String relativeTime(String s, long now) { return s; }
    static String maxresThumbnail(String id) { return "max/" + id; }
    static String hqThumbnail(String id) { return "hq/" + id; }
    static String avatarOrDefault(String avatar) { return avatar.isEmpty() ? "default" : avatar; }
    static String lengthText(String duration) { return duration; }
    static VideoListProto.TextRuns browseRuns(String text) {
        return new VideoListProto.TextRuns().addRun(new VideoListProto.TextRuns.TextRun().setText(text));
    }
    static VideoListProto.Thumbnails browseThumbnails(String url, int width, int height) {
        return new VideoListProto.Thumbnails().addThumb(
                new VideoListProto.Thumbnails.Thumbnail().setUrl(url).setWidth(width).setHeight(height));
    }
    static VideoListProto.BrowseNavigation browseNavigation(String id, String params, String url) {
        return new VideoListProto.BrowseNavigation();
    }
""" + "\n".join(extract(s) for s in (
    "    static void setClientVersion(int major, String version) {",
    "    static boolean isClient143853() {",
    "    static boolean useModernFeedLayout() {",
    "    private static boolean shareIntentKnown() {",
    "    static byte[] videoMenu(",
    "    private static byte[] rawField(",
    "    private static byte[] formattedBytes(",
    "    private static byte[] iconBytes(",
    "    private static byte[] stringField(",
    "    private static AndroidFullNextProto.ButtonEndpoint shareEndpoint(",
    "    private static AndroidFullNextProto.ButtonEndpoint nativeShareEndpoint(",
    "    static VideoListProto.VideoWithContextRenderer browseFeedVideo(",
)) + "\n" + endpoint[endpoint.index("    private static String feedCardCacheSuffix() {"):
                       endpoint.index("\n    }", endpoint.index("    private static String feedCardCacheSuffix() {")) + len("\n    }")] + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static VideoListProto.VideoWithContextRenderer card() throws Exception {
        return VideoListProto.VideoWithContextRenderer.parseFrom(
                browseFeedVideo(new InnertubeEndpoint.Video(), "", 0).toByteArray());
    }
    static ProtoReader field(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return r.readMessage();
            r.skip(tag);
        }
        return null;
    }
    static String string(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return r.readString();
            r.skip(tag);
        }
        throw new AssertionError("missing string " + number);
    }
    static void nativePanel(AndroidFullNextProto.ButtonEndpoint button, String url, String title)
            throws Exception {
        byte[] raw = button.toByteArray();
        check(java.util.Arrays.equals(raw, AndroidFullNextProto.ButtonEndpoint.parseFrom(raw).toByteArray()),
                "native endpoint round trip");
        ProtoReader endpoint = field(new ProtoReader(raw, 0, raw.length), 85383280);
        String encoded = string(endpoint, 2);
        byte[] decoded = java.util.Base64.getUrlDecoder().decode(encoded);
        ProtoReader response = new ProtoReader(decoded, 0, decoded.length);
        ProtoReader panel = field(field(response, 2), 64907033);
        check(string(panel, 2).equals(url), "copy URL");
        check(string(field(field(panel, 5), 1), 1).equals("Share"), "panel heading");
        check(string(field(field(panel, 6), 1), 1).equals("Copy link"), "copy label");
        ProtoReader app = field(field(panel, 7), 61096701);
        ProtoReader text = field(app, 3);
        check(string(text, 1).equals("android.intent.extra.TEXT")
                && string(text, 2).equals(url), "share target text");
        ProtoReader subject = field(app, 3);
        if (title.isEmpty()) check(subject == null, "no empty subject");
        else check(string(subject, 1).equals("android.intent.extra.SUBJECT")
                && string(subject, 2).equals(title), "share target subject");
    }
    static void menu(VideoListProto.VideoWithContextRenderer card, boolean signed) throws Exception {
        byte[] raw = card.getRawMenu();
        check(raw != null, "card menu");
        ProtoReader menu = field(new ProtoReader(raw, 0, raw.length), 66439850);
        ProtoReader item = field(field(menu, 1), 66441108);
        ProtoReader text = field(field(item, 1), 1);
        check(text.readTag() == 10 && text.readString().equals(signed ? "Save to playlist" : "Share"),
                "first menu action");
        field(item, 2);
        ProtoReader endpoint = field(item, 3);
        check(field(endpoint, signed ? 69487224 : 85383280) != null, "action endpoint");
        if (signed) check(field(menu, 1) != null, "share follows save");
    }
    public static void main(String[] args) throws Exception {
        check(!card().hasCardStyle(), "unknown version");
        setClientVersion(14, "14.38.53");
        nativePanel(shareEndpoint("video", "A title"), "https://youtu.be/video", "A title");
        nativePanel(nativeShareEndpoint("https://youtube.com/post/123", ""),
                "https://youtube.com/post/123", "");
        check(feedCardCacheSuffix().contains("share14_"), "separate native share cache");
        VideoListProto.VideoWithContextRenderer card = card();
        menu(card, false);
        YouTubeAuth.signed = true;
        menu(card(), true);
        check(card.hasCardStyle() && card.getCardStyle().hasType()
                && card.getCardStyle().getType() == 5, "full-bleed style");
        ProtoReader wire = new ProtoReader(card.toByteArray(), 0, card.toByteArray().length);
        boolean found = false;
        while (wire.hasMore()) {
            int tag = wire.readTag();
            if ((tag >>> 3) == 26) {
                check((tag & 7) == 2, "style message wire type");
                ProtoReader style = wire.readMessage();
                check(style.readTag() == 8 && style.readInt32() == 5 && !style.hasMore(),
                        "style wire value");
                found = true;
            } else wire.skip(tag);
        }
        check(found, "style field");
        check(card.getVideoId().equals("video") && card.hasNavData(), "watch navigation");
        check(card.getTitle().getRun(0).getText().equals("title"), "title");
        check(card.getByline().getRun(0).getText().contains("channel"), "byline");
        check(card.getThumbnail().getThumbCount() == 2 && card.hasAvatar(), "images");
        check(card.hasDuration() && card.getOverlayCount() == 1, "duration");
        setClientVersion(14, "14.38.52");
        check(shareEndpoint("video", "A title").hasShare(), "other 14.x uses system share");
        check(!feedCardCacheSuffix().contains("share14_"), "no native share cache for other clients");
        check(card().hasCardStyle(), "other 14.x version");
        setClientVersion(13, "13.01.00");
        check(card().hasCardStyle() && card().getRawMenu() != null, "13.x layout and menu");
        check(feedCardCacheSuffix().contains("signed_"), "signed modern cache");
        YouTubeAuth.signed = false;
        check(feedCardCacheSuffix().contains("guest_"), "guest modern cache");
        setClientVersion(12, "12.45.56");
        check(!card().hasCardStyle(), "older feed renderer");
        check(feedCardCacheSuffix().isEmpty(), "older cache is separate");
        setClientVersion(15, "15.01.00");
        check(card().hasCardStyle() && card().getRawMenu() != null, "15.x layout and menu");
        setClientVersion(20, "20.01.00");
        check(card().hasCardStyle(), "later version");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "FullBleedCardsCheck.java"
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
    subprocess.run(
        ["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test), str(base64)],
        check=True,
    )
    subprocess.run(["java", "-cp", str(directory), "FullBleedCardsCheck"], check=True)
print("Full-bleed card checks passed")
