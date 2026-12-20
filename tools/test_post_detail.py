#!/usr/bin/env python3
"""Check post-detail routing and comment continuation without Android."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiEndpoint.java").read_text()
start = source.index("    private NanoHTTPD.Response postDetailPage(")
method = source[start:source.index("\n    }", start) + len("\n    }")]
assert 'POST_COMMENTS_TOKEN.equals(token[0])' in source
assert '"FEpost_detail".equals(id) && YoutubeiResponses.isClient143853()' in source

java = """
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
class PostDetailCheck {
    static final String TAG = "test", POST_COMMENTS_TOKEN = "pc";
    static final int MAX_OFFSET = 1000;
    static final ExecutorService LOADERS = Executors.newSingleThreadExecutor();
    static class Config {}
    static class NanoHTTPD { static class Response {} }
    static class android { static class util { static class Log {
        static int w(String tag, String message, Exception e) { return 0; }
    } } }
    static class YouTubeAuth {
        static final ThreadLocal<Boolean> anonymous = new ThreadLocal<>();
        static boolean signedIn() { return !Boolean.TRUE.equals(anonymous.get()); }
        static void setAnonymous(boolean value) { anonymous.set(value); }
    }
    static class ChannelEndpoint {
        static class Post { String authorId = "UCabcdefghijklmnopqrstuv", comments = ""; }
        static class ChannelInfo {}
        static int requests;
        static Post postDetail(String params, Config config) { requests++; return new Post(); }
        static ChannelInfo fetchChannelInfo(String id, Config config) {
            if (YouTubeAuth.signedIn()) throw new AssertionError("anonymous channel request");
            return new ChannelInfo();
        }
    }
    static <T> T await(Future<T> future, T fallback) throws Exception { return future.get(); }
    static class InnertubeEndpoint {
        static class Comment { String postId; }
        static class NotificationPostComments {
            List<Comment> comments = new ArrayList<>();
            String continuation = "", createParams = "";
            String count = "";
            List<String[]> sorts = new ArrayList<>();
        }
        static boolean fail;
        static String received;
        static NotificationPostComments postComments(String params, String token, Config config) throws Exception {
            received = token;
            if (fail) throw new IOException("upstream unavailable");
            NotificationPostComments result = new NotificationPostComments();
            result.comments.add(new Comment());
            if (token.isEmpty()) { result.continuation = "next+/="; result.createParams = "create"; }
            return result;
        }
    }
    static class YoutubeiResponses {
        static String next, create;
        static boolean first, failed;
        static byte[] postDetailPage(ChannelEndpoint.Post post, ChannelEndpoint.ChannelInfo channel,
                String params, List<InnertubeEndpoint.Comment> comments, String createParams,
                long now, String token, boolean initial, boolean error, String count, List<String[]> sorts,
                boolean reload) {
            if (initial && (post == null || channel == null)) throw new AssertionError("post and channel");
            if (!initial && post != null) throw new AssertionError("continuation refetched post");
            next = token; create = createParams; first = initial; failed = error;
            return new byte[0];
        }
    }
    static class NotificationCommentPage {
        static String[] postContext(String params) { return new String[]{"channel", "post"}; }
    }
    static void resolveCommentNames(List<InnertubeEndpoint.Comment> comments, Config config) {}
    static String continuationToken(String kind, int offset, String argument) {
        return kind + "|" + offset + "|" + argument;
    }
    static NanoHTTPD.Response protobuf(byte[] bytes) { return new NanoHTTPD.Response(); }
""" + method + """
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    public static void main(String[] args) throws Exception {
        try {
            PostDetailCheck app = new PostDetailCheck();
            Config config = new Config();
            YouTubeAuth.setAnonymous(true);
            app.postDetailPage("params", 0, config, true);
            check(YoutubeiResponses.first && YoutubeiResponses.create.equals("create"), "first page");
            check(YoutubeiResponses.next.equals("pc|1|params|next%2B%2F%3D"), "encoded continuation");
            app.postDetailPage("params|next%2B%2F%3D", 1, config, false);
            check(InnertubeEndpoint.received.equals("next+/=") && ChannelEndpoint.requests == 1
                    && YoutubeiResponses.next.isEmpty(), "subsequent comment page");
            InnertubeEndpoint.fail = true;
            app.postDetailPage("params", 0, config, true);
            check(YoutubeiResponses.failed, "initial comment failure displayed");
            try {
                app.postDetailPage("params|next", 1, config, false);
                throw new AssertionError("continuation failure hidden");
            } catch (IOException expected) {}
            try {
                app.postDetailPage("invalid params", 0, config, true);
                throw new AssertionError("invalid post accepted");
            } catch (IOException expected) {}
        } finally { LOADERS.shutdownNow(); }
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    test = Path(directory) / "PostDetailCheck.java"
    test.write_text(java)
    subprocess.run(["javac", "-d", directory, str(test)], check=True)
    subprocess.run(["java", "-cp", directory, "PostDetailCheck"], check=True)
