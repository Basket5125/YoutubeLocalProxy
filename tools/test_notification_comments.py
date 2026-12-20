#!/usr/bin/env python3
"""Check notification comment targets and YouTube continuation encoding."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
proxy = root / "app/src/main/java/com/viitube/proxy"
proto = proxy / "proto"
source = (proxy / "InnertubeEndpoint.java").read_text()


def extract(signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


java = """
package com.viitube.proxy;
import com.viitube.proxy.proto.*;
import android.util.Base64;
import java.io.*;
import java.net.*;
class InnertubeEndpoint {
    static boolean isValidVideoId(String id) { return id != null && id.matches("[A-Za-z0-9_-]{11}"); }
}
class NotificationCommentCheck {
""" + "\n".join(extract(s) for s in (
    "    private static String linkedVideoParams(",
    "    private static String highlightedPostContinuation(",
    "    private static String postCommentsContinuation(",
    "    static String browseContinuation(",
    "    private static String initialCommentsContinuation(String videoId, boolean newest, String commentId)",
    "    private static void writeProtoString(",
    "    private static void writeProtoMessage(",
    "    private static void writeProtoVarintField(",
    "    private static void writeProtoVarint(",
)) + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static ProtoReader field(ProtoReader reader, int number) throws IOException {
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if ((tag >>> 3) == number) return reader.readMessage();
            reader.skip(tag);
        }
        throw new AssertionError("missing field " + number);
    }
    static String string(ProtoReader reader, int number) throws IOException {
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if ((tag >>> 3) == number) return reader.readString();
            reader.skip(tag);
        }
        throw new AssertionError("missing field " + number);
    }
    static boolean has(ProtoReader reader, int number) throws IOException {
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if ((tag >>> 3) == number) return true;
            reader.skip(tag);
        }
        return false;
    }
    static ProtoReader decoded(String encoded, int flags) throws Exception {
        byte[] raw = Base64.decode(URLDecoder.decode(encoded, "UTF-8"), flags);
        return new ProtoReader(raw, 0, raw.length);
    }
    public static void main(String[] args) throws Exception {
        NotificationCommentPage video = new NotificationCommentPage("abcdefghijk", "", "Ugx123.reply");
        NotificationCommentPage parsed = NotificationCommentPage.parse(video.browseId());
        check(parsed.videoId.equals(video.videoId) && parsed.commentId.equals(video.commentId),
                "video reply target round-trip");
        check(NotificationCommentPage.fromWatchParams(video.videoId, video.browseId()).commentId.equals(video.commentId),
                "watch params preserve linked comment");
        check(NotificationCommentPage.fromWatchParams(video.videoId, "ordinary") == null,
                "ordinary watch params do not highlight");
        try {
            NotificationCommentPage.fromWatchParams("other123456", video.browseId());
            throw new AssertionError("mismatched watch video accepted");
        } catch (IOException expected) { }
        check(!new NotificationCommentPage("bad", "", "Ugx123").valid(), "invalid video rejected");
        check(!new NotificationCommentPage("abcdefghijk", "", "bad comment").valid(), "invalid comment rejected");
        check(!new NotificationCommentPage("abcdefghijk", "post", "Ugx123").valid(), "ambiguous target rejected");

        ProtoReader linkedParams = decoded(linkedVideoParams("Ugx123.reply"), Base64.URL_SAFE);
        check(string(linkedParams, 15).equals("Ugx123.reply"), "watch linked comment parameter");
        ProtoReader options = field(linkedParams, 36);
        check(options.readTag() == (24 << 3) && options.readInt32() == 0, "linked watch options");
        ProtoReader videoToken = decoded(initialCommentsContinuation("abcdefghijk", false, "Ugx123.reply"),
                Base64.NO_WRAP);
        ProtoReader videoOptions = field(field(videoToken, 6), 4);
        check(string(videoOptions, 16).equals("Ugx123.reply"), "video highlight target in continuation");

        String post = NotificationCommentPage.postParams("UCabcdefghijklmnopqrstuv", "Ugpost123");
        String[] target = NotificationCommentPage.postContext(post);
        check(target[0].equals("UCabcdefghijklmnopqrstuv") && target[1].equals("Ugpost123"),
                "post context supplies missing creator and post ids");
        ProtoReader newestBrowse = field(decoded(postCommentsContinuation(post, "", true), Base64.NO_WRAP),
                80226972);
        ProtoReader newestOptions = field(field(decoded(string(newestBrowse, 3), Base64.URL_SAFE), 53), 4);
        check(newestOptions.readTag() == (6 << 3) && newestOptions.readInt32() == 1,
                "newest post comments sort order");
        check(NotificationCommentPage.postParams("bad", "Ugpost123").isEmpty(), "invalid channel rejected");
        check(NotificationCommentPage.postParams("UCabcdefghijklmnopqrstuv", "bad post").isEmpty(),
                "invalid post rejected");
        NotificationCommentPage postPage = new NotificationCommentPage("", post, "Ugx456");
        check(NotificationCommentPage.parse(postPage.browseId()).postParams.equals(post), "post target round-trip");
        ProtoReader browse = field(decoded(highlightedPostContinuation(post, "Ugx456"), Base64.NO_WRAP),
                80226972);
        check(string(browse, 2).equals("FEcomment_post_detail_page_web_top_level"), "post comments route");
        String inner = string(browse, 3);
        ProtoReader postOptions = field(field(decoded(inner, Base64.URL_SAFE), 53), 4);
        check(string(postOptions, 16).equals("Ugx456"), "post highlight target");
        check(string(postOptions, 29).equals("Ugpost123"), "post id");
        check(string(postOptions, 30).equals("UCabcdefghijklmnopqrstuv"), "post channel");
        ProtoReader ordinaryBrowse = field(decoded(highlightedPostContinuation(post, ""), Base64.NO_WRAP),
                80226972);
        ProtoReader ordinaryOptions = field(field(decoded(string(ordinaryBrowse, 3), Base64.URL_SAFE), 53), 4);
        check(!has(ordinaryOptions, 16), "ordinary post comments are not highlighted");
        try {
            highlightedPostContinuation(Base64.encodeToString(new byte[]{8, 1},
                    Base64.URL_SAFE | Base64.NO_WRAP), "Ugx456");
            throw new AssertionError("post without channel accepted");
        } catch (IOException expected) { }
    }
}
"""

base64_java = """
package android.util;
public class Base64 {
    public static final int URL_SAFE = 8, NO_WRAP = 2;
    public static String encodeToString(byte[] data, int flags) {
        return ((flags & URL_SAFE) != 0 ? java.util.Base64.getUrlEncoder()
                : java.util.Base64.getEncoder()).encodeToString(data);
    }
    public static byte[] decode(String value, int flags) {
        return ((flags & URL_SAFE) != 0 ? java.util.Base64.getUrlDecoder()
                : java.util.Base64.getDecoder()).decode(value);
    }
}
"""

with tempfile.TemporaryDirectory() as tmp:
    directory = Path(tmp)
    check = directory / "NotificationCommentCheck.java"
    check.write_text(java)
    base64 = directory / "Base64.java"
    base64.write_text(base64_java)
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto.glob("*.java")),
                    str(proxy / "NotificationCommentPage.java"), str(base64), str(check)], check=True)
    subprocess.run(["java", "-cp", str(directory), "com.viitube.proxy.NotificationCommentCheck"], check=True)
print("Notification comment target checks passed")

endpoint_source = (proxy / "YoutubeiEndpoint.java").read_text()
start = endpoint_source.index("    private NanoHTTPD.Response notificationCommentsPage(")
end = endpoint_source.index("    private NanoHTTPD.Response repliesPage(", start)
pagination_java = """
import java.util.*;
import java.io.*;
class Config {}
class NanoHTTPD { static class Response {} }
class NotificationCommentPage {
    String videoId, commentId, postParams;
    static NotificationCommentPage parse(String value) throws IOException {
        NotificationCommentPage page = new NotificationCommentPage();
        if (value.equals("video")) { page.videoId = "abcdefghijk"; page.postParams = ""; }
        else if (value.equals("post")) { page.videoId = ""; page.postParams = "params"; }
        else throw new IOException("invalid page");
        page.commentId = "selected.reply";
        return page;
    }
}
class InnertubeEndpoint {
    static class Comment {
        String id;
        Comment(String id) { this.id = id; }
    }
    static class HighlightedComment {
        Comment comment = new Comment("selected.reply");
        String title = "video";
    }
    static class NotificationPostComments {
        List<Comment> comments = new ArrayList<>();
        String continuation = "";
    }
    static String seenContinuation = "";
    static List<Comment> comments(String video, int limit, Config config, boolean newest, boolean hearts) {
        List<Comment> result = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, 21); i++)
            result.add(new Comment(i == 2 ? "selected.reply" : "c" + i));
        return result;
    }
    static boolean hasMoreComments(String video, int shown, boolean newest) { return shown < 21; }
    static void completeCommentCreatorAvatars(String video, List<Comment> comments) {}
    static NotificationPostComments notificationPostComments(NotificationCommentPage page,
                                                               String token, Config config) {
        seenContinuation = token;
        NotificationPostComments result = new NotificationPostComments();
        if (token.isEmpty()) {
            result.comments.add(new Comment("selected.reply"));
            result.comments.add(new Comment("post-one"));
            result.continuation = "next+/=";
        } else result.comments.add(new Comment("post-two"));
        return result;
    }
}
class YoutubeiResponses {
    static List<InnertubeEndpoint.Comment> shown;
    static InnertubeEndpoint.Comment selected;
    static String continuation;
    static boolean reply, first;
    static boolean isClient143853() { return true; }
    static byte[] highlightedCommentPage(InnertubeEndpoint.Comment comment, String title, String video,
            boolean isReply, List<InnertubeEndpoint.Comment> comments, long now, String next, boolean initial,
            boolean loadError) {
        selected = comment; shown = new ArrayList<>(comments); continuation = next; reply = isReply; first = initial;
        return new byte[0];
    }
}
class NotificationPaginationCheck {
    static final int COMMENT_PAGE = 20, MAX_OFFSET = 1000;
    static final String NOTIFICATION_COMMENTS_TOKEN = "nc";
    static String continuationToken(String kind, int offset, String argument) {
        return kind + "|" + offset + "|" + argument;
    }
    static String nextToken(String kind, int offset, int count, boolean more, String argument) {
        return !more || count <= 0 || offset + count >= MAX_OFFSET ? ""
                : continuationToken(kind, offset + count, argument);
    }
    static boolean resolveCommentNames(List<InnertubeEndpoint.Comment> comments, Config config) { return true; }
    static NanoHTTPD.Response protobuf(byte[] bytes) { return new NanoHTTPD.Response(); }
""" + endpoint_source[start:end] + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        NotificationPaginationCheck test = new NotificationPaginationCheck();
        Config config = new Config();
        test.notificationCommentsPage("video", 0, config, true, new InnertubeEndpoint.HighlightedComment());
        check(YoutubeiResponses.selected.id.equals("selected.reply") && YoutubeiResponses.reply, "selected reply");
        check(YoutubeiResponses.shown.size() == 19, "skip selected comment in first video page");
        check(YoutubeiResponses.continuation.equals("nc|20|video"), "offset counts skipped comment");
        test.notificationCommentsPage("video", 20, config, false);
        check(YoutubeiResponses.selected == null && YoutubeiResponses.shown.size() == 1
                && YoutubeiResponses.shown.get(0).id.equals("c20"), "last video page");
        check(YoutubeiResponses.continuation.isEmpty(), "last video page ends");
        test.notificationCommentsPage("post", 0, config, true, new InnertubeEndpoint.HighlightedComment());
        check(YoutubeiResponses.shown.size() == 1 && YoutubeiResponses.shown.get(0).id.equals("post-one"),
                "skip selected post comment");
        check(YoutubeiResponses.continuation.equals("nc|2|post|next%2B%2F%3D"), "post token encoded");
        test.notificationCommentsPage("post|next%2B%2F%3D", 2, config, false);
        check(InnertubeEndpoint.seenContinuation.equals("next+/=")
                && YoutubeiResponses.shown.get(0).id.equals("post-two")
                && YoutubeiResponses.continuation.isEmpty(), "continue post comments");
    }
}
"""
with tempfile.TemporaryDirectory() as tmp:
    directory = Path(tmp)
    test = directory / "NotificationPaginationCheck.java"
    test.write_text(pagination_java)
    subprocess.run(["javac", "-d", str(directory), str(test)], check=True)
    subprocess.run(["java", "-cp", str(directory), "NotificationPaginationCheck"], check=True)
print("Notification comment pagination checks passed")
