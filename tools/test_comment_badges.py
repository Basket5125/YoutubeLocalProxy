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
    "    private static String commandAction(",
    "    private static JSONObject findLabel(",
    "    private static Comment parseComment(",
    "    private static void collectCommentEntities(",
    "    private static void walkCommentEntities(",
    "    private static boolean containsComment(",
    "    private static String thumbnailUrl(",
    "        private static void collectObjects(",
    "    private static String runs(",
    "    private static String thumbnail(",
    "    private static String findFirst(",
)) + """
    static JSONObject entity(String id, String state, boolean creator) throws Exception {
        JSONObject properties = new JSONObject().put("commentId", id)
                .put("content", new JSONObject().put("content", "message"))
                .put("toolbarStateKey", state);
        JSONObject author = new JSONObject().put("displayName", id).put("isCreator", creator);
        JSONObject toolbar = new JSONObject().put("creatorThumbnailUrl", "https://example.com/creator.jpg")
                .put("heartActiveTooltip", "Creator hearted this");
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
        JSONArray mutations = new JSONArray()
                .put(entity("second", "s2", false))
                .put(state("s1", "TOOLBAR_HEART_STATE_HEARTED"))
                .put(entity("first", "s1", true))
                .put(state("s2", "TOOLBAR_HEART_STATE_UNHEARTED"))
                .put(entity("third", "s1", false));
        JSONObject response = new JSONObject()
                .put("items", new JSONArray().put(view("first", "s1", "Pinned by Creator"))
                        .put(view("second", "s2", null)))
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
        check(first.pinnedText.equals("Pinned by Creator") && first.creatorHearted && first.authorIsCreator,
                "view and state must be joined by comment id and state key");
        check(first.creatorThumbnail.equals("https://example.com/creator.jpg")
                && first.heartTooltip.equals("Creator hearted this"), "creator heart metadata");
        check(third.creatorHearted, "entity state key works when no view model is present");
        JSONObject classic = new JSONObject().put("commentId", "old").put("authorIsChannelOwner", true)
                .put("pinnedCommentBadge", new JSONObject().put("pinnedCommentBadgeRenderer",
                        new JSONObject().put("label", new JSONObject().put("simpleText", "Pinned"))))
                .put("actionButtons", new JSONObject().put("commentActionButtonsRenderer",
                        new JSONObject().put("creatorHeart", new JSONObject().put("creatorHeartRenderer",
                                new JSONObject().put("isHearted", true)))));
        Comment legacy = parseComment(classic);
        check(legacy.pinnedText.equals("Pinned") && legacy.creatorHearted && legacy.authorIsCreator,
                "classic renderer badge parsing");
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
