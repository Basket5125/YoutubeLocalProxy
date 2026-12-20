#!/usr/bin/env python3
"""Check native fullscreen end-screen channel and action renderers."""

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
class InnertubeEndpoint {
    static class Video {
        String id = "abcdefghijk", title = "Video title", channel = "Creator",
                channelId = "UCcreator", likes = "53000", dislikes = "576";
    }
    static class WatchPage {
        Video video = new Video();
        String ownerAvatar = "https://example.test/avatar", subscribers = "933", likeStatus = "";
    }
}
class FullscreenEngagementCheck {
    static final int ICON_SHARE = 43, ICON_ADDTO = 44, ICON_LIKE = 1, ICON_DISLIKE = 2,
            ICON_LIKE_SELECTED = 301, ICON_DISLIKE_SELECTED = 302;
    static String tr(String s) { return s; }
    static String avatarOrDefault(String s) { return s; }
    static String subscriberText(String s) { return s + " subscribers"; }
    static long parseCount(String s) { return Long.parseLong(s); }
    static String shortNumber(long n) { return Long.toString(n); }
    static AndroidFullNextProto.ButtonEndpoint shareEndpoint(String id, String title) {
        return new AndroidFullNextProto.ButtonEndpoint().setNativeSharePanel("native-share");
    }
""" + "\n".join(extract(s) for s in (
    "    private static byte[] rawField(",
    "    private static AndroidFullNextProto.TextRuns nextRuns(",
    "    private static AndroidFullNextProto.Thumbnails nextThumbnails(",
    "    private static AndroidFullNextProto.BrowseNavigation nextChannelNavigation(",
    "    private static AndroidFullNextProto.SlimMetadataButton likeButton(",
    "    private static AndroidFullNextProto.SlimMetadataButton slimButton(int icon, String text,",
    "    private static byte[] fullscreenEngagement(",
)) + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static ProtoReader field(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) {
                check((tag & 7) == 2, "message wire type");
                return r.readMessage();
            }
            r.skip(tag);
        }
        throw new AssertionError("missing field " + number);
    }
    static String text(ProtoReader r) throws Exception {
        ProtoReader run = field(r, 1);
        check(run.readTag() == 10, "text run");
        return run.readString();
    }
    static ProtoReader encoded(byte[] bytes) { return new ProtoReader(bytes, 0, bytes.length); }
    public static void main(String[] args) throws Exception {
        InnertubeEndpoint.WatchPage page = new InnertubeEndpoint.WatchPage();
        AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents subscribe =
                new AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents()
                        .setChannelId(page.video.channelId);
        AndroidFullNextProto.Root.PlayerOverlays.PlayerOverlaysRenderer overlay =
                new AndroidFullNextProto.Root.PlayerOverlays.PlayerOverlaysRenderer()
                        .setEngagement(fullscreenEngagement(page, subscribe));
        ProtoReader engagement = field(field(encoded(overlay.toByteArray()), 15), 193948706);
        check(text(field(engagement, 1)).equals("Video title"), "title");
        ProtoReader channel = field(field(engagement, 5), 213527322);
        ProtoReader avatar = field(field(channel, 1), 1);
        check(avatar.readTag() == 10 && avatar.readString().equals(page.ownerAvatar), "avatar");
        check(text(field(channel, 2)).equals("Creator"), "channel name");
        check(text(field(channel, 3)).equals("933 subscribers"), "subscriber count");
        ProtoReader navigation = field(field(channel, 4), 48687626);
        check(navigation.readTag() == 18 && navigation.readString().equals("UCcreator"),
                "channel navigation");
        ProtoReader nativeSubscribe = field(field(channel, 5), 55419609);
        check(nativeSubscribe.readTag() == 58 && nativeSubscribe.readString().equals("UCcreator")
                && !nativeSubscribe.hasMore(), "reuse watch subscribe renderer");
        ProtoReader actions = field(field(engagement, 6), 216237820);
        ProtoReader like = field(field(actions, 1), 124608045);
        check(text(field(field(field(like, 26), 79971800), 6)).equals("53000"), "like count");
        ProtoReader dislike = field(field(actions, 1), 124608045);
        check(text(field(field(field(dislike, 26), 79971800), 6)).equals("576"), "dislike count");
        ProtoReader share = field(field(field(field(actions, 1), 124608017), 22), 65153809);
        check(text(field(share, 5)).equals("Share"), "share button");
        ProtoReader save = field(field(actions, 1), 223882085);
        ProtoReader button = field(field(save, 1), 65153809);
        check(text(field(button, 5)).equals("Save"), "save label");
        ProtoReader addTo = field(field(button, 9), 69487224);
        check(addTo.readTag() == 10 && addTo.readString().equals(page.video.id), "save target");
        check(!actions.hasMore() && !engagement.hasMore(), "four native actions");
        page.likeStatus = "LIKE";
        ProtoReader ratedEngagement = field(encoded(fullscreenEngagement(page, subscribe)), 193948706);
        ProtoReader ratedActions = field(field(ratedEngagement, 6), 216237820);
        ProtoReader rated = field(field(field(field(ratedActions, 1), 124608045), 26), 79971800);
        check(rated.readTag() == 24 && rated.readInt32() == 1, "account rating retained");
        check(text(field(rated, 6)).equals("52999"), "unlike count");
        check(text(field(rated, 9)).equals("53000"), "rated count");
        check(new AndroidFullNextProto.Root.PlayerOverlays.PlayerOverlaysRenderer()
                .setEngagement(null).toByteArray().length == 0, "other clients omit engagement");
    }
}
"""

assert ".setEngagement(isClient143853()" in source
assert "? fullscreenEngagement(page, subscribe) : null)" in source

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "FullscreenEngagementCheck.java"
    test.write_text(java)
    subprocess.run(["javac", "-d", str(directory),
                    *(str(p) for p in proto_dir.glob("*.java")), str(test)], check=True)
    subprocess.run(["java", "-cp", str(directory), "FullscreenEngagementCheck"], check=True)
print("Fullscreen engagement checks passed")
