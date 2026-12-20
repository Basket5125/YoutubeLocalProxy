#!/usr/bin/env python3
"""Exercise Home's community-post selection without Android or network access."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiEndpoint.java").read_text()
start = source.index("    private static final class HomePosts {")
end = source.index("\n    }", start) + len("\n    }")
result_class = source[start:end]
start = source.index("    private static HomePosts homePosts(")
method = source[start:source.index("\n    }", start) + len("\n    }")]
java = """
import java.util.*;
import java.util.concurrent.*;
class HomePostsCheck {
    static final String TAG = "test";
    static final ExecutorService LOADERS = Executors.newFixedThreadPool(4);
    static class android { static class util { static class Log {
        static int i(String tag, String message) { return 0; }
    } } }
    static class Config {}
    static class YouTubeAuth {
        static final ThreadLocal<Boolean> anonymous = new ThreadLocal<>();
        static boolean signedIn() { return !Boolean.TRUE.equals(anonymous.get()); }
        static void setAnonymous(boolean value) { anonymous.set(value); }
    }
    static class InnertubeEndpoint {
        static class Video {
            String channelId;
            Video(String id) { channelId = id; }
        }
    }
    static class ChannelEndpoint {
        static class Post {
            String id;
            Post(String value) { id = value; }
        }
        static class Posts { List<Post> posts = new ArrayList<>(); }
        static Map<String, Posts> pages = new HashMap<>();
        static Set<String> requested = Collections.synchronizedSet(new HashSet<>());
        static boolean expectAnonymous;
        static Posts communityPage(String id, int limit, Config config) throws Exception {
            if (YouTubeAuth.signedIn() == expectAnonymous) throw new Exception("wrong authentication");
            requested.add(id);
            if (limit != 1) throw new Exception("unexpected limit");
            if (!pages.containsKey(id)) throw new Exception("unavailable channel");
            return pages.get(id);
        }
    }
""" + result_class + method + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        try {
            String a = "UCaaaaaaaaaaaaaaaaaaaaaa";
            String b = "UCbbbbbbbbbbbbbbbbbbbbbb";
            String c = "UCcccccccccccccccccccccc";
            ChannelEndpoint.Posts first = new ChannelEndpoint.Posts();
            first.posts.add(new ChannelEndpoint.Post("a1"));
            first.posts.add(new ChannelEndpoint.Post("a2"));
            ChannelEndpoint.pages.put(a, first);
            ChannelEndpoint.Posts second = new ChannelEndpoint.Posts();
            second.posts.add(new ChannelEndpoint.Post("a1"));
            second.posts.add(new ChannelEndpoint.Post("b2"));
            ChannelEndpoint.pages.put(b, second);
            List<InnertubeEndpoint.Video> videos = new ArrayList<>();
            for (String id : new String[]{a, a, b, c, "bad", a, b, a, b}) {
                videos.add(new InnertubeEndpoint.Video(id));
            }
            for (boolean anonymous : new boolean[]{true, false}) {
                YouTubeAuth.setAnonymous(anonymous);
                ChannelEndpoint.expectAnonymous = anonymous;
                ChannelEndpoint.requested.clear();
                HomePosts loaded = homePosts(videos, new Config());
                List<ChannelEndpoint.Post> posts = loaded.items;
                check(posts.size() == 3 && posts.get(0).id.equals("a1")
                        && posts.get(1).id.equals("a2") && posts.get(2).id.equals("b2"),
                        "round-robin, deduplication and post limit");
                check(!loaded.complete, "failed lookup prevents caching incomplete feed");
                check(ChannelEndpoint.requested.equals(new HashSet<>(Arrays.asList(a, b, c))),
                        "only distinct valid feed channels requested");
            }
            ChannelEndpoint.requested.clear();
            HomePosts empty = homePosts(videos.subList(0, 2), new Config());
            check(empty.complete && empty.items.isEmpty()
                    && ChannelEndpoint.requested.isEmpty(), "no requests without room for a post");
        } finally {
            LOADERS.shutdownNow();
        }
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    test = Path(directory) / "HomePostsCheck.java"
    test.write_text(java)
    subprocess.run(["javac", "-d", directory, str(test)], check=True)
    subprocess.run(["java", "-cp", directory, "HomePostsCheck"], check=True)
