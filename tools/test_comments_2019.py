#!/usr/bin/env python3
"""Check the 2019 native comment layout and actions without Gradle."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiResponses.java").read_text()
innertube = (root / "app/src/main/java/com/viitube/proxy/InnertubeEndpoint.java").read_text()
proto = root / "app/src/main/java/com/viitube/proxy/proto"


def extract(signature, offset=0):
    start = source.index(signature, offset)
    return source[start:source.index("\n    }", start) + len("\n    }")]

def overloads(signature):
    methods = []
    offset = 0
    while signature in source[offset:]:
        start = source.index(signature, offset)
        methods.append(extract(signature, start))
        offset = source.index("\n    }", start) + len("\n    }")
    return "\n".join(methods)

java = """
import com.viitube.proxy.proto.*;
import com.viitube.proxy.proto.AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults.SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer;
import java.util.List;
class Comments2019Check {
    static final int ICON_LIKE = 1, ICON_LIKE_SELECTED = 2, ICON_DISLIKE = 3,
        ICON_DISLIKE_SELECTED = 4, ICON_COMMENT = 243, ICON_SHARE = 100,
        PERFORM_COMMENT_ACTION = 65929205;
    static boolean modern = true;
    static final ThreadLocal<String> CLIENT_VERSION_FULL = new ThreadLocal<String>();
    static class YouTubeAuth {
        static boolean signed;
        static boolean signedIn() { return signed; }
        static String accountPhoto() { return "https://example.com/account.jpg"; }
    }
    static class CommentActions {
        static String remember(String path, String params, String videoId) { return params; }
        static String rememberPost(String params, String postParams) { return params; }
        static String replyParams(String videoId, String commentId) { return "reply-params"; }
        static String deleteAction(InnertubeEndpoint.Comment comment) { return ""; }
    }
    static class InnertubeEndpoint {
        static boolean isValidVideoId(String id) { return id.matches("[A-Za-z0-9_-]{11}"); }
        static class Video {
            String id = "abcdefghijk", title = "Attached video", channelAvatar = "",
                channel = "Channel", published = "1 day ago", views = "12 views", duration = "0:21";
        }
        static class Comment {
            String id = "Ugz123", videoId = "abcdefghijk", author = "Creator",
                postId = "",
                authorId = "", avatar = "", text = "Hello", published = "1 month ago",
                likeCount = "766", replyCount = "13", replyToken = "youtube-replies", likeAction = "", unlikeAction = "",
                dislikeAction = "", undislikeAction = "", voteStatus = "", likeCountLiked = "", pinnedText = "",
                creatorThumbnail = "https://example.com/creator.jpg", heartTooltip = "Creator hearted this";
            boolean creatorHearted, authorIsCreator, authorVerified;
        }
    }
    static class ChannelEndpoint {
        static class ChannelInfo { String subscribers = "123"; }
        static class Post {
            String id = "post123", author = "Author", authorId = "", avatar = "", text = "Post",
                published = "2 hours ago", likes = "323", comments = "85",
                image = "https://example.com/image.jpg", imageFull = "https://example.com/full.jpg",
                likeAction = "like", unlikeAction = "unlike", dislikeAction = "dislike",
                undislikeAction = "undislike", voteStatus = "";
            int imageWidth = 480, imageHeight = 270, imageFullWidth = 1440, imageFullHeight = 810;
            InnertubeEndpoint.Video video;
            DummyPoll poll;
            final List<String[]> runs = new java.util.ArrayList<String[]>();
        }
    }
    static class DummyPoll {
        byte[] renderer() { return new byte[0]; }
    }
    static boolean isClient143853() { return modern; }
    static String tr(String s) { return s; }
    static boolean isPolish() { return false; }
    static long parseCount(String value) { return value.isEmpty() ? 0 : Long.parseLong(value); }
    static String relativeTime(String s, long now) { return s; }
    static VideoListProto.Thumbnails browseThumbnails(String url, int w, int h) {
        return new VideoListProto.Thumbnails().addThumb(new VideoListProto.Thumbnails.Thumbnail()
                .setUrl(url).setWidth(w).setHeight(h));
    }
    static String avatarOrDefault(String s) { return s.isEmpty() ? "avatar" : s; }
    static String hqThumbnail(String id) { return "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg"; }
    static String maxresThumbnail(String id) { return "https://i.ytimg.com/vi/" + id + "/maxresdefault.jpg"; }
    static String lengthText(String value) { return value; }
    static class NotificationCommentPage {
        String video, comment;
        NotificationCommentPage(String video, String post, String comment) {
            this.video = video; this.comment = comment;
        }
        boolean valid() { return !comment.isEmpty(); }
        static String postParams(String channel, String post) {
            return channel.isEmpty() || post.isEmpty() ? "" : "post-params";
        }
        String browseId() { return "target:" + video + ":" + comment; }
    }
    static class YoutubeiEndpoint {
        static String postSortToken(String params, String token) { return "ps|" + params + "|" + token; }
    }
    static VideoListProto.TextRuns browseRuns(String text) {
        return new VideoListProto.TextRuns().addRun(new VideoListProto.TextRuns.TextRun().setText(text));
    }
    static VideoListProto.CompactVideoRenderer browseVideo(InnertubeEndpoint.Video video, String avatar, long now) {
        return new VideoListProto.CompactVideoRenderer().setVideoId(video.id);
    }
    static VideoListProto.BrowseNavigation browseNavigation(String id, String params, String url) {
        return new VideoListProto.BrowseNavigation().setData(
                new VideoListProto.BrowseNavigation.BrowseData().setBrowseId(id).setParams(params));
    }
    static String subscriberText(String subscribers) { return subscribers; }
    static AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents nextSubscribeButton(
            String channel, String subscribers) {
        return new AndroidFullNextProto.AuthorRendererData.SubscribeButtonData.SubContents().setChannelId(channel);
    }
    static ItemSectionRenderer.Header commentsHeader(String id, boolean newest) {
        return new ItemSectionRenderer.Header();
    }
    static AndroidFullNextProto.NextRequest commentRequest(String token) {
        return new AndroidFullNextProto.NextRequest();
    }
    static AndroidFullNextProto.CommentRenderer commentRenderer(InnertubeEndpoint.Comment comment, long now) {
        return commentRenderer(comment, now, commentReplyEndpoint(comment, now), false, true);
    }
""" + "\n".join(extract(s) for s in (
    "    static boolean supportsNativeCommunityPosts() {",
    "    private static byte[] rawField(",
    "    private static byte[] formattedBytes(",
    "    private static byte[] iconBytes(",
    "    private static byte[] shareMenu(",
    "    private static byte[] commentMenu(",
    "    private static byte[] stringField(",
    "    private static byte[] postMenu(",
    "    private static VideoListProto.TextRuns postRuns(",
    "    private static VideoListProto.CommunityPostThreadRenderer communityPost(",
    "    private static byte[] communityVideo(",
    "    private static byte[] postActionButtons(",
    "    private static AndroidFullNextProto.ButtonEndpoint nativeShareEndpoint(",
    "    private static byte[] actionButtons(",
    "    private static String bumpCount(",
    "    private static byte[] postToggle(",
    "    private static byte[] signedOutCommentButtons(",
    "    private static byte[] signedOutCommentToggle(",
    "    private static byte[] commentAction(",
    "    private static AndroidFullNextProto.TextRuns nextRuns(",
    "    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults\n"
    "            .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer nextSection()",
    "    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults\n"
    "            .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer\n"
    "            .ItemSectionRendererContents nextSectionContents()",
    "    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults\n"
    "            .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer.Header\n"
    "            commentsTitleHeader()",
    "    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults\n"
    "            .SingleColumnWatchNextResultsContents.Results.ResultsContents.ItemSectionRenderer\n"
    "            disabledCommentsSection()",
    "    static byte[] commentsSection(",
    "    private static AndroidFullNextProto.Thumbnails nextThumbnails(",
    "    private static AndroidFullNextProto.BrowseNavigation nextChannelNavigation(",
    "    private static AndroidFullNextProto.CommentThreadRenderer commentThread(",
    "    private static void highlightComment(",
    "    private static AndroidFullNextProto.CommentThreadRenderer watchCommentThread(",
    "    private static String viewReplies(",
    "    private static AndroidFullNextProto.CommentRenderer commentRenderer(\n"
    "            InnertubeEndpoint.Comment comment, long now, byte[] replyEndpoint,",
    "    private static byte[] commentReplyEndpoint(",
    "    private static void addCommentSubmit(",
    "    private static byte[] replyComposerHeader(",
    "    static byte[] repliesPage(",
    "    private static VideoListProto.Root.HeaderRender textHeader(",
    "    static byte[] highlightedCommentPage(",
)) + overloads("    static byte[] postDetailPage(") + "\n" + innertube[innertube.index("    private static String commentCountLabel("):
                      innertube.index("\n    }", innertube.index("    private static String commentCountLabel(")) + len("\n    }")] + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static ProtoReader reader(byte[] b) { return new ProtoReader(b, 0, b.length); }
    static ProtoReader field(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return r.readMessage();
            r.skip(tag);
        }
        throw new AssertionError("missing field " + number);
    }
    static String string(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return r.readString();
            r.skip(tag);
        }
        throw new AssertionError("missing string " + number);
    }
    static boolean bool(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return r.readBool();
            r.skip(tag);
        }
        throw new AssertionError("missing boolean " + number);
    }
    static boolean has(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return true;
            r.skip(tag);
        }
        return false;
    }
    static int integer(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return r.readInt32();
            r.skip(tag);
        }
        throw new AssertionError("missing integer " + number);
    }
    public static void main(String[] args) throws Exception {
        byte[] disabledSection = disabledCommentsSection().toByteArray();
        ProtoReader disabled = field(field(reader(disabledSection), 1), 58508690);
        check(string(field(field(disabled, 1), 1), 1).equals("Comments are turned off."),
                "native disabled message");
        check(!has(reader(disabledSection), 2), "disabled section has no continuation");
        check(has(reader(disabledSection), 5), "disabled section has a comments heading");
        byte[] late = commentsSection(java.util.Collections.<InnertubeEndpoint.Comment>emptyList(),
                0, "unused", "video", false, true);
        ProtoReader lateSection = field(field(reader(late), 8), 50195462);
        check(string(field(field(field(field(lateSection, 1), 58508690), 1), 1), 1)
                .equals("Comments are turned off."), "late disabled message");
        lateSection = field(field(reader(late), 8), 50195462);
        check(!has(lateSection, 2), "late disabled section has no continuation");
        byte[] empty = commentsSection(java.util.Collections.<InnertubeEndpoint.Comment>emptyList(),
                0, "", null, false, false);
        ProtoReader emptySection = field(field(reader(empty), 8), 50195462);
        check(!has(emptySection, 1), "ordinary empty comments are not disabled");
        ProtoWriter composerAction = new ProtoWriter();
        addCommentSubmit(composerAction, 68212148, "comment-params");
        check(string(field(field(field(field(reader(composerAction.toByteArray()), 1),
                65153809), 7), 68212148), 1).equals("comment-params"),
                "comment composer uses the native submit endpoint");
        composerAction = new ProtoWriter();
        addCommentSubmit(composerAction, 68212148, "");
        check(composerAction.toByteArray().length == 0, "missing target cannot submit");
        ChannelEndpoint.Post post = new ChannelEndpoint.Post();
        post.authorId = "UCabcdefghijklmnopqrstuv";
        YouTubeAuth.signed = true;
        byte[] postBytes = communityPost(post).toByteArray();
        ProtoReader postRenderer = field(field(reader(postBytes), 1), 62285947);
        check(integer(field(postRenderer, 59), 1) == 1, "native community post display style");
        postRenderer = field(field(reader(postBytes), 1), 62285947);
        ProtoReader postNav = field(field(postRenderer, 32), 48687626);
        check(string(postNav, 2).equals("FEpost_detail"), "native post click opens detail");
        postRenderer = field(field(reader(postBytes), 1), 62285947);
        postNav = field(field(postRenderer, 32), 48687626);
        check(string(postNav, 3).equals("post-params"), "post detail receives target");
        byte[] detail = postDetailPage(post, new ChannelEndpoint.ChannelInfo(), "post-params",
                java.util.Arrays.asList(new InnertubeEndpoint.Comment()), "create-token", 0,
                "next-page", true, false, "85",
                java.util.Arrays.asList(new String[]{"Top comments", "top", "1"},
                        new String[]{"Newest first", "newest", "0"}));
        ProtoReader detailList = field(field(field(field(field(reader(detail), 9), 58173949), 1),
                58174010), 4);
        detailList = field(detailList, 49399797);
        ProtoReader detailPost = field(field(field(field(detailList, 1), 50195462), 1), 62285833);
        ProtoReader detailRenderer = field(field(detailPost, 1), 62285947);
        check(has(field(detailRenderer, 24), 120744665), "detail contains native full image attachment");
        ProtoReader authorSection = field(field(field(detailList, 1), 50195462), 1);
        ProtoReader author = field(authorSection, 156330933);
        ProtoReader subscription = field(field(author, 3), 55419609);
        check(string(field(field(subscription, 23), 1), 1).equals("123"),
                "native backstage subscriber count field");
        ProtoReader commentSection = field(field(detailList, 1), 50195462);
        ProtoReader commentsHeader = field(field(commentSection, 5), 105977417);
        check(has(commentsHeader, 2), "signed-in post composer");
        check(has(commentSection, 1), "post comments are included");
        check(has(detailList, 2), "post comments continuation");
        detailList = field(field(field(field(field(field(reader(detail), 9), 58173949), 1),
                58174010), 4), 49399797);
        field(detailList, 1);
        field(detailList, 1);
        commentsHeader = field(field(field(field(detailList, 1), 50195462), 5), 105977417);
        check(string(field(field(commentsHeader, 11), 1), 1).equals("85"), "native comment count");
        check(has(field(commentsHeader, 3), 76818770), "native comment sorting menu");
        InnertubeEndpoint.Comment postComment = new InnertubeEndpoint.Comment();
        postComment.videoId = "";
        postComment.postId = "Ugpost123";
        byte[] replyCommand = commentReplyEndpoint(postComment, 0);
        check(replyCommand != null, "post comment has native reply navigation");
        String replyBrowse = string(field(reader(replyCommand), 141942083), 1);
        check(ReplyPage.parse(replyBrowse).videoId.isEmpty(), "post replies target accepts no video id");
        check(ReplyPage.parse(replyBrowse).postId.equals(postComment.postId), "post replies retain post context");
        ProtoReader postCommentRenderer = reader(commentRenderer(postComment, 0, replyCommand, false, true).toByteArray());
        check(has(postCommentRenderer, 8), "post comment has three-dot menu");
        byte[] sorted = postDetailPage(post, new ChannelEndpoint.ChannelInfo(), "post-params",
                java.util.Collections.<InnertubeEndpoint.Comment>emptyList(), "", 0, "", true, false,
                "85", java.util.Collections.<String[]>emptyList(), true);
        check(has(reader(sorted), 10) && !has(reader(sorted), 9),
                "sorting returns native section-list reload rather than another page");
        YouTubeAuth.signed = false;
        detail = postDetailPage(post, null, "post-params",
                java.util.Collections.<InnertubeEndpoint.Comment>emptyList(), "", 0, "", true, true);
        detailList = field(field(field(field(field(field(reader(detail), 9), 58173949), 1),
                58174010), 4), 49399797);
        field(detailList, 1);
        field(detailList, 1);
        commentSection = field(field(detailList, 1), 50195462);
        commentsHeader = field(field(commentSection, 5), 105977417);
        ProtoReader box = field(field(commentsHeader, 2), 93764576);
        field(field(field(field(box, 1), 65153809), 7), 49706687);
        check(has(commentSection, 1), "comment loading failure is visible");
        YouTubeAuth.signed = true;
        postRenderer = field(field(reader(postBytes), 1), 62285947);
        ProtoReader postButtons = field(field(postRenderer, 10), 66744747);
        ProtoReader like = field(field(postButtons, 1), 79971800);
        check(string(field(field(like, 7), 65929205), 1).equals("like"), "post like action");
        postButtons = field(field(field(field(reader(postBytes), 1), 62285947), 10), 66744747);
        ProtoReader postReply = field(field(postButtons, 2), 65153809);
        check(string(field(field(postReply, 5), 1), 1).equals("85"), "post comment count");
        postButtons = field(field(field(field(reader(postBytes), 1), 62285947), 10), 66744747);
        postReply = field(field(postButtons, 2), 65153809);
        check(string(field(field(postReply, 9), 48687626), 2).equals("FEpost_detail"),
                "post comments button opens detail");
        postButtons = field(field(field(field(reader(postBytes), 1), 62285947), 10), 66744747);
        check(has(postButtons, 7), "post dislike action");
        postRenderer = field(field(reader(postBytes), 1), 62285947);
        ProtoReader image = field(field(postRenderer, 24), 120744665);
        check(string(field(field(image, 1), 1), 1).equals(post.image), "post image source");
        image = field(field(field(field(reader(postBytes), 1), 62285947), 24), 120744665);
        ProtoReader thumbs = field(image, 1);
        ProtoReader thumb = field(thumbs, 1);
        check(integer(thumb, 2) == 480, "landscape image width");
        thumb = field(field(field(field(field(field(reader(postBytes), 1), 62285947), 24),
                120744665), 1), 1);
        check(integer(thumb, 3) == 270, "landscape image height");
        image = field(field(field(field(reader(postBytes), 1), 62285947), 24), 120744665);
        thumbs = field(image, 1);
        field(thumbs, 1);
        thumb = field(thumbs, 1);
        check(integer(thumb, 2) == 1440, "full image width");
        image = field(field(field(field(reader(postBytes), 1), 62285947), 24), 120744665);
        thumbs = field(image, 1);
        field(thumbs, 1);
        thumb = field(thumbs, 1);
        check(integer(thumb, 3) == 810, "full image height");
        post.imageWidth = 270; post.imageHeight = 480;
        image = field(field(field(field(reader(communityPost(post).toByteArray()), 1), 62285947), 24), 120744665);
        thumb = field(field(image, 1), 1);
        check(integer(thumb, 2) == 270, "portrait width");
        image = field(field(field(field(reader(communityPost(post).toByteArray()), 1), 62285947), 24), 120744665);
        thumb = field(field(image, 1), 1);
        check(integer(thumb, 3) == 480, "portrait height");
        postRenderer = field(field(reader(postBytes), 1), 62285947);
        check(bool(postRenderer, 54), "native image viewer preserved");
        post.image = "";
        post.imageFull = "";
        postRenderer = field(field(reader(communityPost(post).toByteArray()), 1), 62285947);
        check(!has(postRenderer, 24), "text-only post has no image attachment");
        postRenderer = field(field(reader(communityPost(post).toByteArray()), 1), 62285947);
        check(integer(field(postRenderer, 59), 1) == 1, "text-only post uses the native style");
        post.video = new InnertubeEndpoint.Video();
        ProtoReader attachedVideo = field(field(field(field(reader(communityPost(post).toByteArray()), 1),
                62285947), 24), 50577878);
        check(string(attachedVideo, 1).equals(post.video.id), "community video id");
        attachedVideo = field(field(field(field(reader(communityPost(post).toByteArray()), 1),
                62285947), 24), 50577878);
        check(string(field(field(attachedVideo, 3), 1), 1).equals(post.video.title), "community video title");
        attachedVideo = field(field(field(field(reader(communityPost(post).toByteArray()), 1),
                62285947), 24), 50577878);
        field(attachedVideo, 9);
        attachedVideo = field(field(field(field(reader(communityPost(post).toByteArray()), 1),
                62285947), 24), 50577878);
        check(string(field(field(attachedVideo, 6), 1), 1).equals(post.video.published), "video age");
        check(string(field(field(attachedVideo, 18), 1), 1).equals(post.video.channel), "video creator");
        check(string(field(field(attachedVideo, 26), 1), 1).equals(post.video.views), "video views");
        post.video.views = "";
        attachedVideo = field(field(field(field(reader(communityPost(post).toByteArray()), 1),
                62285947), 24), 50577878);
        check(string(field(field(attachedVideo, 26), 1), 1).equals(post.video.published), "age without views");
        check(!has(attachedVideo, 6), "age is not duplicated without views");
        modern = false;
        CLIENT_VERSION_FULL.set("15.33.35");
        attachedVideo = field(field(field(field(reader(communityPost(post).toByteArray()), 1),
                62285947), 24), 50630979);
        check(string(attachedVideo, 1).equals(post.video.id), "unverified clients retain compact attachment");
        modern = true;
        CLIENT_VERSION_FULL.remove();
        post.video = null;
        post.poll = new DummyPoll();
        postRenderer = field(field(reader(communityPost(post).toByteArray()), 1), 62285947);
        check(integer(postRenderer, 42) == 10, "demo poll starts unselected");
        postRenderer = field(field(reader(communityPost(post).toByteArray()), 1), 62285947);
        check(string(field(field(postRenderer, 5), 1), 1).equals(post.published),
                "poll byline contains no demo label");
        postRenderer = field(field(reader(communityPost(post).toByteArray()), 1), 62285947);
        field(field(postRenderer, 24), 99391126);
        YouTubeAuth.signed = false;
        postRenderer = field(field(reader(communityPost(post).toByteArray()), 1), 62285947);
        postButtons = field(field(postRenderer, 10), 66744747);
        like = field(field(postButtons, 1), 79971800);
        field(field(like, 7), 49706687);
        postButtons = field(field(field(field(reader(communityPost(post).toByteArray()), 1),
                62285947), 10), 66744747);
        field(field(field(postButtons, 2), 65153809), 9);
        postButtons = field(field(field(field(reader(communityPost(post).toByteArray()), 1),
                62285947), 10), 66744747);
        field(field(field(field(postButtons, 7), 79971800), 7), 49706687);
        modern = false;
        CLIENT_VERSION_FULL.set("15.33.34");
        postRenderer = field(field(reader(communityPost(post).toByteArray()), 1), 62285947);
        check(integer(postRenderer, 42) == 10, "v15 poll starts unselected");
        postRenderer = field(field(reader(communityPost(post).toByteArray()), 1), 62285947);
        check(integer(field(postRenderer, 59), 1) == 1, "v15 native community post style");
        postRenderer = field(field(reader(communityPost(post).toByteArray()), 1), 62285947);
        field(field(postRenderer, 24), 99391126);
        postRenderer = field(field(reader(communityPost(post).toByteArray()), 1), 62285947);
        field(field(postRenderer, 10), 66744747);
        CLIENT_VERSION_FULL.set("15.33.35");
        check(!has(field(field(reader(communityPost(post).toByteArray()), 1), 62285947), 59),
                "unverified clients keep their existing post style");
        check(!has(field(field(reader(communityPost(post).toByteArray()), 1), 62285947), 24),
                "older clients do not receive the 2019 demo poll");
        modern = true;
        check(commentCountLabel("3,149 Comments").equals("3,149"), "full comment count");
        check(commentCountLabel("Comments 1.2K").equals("1.2K"), "short comment count");
        check(commentCountLabel("Comments").isEmpty(), "unknown comment count");
        InnertubeEndpoint.Comment c = new InnertubeEndpoint.Comment();
        InnertubeEndpoint.Comment other = new InnertubeEndpoint.Comment();
        other.id = "Ugz456";
        other.text = "Another comment";
        byte[] highlighted = highlightedCommentPage(c, "The video", c.videoId, false,
                java.util.Arrays.asList(other), 0, "next-page", true, false);
        check(string(field(field(field(field(reader(highlighted), 13), 50236216), 1), 1), 1)
                .equals("Comments"), "comments page title");
        ProtoReader commentTab = field(field(field(field(reader(highlighted), 9), 58173949), 1), 58174010);
        ProtoReader commentList = field(field(commentTab, 4), 49399797);
        ProtoReader contextSection = field(field(field(field(commentList, 1), 50195462), 1), 207007878);
        check(string(field(field(contextSection, 1), 1), 1)
                .equals("Comments on \\"The video\\""), "native video comment context");
        field(contextSection, 2);
        ProtoReader watchContext = field(field(contextSection, 3), 48687757);
        check(string(watchContext, 1).equals(c.videoId), "context opens video");
        check(string(watchContext, 5).equals("target:" + c.videoId + ":" + c.id),
                "context passes linked comment to video");
        ProtoReader highlightedSection = field(field(commentList, 1), 50195462);
        ProtoReader highlightedRow = field(field(highlightedSection, 1), 62285833);
        ProtoReader highlightedComment = field(field(highlightedRow, 1), 62285947);
        check(string(field(field(highlightedComment, 4), 1), 1).equals(c.text), "highlighted comment text");
        check(string(field(field(highlightedComment, 12), 1), 1).equals("Highlighted comment"),
                "native highlighted comment badge");
        ProtoReader regular = field(field(highlightedSection, 1), 62285833);
        ProtoReader regularComment = field(field(regular, 1), 62285947);
        check(string(field(field(regularComment, 4), 1), 1).equals(other.text), "additional comment");
        check(!has(regularComment, 12), "additional comment not highlighted");
        ProtoReader noGuidelines = field(field(field(field(field(field(reader(highlighted), 9),
                58173949), 1), 58174010), 4), 49399797);
        field(noGuidelines, 1);
        check(!has(field(field(noGuidelines, 1), 50195462), 5), "guidelines notice removed");
        check(string(field(field(commentList, 2), 52047593), 1).equals("next-page"), "continuation");
        byte[] highlightedReply = highlightedCommentPage(c, "", "", true, java.util.Collections.emptyList(), 0, "", true, false);
        ProtoReader replyList = field(field(field(field(field(reader(highlightedReply), 9), 58173949), 1), 58174010), 4);
        replyList = field(replyList, 49399797);
        ProtoReader replySection = field(field(replyList, 1), 50195462);
        ProtoReader replyComment = field(field(field(field(replySection, 1), 62285833), 1), 62285947);
        check(string(field(field(replyComment, 12), 1), 1).equals("Highlighted reply"), "native reply badge");
        c.id = "Ugz123.reply";
        ProtoReader watchComment = field(field(reader(watchCommentThread(c, 0, c.id).toByteArray()), 1), 62285947);
        check(string(field(field(watchComment, 12), 1), 1).equals("Highlighted reply"),
                "watch comments show native linked reply badge");
        watchComment = field(field(reader(watchCommentThread(c, 0, "another").toByteArray()), 1), 62285947);
        check(!has(watchComment, 12), "other watch comments remain unhighlighted");
        c.id = "Ugz123";
        byte[] nextPage = highlightedCommentPage(null, "", "", false,
                java.util.Arrays.asList(other), 0, "", false, false);
        ProtoReader nextList = field(field(reader(nextPage), 10), 49399797);
        ProtoReader nextSection = field(field(nextList, 1), 50195462);
        ProtoReader nextComment = field(field(field(field(nextSection, 1), 62285833), 1), 62285947);
        check(!has(nextComment, 12), "continuation comments not highlighted");
        byte[] failed = highlightedCommentPage(c, "", "", false, java.util.Collections.emptyList(),
                0, "retry", true, true);
        ProtoReader failedList = field(field(field(field(field(reader(failed), 9), 58173949), 1), 58174010), 4);
        failedList = field(failedList, 49399797);
        field(failedList, 1);
        ProtoReader errorSection = field(field(failedList, 1), 50195462);
        ProtoReader errorMessage = field(field(errorSection, 1), 58508690);
        check(string(field(field(errorMessage, 1), 1), 1).equals("Couldn't load the remaining comments."),
                "remaining comments failure is visible");
        check(string(field(field(failedList, 2), 52047593), 1).equals("retry"), "failed page can retry");
        byte[] missingTitle = highlightedCommentPage(c, "", c.videoId, false,
                java.util.Collections.emptyList(), 0, "", true, false);
        ProtoReader missingTitleList = field(field(field(field(field(reader(missingTitle), 9),
                58173949), 1), 58174010), 4);
        missingTitleList = field(missingTitleList, 49399797);
        ProtoReader fallbackContext = field(field(field(field(missingTitleList, 1), 50195462), 1), 207007878);
        check(string(field(field(fallbackContext, 1), 1), 1).equals("Comments on this video"),
                "video context remains visible when title is unavailable");
        byte[] raw = commentRenderer(c, 0).toByteArray();
        check(!has(reader(raw), 31), "regular comment keeps its background");
        ProtoReader layout = field(reader(raw), 59);
        check(layout.readTag() == 8 && layout.readInt32() == 5, "infoline above");
        check(string(field(field(reader(raw), 1), 1), 1).equals("Creator"), "author");
        check(string(field(field(reader(raw), 5), 1), 1).equals("1 month ago"), "date");
        ProtoReader item = field(field(field(reader(raw), 8), 66439850), 1);
        ProtoReader share = field(item, 66441108);
        String encoded = string(field(field(share, 3), 85383280), 2);
        ProtoReader panel = field(field(reader(java.util.Base64.getUrlDecoder().decode(encoded)), 2), 64907033);
        check(string(panel, 2).equals("https://www.youtube.com/watch?v=abcdefghijk&lc=Ugz123"), "share URL");
        ProtoReader buttons = field(field(reader(raw), 10), 66744747);
        like = field(field(buttons, 1), 79971800);
        field(field(like, 7), 49706687);
        like = field(field(field(reader(raw), 10), 66744747), 1);
        like = field(like, 79971800);
        check(string(field(field(like, 6), 1), 1).equals("766"), "signed-out like button count");
        like = field(field(field(field(reader(raw), 10), 66744747), 1), 79971800);
        field(field(like, 17), 49706687);
        ProtoReader reply = field(field(field(field(reader(raw), 10), 66744747), 2), 65153809);
        check(string(field(field(reply, 5), 1), 1).equals("13"), "signed-out reply count");
        reply = field(field(field(field(reader(raw), 10), 66744747), 2), 65153809);
        ProtoReader command = field(field(reply, 9), 141942083);
        String replyId = string(command, 1);
        ReplyPage page = ReplyPage.parse(replyId);
        check(page.videoId.equals("abcdefghijk") && page.commentId.equals("Ugz123")
                && page.replyToken.equals("youtube-replies"), "reply browse data");
        ProtoReader countButton = field(field(field(field(reader(commentThread(c, 0).toByteArray()), 2),
                65060753), 8), 65153809);
        check(string(field(field(countButton, 9), 141942083), 1).equals(replyId),
                "view replies opens the same panel as the message button");
        ProtoReader parent = field(field(reader(page.parent), 1), 62285947);
        check(string(parent, 9).equals("Ugz123"), "parent comment is included");
        parent = field(field(reader(page.parent), 1), 62285947);
        check(integer(parent, 31) == 2, "parent uses native highlighted background");
        check(!has(field(field(reader(page.parent), 1), 62285947), 30), "parent uses normal avatar size");
        parent = field(field(reader(page.parent), 1), 62285947);
        field(field(field(field(parent, 10), 66744747), 2), 65153809);
        InnertubeEndpoint.Comment child = new InnertubeEndpoint.Comment();
        child.id = "Ugz123.abc.def";
        byte[] response = repliesPage(page, java.util.Collections.singletonList(child), 0, "next", true);
        ProtoReader tab = field(field(field(field(reader(response), 9), 58173949), 1), 58174010);
        ProtoReader list = field(field(tab, 4), 49399797);
        ProtoReader section = field(field(list, 1), 50195462);
        check(string(field(field(field(field(section, 1), 62285833), 1), 62285947), 9)
                .equals("Ugz123"), "reply page contains parent");
        ProtoReader childRenderer = field(field(field(field(section, 1), 62285833), 1), 62285947);
        check(string(childRenderer, 9).equals(child.id), "reply included");
        section = field(field(field(field(field(field(reader(response), 9), 58173949), 1), 58174010), 4), 49399797);
        section = field(field(section, 1), 50195462);
        field(section, 1);
        childRenderer = field(field(field(field(section, 1), 62285833), 1), 62285947);
        item = field(field(field(childRenderer, 8), 66439850), 1);
        share = field(item, 66441108);
        encoded = string(field(field(share, 3), 85383280), 2);
        panel = field(field(reader(java.util.Base64.getUrlDecoder().decode(encoded)), 2), 64907033);
        check(string(panel, 2).equals("https://www.youtube.com/watch?v=abcdefghijk&lc=Ugz123.abc.def"),
                "reply menu shares the reply");
        section = field(field(field(field(field(field(reader(response), 9), 58173949), 1), 58174010), 4), 49399797);
        section = field(field(section, 1), 50195462);
        field(section, 1);
        childRenderer = field(field(field(field(section, 1), 62285833), 1), 62285947);
        ProtoReader childButtons = field(field(childRenderer, 10), 66744747);
        check(!has(childButtons, 2), "replies omit message button");
        response = repliesPage(page, java.util.Collections.singletonList(child), 0, "", true);
        ProtoReader signedOutParent = field(field(field(field(field(field(field(field(field(field(reader(response), 9), 58173949), 1), 58174010), 4), 49399797), 1), 50195462), 1), 62285833);
        check(bool(signedOutParent, 10), "signed-out parent hides its divider");
        signedOutParent = field(field(field(field(field(field(field(field(field(field(reader(response), 9), 58173949), 1), 58174010), 4), 49399797), 1), 50195462), 1), 62285833);
        check(!has(signedOutParent, 12), "signed-out parent has no composer");
        section = field(field(field(field(field(field(field(field(reader(response), 9), 58173949), 1), 58174010), 4), 49399797), 1), 50195462);
        field(section, 1);
        check(bool(field(field(section, 1), 62285833), 10), "reply thread hides its divider");
        YouTubeAuth.signed = true;
        response = repliesPage(page, java.util.Collections.singletonList(child), 0, "next", true);
        list = field(field(field(field(field(field(reader(response), 9), 58173949), 1), 58174010), 4), 49399797);
        section = field(field(list, 1), 50195462);
        ProtoReader parentThread = field(field(section, 1), 62285833);
        check(bool(parentThread, 10), "signed-in parent hides its divider");
        check(!has(section, 1), "parent section contains only the parent");
        section = field(field(list, 1), 50195462);
        ProtoReader composer = field(field(field(field(section, 5), 105977417), 2), 93764576);
        check(string(field(field(composer, 3), 1), 1).equals("https://example.com/account.jpg"),
                "native reply composer has account avatar");
        list = field(field(field(field(field(field(reader(response), 9), 58173949), 1), 58174010), 4), 49399797);
        field(list, 1);
        section = field(field(list, 1), 50195462);
        composer = field(field(field(field(section, 5), 105977417), 2), 93764576);
        check(string(field(field(composer, 4), 1), 1).equals("Add a public reply..."), "reply prompt");
        check(integer(composer, 12) == 2, "native reply-size composer avatar");
        check(string(field(field(field(field(composer, 1), 65153809), 7), 66712070), 1)
                .equals("reply-params"), "reply composer submits to native endpoint");
        check(string(field(field(field(field(section, 1), 62285833), 1), 62285947), 9)
                .equals(child.id), "replies follow the composer");
        field(field(list, 2), 52047593);
        response = repliesPage(page, java.util.Collections.emptyList(), 0, "", true);
        list = field(field(field(field(field(field(reader(response), 9), 58173949), 1), 58174010), 4), 49399797);
        field(list, 1);
        section = field(field(list, 1), 50195462);
        field(field(field(field(section, 5), 105977417), 2), 93764576);
        check(!has(section, 1) && !has(list, 2), "empty signed-in replies keep the composer without pagination");
        response = repliesPage(page, java.util.Collections.singletonList(child), 0, "", false);
        list = field(field(reader(response), 10), 49399797);
        section = field(field(list, 1), 50195462);
        check(!has(section, 5), "continuations do not repeat the composer");
        YouTubeAuth.signed = false;
        c.replyToken = "";
        countButton = field(field(field(field(reader(commentThread(c, 0).toByteArray()), 2),
                65060753), 8), 65153809);
        check(!has(countButton, 9), "missing token does not create an invalid reply endpoint");
        c.replyCount = "";
        ReplyPage emptyPage = ReplyPage.parse(string(field(reader(commentReplyEndpoint(c, 0)), 141942083), 1));
        check(emptyPage.replyToken.isEmpty(), "empty replies can open");
        response = repliesPage(emptyPage, java.util.Collections.emptyList(), 0, "", true);
        list = field(field(field(field(field(reader(response), 9), 58173949), 1), 58174010), 4);
        list = field(list, 49399797);
        check(!has(reader(response), 10), "empty replies use the first page response");
        check(!has(list, 2), "empty replies have no continuation");
        c.replyCount = "0";
        check(commentReplyEndpoint(c, 0) != null, "explicit zero replies can open");
        c.replyCount = "unknown";
        check(commentReplyEndpoint(c, 0) == null, "unknown nonempty counts require a token");
        c.replyCount = "13";
        c.replyToken = "youtube-replies";
        response = repliesPage(page, java.util.Collections.singletonList(child), 0, "", false);
        field(field(reader(response), 10), 49399797);
        field(field(field(field(buttons, 7), 79971800), 7), 49706687);
        check(string(field(field(reader(raw), 28), 1), 1).equals("766"), "signed-out likes");
        c.pinnedText = "Pinned by Creator";
        c.creatorHearted = true;
        c.authorIsCreator = true;
        raw = commentRenderer(c, 0).toByteArray();
        check(string(field(field(field(field(reader(raw), 33), 126313810), 2), 1), 1)
                .equals("Pinned by Creator"), "pinned label");
        ProtoReader authorBadge = field(field(reader(raw), 39), 127214311);
        field(field(authorBadge, 2), 118483990);
        c.authorVerified = true;
        raw = commentRenderer(c, 0).toByteArray();
        authorBadge = field(field(reader(raw), 39), 127214311);
        check(integer(field(authorBadge, 1), 1) == 357, "native verified check icon");
        field(field(authorBadge, 2), 118483990);
        c.authorIsCreator = false;
        raw = commentRenderer(c, 0).toByteArray();
        authorBadge = field(field(reader(raw), 39), 127214311);
        check(integer(field(authorBadge, 1), 1) == 357, "verified non-creator icon");
        check(!has(authorBadge, 2), "verified non-creator has no creator background");
        c.authorVerified = false;
        raw = commentRenderer(c, 0).toByteArray();
        check(!has(reader(raw), 39), "unverified non-creator has no author badge");
        c.authorIsCreator = true;
        raw = commentRenderer(c, 0).toByteArray();
        ProtoReader heart = field(field(field(field(reader(raw), 10), 66744747), 15), 128905810);
        check(string(field(field(heart, 1), 1), 1).equals("https://example.com/creator.jpg"), "heart avatar");
        heart = field(field(field(field(reader(raw), 10), 66744747), 15), 128905810);
        check(string(heart, 4).equals("Creator hearted this"), "heart tooltip");
        heart = field(field(field(field(reader(raw), 10), 66744747), 15), 128905810);
        check(bool(heart, 5), "heart state");
        heart = field(field(field(field(reader(raw), 10), 66744747), 15), 128905810);
        ProtoReader color = field(field(heart, 3), 118483990);
        check(color.readTag() == 16 && color.readInt32() == 0xffff0000, "red creator heart");
        check(!has(reader(raw), 50), "heart is not hidden when signed out");
        YouTubeAuth.signed = true;
        c.likeAction = "like";
        c.dislikeAction = "dislike";
        raw = commentRenderer(c, 0).toByteArray();
        check(!has(reader(raw), 50), "heart is not hidden when signed in");
        like = field(field(field(field(reader(raw), 10), 66744747), 1), 79971800);
        check(string(field(field(like, 7), 65929205), 1).equals("like"), "signed-in action");
        field(field(field(field(field(field(reader(raw), 10), 66744747), 2), 65153809), 9), 141942083);
        field(field(field(field(reader(raw), 10), 66744747), 15), 128905810);
        child.likeAction = "like";
        child.dislikeAction = "dislike";
        raw = commentRenderer(child, 0, null, false, false).toByteArray();
        check(integer(reader(raw), 30) == 2, "replies use the native small avatar");
        check(!has(reader(raw), 50), "unhearted replies do not hide the heart");
        childButtons = field(field(reader(raw), 10), 66744747);
        check(!has(childButtons, 2), "signed-in replies omit message button");
        field(field(field(field(reader(raw), 10), 66744747), 1), 79971800);
        child.likeAction = "";
        child.creatorHearted = true;
        raw = commentRenderer(child, 0, null, false, false).toByteArray();
        field(field(field(field(reader(raw), 10), 66744747), 1), 79971800);
        field(field(field(field(reader(raw), 10), 66744747), 15), 128905810);
        c.likeAction = "";
        raw = commentRenderer(c, 0).toByteArray();
        field(field(field(field(field(field(reader(raw), 10), 66744747), 2), 65153809), 9), 141942083);
        field(field(field(field(reader(raw), 10), 66744747), 15), 128905810);
        raw = commentRenderer(c, 0, null, true, true).toByteArray();
        field(field(field(field(reader(raw), 10), 66744747), 2), 65153809);
        c.likeAction = "like";
        modern = false;
        raw = commentRenderer(c, 0).toByteArray();
        ProtoReader r = reader(raw);
        while (r.hasMore()) {
            int tag = r.readTag();
            check((tag >>> 3) != 59 && (tag >>> 3) != 8 && (tag >>> 3) != 33
                    && (tag >>> 3) != 39 && (tag >>> 3) != 50, "old client unchanged");
            r.skip(tag);
        }
    }
}
"""

with tempfile.TemporaryDirectory() as tmp:
    directory = Path(tmp)
    syntax = directory / "CheckJavaSyntax.java"
    syntax.write_text("""import javax.tools.*;
import com.sun.source.util.JavacTask;
import java.util.Arrays;
public class CheckJavaSyntax {
    public static void main(String[] args) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, null, null)) {
            JavacTask task = (JavacTask) compiler.getTask(null, files, diagnostics,
                    Arrays.asList("-source", "8", "-proc:none"), null,
                    files.getJavaFileObjects(args));
            task.parse();
            for (Diagnostic<?> diagnostic : diagnostics.getDiagnostics()) {
                if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
                    System.err.println(diagnostic);
                    System.exit(1);
                }
            }
        }
    }
}
""")
    subprocess.run(["javac", "-d", str(directory), str(syntax)], check=True)
    proxy = root / "app/src/main/java/com/viitube/proxy"
    subprocess.run(["java", "-cp", str(directory), "CheckJavaSyntax",
                    *(str(proxy / name) for name in (
                        "ChannelEndpoint.java", "InnertubeEndpoint.java",
                        "YoutubeiEndpoint.java", "YoutubeiResponses.java"))], check=True)
    test = directory / "Comments2019Check.java"
    test.write_text(java)
    base64 = directory / "Base64.java"
    base64.write_text("""package android.util;
public class Base64 {
    public static final int URL_SAFE = 8, NO_WRAP = 2;
    public static String encodeToString(byte[] data, int flags) {
        return java.util.Base64.getUrlEncoder().encodeToString(data);
    }
    public static byte[] decode(String value, int flags) {
        return java.util.Base64.getUrlDecoder().decode(value);
    }
}
""")
    reply_page = directory / "ReplyPage.java"
    reply_page.write_text((proxy / "ReplyPage.java").read_text().replace(
        "package com.viitube.proxy;", "").replace(
        "InnertubeEndpoint.isValidVideoId", "Comments2019Check.InnertubeEndpoint.isValidVideoId"))
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto.glob("*.java")),
                    str(test), str(base64), str(reply_page)], check=True)
    subprocess.run(["java", "-cp", str(directory), "Comments2019Check"], check=True)
print("2019 comment checks passed")
