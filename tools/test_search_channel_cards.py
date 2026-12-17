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
class SearchChannelCardCheck {
    static class InnertubeEndpoint {
        static class SearchChannel {
            String id = "UCabcdefghijklmnopqrstuv", name = "Channel", avatar = "";
            String handle = "@channel", subscribers = "688", videos = "270 videos";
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
    static byte[] shareMenu(String url) {
        if (!url.equals("https://www.youtube.com/channel/UCabcdefghijklmnopqrstuv"))
            throw new AssertionError("channel share URL");
        return new byte[]{1, 2, 3};
    }
""" + "\n".join(extract(s) for s in (
    "    private static AndroidSearchProto.TextRuns searchRuns(",
    "    private static AndroidSearchProto.Thumbnails searchThumbnails(",
    "    private static AndroidSearchProto.ChannelRenderer searchChannel(",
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
    public static void main(String[] args) throws Exception {
        InnertubeEndpoint.SearchChannel channel = new InnertubeEndpoint.SearchChannel();
        AndroidSearchProto.ChannelRenderer card = card(channel);
        check(card.getSubCount().getRun(0).getText().equals("688 subscribers · 270 videos"),
                "combined counts");
        check(!card.hasHandle() && card.hasMenu(), "no handle and a menu");
        check(button(card).getInt3() == 0 && button(card).getChannelId().equals(channel.id),
                "red subscribe button and channel target");
        check(button(card).getActionCount() == 2, "subscribe and unsubscribe actions");
        YouTubeAuth.signed = true;
        AccountActions.subscribed = true;
        check(button(card(channel)).getInt3() == 1, "preserve real subscription state");
        YouTubeAuth.own = channel.id;
        check(!card(channel).hasSubscribeButton(), "own channel has no subscribe button");
        YouTubeAuth.own = "";
        channel.subscribers = "";
        check(card(channel).getSubCount().getRun(0).getText().equals("270 videos"), "videos only");
        channel.videos = "270";
        check(card(channel).getSubCount().getRun(0).getText().equals("270 videos"), "numeric video count");
        channel.videos = "";
        check(!card(channel).hasSubCount(), "missing counts remain absent");
        modern = false;
        check(card(channel).hasHandle() && !card(channel).hasSubscribeButton(), "older client");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "SearchChannelCardCheck.java"
    test.write_text(java)
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")),
                    str(test)], check=True)
    subprocess.run(["java", "-cp", str(directory), "SearchChannelCardCheck"], check=True)
print("Search channel card checks passed")
