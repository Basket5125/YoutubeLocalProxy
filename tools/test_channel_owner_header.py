#!/usr/bin/env python3
"""Check the 2019 owner-only channel header without an Android build."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
proxy = root / "app/src/main/java/com/viitube/proxy"
source = (proxy / "YoutubeiResponses.java").read_text()
endpoint = (proxy / "YoutubeiEndpoint.java").read_text()
start = source.index("    private static void channelOwnerActions(")
helper = source[start:source.index("\n    }", start) + len("\n    }")]
def extract(signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]

bell_helpers = "\n".join(extract(s) for s in (
    "    private static byte[] rawField(",
    "    private static byte[] iconBytes(",
    "    private static byte[] notificationBell(",
    "    private static void channelNotificationBell(",
))
assert "YouTubeAuth.signedIn() && channelId.equals(YouTubeAuth.ownChannel())" in source
assert "channelOwnerActions(c4, own, isClient143853(), channelId);" in source
assert '.setIdentifier("c4-subscribe");\n        channelNotificationBell(subscribe);' in source
assert 'channelId.equals(ownChannel(config))' in endpoint
assert '(own ? "_owner1" : "")' in endpoint

java = """
import com.viitube.proxy.proto.*;
class ChannelOwnerHeaderCheck {
    static boolean modern;
    static boolean isClient143853() { return modern; }
""" + helper + bell_helpers + """
    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static VideoListProto.Root.HeaderRender.C4Header header(boolean own, boolean modern)
            throws Exception {
        VideoListProto.Root.HeaderRender.C4Header header =
                new VideoListProto.Root.HeaderRender.C4Header().setChannelName("Creator");
        channelOwnerActions(header, own, modern, "UC123");
        return VideoListProto.Root.HeaderRender.C4Header.parseFrom(header.toByteArray());
    }

    public static void main(String[] args) throws Exception {
        VideoListProto.Root.HeaderRender.C4Header owner = header(true, true);
        check(owner.hasProfileEditor(), "owner gear endpoint");
        check(owner.getProfileEditor().hasUrl(), "gear URL endpoint");
        check(owner.getProfileEditor().getUrl().getUrl().equals(
                "https://studio.youtube.com/channel/UC123/editing/details"), "editor URL");
        check(!header(false, true).hasProfileEditor(), "other or signed-out channel");
        check(!header(true, false).hasProfileEditor(), "other client versions");
        for (boolean subscribed : new boolean[] {false, true}) {
            VideoListProto.SubscribeButtonData.SubContents sub =
                    new VideoListProto.SubscribeButtonData.SubContents().setInt3(subscribed ? 1 : 0).setInt8(0);
            modern = true;
            channelNotificationBell(sub);
            check(sub.hasNotificationPreferenceButton() && sub.getInt8() == 1,
                    "bell supplied independently of initial subscription state");
            modern = false;
            sub = new VideoListProto.SubscribeButtonData.SubContents().setInt8(0);
            channelNotificationBell(sub);
            check(!sub.hasNotificationPreferenceButton() && sub.getInt8() == 0,
                    "other client versions unchanged");
        }
        byte[] bytes = owner.toByteArray();
        ProtoReader wire = new ProtoReader(bytes, 0, bytes.length);
        int first = wire.readTag();
        wire.skip(first);
        check(wire.readTag() == (39 << 3 | 2), "native profile editor field");
        ProtoReader action = wire.readMessage();
        check(action.readTag() == (49679253 << 3 | 2), "native URL endpoint");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "ChannelOwnerHeaderCheck.java"
    test.write_text(java)
    subprocess.run(["javac", "-d", str(directory),
                    *(str(p) for p in (proxy / "proto").glob("*.java")), str(test)], check=True)
    subprocess.run(["java", "-cp", str(directory), "ChannelOwnerHeaderCheck"], check=True)
print("Channel owner header checks passed")
