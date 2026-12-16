#!/usr/bin/env python3
"""Check subscription channel bar styles and ALL navigation without Gradle."""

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
class SubscriptionBarCheck {
    static final String ALL_CHANNELS = "FEchannels";
    static final ThreadLocal<Integer> CLIENT_VERSION = new ThreadLocal<Integer>();
    static final ThreadLocal<String> CLIENT_VERSION_FULL = new ThreadLocal<String>();
    static String avatarOrDefault(String avatar) { return avatar.isEmpty() ? "default" : avatar; }
    static String tr(String text) { return text; }
""" + "\n".join(extract(s) for s in (
    "    static void setClientVersion(int major, String version) {",
    "    static boolean useModernFeedLayout() {",
    "    private static com.viitube.proxy.proto.ChannelBarProto channelBar(",
)) + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static ProtoReader field(ProtoReader reader, int target) throws Exception {
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if ((tag >>> 3) == target) {
                check((tag & 7) == 2, "message wire type");
                return reader.readMessage();
            }
            reader.skip(tag);
        }
        return null;
    }
    static ProtoReader menu(ChannelBarProto bar) throws Exception {
        byte[] bytes = bar.toByteArray();
        return field(new ProtoReader(bytes, 0, bytes.length), 48479645);
    }
    static void navigation(ProtoReader nav, String expected) throws Exception {
        ProtoReader data = field(nav, 48687626);
        check(data.readTag() == 18 && data.readString().equals(expected), "browse endpoint");
    }
    public static void main(String[] args) throws Exception {
        List<String[]> channels = new ArrayList<String[]>();
        channels.add(new String[]{"UC1", "Creator", "https://example.com/avatar"});
        setClientVersion(14, "14.38.53");
        ChannelBarProto bar = channelBar(channels);
        ProtoReader m = menu(bar);
        ProtoReader avatar = field(field(m, 1), 48474525);
        check(field(avatar, 1) != null, "channel picture");
        navigation(field(avatar, 3), "UC1");
        ProtoReader title = field(field(avatar, 8), 1);
        check(title.readTag() == 10 && title.readString().equals("Creator"), "channel name");
        ProtoReader style = field(m, 2);
        check(style.readTag() == 8 && style.readInt32() == 3, "large labeled style");
        ProtoReader button = field(field(m, 6), 65153809);
        ProtoReader styled = field(field(menu(bar), 6), 65153809);
        check(styled.readTag() == 8 && styled.readInt32() == 13, "blue button style");
        ProtoReader label = field(field(button, 5), 1);
        check(label.readTag() == 10 && label.readString().equals("ALL"), "ALL label");
        navigation(field(button, 9), "FEchannels");
        navigation(field(menu(bar), 3), "FEchannels");

        setClientVersion(12, "12.45.56");
        m = menu(channelBar(channels));
        navigation(field(m, 3), "FEchannels");
        check(field(m, 6) == null, "older arrow navigation");
        check(field(menu(channelBar(channels)), 2) == null, "older style unchanged");
        for (int version : new int[]{13, 14, 15, 20}) {
            setClientVersion(version, version + ".01.00");
            m = menu(channelBar(channels));
            check(field(m, 6) != null, version + " uses ALL button");
            navigation(field(menu(channelBar(channels)), 3), "FEchannels");
            ProtoReader versionStyle = field(menu(channelBar(channels)), 2);
            check(versionStyle.readTag() == 8 && versionStyle.readInt32() == 3,
                  version + " uses labeled pictures");
        }
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "SubscriptionBarCheck.java"
    test.write_text(java)
    subprocess.run(
        ["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test)],
        check=True,
    )
    subprocess.run(["java", "-cp", str(directory), "SubscriptionBarCheck"], check=True)
print("Subscription bar checks passed")
