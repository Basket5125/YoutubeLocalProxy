#!/usr/bin/env python3
"""Check storyboard extraction and the bounded playback fallback without Gradle."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
lookup = (root / "app/src/main/java/com/viitube/proxy/PlayerLookup.java").read_text()
endpoint = (root / "app/src/main/java/com/viitube/proxy/YoutubeiEndpoint.java").read_text()
responses = (root / "app/src/main/java/com/viitube/proxy/YoutubeiResponses.java").read_text()


def extract(source, signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


java = """
import java.util.*;
class StoryboardLookupCheck {
    static final String TAG = "test";
    static class Config { String getString(String key, String fallback) { return fallback; } }
    static class android { static class util { static class Log {
        static int w(String tag, String message) { return 0; }
        static int i(String tag, String message) { return 0; }
    } } }
    static class JSONObject {
        final Map<String, Object> values = new HashMap<String, Object>();
        JSONObject put(String key, Object value) { values.put(key, value); return this; }
        JSONObject optJSONObject(String key) {
            Object value = values.get(key);
            return value instanceof JSONObject ? (JSONObject) value : null;
        }
        JSONObject getJSONObject(String key) { return optJSONObject(key); }
        String optString(String key, String fallback) {
            Object value = values.get(key);
            return value instanceof String ? (String) value : fallback;
        }
    }
    static class InnertubeEndpoint {
        static int calls;
        static JSONObject answer, request;
        static boolean fail;
        static String hl(Config config) { return "en"; }
        static JSONObject context(Config config) {
            return new JSONObject().put("context", new JSONObject().put("client", new JSONObject()));
        }
        static JSONObject requestFast(String name, JSONObject payload, Config config) throws Exception {
            check(name.equals("player"), "player endpoint");
            calls++;
            request = payload;
            if (fail) throw new Exception("offline");
            return answer;
        }
    }
    static class YoutubeiResponses {
        static class PlayerInfo {
            String storyboardSpec = "";
            Object infoCards;
            boolean isLiveContent;
            int lengthSeconds = 120;
        }
""" + extract(responses, "    static boolean validStoryboardSpec(String spec) {") + """
    }
    static class PlayerLookup {
        interface PlayerLoader { JSONObject load() throws Exception; }
        static JSONObject cachedPlayer(String key, PlayerLoader loader) throws Exception {
            return loader.load();
        }
""" + "\n".join(extract(lookup, signature) for signature in (
    "    static String storyboardSpec(JSONObject player) {",
    "    static String fetchStoryboardSpec(String videoId, Config config) throws Exception {",
    "    static JSONObject fetchInfoCardPlayer(String videoId, Config config) throws Exception {",
)) + """
    }
    static class InfoCards {
        static Object fromPlayer(JSONObject player) {
            return player.optJSONObject("videoCard");
        }
    }
""" + extract(endpoint, "    private static boolean populateStoryboard(") + "\n" + \
    extract(endpoint, "    private static void populateInfoCards(") + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static JSONObject response(String spec) {
        return new JSONObject().put("storyboards", new JSONObject().put("playerStoryboardSpecRenderer",
                new JSONObject().put("spec", spec)));
    }
    public static void main(String[] args) {
        String spec = "https://i.ytimg.com/sb/example/$N.jpg|48#27#100#10#10#0#default#sig";
        Config config = new Config();
        JSONObject empty = new JSONObject();
        YoutubeiResponses.PlayerInfo info = new YoutubeiResponses.PlayerInfo();
        InnertubeEndpoint.answer = response(spec);
        populateStoryboard(info, response(spec), "video", config, 14, true);
        check(info.storyboardSpec.equals(spec) && InnertubeEndpoint.calls == 0, "use playback response");
        info = new YoutubeiResponses.PlayerInfo();
        populateStoryboard(info, empty, "video", config, 14, true);
        check(info.storyboardSpec.equals(spec) && InnertubeEndpoint.calls == 1, "fallback response");
        check(InnertubeEndpoint.request.optString("videoId", "").equals("video"), "fallback video ID");
        check(InnertubeEndpoint.request.getJSONObject("context").getJSONObject("client")
                .optString("clientScreen", "").equals("WATCH"), "watch context");
        info = new YoutubeiResponses.PlayerInfo();
        populateStoryboard(info, response("invalid"), "video", config, 14, true);
        check(info.storyboardSpec.equals(spec) && InnertubeEndpoint.calls == 2, "invalid response fallback");
        info = new YoutubeiResponses.PlayerInfo();
        info.isLiveContent = true;
        populateStoryboard(info, empty, "video", config, 14, true);
        populateStoryboard(new YoutubeiResponses.PlayerInfo(), empty, "video", config, 12, true);
        populateStoryboard(new YoutubeiResponses.PlayerInfo(), empty, "video", config, 14, false);
        check(InnertubeEndpoint.calls == 2, "no fallback for live, older or unplayable video");
        InnertubeEndpoint.fail = true;
        info = new YoutubeiResponses.PlayerInfo();
        check(populateStoryboard(info, empty, "video", config, 14, true), "failed watch lookup");
        check(info.storyboardSpec.isEmpty(), "network failure leaves previews unavailable");
        InnertubeEndpoint.fail = false;
        JSONObject primary = new JSONObject().put("cards", new JSONObject());
        JSONObject fallbackCard = new JSONObject();
        InnertubeEndpoint.answer = new JSONObject().put("videoCard", fallbackCard);
        int calls = InnertubeEndpoint.calls;
        info = new YoutubeiResponses.PlayerInfo();
        populateInfoCards(info, primary, "video", config, 14, true, false);
        check(info.infoCards == fallbackCard && InnertubeEndpoint.calls == calls + 1,
                "fallback even when playback response has unrelated cards");
        calls = InnertubeEndpoint.calls;
        info = new YoutubeiResponses.PlayerInfo();
        populateInfoCards(info, InnertubeEndpoint.answer, "video", config, 14, true, false);
        check(info.infoCards == fallbackCard && InnertubeEndpoint.calls == calls, "use playback card");
        info = new YoutubeiResponses.PlayerInfo();
        populateInfoCards(info, primary, "video", config, 12, true, false);
        populateInfoCards(info, primary, "video", config, 14, false, false);
        populateInfoCards(info, primary, "video", config, 14, true, true);
        check(info.infoCards == null && InnertubeEndpoint.calls == calls,
                "no lookup for unsupported, unplayable or failed watch requests");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "StoryboardLookupCheck.java"
    test.write_text(java)
    subprocess.run(["javac", "-d", str(directory), str(test)], check=True)
    subprocess.run(["java", "-cp", str(directory), "StoryboardLookupCheck"], check=True)
print("Storyboard lookup checks passed")
