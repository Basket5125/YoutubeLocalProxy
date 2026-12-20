#!/usr/bin/env python3
"""Check recommendation fallbacks for the native Up next screen."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiEndpoint.java").read_text()


def extract(signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


java = """
import java.util.*;
class Config {}
class Context {}
class InnertubeEndpoint {
    static class Video {
        String id, title;
        Video(String id, String title) { this.id = id; this.title = title; }
    }
    static class WatchPage {
        Video video = new Video("abcdefghijk", "Current title");
        List<Video> related = new ArrayList<>();
    }
    static class Results { List<Video> videos = new ArrayList<>(); }
    static Results related = new Results(), search = new Results();
    static int relatedCalls, searchCalls;
    static boolean failRelated;
    static Results relatedPage(String id, int offset, int limit, Config config) throws Exception {
        relatedCalls++;
        if (failRelated) throw new Exception("related failed");
        return related;
    }
    static Results searchPage(String title, int start, int limit, Config config, Context context) {
        searchCalls++;
        if (!title.equals("Current title")) throw new AssertionError("search query");
        return search;
    }
    static boolean isValidVideoId(String id) { return id != null && id.matches("[A-Za-z0-9_-]{11}"); }
}
class UpNextFallbackCheck {
    static final String TAG = "test";
    static final int PAGE_SIZE = 20;
""" + "\n".join(extract(s) for s in (
    "    private static void ensureUpNextRecommendations(",
    "    private static void addUpNextRecommendations(",
)) + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        Config config = new Config();
        Context context = new Context();
        InnertubeEndpoint.WatchPage page = new InnertubeEndpoint.WatchPage();
        InnertubeEndpoint.related.videos.add(new InnertubeEndpoint.Video("abcdefghijk", "current"));
        InnertubeEndpoint.related.videos.add(new InnertubeEndpoint.Video("bad", "invalid"));
        InnertubeEndpoint.related.videos.add(new InnertubeEndpoint.Video("lmnopqrstuv", "related"));
        ensureUpNextRecommendations(page, config, context);
        check(page.related.size() == 1 && page.related.get(0).id.equals("lmnopqrstuv"),
                "use valid related recommendation without the current video");
        check(InnertubeEndpoint.searchCalls == 0, "avoid unnecessary search");

        page = new InnertubeEndpoint.WatchPage();
        InnertubeEndpoint.related.videos.clear();
        InnertubeEndpoint.search.videos.add(new InnertubeEndpoint.Video("abcdefghijk", "current"));
        InnertubeEndpoint.search.videos.add(new InnertubeEndpoint.Video("12345678901", "result"));
        ensureUpNextRecommendations(page, config, context);
        check(page.related.size() == 1 && page.related.get(0).id.equals("12345678901"),
                "search fallback excludes current video");

        page = new InnertubeEndpoint.WatchPage();
        InnertubeEndpoint.failRelated = true;
        ensureUpNextRecommendations(page, config, context);
        check(page.related.size() == 1, "search still runs when related lookup fails");

        page = new InnertubeEndpoint.WatchPage();
        page.video.title = "";
        int searches = InnertubeEndpoint.searchCalls;
        ensureUpNextRecommendations(page, config, context);
        check(page.related.isEmpty() && InnertubeEndpoint.searchCalls == searches,
                "do not search with a missing title");
    }
}
"""

assert "if (standaloneCountdown && page.related.isEmpty())" in source
assert "queue, !playlistId.isEmpty()," in source
assert "(!standaloneCountdown || !page.related.isEmpty())" in source

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    log = directory / "android/util/Log.java"
    log.parent.mkdir(parents=True)
    log.write_text("""
package android.util;
public class Log {
    public static int w(String tag, String message, Throwable error) { return 0; }
    public static int i(String tag, String message) { return 0; }
}
""")
    test = directory / "UpNextFallbackCheck.java"
    test.write_text(java)
    subprocess.run(["javac", "-d", str(directory), str(log), str(test)], check=True)
    subprocess.run(["java", "-cp", str(directory), "UpNextFallbackCheck"], check=True)
print("Up next recommendation fallback checks passed")
