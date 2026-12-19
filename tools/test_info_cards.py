#!/usr/bin/env python3
"""Check native dummy video cards and their timed teaser without Gradle."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
src = root / "app/src/main/java/com/viitube/proxy"
proto = src / "proto"

object_stub = """
package org.json;
import java.util.*;
public class JSONObject {
    final Map<String, Object> values = new HashMap<String, Object>();
    public JSONObject put(String name, Object value) { values.put(name, value); return this; }
    public JSONObject optJSONObject(String name) {
        Object v = values.get(name); return v instanceof JSONObject ? (JSONObject) v : null;
    }
    public JSONArray optJSONArray(String name) {
        Object v = values.get(name); return v instanceof JSONArray ? (JSONArray) v : null;
    }
    public String optString(String name, String fallback) {
        Object v = values.get(name); return v == null ? fallback : v.toString();
    }
    public long optLong(String name, long fallback) {
        try { return Long.parseLong(optString(name, "")); }
        catch (NumberFormatException e) { return fallback; }
    }
    public int optInt(String name, int fallback) { return (int) optLong(name, fallback); }
}
"""
array_stub = """
package org.json;
import java.util.*;
public class JSONArray {
    final List<Object> values = new ArrayList<Object>();
    public JSONArray put(Object value) { values.add(value); return this; }
    public int length() { return values.size(); }
    public JSONObject optJSONObject(int index) {
        Object v = values.get(index); return v instanceof JSONObject ? (JSONObject) v : null;
    }
}
"""
test = """
package com.viitube.proxy;
import org.json.*;
import com.viitube.proxy.proto.*;
class InfoCardsCheck {
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static ProtoReader field(ProtoReader reader, int number) throws Exception {
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if ((tag >>> 3) == number) return reader.readMessage();
            reader.skip(tag);
        }
        throw new AssertionError("missing field " + number);
    }
    static JSONObject txt(String value) { return new JSONObject().put("simpleText", value); }
    static JSONObject player(JSONArray cards) {
        return new JSONObject().put("cards", new JSONObject().put("cardCollectionRenderer",
                new JSONObject().put("cards", cards).put("headerText", txt("Cards"))));
    }
    static JSONObject entry(JSONObject content, JSONObject cue) {
        return new JSONObject().put("cardRenderer", new JSONObject()
                .put("content", content)
                .put("teaser", new JSONObject().put("simpleCardTeaserRenderer",
                        new JSONObject().put("message", txt("Suggested"))))
                .put("cueRanges", new JSONArray().put(cue)));
    }
    static JSONObject cue(String start, String duration, String icon) {
        return new JSONObject().put("startCardActiveMs", start)
                .put("teaserDurationMs", duration).put("iconAfterTeaserMs", icon);
    }
    public static void main(String[] args) throws Exception {
        check(InfoCards.fromPlayer(new JSONObject()) == null, "no cards");
        JSONObject video = new JSONObject()
                .put("videoTitle", new JSONObject().put("runs", new JSONArray()
                        .put(new JSONObject().put("text", "Video "))
                        .put(new JSONObject().put("text", "title"))))
                .put("channelName", txt("Channel"))
                .put("videoThumbnail", new JSONObject().put("thumbnails",
                        new JSONArray().put(new JSONObject().put("url", "https://example.test/image")
                                .put("width", 320).put("height", 180))));
        JSONObject content = new JSONObject().put("videoInfoCardContentRenderer", video);
        JSONArray entries = new JSONArray()
                .put(entry(new JSONObject().put("otherRenderer", new JSONObject()), cue("1", "2", "3")))
                .put(entry(content, cue("30000", "7000", "5000")));
        AndroidPlayerProto.Root.InfoCards result = InfoCards.fromPlayer(player(entries));
        check(result != null && result.getCollection().getCardCount() == 1, "only valid video card");
        AndroidPlayerProto.Root root = new AndroidPlayerProto.Root().setCards(result);
        ProtoReader wire = new ProtoReader(root.toByteArray(), 0, root.toByteArray().length);
        wire = field(field(field(field(wire, 20), 61737181), 1), 62127609);
        check(field(field(wire, 2), 71247332).hasMore(), "native video renderer");
        AndroidPlayerProto.Root parsed = AndroidPlayerProto.Root.parseFrom(root.toByteArray());
        AndroidPlayerProto.Root.InfoCards.Collection collection = parsed.getCards().getCollection();
        check(collection.getHeader().getSimpleText().equals("Cards"), "header");
        AndroidPlayerProto.Root.InfoCards.Collection.CardContainer.Card card = collection.getCard(0).getCard();
        check(card.getContent().getVideo().getTitle().getSimpleText().equals("Video title"), "title");
        check(card.getContent().getVideo().getThumbnail().getThumbnail(0).getWidth() == 320, "thumbnail");
        check(card.getTeaser().getTeaser().getMessage().getSimpleText().equals("Suggested"), "teaser");
        check(card.getCue(0).getStart() == 30000 && card.getCue(0).getTeaserDuration() == 7000
                && card.getCue(0).getIconAfterTeaser() == 5000, "timing");
        result = InfoCards.fromPlayer(player(new JSONArray().put(entry(content, cue("0", "0", "5")))));
        check(result != null && result.getCollection().getCard(0).getCard().getCueCount() == 0,
                "invalid timing does not remove video card or create a teaser");
        check(InfoCards.fromPlayer(player(new JSONArray().put(entry(new JSONObject()
                .put("simpleCardContentRenderer", new JSONObject()), cue("0", "1", "5"))))) == null,
                "unrelated card types");
    }
}
"""

with tempfile.TemporaryDirectory() as temp:
    directory = Path(temp)
    (directory / "JSONObject.java").write_text(object_stub)
    (directory / "JSONArray.java").write_text(array_stub)
    (directory / "InfoCardsCheck.java").write_text(test)
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto.glob("*.java")),
                    str(src / "InfoCards.java"), str(directory / "JSONObject.java"),
                    str(directory / "JSONArray.java"), str(directory / "InfoCardsCheck.java")], check=True)
    subprocess.run(["java", "-cp", str(directory), "com.viitube.proxy.InfoCardsCheck"], check=True)
print("Info card checks passed")
