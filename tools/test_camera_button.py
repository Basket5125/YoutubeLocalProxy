#!/usr/bin/env python3
"""Check the signed-in top bar's camera navigation without Gradle."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
proto_dir = root / "app/src/main/java/com/viitube/proxy/proto"
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiEndpoint.java").read_text()


def extract(signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


constants = source[source.index("    private static final int MOBILE_TOPBAR_RENDERER"):
                   source.index("    private static byte[] topbar(")]
java = """
import com.viitube.proxy.proto.*;
class CameraButtonCheck {
    static class Config {}
    static class YouTubeAuth {
        static String accountName() { return "Name"; }
        static String accountPhoto() { return ""; }
    }
    static class YoutubeiResponses {
        static String tr(String s) { return s; }
        static String largeAvatar(String s) { return s; }
    }
    static final String DEFAULT_AVATAR = "default";
    static String signedInEmail(Config config) { return "example@example.test"; }
    static String ownChannel(Config config) { return ""; }
""" + constants + "\n".join(extract(s) for s in (
    "    private static byte[] stringMessage(",
    "    private static byte[] formattedString(",
    "    private static byte[] thumbnail(",
    "    private static byte[] bytesField(",
    "    private static byte[] topbar(",
    "    private static byte[] menuLink(",
    "    private static byte[] icon(",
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
    static void topbarFor(int version, int endpoint) throws Exception {
        byte[] bytes = topbar(new Config(), version);
        ProtoReader bar = new ProtoReader(bytes, 0, bytes.length);
        ProtoReader camera = field(field(bar, 4), TOPBAR_BUTTON);
        ProtoReader icon = field(camera, 8);
        check(icon.readTag() == 8 && icon.readInt32() == 141, "camera icon");
        ProtoReader nav = field(camera, 9);
        check(nav.readTag() == (endpoint << 3 | 2), "camera endpoint for " + version);
        check(nav.readBytes().length == 0 && !nav.hasMore(), "empty camera endpoint");
        ProtoReader label = field(camera, 10);
        check(label.readTag() == 10 && label.readString().equals("Upload"), "camera label");
        ProtoReader search = field(field(bar, 4), TOPBAR_BUTTON);
        field(field(search, 9), SEARCH_ENDPOINT);
        field(field(bar, 4), TOPBAR_AVATAR);
    }
    public static void main(String[] args) throws Exception {
        topbarFor(12, 63555155);
        topbarFor(13, 63555155);
        topbarFor(14, 98957793);
        topbarFor(15, 63555155);
    }
}
"""

assert "topbar(config, version)" in source
assert "auth != null && version >= SIGN_IN_VERSION && YouTubeAuth.signedIn()" in source
with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "CameraButtonCheck.java"
    test.write_text(java)
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test)],
                   check=True)
    subprocess.run(["java", "-cp", str(directory), "CameraButtonCheck"], check=True)
print("Camera button checks passed")
