#!/usr/bin/env python3
"""Check the native decorative watch-page bell without Gradle."""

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
import java.util.Arrays;
class WatchNotificationBellCheck {
    static final ThreadLocal<Integer> CLIENT_VERSION = new ThreadLocal<Integer>();
    static final ThreadLocal<String> CLIENT_VERSION_FULL = new ThreadLocal<String>();
    static class AccountActions {
        static boolean subscribed;
        static boolean isSubscribed(String id) { return subscribed; }
    }
    static long parseCount(String s) { return 0; }
    static String fullCount(long n, String one, String many) { return ""; }
    static String shortCount(long n, String many) { return ""; }
    static AndroidFullNextProto.TextRuns nextRuns(String s) { return new AndroidFullNextProto.TextRuns(); }
    static AndroidFullNextProto.TextRuns nextRunsBold(String s) { return nextRuns(s); }
""" + "\n".join(extract(s) for s in (
    "    static void setClientVersion(int major, String version) {",
    "    static boolean isClient143853() {",
    "    private static byte[] rawField(",
    "    private static byte[] iconBytes(",
    "    private static AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents\n            nextSubscribeButton(",
    "    private static byte[] watchNotificationBell() {",
)) + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static ProtoReader field(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return r.readMessage();
            r.skip(tag);
        }
        throw new AssertionError("missing field " + number);
    }
    static int integer(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return r.readInt32();
            r.skip(tag);
        }
        throw new AssertionError("missing field " + number);
    }
    public static void main(String[] args) throws Exception {
        setClientVersion(14, "14.38.53");
        for (boolean subscribed : new boolean[] {false, true}) {
            AccountActions.subscribed = subscribed;
            AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents button =
                nextSubscribeButton("UCtest", "");
            check(button.getInt3() == (subscribed ? 1 : 0), "subscription state");
            check(button.getInt8() == 1, "preferences enabled");
            byte[] encoded = button.toByteArray();
            check(Arrays.equals(encoded, AndroidFullNextProto.AuthorRendererData.SubscribeButtonData
                .SubContents.parseFrom(encoded).toByteArray()), "renderer round trip");
            ProtoReader top = new ProtoReader(encoded, 0, encoded.length);
            ProtoReader toggle = field(field(top, 27), 136076983);
            ProtoReader state = field(toggle, 1);
            check(integer(state, 1) == 1, "state id");
            check(integer(state, 2) == 1, "next state id");
            ProtoReader nativeButton = field(field(state, 3), 65153809);
            check(integer(nativeButton, 3) == 1, "decorative button is disabled");
            check(integer(field(nativeButton, 8), 1) == 264, "native bell icon");
            check(!nativeButton.hasMore(), "no notification action");
            check(integer(toggle, 2) == 1 && !toggle.hasMore(), "selected state and no command");
        }
        setClientVersion(14, "14.38.52");
        AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents old =
            nextSubscribeButton("UCtest", "");
        check(old.getNotificationPreferenceButton() == null && old.getInt8() == 0,
            "other versions unchanged");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "WatchNotificationBellCheck.java"
    test.write_text(java)
    subprocess.run(
        ["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test)],
        check=True,
    )
    subprocess.run(["java", "-cp", str(directory), "WatchNotificationBellCheck"], check=True)
print("Watch notification bell checks passed")
