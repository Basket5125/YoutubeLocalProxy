#!/usr/bin/env python3
"""Exercise comment entity normalization and badge parsing without Gradle."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = (root / "app/src/main/java/com/viitube/proxy/InnertubeEndpoint.java").read_text()


def extract(signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


java = """
import java.util.*;
class CommentBadgeCheck {
    static final Map<String, String[]> COMMENT_CREATORS = new HashMap<>();
    static class YouTubeAuth {
        static boolean signed;
        static boolean signedIn() { return signed; }
    }
    static class JSONException extends Exception {}
    static class JSONObject {
        Map<String, Object> values = new LinkedHashMap<>();
        JSONObject put(String key, Object value) throws JSONException { values.put(key, value); return this; }
        Object opt(String key) { return values.get(key); }
        boolean has(String key) { return values.containsKey(key); }
        String optString(String key, String fallback) {
            Object value = opt(key); return value == null ? fallback : value.toString();
        }
        boolean optBoolean(String key, boolean fallback) {
            Object value = opt(key); return value instanceof Boolean ? (Boolean)value : fallback;
        }
        JSONObject optJSONObject(String key) {
            Object value = opt(key); return value instanceof JSONObject ? (JSONObject)value : null;
        }
        JSONArray optJSONArray(String key) {
            Object value = opt(key); return value instanceof JSONArray ? (JSONArray)value : null;
        }
        Iterator<String> keys() { return values.keySet().iterator(); }
    }
    static class JSONArray {
        List<Object> values = new ArrayList<>();
        JSONArray put(Object value) { values.add(value); return this; }
        int length() { return values.size(); }
        Object opt(int i) { return i < values.size() ? values.get(i) : null; }
        JSONObject optJSONObject(int i) {
            Object value = opt(i); return value instanceof JSONObject ? (JSONObject)value : null;
        }
    }
    static String absoluteUrl(String url) { return url; }
    static String toAtomDate(String date) { return date; }
""" + "\n".join(extract(s) for s in (
    "    static final class Comment {",
    "    private static void attachToolbars(",
    "    private static void mergeCreatorHearts(",
    "    private static String replyCacheKey(",
    "    private static String replyContinuation(",
    "    private static String commandAction(",
    "    private static JSONObject findLabel(",
    "    private static boolean verifiedAuthorBadge(",
    "    private static Comment parseComment(",
    "    private static void collectCommentEntities(",
    "    private static void walkCommentEntities(",
    "    private static boolean containsComment(",
    "    private static String thumbnailUrl(",
    "        private static void collectObjects(",
    "    private static String runs(",
    "    private static String thumbnail(",
    "    private static String findFirst(",
    "    private static String commentCountLabel(",
    "    private static boolean disabledCommentsResponse(",
    "    static String pinnedHandle(",
    "    static String replacePinnedHandle(",
    "    static void completeCommentCreatorAvatars(",
)) + """
    static JSONObject entity(String id, String state, boolean creator) throws Exception {
        JSONObject properties = new JSONObject().put("commentId", id)
                .put("content", new JSONObject().put("content", "message"))
                .put("toolbarStateKey", state);
        JSONObject author = new JSONObject().put("displayName", id).put("isCreator", creator);
        JSONObject toolbar = new JSONObject().put("creatorThumbnailUrl", "https://example.com/creator.jpg")
                .put("heartActiveTooltip", "Creator hearted this").put("likeCountA11y", "766 likes");
        return new JSONObject().put("payload", new JSONObject().put("commentEntityPayload",
                new JSONObject().put("properties", properties).put("author", author).put("toolbar", toolbar)));
    }
    static JSONObject state(String key, String state) throws Exception {
        return new JSONObject().put("entityKey", key).put("payload",
                new JSONObject().put("engagementToolbarStateEntityPayload",
                        new JSONObject().put("heartState", state)));
    }
    static JSONObject view(String id, String key, String pin) throws Exception {
        JSONObject model = new JSONObject().put("commentId", id).put("toolbarStateKey", key);
        if (pin != null) model.put("pinnedText", pin);
        return new JSONObject().put("commentViewModel", new JSONObject().put("commentViewModel", model));
    }
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        JSONObject direct = new JSONObject().put("viewReplies",
                new JSONObject().put("buttonRenderer", new JSONObject().put("command",
                        new JSONObject().put("continuationCommand",
                                new JSONObject().put("token", "direct-token")))));
        check(replyContinuation(direct).equals("direct-token"), "view replies token");
        JSONObject item = new JSONObject().put("continuationItemRenderer",
                new JSONObject().put("continuationEndpoint", new JSONObject().put("continuationCommand",
                        new JSONObject().put("token", "next-token"))));
        check(replyContinuation(item).equals("next-token"), "reply continuation item token");
        check(replyContinuation(new JSONObject()).isEmpty(), "missing reply token");
        JSONObject verifiedEntity = entity("first", "s1", true);
        verifiedEntity.optJSONObject("payload").optJSONObject("commentEntityPayload")
                .optJSONObject("author").put("isVerified", true);
        JSONArray mutations = new JSONArray()
                .put(entity("second", "s2", false))
                .put(state("s1", "TOOLBAR_HEART_STATE_HEARTED"))
                .put(verifiedEntity)
                .put(state("s2", "TOOLBAR_HEART_STATE_UNHEARTED"))
                .put(entity("third", "s1", false));
        JSONObject response = new JSONObject()
                .put("items", new JSONArray().put(view("first", "s1", "Pinned by Creator"))
                        .put(new JSONObject().put("commentThreadRenderer", new JSONObject()
                                .put("commentViewModel", view("second", "s2", null).optJSONObject("commentViewModel"))
                                .put("replies", new JSONObject().put("commentRepliesRenderer",
                                        new JSONObject().put("viewReplies", new JSONObject()
                                                .put("buttonRenderer", new JSONObject().put("text",
                                                        new JSONObject().put("simpleText", "View 13 replies")))))))))
                .put("frameworkUpdates", new JSONObject().put("entityBatchUpdate",
                        new JSONObject().put("mutations", mutations)));
        List<JSONObject> threads = new ArrayList<>();
        collectCommentEntities(response, threads, 20);
        attachToolbars(response, threads);
        Comment second = parseComment(threads.get(0));
        Comment first = parseComment(threads.get(1)).copy();
        Comment third = parseComment(threads.get(2));
        check(second.pinnedText.isEmpty() && !second.creatorHearted && !second.authorIsCreator,
                "unhearted comment must not inherit another badge");
        check(second.likeCount.equals("766") && second.replyCount.equals("13"), "count fallbacks");
        check(first.pinnedText.equals("Pinned by Creator") && first.creatorHearted && first.authorIsCreator,
                "view and state must be joined by comment id and state key");
        check(first.authorVerified && !second.authorVerified,
                "entity normalization and copying preserve author verification");
        check(first.creatorThumbnail.equals("https://example.com/creator.jpg")
                && first.heartTooltip.equals("Creator hearted this"), "creator heart metadata");
        check(third.creatorHearted, "entity state key works when no view model is present");
        Comment signed = new Comment();
        signed.id = "first";
        signed.likeAction = "keep-action";
        Comment anonymous = new Comment();
        anonymous.id = "first";
        anonymous.creatorHearted = true;
        anonymous.creatorThumbnail = "anonymous-avatar";
        anonymous.heartTooltip = "hearted";
        Comment unrelated = new Comment();
        unrelated.id = "other";
        mergeCreatorHearts(Arrays.asList(signed, unrelated), Arrays.asList(anonymous));
        check(signed.creatorHearted && signed.creatorThumbnail.equals("anonymous-avatar")
                && signed.heartTooltip.equals("hearted") && signed.likeAction.equals("keep-action"),
                "anonymous heart merged without losing signed-in actions");
        check(!unrelated.creatorHearted, "hearts matched only by comment id");
        YouTubeAuth.signed = false;
        String anonymousKey = replyCacheKey("first");
        YouTubeAuth.signed = true;
        check(!anonymousKey.equals(replyCacheKey("first")), "reply caches separate authentication states");
        JSONObject keyedState = new JSONObject().put("payload", new JSONObject().put(
                "engagementToolbarStateEntityPayload", new JSONObject().put("key", "real-state")
                        .put("heartState", "TOOLBAR_HEART_STATE_HEARTED")));
        JSONObject alternateKeys = new JSONObject().put("items", new JSONArray()
                .put(view("keyed", "missing-state", null)))
                .put("frameworkUpdates", new JSONObject().put("entityBatchUpdate",
                        new JSONObject().put("mutations", new JSONArray()
                                .put(entity("keyed", "real-state", false)).put(keyedState))));
        List<JSONObject> keyedThreads = new ArrayList<>();
        collectCommentEntities(alternateKeys, keyedThreads, 20);
        attachToolbars(alternateKeys, keyedThreads);
        check(parseComment(keyedThreads.get(0)).creatorHearted,
                "heart state uses the payload key and falls back to the entity state key");
        check(replacePinnedHandle("Pinned by @creator.name", "Creator Name")
                .equals("Pinned by Creator Name"), "pinned creator name");
        check(replacePinnedHandle("@name により固定", "Channel").equals("Channel により固定"),
                "localized pinned label");
        check(replacePinnedHandle("Pinned by @name.", "Channel").equals("Pinned by Channel."),
                "pinned label punctuation");
        check(replacePinnedHandle("Pinned by @name", "@name").equals("Pinned by @name"),
                "do not replace handle with another handle");
        first.pinnedText = "Pinned by @creator";
        first.creatorThumbnail = "";
        COMMENT_CREATORS.put("video", new String[]{"creator-avatar", "Creator Name"});
        completeCommentCreatorAvatars("video", Arrays.asList(first));
        check(first.pinnedText.equals("Pinned by Creator Name")
                && first.creatorThumbnail.equals("creator-avatar"), "watch creator details");
        JSONObject pinOnly = new JSONObject().put("items", new JSONArray()
                .put(view("pinned", "", "Pinned by @creator")))
                .put("frameworkUpdates", new JSONObject().put("entityBatchUpdate",
                        new JSONObject().put("mutations", new JSONArray().put(entity("pinned", "", false)))));
        List<JSONObject> pinThreads = new ArrayList<>();
        collectCommentEntities(pinOnly, pinThreads, 20);
        attachToolbars(pinOnly, pinThreads);
        check(parseComment(pinThreads.get(0)).pinnedText.equals("Pinned by @creator"),
                "pin retained without keyed toolbar entities");
        JSONObject classic = new JSONObject().put("commentId", "old").put("authorIsChannelOwner", true)
                .put("pinnedCommentBadge", new JSONObject().put("pinnedCommentBadgeRenderer",
                        new JSONObject().put("label", new JSONObject().put("simpleText", "Pinned"))))
                .put("actionButtons", new JSONObject().put("commentActionButtonsRenderer",
                        new JSONObject().put("creatorHeart", new JSONObject().put("creatorHeartRenderer",
                                new JSONObject().put("isHearted", true)))));
        Comment legacy = parseComment(classic);
        check(legacy.pinnedText.equals("Pinned") && legacy.creatorHearted && legacy.authorIsCreator,
                "classic renderer badge parsing");
        JSONObject verified = new JSONObject().put("commentId", "verified")
                .put("author", new JSONObject().put("displayName", "Verified").put("isVerified", true));
        check(parseComment(verified).copy().authorVerified, "verified entity survives comment copying");
        JSONObject classicVerified = new JSONObject().put("commentId", "classic")
                .put("authorCommentBadge", new JSONObject().put("authorCommentBadgeRenderer",
                        new JSONObject().put("icon", new JSONObject().put("iconType", "CHECK_CIRCLE_THICK"))));
        check(parseComment(classicVerified).authorVerified, "classic verified icon");
        JSONObject artist = new JSONObject().put("commentId", "artist")
                .put("authorBadges", new JSONArray().put(new JSONObject().put("metadataBadgeRenderer",
                        new JSONObject().put("style", "BADGE_STYLE_TYPE_VERIFIED_ARTIST"))));
        check(parseComment(artist).authorVerified, "verified artist badge");
        JSONObject member = new JSONObject().put("commentId", "member")
                .put("authorCommentBadge", new JSONObject().put("authorCommentBadgeRenderer",
                        new JSONObject().put("icon", new JSONObject().put("iconType", "MEMBERSHIP"))));
        check(!parseComment(member).authorVerified && !parseComment(classic).authorVerified,
                "non-verified authors do not receive a checkmark");
        JSONObject disabledMessage = new JSONObject().put("messageRenderer", new JSONObject()
                .put("text", new JSONObject().put("runs", new JSONArray()
                        .put(new JSONObject().put("text", "Comments are turned off. "))
                        .put(new JSONObject().put("text", "Learn more")))));
        JSONObject disabled = new JSONObject().put("onResponseReceivedEndpoints", new JSONArray()
                .put(new JSONObject().put("reloadContinuationItemsCommand", new JSONObject()
                        .put("continuationItems", new JSONArray().put(disabledMessage)))));
        check(disabledCommentsResponse(disabled), "disabled comments message in continuation");
        JSONObject withoutPeriod = new JSONObject().put("messageRenderer", new JSONObject()
                .put("text", new JSONObject().put("simpleText", "Comments are turned off")));
        check(disabledCommentsResponse(withoutPeriod), "disabled message without punctuation");
        JSONObject otherMessage = new JSONObject().put("messageRenderer", new JSONObject()
                .put("text", new JSONObject().put("simpleText", "Unable to load comments.")));
        check(!disabledCommentsResponse(otherMessage), "load failures are not disabled");
        check(!disabledCommentsResponse(new JSONObject()), "empty response is not disabled");
        JSONObject ordinaryComment = new JSONObject().put("commentRenderer", new JSONObject()
                .put("contentText", new JSONObject().put("simpleText", "Comments are turned off.")));
        check(!disabledCommentsResponse(ordinaryComment), "comment text is not a disabled message");
    }
}
"""

with tempfile.TemporaryDirectory() as tmp:
    directory = Path(tmp)
    test = directory / "CommentBadgeCheck.java"
    test.write_text(java)
    log = directory / "Log.java"
    log.write_text("""package android.util;
public class Log { public static int w(String tag, String message, Throwable error) { return 0; } }
""")
    subprocess.run(["javac", "-d", str(directory), str(test), str(log)], check=True)
    subprocess.run(["java", "-cp", str(directory), "CommentBadgeCheck"], check=True)
print("Comment API badge checks passed")
