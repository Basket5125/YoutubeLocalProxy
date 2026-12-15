#!/usr/bin/env python3
"""Check the legacy player speed configuration without the Android build."""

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
class PlayerSpeedCheck {
    static String hqThumbnail(String id) { return "https://example.com/" + id; }
""" + "\n".join(extract(s) for s in (
    "    static final class PlayerInfo {",
    "    static final class CaptionTrack {",
    "    static final class StreamFormat {",
    "    static byte[] player(PlayerInfo info, int clientMajorVersion) {",
)) + """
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
        info.isLiveContent = true;
        check(!hasSpeed(player(info, 14)), "live content");
        info.isLiveContent = false;
        info.error = "unavailable";
        check(!hasSpeed(player(info, 14)), "error response");
        info.error = "";
        info.formats.clear();
        check(!hasSpeed(player(info, 14)), "missing streams");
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
