#!/usr/bin/env python3
"""Check native comment submission and failure handling without Android."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
src = root / "app/src/main/java/com/viitube/proxy"
java = {
    "Base64.java": """
package android.util;
public class Base64 {
    public static final int NO_WRAP = 2;
    public static String encodeToString(byte[] data, int flags) {
        return java.util.Base64.getEncoder().encodeToString(data);
    }
}
""",
    "JSONObject.java": """
package org.json;
import java.util.*;
public class JSONObject {
    private final Map<String, Object> values = new HashMap<String, Object>();
    public JSONObject put(String name, Object value) { values.put(name, value); return this; }
    public boolean has(String name) { return values.containsKey(name); }
    public JSONObject optJSONObject(String name) {
        Object value = values.get(name); return value instanceof JSONObject ? (JSONObject) value : null;
    }
    public JSONArray optJSONArray(String name) {
        Object value = values.get(name); return value instanceof JSONArray ? (JSONArray) value : null;
    }
    public String optString(String name, String fallback) {
        Object value = values.get(name); return value instanceof String ? (String) value : fallback;
    }
}
""",
    "JSONArray.java": """
package org.json;
import java.util.*;
public class JSONArray {
    private final List<Object> values = new ArrayList<Object>();
    public JSONArray put(Object value) { values.add(value); return this; }
    public int length() { return values.size(); }
    public JSONObject optJSONObject(int index) {
        Object value = values.get(index); return value instanceof JSONObject ? (JSONObject) value : null;
    }
}
""",
    "CommentActionsCheck.java": """
package com.viitube.proxy;
import com.viitube.proxy.proto.*;
import org.json.*;
import java.io.IOException;
class Config { }
class YouTubeAuth {
    static boolean signed = true;
    static boolean signedIn() { return signed; }
    static String ownChannel() { return "UCown"; }
}
class AccountActions { static final byte[] DONE = {1}; }
class InnertubeEndpoint {
    static String path, invalidated;
    static JSONObject sent, response = new JSONObject();
    static boolean isValidVideoId(String id) { return id.matches("[A-Za-z0-9_-]{11}"); }
    static class Comment { String authorId, videoId, id; }
    static JSONObject context(Config config) { return new JSONObject(); }
    static JSONObject request(String endpoint, JSONObject payload, Config config) {
        path = endpoint; sent = payload; return response;
    }
    static void invalidateComments(String videoId) { invalidated = videoId; }
}
class CommentActionsCheck {
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static byte[] body(String params, String text) {
        ProtoWriter out = new ProtoWriter();
        out.writeString(2, params);
        out.writeString(3, text);
        return out.toByteArray();
    }
    static void rejected(String path, byte[] request) throws Exception {
        try {
            CommentActions.answer(path, request, new Config());
            throw new AssertionError("request should fail");
        } catch (IOException expected) { }
    }
    public static void main(String[] args) throws Exception {
        String path = "comment/create_comment", video = "abcdefghijk";
        CommentActions.remember(path, "issued", video);
        CommentActions.answer(path, body("issued", "hello"), new Config());
        check(InnertubeEndpoint.path.equals(path), "posting endpoint");
        check(InnertubeEndpoint.sent.optString("commentText", "").equals("hello"), "comment text");
        check(InnertubeEndpoint.sent.optString("createCommentParams", "").equals("issued"), "target params");
        check(InnertubeEndpoint.invalidated.equals(video), "invalidate after posting");
        rejected(path, body("unissued", "hello"));
        rejected(path, body("issued", "  "));
        InnertubeEndpoint.response = new JSONObject().put("actionResults",
                new JSONArray().put(new JSONObject().put("status", "STATUS_FAILED")));
        InnertubeEndpoint.invalidated = null;
        rejected(path, body("issued", "hello"));
        check(InnertubeEndpoint.invalidated == null, "failed post must not look successful");
        YouTubeAuth.signed = false;
        rejected(path, body("issued", "hello"));
        YouTubeAuth.signed = true;
        CommentActions.clear();
        rejected(path, body("issued", "hello"));
        check(CommentActions.rememberPost("post-issued", "bad post").isEmpty(), "invalid post rejected");
        check(CommentActions.rememberPost("post-issued", "post-params").equals("post-issued"),
                "post comment target issued");
        InnertubeEndpoint.response = new JSONObject();
        InnertubeEndpoint.invalidated = null;
        CommentActions.answer(path, body("post-issued", "post comment"), new Config());
        check(InnertubeEndpoint.sent.optString("createCommentParams", "").equals("post-issued"),
                "post comment uses upstream target");
        check(InnertubeEndpoint.invalidated == null, "post submission does not invalidate video comments");
        String reply = CommentActions.replyParams(video, "Ugz123");
        check(!reply.isEmpty(), "reply target");
        String replyPath = "comment/create_comment_reply";
        CommentActions.remember(replyPath, reply, video);
        InnertubeEndpoint.response = new JSONObject();
        CommentActions.answer(replyPath, body(reply, "reply"), new Config());
        check(InnertubeEndpoint.sent.optString("createReplyParams", "").equals(reply), "reply params");
        InnertubeEndpoint.Comment comment = new InnertubeEndpoint.Comment();
        comment.authorId = "UCother"; comment.videoId = video; comment.id = "Ugz123";
        check(CommentActions.deleteAction(comment).isEmpty(), "cannot delete another author's comment");
        comment.authorId = "UCown";
        String delete = CommentActions.deleteAction(comment);
        check(!delete.isEmpty(), "own comment can be deleted");
        ProtoWriter mixed = new ProtoWriter();
        mixed.writeString(2, delete);
        mixed.writeString(2, "another-action");
        rejected("comment/perform_comment_action", mixed.toByteArray());
        ProtoWriter deleteBody = new ProtoWriter();
        deleteBody.writeString(2, delete);
        InnertubeEndpoint.response = new JSONObject().put("actionResult",
                new JSONObject().put("status", "STATUS_FAILED"));
        rejected("comment/perform_comment_action", deleteBody.toByteArray());
        InnertubeEndpoint.response = new JSONObject();
        CommentActions.answer("comment/perform_comment_action", deleteBody.toByteArray(), new Config());
        check(InnertubeEndpoint.path.equals("comment/perform_comment_action"), "delete endpoint");
    }
}
""",
}

with tempfile.TemporaryDirectory() as temp:
    directory = Path(temp)
    for name, source in java.items():
        (directory / name).write_text(source)
    proto = src / "proto"
    subprocess.run(["javac", "-d", str(directory), str(proto / "ProtoReader.java"),
                    str(proto / "ProtoWriter.java"), str(proto / "ProtoMessage.java"),
                    str(src / "CommentActions.java"), *(str(directory / name) for name in java)],
                   check=True)
    subprocess.run(["java", "-cp", str(directory), "com.viitube.proxy.CommentActionsCheck"], check=True)
print("Comment action checks passed")
