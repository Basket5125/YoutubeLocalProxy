#!/usr/bin/env python3
"""Check the legacy player speed configuration without the Android build."""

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


audio_start = endpoint.index("    private static void addPlaybackAudio(")
audio_helper = endpoint[audio_start:endpoint.index("\n    }", audio_start) + len("\n    }")]
audio_helper = audio_helper.replace("YoutubeiResponses.", "")

java = """
import com.viitube.proxy.proto.*;
class PlayerSpeedCheck {
    static String hqThumbnail(String id) { return "https://example.com/" + id; }
""" + "\n".join(extract(s) for s in (
    "    static final class PlayerInfo {",
    "    static final class CaptionTrack {",
    "    static final class StreamFormat {",
    "    static StreamFormat audioOnly(",
    "    static StreamFormat adaptiveAudio(",
    "    static boolean validStoryboardSpec(String spec) {",
    "    static byte[] player(PlayerInfo info, int clientMajorVersion) {",
)) + "\n" + audio_helper + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    static boolean hasSpeed(byte[] bytes) throws Exception {
        ProtoReader root = new ProtoReader(bytes, 0, bytes.length);
        boolean supported = false;
        boolean enabled = false;
        while (root.hasMore()) {
            int tag = root.readTag();
            if ((tag >>> 3) != 15) { root.skip(tag); continue; }
            ProtoReader config = root.readMessage();
            while (config.hasMore()) {
                int field = config.readTag();
                if ((field >>> 3) == 57825011) {
                    ProtoReader media = config.readMessage();
                    check(media.readTag() == (53 << 3) && media.readBool() && !media.hasMore(),
                            "media field 53 must be true");
                    supported = true;
                } else if ((field >>> 3) == 97972894) {
                    ProtoReader speed = config.readMessage();
                    check(speed.readTag() == 24 && speed.readBool() && !speed.hasMore(),
                            "speed field 3 must be true");
                    enabled = true;
                } else {
                    config.skip(field);
                }
            }
        }
        check(supported == enabled, "both speed gates must be present");
        return supported;
    }

    public static void main(String[] args) throws Exception {
        PlayerInfo info = new PlayerInfo();
        info.videoId = "video";
        info.title = "title";
        info.formats.add(new StreamFormat(18, "https://example.com/video", 640, 360,
                "medium", "360p", "video/mp4"));
        check(!hasSpeed(player(info, 14)), "unknown live status");
        info.isLiveContent = false;
        byte[] response = player(info, 14);
        check(hasSpeed(response), "14.x playback speed");
        AndroidPlayerProto.Root parsed = AndroidPlayerProto.Root.parseFrom(response);
        check(parsed.getPlayerconfigmsg(0).getPlaybackSpeed().hasEnabled()
                && parsed.getPlayerconfigmsg(0).getPlaybackSpeed().getEnabled(), "parse speed");
        check(parsed.getPlayerconfigmsg(0).getMediaPlayer().hasPlaybackSpeedSupported()
                && parsed.getPlayerconfigmsg(0).getMediaPlayer().getPlaybackSpeedSupported(),
                "parse speed capability");
        check(parsed.getFormatsCount() == 1 && parsed.getFormats(0).getNondashFormatCount() == 1,
                "preserve stream");
        check(parsed.getVideoMetadata(0).getTitle().equals("title"), "preserve metadata");
        check(!hasSpeed(player(info, 12)) && !hasSpeed(player(info, 15)), "other versions");
        String spec = "https://i.ytimg.com/sb/example/storyboard3_L$L/$N.jpg?sigh=$S"
                + "|48#27#100#10#10#0#default#sig|160#90#101#5#5#1000#M$M#sig";
        info.lengthSeconds = 120;
        info.storyboardSpec = spec;
        parsed = AndroidPlayerProto.Root.parseFrom(player(info, 14));
        check(parsed.getStoryboardCount() == 1, "storyboard present");
        check(parsed.getStoryboard(0).getSbCount() == 0, "not legacy storyboard");
        check(parsed.getStoryboard(0).getPlayerStoryboardSpecCount() == 1
                && parsed.getStoryboard(0).getPlayerStoryboardSpec(0).getSpec().equals(spec),
                "modern storyboard spec");
        check(AndroidPlayerProto.Root.parseFrom(player(info, 12)).getStoryboardCount() == 0,
                "unverified older version");
        for (String invalid : new String[] {"", "https://example.test/x|1#2",
                "https://example.test/x|48#27#100#0#10#0#name#sig",
                "https://example.test/x|48#27#100#10#10#oops#name#sig",
                "https://example.test/x|48#27#100#50000#50000#0#name#sig",
                "https://example.test/x|48#27#100#10#10#0#name#sig|bad"}) {
            info.storyboardSpec = invalid;
            check(AndroidPlayerProto.Root.parseFrom(player(info, 14)).getStoryboardCount() == 0,
                    "malformed spec: " + invalid);
        }
        info.storyboardSpec = spec;
        info.lengthSeconds = 0;
        check(AndroidPlayerProto.Root.parseFrom(player(info, 14)).getStoryboardCount() == 0, "missing duration");
        info.lengthSeconds = Integer.MAX_VALUE;
        check(AndroidPlayerProto.Root.parseFrom(player(info, 14)).getStoryboardCount() == 0, "overflow duration");
        info.lengthSeconds = 120;
        info.isLiveContent = true;
        check(!hasSpeed(player(info, 14)), "live content");
        check(AndroidPlayerProto.Root.parseFrom(player(info, 14)).getStoryboardCount() == 0, "live storyboard");
        info.isLiveContent = false;
        info.error = "unavailable";
        check(!hasSpeed(player(info, 14)), "error response");
        check(AndroidPlayerProto.Root.parseFrom(player(info, 14)).getStoryboardCount() == 0, "error storyboard");
        info.error = "";
        info.formats.clear();
        check(!hasSpeed(player(info, 14)), "missing streams");
        check(AndroidPlayerProto.Root.parseFrom(player(info, 14)).getStoryboardCount() == 0, "missing stream storyboard");

        PlayerInfo playback = new PlayerInfo();
        playback.videoId = "video";
        playback.formats.add(new StreamFormat(18, "https://example.com/video", 640, 360,
                "medium", "360p", "video/mp4"));
        StreamFormat sound = adaptiveAudio(140, "https://example.com/audio", "", 128000,
                1000, new int[] {0, 100}, new int[] {101, 200});
        addPlaybackAudio(playback, sound, sound.url, 14, "select");
        parsed = AndroidPlayerProto.Root.parseFrom(player(playback, 14));
        check(parsed.getFormats(0).getNondashFormatCount() == 1
                && parsed.getFormats(0).getNondashFormat(0).getFormatId() == 18,
                "2019 video choices must not contain audio-only streams");
        check(parsed.getFormats(0).getDashFormatCount() == 1
                && parsed.getFormats(0).getDashFormat(0).getFormatId() == 140,
                "2019 background audio remains available");
        playback.formats.clear();
        addPlaybackAudio(playback, sound, sound.url, 14, "audio");
        parsed = AndroidPlayerProto.Root.parseFrom(player(playback, 14));
        check(parsed.getFormats(0).getNondashFormatCount() == 1,
                "explicit audio-only mode retains its plain audio stream");
        playback.formats.clear();
        addPlaybackAudio(playback, sound, sound.url, 12, "select");
        parsed = AndroidPlayerProto.Root.parseFrom(player(playback, 12));
        check(parsed.getFormats(0).getNondashFormatCount() == 1
                && parsed.getFormats(0).getDashFormatCount() == 1,
                "other clients retain both audio entries");
        playback.formats.clear();
        addPlaybackAudio(playback, null, null, 14, "select");
        check(playback.formats.isEmpty(), "missing audio must not create a format");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "PlayerSpeedCheck.java"
    test.write_text(java)
    subprocess.run(
        ["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test)],
        check=True,
    )
    subprocess.run(["java", "-cp", str(directory), "PlayerSpeedCheck"], check=True)
print("Player speed response checks passed")
