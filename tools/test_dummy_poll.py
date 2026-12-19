#!/usr/bin/env python3
"""Check native demo poll serialization and local-only action routing."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
src = root / "app/src/main/java/com/viitube/proxy"
proto = src / "proto"
channel = (src / "ChannelEndpoint.java").read_text()
actions = (src / "AccountActions.java").read_text()


def extract(source, signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


java = """
package com.viitube.proxy;
import com.viitube.proxy.proto.*;
import java.util.*;
class DummyPollCheck {
    static final String TAG = "test";
    static final byte[] DONE = {1};
    static boolean forwarded;
    static class Config {}
    static class InnertubeEndpoint {
        static class Video { String id = ""; }
        static Video parseVideo(JSONObject input, boolean defaultViewCount) {
            if (defaultViewCount) throw new AssertionError("post view count must not be fabricated");
            Video video = new Video();
            video.id = input.optString("videoId", "");
            return video;
        }
        static boolean isValidVideoId(String id) { return id.matches("[A-Za-z0-9_-]{11}"); }
    }
    static class JSONObject {
        Map<String, Object> values = new HashMap<String, Object>();
        JSONObject put(String name, Object value) { values.put(name, value); return this; }
        JSONObject optJSONObject(String name) { return (JSONObject) values.get(name); }
        JSONArray optJSONArray(String name) { return (JSONArray) values.get(name); }
        String optString(String name, String fallback) {
            Object value = values.get(name); return value instanceof String ? (String) value : fallback;
        }
        int optInt(String name, int fallback) {
            Object value = values.get(name); return value instanceof Number ? ((Number) value).intValue() : fallback;
        }
        double optDouble(String name, double fallback) {
            Object value = values.get(name);
            return value instanceof Number ? ((Number) value).doubleValue() : fallback;
        }
    }
    static class JSONArray {
        List<JSONObject> values = new ArrayList<JSONObject>();
        JSONArray put(JSONObject value) { values.add(value); return this; }
        int length() { return values.size(); }
        JSONObject optJSONObject(int index) { return values.get(index); }
    }
    static String textOf(JSONObject value) { return value == null ? "" : (String) value.values.get("text"); }
    static JSONObject text(String value) { return new JSONObject().put("text", value); }
    static byte[] addToPlaylist(byte[] body, Config config) { return DONE; }
    static byte[] createPlaylist(byte[] body, Config config) { return DONE; }
    static void editPlaylist(byte[] body, Config config) {}
    static boolean handle(String path, byte[] body, Config config) { return false; }
    static void performCommentAction(byte[] body, Config config) { forwarded = true; }
    static List<String> topLevelStrings(byte[] body, int field) {
        return Arrays.asList(new String(body).split(","));
    }
""" + extract(channel, "    private static DummyPoll parseDemoPoll(") + "\n" + \
    extract(channel, "    private static double pollRatio(") + "\n" + \
    extract(channel, "    private static InnertubeEndpoint.Video postVideo(") + "\n" + \
    extract(channel, "    private static JSONObject thumbnailAbout(") + "\n" + \
    extract(actions, "    static byte[] answer(String path,") + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static ProtoReader read(byte[] b) { return new ProtoReader(b, 0, b.length); }
    static ProtoReader field(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return r.readMessage();
            r.skip(tag);
        }
        throw new AssertionError("missing field " + number);
    }
    static long integer(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return r.readInt64();
            r.skip(tag);
        }
        throw new AssertionError("missing integer " + number);
    }
    static String string(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return r.readString();
            r.skip(tag);
        }
        throw new AssertionError("missing string " + number);
    }
    static double ratio(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return Double.longBitsToDouble(r.readFixed64());
            r.skip(tag);
        }
        throw new AssertionError("missing ratio " + number);
    }
    static String textValue(ProtoReader r, int number) throws Exception {
        return string(field(field(r, number), 1), 1);
    }
    static boolean[] click(byte[] poll, boolean[] selected, int index) throws Exception {
        ProtoReader options = read(poll);
        ProtoReader option = null;
        for (int i = 0; i <= index; i++) option = field(options, 2);
        ProtoReader endpoint = field(field(option, selected[index] ? 10 : 9), 65929205);
        ProtoReader update = field(field(endpoint, 2), 139609360);
        int status = (int) integer(update, 1);
        options = read(poll);
        for (int i = 0; i <= index; i++) option = field(options, 2);
        endpoint = field(field(option, selected[index] ? 10 : 9), 65929205);
        update = field(field(endpoint, 2), 139609360);
        int target = (int) integer(update, 3);
        boolean[] result = new boolean[selected.length];
        if (target != -1 && !(target == 0 && status == 10)) result[target] = true;
        return result;
    }
    public static void main(String[] args) throws Exception {
        JSONObject video = new JSONObject().put("videoId", "abcdefghijk");
        check(postVideo(new JSONObject().put("videoRenderer", video)).id.equals("abcdefghijk"),
                "video attachment parsed");
        check(postVideo(new JSONObject().put("compactVideoRenderer", video)).id.equals("abcdefghijk"),
                "compact video attachment parsed");
        check(postVideo(new JSONObject().put("videoRenderer", new JSONObject())) == null,
                "invalid video attachment rejected");
        check(postVideo(null) == null, "missing video attachment");
        JSONObject portrait = new JSONObject().put("url", "portrait").put("width", 480).put("height", 720);
        JSONObject large = new JSONObject().put("url", "large").put("width", 1440).put("height", 2160);
        JSONObject images = new JSONObject().put("thumbnails", new JSONArray()
                .put(new JSONObject().put("width", 480).put("height", 480)).put(portrait).put(large));
        check(thumbnailAbout(images, 480) == portrait, "select valid portrait preview");
        check(thumbnailAbout(images, 1440) == large, "select full resolution");
        check(thumbnailAbout(new JSONObject(), 480) == null, "missing thumbnails");
        JSONObject first = new JSONObject().put("text", text("Yes"))
                .put("voteRatioIfSelected", 0.71).put("voteRatioIfNotSelected", 0.69);
        JSONObject second = new JSONObject().put("text", text("No"))
                .put("votePercentageIfSelected", text("31%"))
                .put("votePercentageIfNotSelected", text("29%"));
        JSONObject input = new JSONObject().put("choices", new JSONArray().put(first).put(second))
                .put("totalVotes", text("667K votes"));
        DummyPoll poll = parseDemoPoll(input);
        check(poll != null && poll.choices.size() == 2, "poll choices parsed");
        byte[] raw = poll.renderer();
        ProtoReader choice = field(read(raw), 2);
        check(textValue(choice, 1).equals("Yes"), "native choice text");
        choice = field(read(raw), 2);
        check(Math.abs(ratio(choice, 11) - .71) < 0.00001, "selected ratio");
        choice = field(read(raw), 2);
        check(textValue(choice, 12).equals("71%"), "selected percentage");
        choice = field(read(raw), 2);
        ProtoReader endpoint = field(field(choice, 9), 65929205);
        check(string(endpoint, 1).equals(DummyPoll.ACTION), "dummy action token");
        choice = field(read(raw), 2);
        boolean[] state = click(raw, new boolean[2], 0);
        check(state[0] && !state[1], "first choice selects");
        state = click(raw, state, 0);
        check(!state[0] && !state[1], "first choice deselects");
        state = click(raw, state, 1);
        check(!state[0] && state[1], "second choice selects");
        state = click(raw, state, 0);
        check(state[0] && !state[1], "choosing another option switches selection");
        state = click(raw, state, 1);
        state = click(raw, state, 1);
        check(!state[0] && !state[1], "second choice deselects");
        ProtoReader options = read(raw);
        field(options, 2);
        choice = field(options, 2);
        check(Math.abs(ratio(choice, 11) - .31) < 0.00001, "percentage text is parsed");
        check(integer(read(poll.renderer()), 10) > integer(read(raw), 10), "fresh poll version");
        poll.choices.get(1).selected = Double.NaN;
        check(Math.abs(ratio(field(read(poll.renderer()), 2), 11) - .5) < 0.00001,
                "incomplete ratios use consistent placeholders");
        check(parseDemoPoll(new JSONObject().put("choices", new JSONArray().put(first))) == null,
                "incomplete poll rejected");
        check(parseDemoPoll(new JSONObject().put("choices", new JSONArray().put(first)
                .put(new JSONObject()))) == null, "image-only choices not silently dropped");
        forwarded = false;
        answer("comment/perform_comment_action", DummyPoll.ACTION.getBytes(), new Config());
        check(!forwarded, "dummy vote never forwarded");
        answer("comment/perform_comment_action", (DummyPoll.ACTION + ",real").getBytes(), new Config());
        check(!forwarded, "mixed actions never forwarded");
        answer("comment/perform_comment_action", "real".getBytes(), new Config());
        check(forwarded, "real comment actions still forwarded");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "DummyPollCheck.java"
    test.write_text(java)
    log = directory / "Log.java"
    log.write_text("package android.util; public class Log { "
                   "public static int w(String tag, String message) { return 0; } }")
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto.glob("*.java")),
                    str(src / "DummyPoll.java"), str(log), str(test)], check=True)
    subprocess.run(["java", "-cp", str(directory), "com.viitube.proxy.DummyPollCheck"], check=True)
print("Dummy poll checks passed")
