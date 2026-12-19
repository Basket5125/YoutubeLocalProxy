package com.viitube.proxy;

import android.util.Base64;
import com.viitube.proxy.proto.ProtoReader;
import com.viitube.proxy.proto.ProtoWriter;
import java.io.IOException;

/** Identifies the YouTube comment targeted by a notification. */
final class NotificationCommentPage {
    static final String PREFIX = "VTP_NOTIFICATION_COMMENT_";
    final String videoId;
    final String postParams;
    final String commentId;

    NotificationCommentPage(String videoId, String postParams, String commentId) {
        this.videoId = videoId;
        this.postParams = postParams;
        this.commentId = commentId;
    }

    boolean valid() {
        return commentId.matches("[A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+)?")
                && commentId.length() <= 256
                && (InnertubeEndpoint.isValidVideoId(videoId) && postParams.isEmpty()
                    || videoId.isEmpty() && postParams.matches("[A-Za-z0-9_/%+=-]{1,8192}"));
    }

    static String postParams(String channel, String post) {
        if (!channel.matches("UC[A-Za-z0-9_-]{22}") || !post.matches("[A-Za-z0-9_-]{1,256}")) return "";
        ProtoWriter context = new ProtoWriter();
        context.writeString(2, channel);
        context.writeString(3, post);
        ProtoWriter wrapper = new ProtoWriter();
        wrapper.writeBytes(56, context.toByteArray());
        return Base64.encodeToString(wrapper.toByteArray(), Base64.URL_SAFE | Base64.NO_WRAP);
    }

    String browseId() {
        if (!valid()) throw new IllegalArgumentException("Invalid notification comment");
        ProtoWriter value = new ProtoWriter();
        if (!videoId.isEmpty()) value.writeString(1, videoId);
        if (!postParams.isEmpty()) value.writeString(2, postParams);
        value.writeString(3, commentId);
        return PREFIX + Base64.encodeToString(value.toByteArray(), Base64.URL_SAFE | Base64.NO_WRAP);
    }

    static NotificationCommentPage fromWatchParams(String videoId, String params) throws IOException {
        if (params == null || !params.startsWith(PREFIX)) return null;
        NotificationCommentPage page = parse(params);
        if (!videoId.equals(page.videoId)) throw new IOException("Mismatched linked comment video");
        return page;
    }

    static NotificationCommentPage parse(String browseId) throws IOException {
        if (browseId == null || !browseId.startsWith(PREFIX) || browseId.length() > 12000)
            throw new IOException("Invalid notification comment page");
        byte[] bytes;
        try {
            bytes = Base64.decode(browseId.substring(PREFIX.length()), Base64.URL_SAFE | Base64.NO_WRAP);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid notification comment page", e);
        }
        ProtoReader reader = new ProtoReader(bytes, 0, bytes.length);
        String video = "", post = "", comment = "";
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if (tag == 10) video = reader.readString();
            else if (tag == 18) post = reader.readString();
            else if (tag == 26) comment = reader.readString();
            else reader.skip(tag);
        }
        NotificationCommentPage page = new NotificationCommentPage(video, post, comment);
        if (!page.valid()) throw new IOException("Incomplete notification comment page");
        return page;
    }
}
