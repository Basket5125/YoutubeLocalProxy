#!/usr/bin/env python3
"""Check the native Up next countdown and its navigation without Gradle."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
proto_dir = root / "app/src/main/java/com/viitube/proxy/proto"
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiResponses.java").read_text()
innertube_source = (root / "app/src/main/java/com/viitube/proxy/InnertubeEndpoint.java").read_text()


def extract(signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


java = """
import com.viitube.proxy.proto.*;
import java.util.*;
class InnertubeEndpoint {
    static class Video {
        String id = "", title = "", channel = "", duration = "";
    }
    private static final java.util.regex.Pattern ISO_DURATION =
            java.util.regex.Pattern.compile("(?:(\\\\d+)H)?(?:(\\\\d+)M)?(?:(\\\\d+)S)?");
""" + innertube_source[
    innertube_source.index("    static int durationSecondsPublic("):
    innertube_source.index("\n    }", innertube_source.index("    static int durationSecondsPublic(")) + len("\n    }")
] + """
}
class UpNextCheck {
    static String tr(String s) { return s; }
    static final ThreadLocal<Integer> CLIENT_VERSION = new ThreadLocal<Integer>();
    static final ThreadLocal<String> CLIENT_VERSION_FULL = new ThreadLocal<String>();
    static final int SET_SHUFFLE = 2, SET_LOOP = 3;
""" + "\n".join(extract(s) for s in (
    "    private static String hqThumbnail(",
    "    static String lengthText(",
    "    static void setClientVersion(",
    "    static boolean isClient143853(",
    "    private static byte[] rawField(",
    "    private static AndroidFullNextProto.TextRuns nextRuns(",
    "    private static AndroidFullNextProto.Thumbnails nextThumbnails(",
    "    static final class Queue {",
    "    private static AndroidFullNextProto.WatchNavigation watchNavigation(",
    "    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay\n            autoplaySet(",
    "    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay\n            queueSet(",
    "    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay\n            .AutoplayRenderer.AutoplaySet newSet(",
    "    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay\n            .AutoplayRenderer.AutoplaySet.Autonav autonav(",
    "    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay\n            autoplay(",
    "    private static byte[] upNextOverlay(",
    "    private static byte[] durationBadge(",
    "    private static void setEndScreenDuration(",
    "    private static boolean useNativeUpNext(",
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
    static String text(ProtoReader reader) throws Exception {
        ProtoReader run = field(reader, 1);
        check(run.readTag() == 10, "run tag");
        return run.readString();
    }
    static void target(ProtoReader endpoint) throws Exception {
        ProtoReader watch = field(endpoint, 48687757);
        check(watch.readTag() == 10 && watch.readString().equals("abcdefghijk"), "watch target");
    }
    public static void main(String[] args) throws Exception {
        InnertubeEndpoint.Video video = new InnertubeEndpoint.Video();
        video.id = "abcdefghijk"; video.title = "Next video"; video.channel = "Creator";
        video.duration = "7:20";
        AndroidFullNextProto.Root.PlayerOverlays.PlayerOverlaysRenderer renderer =
                new AndroidFullNextProto.Root.PlayerOverlays.PlayerOverlaysRenderer()
                        .setAutonav(upNextOverlay(video));
        byte[] bytes = renderer.toByteArray();
        ProtoReader overlay = field(field(new ProtoReader(bytes, 0, bytes.length), 4), 92155347);
        check(text(field(overlay, 1)).equals("Up next"), "overlay title");
        check(text(field(overlay, 2)).equals("Next video"), "video title");
        check(text(field(overlay, 3)).equals("Creator"), "channel");
        ProtoReader thumbnail = field(field(overlay, 7), 1);
        check(thumbnail.readTag() == 10 && thumbnail.readString().contains(video.id), "thumbnail");
        check(overlay.readTag() == 64 && overlay.readInt32() == 8, "eight second countdown");
        ProtoReader cancel = field(field(overlay, 9), 65153809);
        check(text(field(cancel, 5)).equals("Cancel"), "cancel label");
        ProtoReader play = field(field(overlay, 10), 65153809);
        check(text(field(play, 5)).equals("Play now"), "play label");
        target(field(play, 9));
        check(text(field(field(field(overlay, 16), 121720768), 1)).equals("7:20"),
                "native duration badge");
        video.duration = "";
        byte[] noDuration = upNextOverlay(video);
        ProtoReader noDurationOverlay = field(new ProtoReader(noDuration, 0, noDuration.length), 92155347);
        boolean foundDuration = false;
        while (noDurationOverlay.hasMore()) {
            int tag = noDurationOverlay.readTag();
            if ((tag >>> 3) == 16) foundDuration = true;
            noDurationOverlay.skip(tag);
        }
        check(!foundDuration, "missing duration does not show a badge");

        AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.Autoplay.AutoplayRenderer
                .AutoplaySet countdown = autoplaySet(video.id, true).getAutoplay(0).getSet(0);
        check(!countdown.hasAutoplayVideo() && countdown.hasNextButtonVideo()
                && countdown.hasAutonavVideo(), "countdown replaces immediate autoplay");
        target(new ProtoReader(countdown.getAutonavVideo().getVideo(0).getNavData().toByteArray(),
                0, countdown.getAutonavVideo().getVideo(0).getNavData().toByteArray().length));
        check(autoplaySet(video.id, false).getAutoplay(0).getSet(0).hasAutoplayVideo(),
                "other clients retain immediate autoplay");
        Queue queue = new Queue();
        queue.playlistId = "playlist";
        queue.videos.add(new InnertubeEndpoint.Video()); queue.videos.add(video);
        check(queueSet(queue).getAutoplay(0).getSet(0).hasAutoplayVideo(),
                "playlist autoplay remains intact");
        check(queueSet(queue).getAutoplay(0).getSetCount() == 3, "shuffle and loop retained");
        setClientVersion(14, "14.38.53");
        AndroidFullNextProto.EndScreenVideo card = new AndroidFullNextProto.EndScreenVideo()
                .setByline(nextRuns(video.channel));
        setEndScreenDuration(card, "440");
        byte[] cardBytes = card.toByteArray();
        ProtoReader item = new ProtoReader(cardBytes, 0, cardBytes.length);
        check(text(field(item, 4)).equals("Creator"), "creator byline");
        check(item.readTag() == (16 << 3 | 2), "no field 5 overriding the byline");
        check(text(field(field(item.readMessage(), 121720768), 1)).equals("7:20"),
                "end-screen thumbnail duration");
        setEndScreenDuration(card, "");
        cardBytes = card.toByteArray();
        item = new ProtoReader(cardBytes, 0, cardBytes.length);
        check(text(field(item, 4)).equals("Creator") && !item.hasMore(), "no empty badge");
        check(useNativeUpNext(null, false, Arrays.asList(video)), "supported standalone video");
        check(!useNativeUpNext(queue, true, Arrays.asList(video)), "playlist excluded");
        check(!useNativeUpNext(null, true, Arrays.asList(video)), "unavailable playlist queue excluded");
        check(!useNativeUpNext(queue, false, Arrays.asList(video)), "loaded queue excluded");
        check(!useNativeUpNext(null, false, Collections.<InnertubeEndpoint.Video>emptyList()),
                "no overlay without next video");
        setClientVersion(14, "14.38.52");
        setEndScreenDuration(card, "440");
        cardBytes = card.toByteArray();
        item = new ProtoReader(cardBytes, 0, cardBytes.length);
        check(text(field(item, 5)).equals("7:20") && !item.hasMore(), "legacy duration");
        check(!useNativeUpNext(null, false, Arrays.asList(video)), "other client versions unchanged");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "UpNextCheck.java"
    test.write_text(java)
    subprocess.run(
        ["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test)],
        check=True,
    )
    subprocess.run(["java", "-cp", str(directory), "UpNextCheck"], check=True)
print("Native Up next checks passed")
