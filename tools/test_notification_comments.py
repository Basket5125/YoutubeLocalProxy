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
    static ProtoReader decoded(String encoded, int flags) throws Exception {
        byte[] raw = Base64.decode(URLDecoder.decode(encoded, "UTF-8"), flags);
        return new ProtoReader(raw, 0, raw.length);
    }
    public static void main(String[] args) throws Exception {
        NotificationCommentPage video = new NotificationCommentPage("abcdefghijk", "", "Ugx123.reply");
        NotificationCommentPage parsed = NotificationCommentPage.parse(video.browseId());
        check(parsed.videoId.equals(video.videoId) && parsed.commentId.equals(video.commentId),
                "video reply target round-trip");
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
