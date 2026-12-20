#!/usr/bin/env python3
"""Check that selected stream metadata retains the native video dimensions."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
src = root / "app/src/main/java/com/viitube/proxy"
invidious = (src / "InvidiousLookup.java").read_text()
player = (src / "PlayerLookup.java").read_text()
redirect = (src / "VideoRedirectEndpoint.java").read_text()


def extract(source, signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


java = """
import java.util.*;
class StreamDimensionsCheck {
    static final int[] WANTED_ITAGS = {22, 18, 59, 133};
    static class JSONObject {
        Map<String, Object> values = new HashMap<String, Object>();
        JSONObject put(String name, Object value) { values.put(name, value); return this; }
        String optString(String name, String fallback) {
            Object value = values.get(name);
            return value == null ? fallback : String.valueOf(value);
        }
        String optString(String name) { return optString(name, ""); }
        int optInt(String name, int fallback) {
            try { return Integer.parseInt(optString(name)); } catch (NumberFormatException e) { return fallback; }
        }
        int optInt(String name) { return optInt(name, 0); }
        JSONObject getJSONObject(String name) { return (JSONObject) values.get(name); }
        JSONArray getJSONArray(String name) { return (JSONArray) values.get(name); }
        JSONObject optJSONObject(String name) { return (JSONObject) values.get(name); }
        JSONArray optJSONArray(String name) { return (JSONArray) values.get(name); }
    }
    static class JSONArray {
        List<JSONObject> values = new ArrayList<JSONObject>();
        JSONArray put(JSONObject value) { values.add(value); return this; }
        int length() { return values.size(); }
        JSONObject optJSONObject(int index) { return values.get(index); }
        JSONObject getJSONObject(int index) { return values.get(index); }
    }
    static String playableFormatUrl(JSONObject format) { return format.optString("url"); }
    static int audioScore(JSONObject format) { return 0; }
    static JSONObject range(String value) { return new JSONObject(); }
""" + "\n".join(extract(invidious, signature) for signature in (
    "    private static JSONObject bestFormat(",
    "    private static JSONObject pickAdaptive(",
    "    private static int heightOf(",
    "    static int[] dimensions(",
    "    private static int parseInt(",
)) + "\n" + extract(invidious, "    private static JSONObject toPlayerFormat(").replace(
    "throws org.json.JSONException", "throws Exception"
) + "\n" + "\n".join(extract(player, signature) for signature in (
    "    public static String findProgressive360pUrl(",
    "    static JSONObject findProgressive360pFormat(",
    "    static boolean isEquirectangular(",
    "    static boolean hasEquirectangularFormats(",
    "    static boolean isEquirectangularPlayer(",
)) + "\n" + extract(redirect, "    static boolean shouldMux(") + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static JSONObject video(String size, String quality, String url) {
        return new JSONObject().put("size", size).put("qualityLabel", quality)
                .put("url", url).put("type", "video/mp4; codecs=\\"avc1\\"")
                .put("init", "0-10").put("index", "11-20");
    }
    public static void main(String[] args) throws Exception {
        JSONObject portrait = video("360x640", "360p", "portrait");
        JSONObject square = video("720x720", "720p", "square");
        JSONObject landscape = video("1280x720", "720p", "landscape");
        JSONArray adaptive = new JSONArray().put(portrait).put(square).put(landscape);
        check(pickAdaptive(adaptive, "video/mp4", "avc1", 360) == portrait, "select portrait 360p");
        check(pickAdaptive(adaptive, "video/mp4", "avc1", 720) == square, "select square 720p");
        check(heightOf(video("360x640", "", "x")) == 360, "portrait quality without label");
        check(heightOf(landscape) == 720, "landscape quality");
        for (JSONObject format : new JSONObject[]{portrait, square, landscape}) {
            int[] size = dimensions(format);
            JSONObject output = toPlayerFormat(format);
            check(output.optInt("width") == size[0] && output.optInt("height") == size[1],
                    "muxed dimensions match selected stream");
        }
        check(dimensions(new JSONObject().put("size", "bad")) == null, "invalid dimensions");
        check(dimensions(new JSONObject().put("width", 360).put("height", 640))[1] == 640,
                "numeric dimensions");
        check(!toPlayerFormat(video("", "360p", "x")).values.containsKey("width"),
                "unknown dimensions not invented");
        JSONObject preferred = video("360x640", "360p", "direct").put("itag", 18)
                .put("width", 360).put("height", 640)
                .put("mimeType", "video/mp4; codecs=\\"avc1, mp4a\\"");
        JSONObject fallback = video("360x360", "360p", "fallback").put("itag", 99)
                .put("mimeType", "video/mp4");
        JSONObject response = new JSONObject().put("streamingData",
                new JSONObject().put("formats", new JSONArray().put(fallback).put(preferred)));
        check(findProgressive360pFormat(response) == preferred, "select direct format and its dimensions");
        check(findProgressive360pUrl(response).equals("direct"), "URL selection remains unchanged");
        check(bestFormat(new JSONArray().put(fallback).put(preferred)) == preferred,
                "select instance progressive format and its dimensions");
        check(findProgressive360pUrl(new JSONObject()) == null, "missing direct stream");
        check(shouldMux(144, "select", true) && shouldMux(240, "select", true),
                "low selected qualities use their muxed streams");
        check(shouldMux(360, "select", true), "mux 360p when direct stream is unavailable");
        check(!shouldMux(360, "360p", false) && !shouldMux(240, "360p", false),
                "legacy direct routes unchanged");
        check(shouldMux(720, "360p", true) && shouldMux(0, "mux720", false),
                "existing muxed routes unchanged");
        check(!isEquirectangularPlayer(response), "ordinary video remains flat");
        preferred.put("projectionType", "EQUIRECTANGULAR");
        check(isEquirectangularPlayer(response), "progressive spherical metadata");
        JSONObject spherical = video("1440x720", "720p", "sphere")
                .put("projectionType", "EQUIRECTANGULAR");
        response = new JSONObject().put("streamingData", new JSONObject()
                .put("adaptiveFormats", new JSONArray().put(spherical)));
        check(isEquirectangularPlayer(response), "adaptive spherical metadata");
        spherical.put("projectionType", "MESH");
        check(!isEquirectangularPlayer(response), "do not guess mesh projection");
        spherical.put("projectionType", "RECTANGULAR");
        check(!isEquirectangularPlayer(response), "do not infer 360 from 2:1 dimensions");
        check(!isEquirectangularPlayer(new JSONObject()), "missing metadata");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "StreamDimensionsCheck.java"
    test.write_text(java)
    subprocess.run(["javac", "-d", str(directory), str(test)], check=True)
    subprocess.run(["java", "-cp", str(directory), "StreamDimensionsCheck"], check=True)
print("Stream dimension checks passed")
