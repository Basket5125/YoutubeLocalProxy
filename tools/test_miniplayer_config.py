#!/usr/bin/env python3
"""Check the 2019 client's cold miniplayer configuration without Gradle."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
proto_dir = root / "app/src/main/java/com/viitube/proxy/proto"
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiEndpoint.java").read_text()


def extract(signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


java = """
import com.viitube.proxy.proto.*;
import java.io.IOException;
import java.util.*;
class MiniplayerConfigCheck {
    static final String TAG = "test";
    static final String MINIPLAYER_COLD_HASH = "bWluaXBsYXllcjE0djU";
    static final String PREVIEW_HOT_HASH = "cHJldmlldzE0djE";
    static final String PREMIUM_HOT_HASH = "cHJldmlldzE0cHJlbWl1bTE";
    static final java.util.regex.Pattern MAJOR_VERSION = java.util.regex.Pattern.compile("^(\\\\d+)");
    static JSONObject lastObject;
    static class YoutubeiResponses {
        static int version;
        static String fullVersion;
        static void setClientVersion(int major, String full) { version = major; fullVersion = full; }
        static boolean isClient143853() { return "14.38.53".equals(fullVersion); }
    }
    static class Config {
        boolean premium;
        Config(boolean enabled) { premium = enabled; }
        boolean getBool(String key, boolean fallback) {
            check(key.equals("home_music_originals"), "premium setting");
            return premium;
        }
    }
    static class JSONObject {
        Map<String, Object> values = new HashMap<String, Object>();
        JSONObject put(String name, Object value) { values.put(name, value); lastObject = this; return this; }
        JSONObject getObject(String name) { return (JSONObject) values.get(name); }
        String getString(String name) { return (String) values.get(name); }
        public String toString() { return "response"; }
    }
    static class android { static class util {
      static class Log { static void i(String tag, String message) { } }
      static class Base64 {
        static final int URL_SAFE = 8, NO_WRAP = 2;
        static String encodeToString(byte[] data, int flags) {
            return java.util.Base64.getUrlEncoder().encodeToString(data);
        }
    } } }
    static class NanoHTTPD {
        interface IHTTPSession {
            Map<String, String> getHeaders();
            String getRemoteIpAddress();
        }
        static class Response {
            enum Status { OK }
        }
        static Response newFixedLengthResponse(Response.Status s, String mime, String text) {
            check(mime.equals("application/json"), "config content type");
            return new Response();
        }
    }
    static class Session implements NanoHTTPD.IHTTPSession {
        Map<String, String> headers = new HashMap<String, String>();
        public Map<String, String> getHeaders() { return headers; }
        public String getRemoteIpAddress() { return "127.0.0.1"; }
    }
""" + "\n".join(extract(s) for s in (
    "    private static byte[] previewHotConfig(int version, boolean premium) {",
    "    private static byte[] miniPlayerColdConfig(int version) {",
    "    private static byte[] guideWithMiniPlayerConfig(",
    "    private static NanoHTTPD.Response config(",
    "    private static int clientMajorVersion(",
)) + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static void checkConfig(String bodyVersion, String header, String agent, boolean enabled,
                            boolean setting, boolean premium) throws Exception {
        Session session = new Session();
        if (agent != null) session.headers.put("user-agent", agent);
        if (header != null) session.headers.put("x-youtube-client-version", header);
        session.headers.put("x-goog-visitor-id", "visitor");
        ProtoWriter client = new ProtoWriter();
        if (bodyVersion != null) client.writeString(17, bodyVersion);
        ProtoWriter contextData = new ProtoWriter();
        contextData.writeBytes(1, client.toByteArray());
        ProtoWriter request = new ProtoWriter();
        request.writeBytes(1, contextData.toByteArray());
        config(session, request.toByteArray(), new Config(setting));
        JSONObject context = lastObject.getObject("responseContext");
        check(context.getString("visitorData").equals("visitor"), "visitor preserved");
        JSONObject group = context.getObject("globalConfigGroup");
        byte[] hot = java.util.Base64.getUrlDecoder().decode(group.getString("hotConfigData"));
        byte[] cold = java.util.Base64.getUrlDecoder().decode(group.getString("coldConfigData"));
        if (!enabled) {
            check(cold.length == 0, "other client config unchanged");
            check(hot.length == 0, "other client hot config unchanged");
            check(group.getString("coldHashData").equals("b25iYm1pbmRlY2hhbm5lbA=="), "original cold hash");
            check(group.getString("hotHashData").equals("b25iYm1pbmRlY2hhbm5lbA=="), "original hot hash");
            return;
        }
        ProtoReader hotOuter = new ProtoReader(hot, 0, hot.length);
        check(hotOuter.readTag() == (132499096 << 3 | 2), "inline playback configuration");
        ProtoReader inlineSettings = hotOuter.readMessage();
        check(inlineSettings.readTag() == (118 << 3) && inlineSettings.readInt32() == 2000,
              "native muted preview delay is 2000ms");
        check(!inlineSettings.hasMore(), "no unrelated inline flags");
        if (premium) {
            check(hotOuter.readTag() == (167174573 << 3 | 2), "native brand configuration");
            ProtoReader branding = hotOuter.readMessage();
            check(branding.readTag() == (3 << 3 | 2), "native brand name field");
            check(branding.readString().equals("YouTube Premium"), "native premium brand name");
            check(!branding.hasMore(), "no unrelated branding flags");
        }
        check(!hotOuter.hasMore(), "no unrelated hot flags");
        check(group.getString("hotHashData").equals(premium ? PREMIUM_HOT_HASH : PREVIEW_HOT_HASH),
              "preview hot hash");
        ProtoReader outer = new ProtoReader(cold, 0, cold.length);
        int outerTag = outer.readTag();
        check((outerTag >>> 3) == 131749530 && (outerTag & 7) == 2, "watch configuration");
        ProtoReader watch = outer.readMessage();
        check(watch.readTag() == (39 << 3) && watch.readBool(), "native aspect-ratio controller enabled");
        check(watch.readTag() == (43 << 3) && watch.readBool(), "floaty bar enabled");
        check(watch.readTag() == (111 << 3) && watch.readBool(), "native adaptive watch layout enabled");
        check(watch.readTag() == (343 << 3) && watch.readBool(), "new autoplay layout enabled");
        check(!watch.hasMore(), "no unrelated watch flags");
        check(outer.readTag() == (129681807 << 3 | 2), "post image configuration");
        ProtoReader postImages = outer.readMessage();
        check(postImages.readTag() == (1 << 3) && !postImages.readBool(), "native rounded image loader");
        check(!postImages.hasMore() && !outer.hasMore(), "no unrelated flags");
        check(group.getString("coldHashData").equals(MINIPLAYER_COLD_HASH), "new cold hash");
    }
    static void checkClientVersion(String header, String agent, int major, String full) {
        Session session = new Session();
        if (header != null) session.headers.put("x-youtube-client-version", header);
        if (agent != null) session.headers.put("user-agent", agent);
        int actual = clientMajorVersion(new BareAndroidRequestProto.Root(), session);
        check(actual == major, "player and guide client version");
        check(YoutubeiResponses.version == major, "response layout client version");
        check(YoutubeiResponses.fullVersion.equals(full), "full client version preserved");
    }
    static void checkGuide(boolean premium) throws Exception {
        ProtoWriter item = new ProtoWriter();
        item.writeString(2, "guide content");
        ProtoWriter original = new ProtoWriter();
        original.writeBytes(4, item.toByteArray());
        byte[] guide = original.toByteArray();
        check(Arrays.equals(guideWithMiniPlayerConfig(guide, 12, premium), guide), "older guide unchanged");
        check(Arrays.equals(guideWithMiniPlayerConfig(guide, 15, premium), guide), "newer guide unchanged");
        byte[] encoded = guideWithMiniPlayerConfig(guide, 14, premium);
        ProtoReader root = new ProtoReader(encoded, 0, encoded.length);
        check(root.readTag() == (1 << 3 | 2), "guide response context");
        ProtoReader context = root.readMessage();
        check(context.readTag() == (16 << 3 | 2), "global config group");
        ProtoReader group = context.readMessage();
        check(group.readTag() == (4 << 3 | 2), "hot hash field");
        check(group.readString().equals(premium ? PREMIUM_HOT_HASH : PREVIEW_HOT_HASH), "hot hash");
        check(group.readTag() == (5 << 3 | 2), "cold hash field");
        check(group.readString().equals(MINIPLAYER_COLD_HASH), "cold hash");
        check(group.readTag() == (6 << 3 | 2), "serialized cold config field");
        check(Arrays.equals(group.readBytes(), miniPlayerColdConfig(14)), "cold config payload");
        check(group.readTag() == (7 << 3 | 2), "serialized hot config field");
        check(Arrays.equals(group.readBytes(), previewHotConfig(14, premium)), "hot config payload");
        check(!group.hasMore() && !context.hasMore(), "no unrelated context fields");
        check(root.readTag() == (4 << 3 | 2), "original guide item");
        check(root.readMessage().readTag() == (2 << 3 | 2), "guide item preserved");
        check(!root.hasMore(), "no extra guide fields");
    }
    public static void main(String[] args) throws Exception {
        checkConfig("14.38.53", null, null, true, true, true);
        checkConfig(null, "14.38.53", null, true, true, true);
        checkConfig(null, null, "com.google.android.youtube/14.38.53 (Linux; Android)", true, true, true);
        checkConfig("14.38.53", null, null, true, false, false);
        checkConfig("14.38.52", null, null, true, true, false);
        checkConfig("12.01", null, null, false, true, false);
        checkConfig("6.0", null, "com.google.android.youtube/14.38.53", false, true, false);
        checkConfig(null, "15.0", "com.google.android.youtube/14.38.53", false, true, false);
        checkConfig(null, null, null, false, true, false);
        checkClientVersion(null, "com.google.android.youtube/14.38.53 (Linux; Android)", 14, "14.38.53");
        checkClientVersion(null, "COM.GOOGLE.ANDROID.YOUTUBE/14.38.53", 14, "14.38.53");
        checkClientVersion("12.01", "com.google.android.youtube/14.38.53", 12, "12.01");
        checkClientVersion(null, "com.google.android.youtube/15.0", 15, "15.0");
        checkClientVersion(null, "Mozilla/5.0 (Linux; Android 14)", 6, "");
        checkClientVersion(null, null, 6, "");
        checkGuide(true);
        checkGuide(false);
    }
}
"""

assert 'if ("config".equals(mode)) return config(session, body, config);' in source
assert 'return protobuf(guideWithMiniPlayerConfig(guide, version,' in source
assert 'private static final String MINIPLAYER_COLD_HASH = "bWluaXBsYXllcjE0djU";' in source
with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "MiniplayerConfigCheck.java"
    test.write_text(java)
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test)],
                   check=True)
    subprocess.run(["java", "-cp", str(directory), "MiniplayerConfigCheck"], check=True)
print("Miniplayer config checks passed")
