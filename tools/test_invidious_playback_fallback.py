#!/usr/bin/env python3
"""Check Invidious playback selection without the Android build."""

from pathlib import Path
import subprocess
import tempfile


root = Path(__file__).resolve().parents[1]
source = (root / "app/src/main/java/com/viitube/proxy/InvidiousLookup.java").read_text()


def extract(signature):
    start = source.index(signature)
    opening = source.index("{", start)
    depth = 0
    for index in range(opening, len(source)):
        if source[index] == "{":
            depth += 1
        elif source[index] == "}":
            depth -= 1
            if depth == 0:
                return source[start:index + 1]
    raise AssertionError(f"Unclosed Java declaration: {signature}")


itag_declaration = next(
    line for line in source.splitlines() if "WANTED_ITAGS =" in line
)

java = """
import java.util.ArrayList;
import java.util.List;

class JSONObject {
    final String itag;
    final String url;
    final String type;

    JSONObject(String itag, String url, String type) {
        this.itag = itag;
        this.url = url;
        this.type = type;
    }

    String optString(String key, String fallback) {
        if ("itag".equals(key)) return itag == null ? fallback : itag;
        if ("url".equals(key)) return url == null ? fallback : url;
        if ("type".equals(key)) return type == null ? fallback : type;
        return fallback;
    }

    int optInt(String key, int fallback) {
        try { return Integer.parseInt(optString(key, "")); }
        catch (NumberFormatException e) { return fallback; }
    }
}

class JSONArray {
    final List<JSONObject> values = new ArrayList<JSONObject>();
    int length() { return values.size(); }
    JSONObject optJSONObject(int index) { return values.get(index); }
}

class PlaybackFallbackCheck {
""" + itag_declaration + """
    static class Streams {
        String progressive = "";
        String audioUrl = "";
        final List<Integer> heights = new ArrayList<Integer>();
""" + extract("        boolean hasVideo()") + """
    }
""" + extract("    private static String bestFormat(") + "\n" + \
    extract("    private static boolean isMuxedVideo(") + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        Streams instance = new Streams();
        instance.audioUrl = "https://instance.test/audio";
        check(!instance.hasVideo(), "audio-only instance must not count as video");
        instance.heights.add(360);
        check(instance.hasVideo(), "adaptive video with audio is usable");
        instance.audioUrl = "";
        check(!instance.hasVideo(), "adaptive video without audio cannot be muxed");
        instance.progressive = "https://instance.test/video";
        check(instance.hasVideo(), "muxed progressive video is usable");

        JSONArray formats = new JSONArray();
        formats.values.add(new JSONObject("18", "https://instance.test/audio",
                "audio/mp4; codecs=\\"mp4a.40.2\\""));
        formats.values.add(new JSONObject("18", "https://instance.test/video",
                "video/mp4; codecs=\\"avc1.42001E, mp4a.40.2\\""));
        check("https://instance.test/video".equals(bestFormat(formats)),
                "select muxed H.264/AAC instead of an audio-only format");
        formats.values.clear();
        formats.values.add(new JSONObject("18", "https://instance.test/audio",
                "audio/mp4; codecs=\\"mp4a.40.2\\""));
        check(bestFormat(formats) == null, "audio-only format must not be a video fallback");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "PlaybackFallbackCheck.java"
    test.write_text(java)
    subprocess.run(["javac", "-d", str(directory), str(test)], check=True)
    subprocess.run(["java", "-cp", str(directory), "PlaybackFallbackCheck"], check=True)
print("Invidious playback fallback checks passed")
