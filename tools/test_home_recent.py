#!/usr/bin/env python3
"""Exercise the Home Recently Uploaded request without an Android SDK."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = (root / "app/src/main/java/com/viitube/proxy/InnertubeEndpoint.java").read_text()
start = source.index("    static List<Video> recentlyUploaded(")
method = source[start:source.index("\n    }", start) + len("\n    }")]
java = """
import java.util.*;
class HomeRecentCheck {
    static class Video {}
    static class Config {}
    static class JSONObject {
        Map<String, String> values = new HashMap<>();
        JSONObject put(String key, String value) { values.put(key, value); return this; }
    }
    static JSONObject sent;
    static boolean fail;
    static JSONObject context(Config config) { return new JSONObject(); }
    static JSONObject post(String endpoint, JSONObject payload, Config config) throws Exception {
        if (fail) throw new Exception("upstream unavailable");
        if (!endpoint.equals("search")) throw new AssertionError("search endpoint");
        sent = payload;
        return payload;
    }
    static List<Video> collectVideos(JSONObject response, int limit) {
        if (response != sent || limit != 30) throw new AssertionError("result limit");
        return Arrays.asList(new Video());
    }
""" + method + """
    public static void main(String[] args) throws Exception {
        if (recentlyUploaded(30, new Config()).size() != 1
                || !sent.values.get("query").equals("")
                || !sent.values.get("params").equals("CAI="))
            throw new AssertionError("upload-date search request");
        fail = true;
        try {
            recentlyUploaded(30, new Config());
            throw new AssertionError("upstream failure swallowed");
        } catch (Exception expected) {
            if (!expected.getMessage().equals("upstream unavailable")) throw expected;
        }
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "HomeRecentCheck.java"
    test.write_text(java)
    subprocess.run(["javac", "-d", str(directory), str(test)], check=True)
    subprocess.run(["java", "-cp", str(directory), "HomeRecentCheck"], check=True)
