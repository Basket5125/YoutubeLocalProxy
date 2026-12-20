package com.viitube.proxy;

import android.util.Base64;
import com.viitube.proxy.proto.ProtoReader;
import com.viitube.proxy.proto.ProtoWriter;
import java.io.IOException;

/** Carries the parent comment and YouTube's reply continuation through the native browse action. */
final class ReplyPage {
    static final String PREFIX = "VTP_REPLIES_";
    final String videoId;
    final String commentId;
    final String replyToken;
    final byte[] parent;
    final String postId;

    ReplyPage(String videoId, String commentId, String replyToken, byte[] parent) {
        this(videoId, commentId, replyToken, parent, "");
    }

    ReplyPage(String videoId, String commentId, String replyToken, byte[] parent, String postId) {
        this.videoId = videoId;
        this.commentId = commentId;
        this.replyToken = replyToken;
        this.parent = parent;
        this.postId = postId;
    }

    String browseId() {
        ProtoWriter value = new ProtoWriter();
        value.writeString(1, videoId);
        value.writeString(2, commentId);
        value.writeString(3, replyToken);
        value.writeBytes(4, parent);
        if (!postId.isEmpty()) value.writeString(5, postId);
        return PREFIX + Base64.encodeToString(value.toByteArray(), Base64.URL_SAFE | Base64.NO_WRAP);
    }

    static ReplyPage parse(String browseId) throws IOException {
        if (browseId == null || !browseId.startsWith(PREFIX) || browseId.length() > 100000) {
            throw new IOException("Invalid replies browse id");
        }
        byte[] bytes;
        try {
            bytes = Base64.decode(browseId.substring(PREFIX.length()), Base64.URL_SAFE | Base64.NO_WRAP);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid replies browse id", e);
        }
        ProtoReader reader = new ProtoReader(bytes, 0, bytes.length);
        String video = "", comment = "", token = "", post = "";
        byte[] parent = new byte[0];
        while (reader.hasMore()) {
            int tag = reader.readTag();
            switch (tag) {
                case 10: video = reader.readString(); break;
                case 18: comment = reader.readString(); break;
                case 26: token = reader.readString(); break;
                case 34: parent = reader.readBytes(); break;
                case 42: post = reader.readString(); break;
                default: reader.skip(tag);
            }
        }
        if (!(InnertubeEndpoint.isValidVideoId(video) || video.isEmpty() && !token.isEmpty())
                || !comment.matches("[A-Za-z0-9_-]+")
                || !post.isEmpty() && !post.matches("[A-Za-z0-9_-]{1,256}")
                || parent.length == 0) {
            throw new IOException("Incomplete replies browse id");
        }
        return new ReplyPage(video, comment, token, parent, post);
    }
}
