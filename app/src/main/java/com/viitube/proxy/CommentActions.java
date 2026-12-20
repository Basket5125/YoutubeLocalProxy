package com.viitube.proxy;

import com.viitube.proxy.proto.ProtoReader;
import com.viitube.proxy.proto.ProtoWriter;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Handles comment submissions using endpoints issued for the current signed-in session. */
final class CommentActions {
    private static final Map<String, String> TARGETS = new LinkedHashMap<String, String>(32, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > 256;
        }
    };

    private CommentActions() { }

    static synchronized void clear() {
        TARGETS.clear();
    }

    static synchronized String remember(String path, String params, String videoId) {
        if (YouTubeAuth.signedIn() && params != null && !params.isEmpty()
                && InnertubeEndpoint.isValidVideoId(videoId)) {
            TARGETS.put(path + ":" + params, videoId);
            return params;
        }
        return "";
    }

    static synchronized String rememberPost(String params, String postParams) {
        if (YouTubeAuth.signedIn() && params != null && !params.isEmpty()
                && postParams != null && postParams.matches("[A-Za-z0-9_/%+=-]{1,8192}")) {
            TARGETS.put("comment/create_comment:" + params, "post:" + postParams);
            return params;
        }
        return "";
    }

    static String replyParams(String videoId, String commentId) {
        if (!InnertubeEndpoint.isValidVideoId(videoId)
                || commentId == null || !commentId.matches("[A-Za-z0-9_-]+")) return "";
        ProtoWriter zero = new ProtoWriter();
        zero.writeInt32(1, 0);
        ProtoWriter params = new ProtoWriter();
        params.writeString(2, videoId);
        params.writeString(4, commentId);
        params.writeBytes(5, zero.toByteArray());
        params.writeInt32(6, 7);
        return android.util.Base64.encodeToString(params.toByteArray(), android.util.Base64.NO_WRAP)
                .replace("=", "%3D");
    }

    static String deleteAction(InnertubeEndpoint.Comment comment) {
        String channel = YouTubeAuth.ownChannel();
        if (!YouTubeAuth.signedIn() || channel.isEmpty() || !channel.equals(comment.authorId)
                || !InnertubeEndpoint.isValidVideoId(comment.videoId)
                || !comment.id.matches("[A-Za-z0-9_.-]+") || comment.id.equals(channel)
                || comment.id.startsWith("UC") || comment.id.startsWith("local-")) return "";
        ProtoWriter action = new ProtoWriter();
        action.writeInt32(1, 6);
        action.writeInt32(2, 2);
        action.writeString(3, comment.id);
        action.writeString(5, comment.videoId);
        String token = android.util.Base64.encodeToString(action.toByteArray(), android.util.Base64.NO_WRAP);
        return remember("comment/perform_comment_action", token, comment.videoId);
    }

    static byte[] answer(String path, byte[] body, Config config) throws Exception {
        if ("comment/perform_comment_action".equals(path)) {
            return delete(path, body, config);
        }
        boolean reply = "comment/create_comment_reply".equals(path);
        if (!reply && !"comment/create_comment".equals(path)) return null;
        if (!YouTubeAuth.signedIn()) throw new IOException("Sign in to post a comment");
        String params = "", text = "";
        ProtoReader reader = new ProtoReader(body, 0, body.length);
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if (tag == 18) params = reader.readString();
            else if (tag == 26) text = reader.readString();
            else reader.skip(tag);
        }
        if (params.isEmpty() || text.trim().isEmpty()) throw new IOException("Missing comment text or target");
        String videoId;
        synchronized (CommentActions.class) {
            videoId = TARGETS.get(path + ":" + params);
        }
        if (videoId == null) throw new IOException("Comment target is no longer available");
        JSONObject response = InnertubeEndpoint.request(path, InnertubeEndpoint.context(config)
                .put(reply ? "createReplyParams" : "createCommentParams", params)
                .put("commentText", text), config);
        checkResponse(response);
        if (!videoId.startsWith("post:")) InnertubeEndpoint.invalidateComments(videoId);
        return AccountActions.DONE;
    }

    private static byte[] delete(String path, byte[] body, Config config) throws Exception {
        ProtoReader reader = new ProtoReader(body, 0, body.length);
        String action = "";
        String videoId = null;
        int count = 0;
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if (tag == 18) {
                String candidate = reader.readString();
                synchronized (CommentActions.class) {
                    String target = TARGETS.get(path + ":" + candidate);
                    if (target != null) {
                        action = candidate;
                        videoId = target;
                    }
                }
                count++;
            } else {
                reader.skip(tag);
            }
        }
        if (videoId == null) return null;
        if (count != 1 || !YouTubeAuth.signedIn()) throw new IOException("Invalid comment deletion");
        JSONObject response = InnertubeEndpoint.request(path, InnertubeEndpoint.context(config)
                .put("actions", new JSONArray().put(action)), config);
        checkResponse(response);
        synchronized (CommentActions.class) {
            TARGETS.remove(path + ":" + action);
        }
        InnertubeEndpoint.invalidateComments(videoId);
        return AccountActions.DONE;
    }

    private static void checkResponse(JSONObject response) throws IOException {
        if (response.has("error")) throw new IOException("YouTube rejected the comment");
        JSONObject result = response.optJSONObject("actionResult");
        if (result != null && !succeeded(result)) throw new IOException("YouTube rejected the comment");
        JSONArray results = response.optJSONArray("actionResults");
        for (int i = 0; results != null && i < results.length(); i++) {
            JSONObject item = results.optJSONObject(i);
            if (item != null && !succeeded(item)) throw new IOException("YouTube rejected the comment");
        }
    }

    private static boolean succeeded(JSONObject result) {
        String status = result.optString("status", "");
        return status.isEmpty() || "STATUS_SUCCEEDED".equals(status);
    }
}
