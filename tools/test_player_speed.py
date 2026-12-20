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
    "    static StreamFormat withDimensions(",
    "    static StreamFormat progressive360p(",
    "    static StreamFormat muxedQuality(",
    "    static boolean validStoryboardSpec(String spec) {",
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
                    boolean nativeEngine = false;
                    while (media.hasMore()) {
                        int mediaTag = media.readTag();
                        if (mediaTag == (53 << 3)) supported = media.readBool();
                        else if (mediaTag == (122 << 3)) nativeEngine = media.readBool();
                        else media.skip(mediaTag);
                    }
                    check(nativeEngine, "select native ExoPlayer v2 instead of MediaPlayer");
                } else if ((field >>> 3) == 97972894) {
                    ProtoReader speed = config.readMessage();
                    check(speed.readTag() == 24 && !speed.readBool(),
                            "native speed unavailable flag must be false");
                    check(speed.readTag() == 32 && speed.readBool() && !speed.hasMore(),
                            "native speed field 4 must be true");
                    enabled = true;
                } else {
                    config.skip(field);
                }
            }
        }
        check(supported == enabled, "both speed gates must be present");
        return supported;
    }

    static boolean hasVr(byte[] bytes) throws Exception {
        ProtoReader root = new ProtoReader(bytes, 0, bytes.length);
        while (root.hasMore()) {
            int tag = root.readTag();
            if ((tag >>> 3) != 15) { root.skip(tag); continue; }
            ProtoReader config = root.readMessage();
            while (config.hasMore()) {
                int field = config.readTag();
                if ((field >>> 3) != 103006635) { config.skip(field); continue; }
                check((field & 7) == 2, "native VR configuration is a message");
                ProtoReader vr = config.readMessage();
                check(vr.readTag() == 8 && vr.readBool() && !vr.hasMore(),
                        "native VR eligibility field 1");
                return true;
            }
        }
        return false;
    }

    public static void main(String[] args) throws Exception {
        PlayerInfo info = new PlayerInfo();
        info.videoId = "video";
        info.title = "title";
        info.formats.add(new StreamFormat(18, "https://example.com/video", 640, 360,
                "medium", "360p", "video/mp4"));
        check(!hasSpeed(player(info, 14)), "unknown live status");
        info.isLiveContent = false;
        info.infoCards = new AndroidPlayerProto.Root.InfoCards().setCollection(
                new AndroidPlayerProto.Root.InfoCards.Collection());
        check(AndroidPlayerProto.Root.parseFrom(player(info, 14)).hasCards(), "14 card response");
        check(AndroidPlayerProto.Root.parseFrom(player(info, 15)).hasCards(), "15 card response");
        check(!AndroidPlayerProto.Root.parseFrom(player(info, 12)).hasCards(), "older client has no cards");
        byte[] response = player(info, 14);
        check(hasSpeed(response), "14.x playback speed");
        AndroidPlayerProto.Root parsed = AndroidPlayerProto.Root.parseFrom(response);
        check(parsed.getPlayerconfigmsg(0).getPlaybackSpeed().hasEnabled()
                && parsed.getPlayerconfigmsg(0).getPlaybackSpeed().getEnabled(), "parse speed");
        check(parsed.getPlayerconfigmsg(0).getPlaybackSpeed().hasUnavailable()
                && !parsed.getPlayerconfigmsg(0).getPlaybackSpeed().getUnavailable(),
                "do not disable the native speed menu action");
        check(parsed.getPlayerconfigmsg(0).getMediaPlayer().hasPlaybackSpeedSupported()
                && parsed.getPlayerconfigmsg(0).getMediaPlayer().getPlaybackSpeedSupported(),
                "parse speed capability");
        check(parsed.getPlayerconfigmsg(0).getMediaPlayer().getExoPlayerV2Enabled(),
                "progressive video uses the native engine that supports speed");
        check(parsed.getFormatsCount() == 1 && parsed.getFormats(0).getNondashFormatCount() == 1,
                "preserve stream");
        check(parsed.getVideoMetadata(0).getTitle().equals("title"), "preserve metadata");
        for (int[] dimensions : new int[][] {{360, 640}, {360, 360}, {640, 360}}) {
            PlayerInfo shaped = new PlayerInfo();
            shaped.videoId = "video";
            shaped.formats.add(withDimensions(progressive360p("https://example.com/direct"), dimensions));
            shaped.formats.add(withDimensions(muxedQuality(720, "https://example.com/muxed"), dimensions));
            AndroidPlayerProto.Root.PlayerFormats formats = AndroidPlayerProto.Root
                    .parseFrom(player(shaped, 14)).getFormats(0);
            for (int index = 0; index < 2; index++) {
                AndroidPlayerProto.Root.PlayerFormats.Format format = formats.getNondashFormat(index);
                check(format.getVideoWidth() == dimensions[0] && format.getVideoHeight() == dimensions[1],
                        "preserve selected stream dimensions");
                check(format.getSortKey() == (index == 0 ? 360 : 720), "preserve quality order");
            }
        }
        StreamFormat unknown = progressive360p("https://example.com/direct");
        check(withDimensions(unknown, null) == unknown
                && withDimensions(unknown, new int[] {0, 360}) == unknown,
                "missing dimensions keep original behavior");
        PlayerInfo spherical = new PlayerInfo();
        spherical.videoId = "sphere";
        spherical.isEquirectangular = true;
        spherical.formats.add(muxedQuality(720, "https://example.com/360"));
        spherical.formats.add(new StreamFormat(140, "https://example.com/audio", 0, 0,
                "tiny", "", "audio/mp4"));
        check(hasVr(player(spherical, 14)), "spherical video native Watch in VR");
        check(AndroidPlayerProto.Root.parseFrom(player(spherical, 14)).getPlayerconfigmsg(0)
                .getVr().getSupported(), "parse native VR eligibility");
        check(AndroidPlayerProto.Root.parseFrom(player(spherical, 14)).getPlayerconfigmsg(0)
                .getMediaPlayer().getExoPlayerV2Enabled(), "VR selects a capable native engine");
        spherical.isLiveContent = false;
        byte[] vrAndSpeed = player(spherical, 14);
        check(hasVr(vrAndSpeed) && hasSpeed(vrAndSpeed)
                && AndroidPlayerProto.Root.parseFrom(vrAndSpeed).getPlayerconfigmsgCount() == 1,
                "VR and speed coexist in one native player configuration");
        spherical.isLiveContent = true;
        check(hasVr(player(spherical, 14)) && !hasSpeed(player(spherical, 14)),
                "live spherical videos keep VR without playback speed");
        check(!hasVr(player(spherical, 12)) && !hasVr(player(spherical, 15)),
                "other clients unchanged");
        spherical.error = "unavailable";
        check(!hasVr(player(spherical, 14)), "no VR menu for unavailable video");
        spherical.error = "";
        AndroidPlayerProto.Root.PlayerFormats sphereFormats = AndroidPlayerProto.Root
                .parseFrom(player(spherical, 14)).getFormats(0);
        check(sphereFormats.getNondashFormat(0).getProjectionType() == 2,
                "native spherical enum");
        check(sphereFormats.getNondashFormat(1).getProjectionType() == 0, "audio stays non-spherical");
        ProtoReader sphereWire = new ProtoReader(sphereFormats.getNondashFormat(0).toByteArray(),
                0, sphereFormats.getNondashFormat(0).toByteArray().length);
        boolean projectionFound = false;
        while (sphereWire.hasMore()) {
            int tag = sphereWire.readTag();
            if ((tag >>> 3) == 27) {
                check(tag == (27 << 3) && sphereWire.readInt32() == 2, "APK spherical wire field");
                projectionFound = true;
            } else sphereWire.skip(tag);
        }
        check(projectionFound, "projection serialized");
        check(AndroidPlayerProto.Root.parseFrom(player(spherical, 12)).getFormats(0)
                .getNondashFormat(0).getProjectionType() == 0, "unverified older clients unchanged");
        spherical.isEquirectangular = false;
        check(!hasVr(player(spherical, 14)), "ordinary video has no spherical VR menu");
        check(AndroidPlayerProto.Root.parseFrom(player(spherical, 14)).getFormats(0)
                .getNondashFormat(0).getProjectionType() == 0, "ordinary video stays flat");
        check(!hasSpeed(player(info, 12)) && !hasSpeed(player(info, 15)), "other versions");
        String spec = "https://i.ytimg.com/sb/example/storyboard3_L$L/$N.jpg?sigh=$S"
                + "|48#27#100#10#10#0#default#sig|160#90#101#5#5#1000#M$M#sig";
        info.lengthSeconds = 120;
        info.storyboardSpec = spec;
        parsed = AndroidPlayerProto.Root.parseFrom(player(info, 14));
        check(parsed.getStoryboardCount() == 1, "storyboard present");
        check(parsed.getStoryboard(0).getSbCount() == 1
                && parsed.getStoryboard(0).getSb(0).getSbLink().equals(spec),
                "native VOD storyboard spec");
        check(parsed.getStoryboard(0).getPlayerStoryboardSpecCount() == 0,
                "do not send a VOD spec as a live storyboard");
        byte[] storyboard = parsed.getStoryboard(0).toByteArray();
        ProtoReader storyboardReader = new ProtoReader(storyboard, 0, storyboard.length);
        check(storyboardReader.readTag() == (55735497 << 3 | 2),
                "APK standard storyboard renderer");
        ProtoReader nativeSpec = storyboardReader.readMessage();
        check(nativeSpec.readTag() == 10 && nativeSpec.readString().equals(spec)
                && !nativeSpec.hasMore() && !storyboardReader.hasMore(),
                "native storyboard reads the complete spec in field 1");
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
        check(!AndroidPlayerProto.Root.parseFrom(player(info, 14)).hasCards(), "error has no cards");
        check(!hasSpeed(player(info, 14)), "error response");
        check(AndroidPlayerProto.Root.parseFrom(player(info, 14)).getStoryboardCount() == 0, "error storyboard");
        info.error = "";
        info.formats.clear();
        check(!AndroidPlayerProto.Root.parseFrom(player(info, 14)).hasCards(), "no stream has no cards");
        check(!hasSpeed(player(info, 14)), "missing streams");
        check(AndroidPlayerProto.Root.parseFrom(player(info, 14)).getStoryboardCount() == 0, "missing stream storyboard");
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
