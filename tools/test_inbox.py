#!/usr/bin/env python3
"""Check Inbox notifications and bottom-bar navigation without Gradle."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
proto_dir = root / "app/src/main/java/com/viitube/proxy/proto"
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiResponses.java").read_text()
endpoint = (root / "app/src/main/java/com/viitube/proxy/YoutubeiEndpoint.java").read_text()


def extract(signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


java = """
import com.viitube.proxy.proto.*;
import java.util.*;
class YouTubeAuth {
    static boolean signedIn = true;
    static boolean signedIn() { return signedIn; }
}
class InnertubeEndpoint {
    static class Notification {
        String id = "", message = "", time = "", avatar = "", thumbnail = "";
        String videoId = "", browseId = "";
    }
}
class InboxCheck {
    static final int ICON_PIVOT_HOME = 406, ICON_PIVOT_TRENDING = 407,
        ICON_PIVOT_SUBSCRIPTIONS = 408, ICON_PIVOT_INBOX = 534, ICON_PIVOT_LIBRARY = 410;
    static String tr(String s) { return s; }
    static String hqThumbnail(String id) { return "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg"; }
""" + "\n".join(extract(s) for s in (
    "    private static VideoListProto.TextRuns browseRuns(String text) {",
    "    private static VideoListProto.Thumbnails browseThumbnails(",
    "    private static VideoListProto.BrowseNavigation browseNavigation(",
    "    private static VideoListProto.Root browseRoot() {",
    "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs tab(",
    "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs tab(\n            String identifier, String title, boolean selected, int icon,\n            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer\n                    .ContentEntry.ContentData.ContentActualData content, String continuationToken) {",
    "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry.ContentData sectionList(",
    "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer\n            .ContentEntry.ContentData.ContentActualData tabContent() {",
    "    private static byte[] finishBrowse(",
    "    private static VideoListProto.Root.HeaderRender textHeader(",
    "    private static VideoListProto.AccountTabLink browseLink(",
    "    private static byte[] inboxPromo() {",
    "    private static VideoListProto.ItemSectionRenderer notificationSection(",
    "    static byte[] inbox(",
    "    private static byte[] rawField(",
    "    private static byte[] formattedBytes(",
    "    private static byte[] iconBytes(",
    "    static AndroidGuideProto.BrowseNavigation guideNavigation(",
    "    private static AndroidGuideProto.TextRuns guideRuns(",
    "    private static AndroidGuideProto.PivotBarItem pivotItem(",
    "    private static AndroidGuideProto.Root.Items.PivotBarRenderer pivotBar(",
)) + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static ProtoReader field(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return r.readMessage();
            r.skip(tag);
        }
        throw new AssertionError("missing field " + number);
    }
    static void text(ProtoReader r, String expected) throws Exception {
        ProtoReader run = field(r, 1);
        check(run.readTag() == 10 && run.readString().equals(expected), expected);
    }
    public static void main(String[] args) throws Exception {
        AndroidGuideProto.Root.Items.PivotBarRenderer old = pivotBar(12);
        check(old.getItemsCount() == 4, "older bottom bar");
        YouTubeAuth.signedIn = false;
        check(pivotBar(14).getItemsCount() == 4, "signed-out bottom bar");
        YouTubeAuth.signedIn = true;
        AndroidGuideProto.Root.Items.PivotBarRenderer bar =
                AndroidGuideProto.Root.Items.PivotBarRenderer.parseFrom(pivotBar(14).toByteArray());
        check(bar.getItemsCount() == 5, "new bottom bar");
        AndroidGuideProto.PivotBarItem.PivotBarItemRenderer entry = bar.getItems(3).getItem(0);
        check(entry.getPivotIdentifier().equals("FEproxy_inbox"), "inbox identifier");
        check(entry.getNavigation(0).getData(0).getBrowseId().equals("FEproxy_inbox"), "inbox route");
        check(entry.getTitle(0).getRun(0).getText().equals("Inbox"), "inbox title");
        check(entry.getIcon(0).getIconType() == 534, "envelope icon");
        InnertubeEndpoint.Notification item = new InnertubeEndpoint.Notification();
        item.id = "id"; item.message = "New video"; item.time = "1 hour ago";
        item.avatar = "avatar"; item.thumbnail = "thumbnail"; item.videoId = "abcdefghijk";
        VideoListProto.Root page = VideoListProto.Root.parseFrom(inbox(Arrays.asList(item), "No notifications."));
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer tabs =
                page.getContents(0).getBrowseData(0);
        check(tabs.getTabCount() == 2, "two tabs");
        String[] names = {"Messages", "Notifications"};
        for (int i = 0; i < 2; i++) {
            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer tab =
                    tabs.getTab(i).getTabRender(0);
            check(tab.getTabTitle().equals(names[i]), "tab title");
            check(tab.getSelected() == (i == 0 ? 1 : 0), "selected tab");
        }
        VideoListProto.ItemSectionRenderer section = tabs.getTab(0).getTabRender(0)
                .getContentsEntry(0).getContentArray(0).getC(0).getSection(0);
        check(section.getIcsContentCount() == 2, "notice before illustration");
        byte[] noticeBytes = section.getIcsContent(0).toByteArray();
        ProtoReader notice = field(new ProtoReader(noticeBytes, 0, noticeBytes.length), 58508690);
        text(field(notice, 1), "Messages on YouTube will be going away after 18 September 2019");
        ProtoReader button = field(field(notice, 6), 65153809);
        text(field(button, 5), "LEARN MORE");
        check(!button.hasMore(), "Learn more is a placeholder");
        byte[] content = section.getIcsContent(1).toByteArray();
        ProtoReader promo = field(new ProtoReader(content, 0, content.length), 94317419);
        text(field(promo, 2), "Your shared videos will show up here.");
        ProtoReader icon = field(promo, 3);
        check(icon.readTag() == 8 && icon.readInt32() == 188, "native empty Inbox illustration");
        check(!promo.hasMore(), "no buttons below illustration");
        byte[] response = inbox(Arrays.asList(item), "No notifications.");
        ProtoReader raw = new ProtoReader(response, 0, response.length);
        for (int n : new int[]{9, 58173949, 1, 58174010, 4, 49399797, 1, 50195462})
            raw = field(raw, n);
        ProtoReader title = field(field(field(raw, 5), 61393757), 1);
        ProtoReader run = field(title, 1);
        check(run.readTag() == 10 && run.readString().equals("Friends"), "Friends header");
        check(run.readTag() == 64 && run.readInt32() == 0xFF167AC6, "blue Friends");
        String encoded = new String(response, java.nio.charset.StandardCharsets.ISO_8859_1);
        check(!encoded.contains("New group"), "no new group");
        check(!encoded.contains("Messages are no longer available."), "no old caption");
        byte[] row = tabs.getTab(1).getTabRender(0).getContentsEntry(0)
                .getContentArray(0).getC(0).getSection(0).getIcsContent(0).toByteArray();
        ProtoReader nativeRow = field(new ProtoReader(row, 0, row.length), 65099882);
        check(field(field(nativeRow, 1), 1).readTag() == 10, "avatar");
        check(field(field(nativeRow, 2), 1).readTag() == 10, "thumbnail");
        text(field(nativeRow, 4), "New video");
        text(field(nativeRow, 5), "1 hour ago");
        ProtoReader watch = field(field(nativeRow, 6), 48687757);
        check(watch.readTag() == 10 && watch.readString().equals("abcdefghijk"), "watch endpoint");
        check(nativeRow.readTag() == (19 << 3 | 2) && nativeRow.readString().equals("id"), "notification id");
        item.videoId = ""; item.browseId = "UCabcdefghijklmnopqrstuv";
        byte[] channelRow = notificationSection(Arrays.asList(item), "No notifications.")
                .getIcsContent(0).toByteArray();
        ProtoReader channel = field(new ProtoReader(channelRow, 0, channelRow.length), 65099882);
        ProtoReader browse = field(field(channel, 6), 48687626);
        check(browse.readTag() == 18 && browse.readString().equals(item.browseId), "browse endpoint");
        for (String message : new String[]{"No notifications.", "Couldn't load notifications."}) {
            VideoListProto.AccountTabLink empty = notificationSection(Collections.emptyList(), message)
                    .getIcsContent(0).getAccountLink(0);
            check(empty.getText(0).getRun(0).getText().equals(message), "empty/error state");
        }
    }
}
"""

assert 'id.equals("FEproxy_inbox") && version >= 14' in endpoint
assert 'id.startsWith("FEnotifications_inbox")' in endpoint
assert "private static final int ICON_PIVOT_INBOX = 534;" in source
with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "InboxCheck.java"
    test.write_text(java)
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test)],
                   check=True)
    subprocess.run(["java", "-cp", str(directory), "InboxCheck"], check=True)
print("Inbox checks passed")

parser_source = (root / "app/src/main/java/com/viitube/proxy/InnertubeEndpoint.java").read_text()


def extract_parser(signature):
    start = parser_source.index(signature)
    return parser_source[start:parser_source.index("\n    }", start) + len("\n    }")]


parser_java = """
import java.util.*;
class NotificationParserCheck {
    static class JSONObject {
        Map<String, Object> values = new LinkedHashMap<>();
        JSONObject put(String k, Object v) { values.put(k, v); return this; }
        Object opt(String k) { return values.get(k); }
        JSONObject optJSONObject(String k) { Object v = opt(k); return v instanceof JSONObject ? (JSONObject)v : null; }
        JSONArray optJSONArray(String k) { Object v = opt(k); return v instanceof JSONArray ? (JSONArray)v : null; }
        String optString(String k, String fallback) { Object v = opt(k); return v instanceof String ? (String)v : fallback; }
        Iterator<String> keys() { return values.keySet().iterator(); }
    }
    static class JSONArray {
        List<Object> values = new ArrayList<>();
        JSONArray put(Object value) { values.add(value); return this; }
        int length() { return values.size(); }
        Object opt(int i) { return values.get(i); }
        JSONObject optJSONObject(int i) { Object v = opt(i); return v instanceof JSONObject ? (JSONObject)v : null; }
    }
    static String absoluteUrl(String url) { return url; }
""" + "\n".join(extract_parser(s) for s in (
    "    static final class Notification {",
    "    private static void collectNotifications(",
    "    private static String thumbnailUrl(",
    "    static boolean isValidVideoId(",
    "    private static String text(",
    "    private static String runs(",
)) + """
    static JSONObject row(String id, String message, JSONObject navigation) {
        return new JSONObject().put("notificationRenderer", new JSONObject()
                .put("notificationId", id)
                .put("shortMessage", new JSONObject().put("simpleText", message))
                .put("sentTimeText", new JSONObject().put("simpleText", "today"))
                .put("navigationEndpoint", navigation));
    }
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        JSONObject video = new JSONObject().put("watchEndpoint", new JSONObject().put("videoId", "abcdefghijk"));
        JSONObject channel = new JSONObject().put("browseEndpoint",
                new JSONObject().put("browseId", "UCabcdefghijklmnopqrstuv"));
        JSONObject bad = new JSONObject().put("watchEndpoint", new JSONObject().put("videoId", "bad"));
        JSONArray input = new JSONArray().put(row("one", "video", video))
                .put(row("one", "duplicate", video)).put(row("two", "channel", channel))
                .put(row("three", "bad id", bad)).put(row("four", "no destination", null));
        List<Notification> result = new ArrayList<>();
        collectNotifications(new JSONObject().put("items", input), result, new HashSet<String>());
        check(result.size() == 4, "deduplicate without dropping non-video notifications");
        check(result.get(0).videoId.equals("abcdefghijk"), "video destination");
        check(result.get(1).browseId.equals("UCabcdefghijklmnopqrstuv"), "channel destination");
        check(result.get(2).videoId.isEmpty() && result.get(3).videoId.isEmpty(), "invalid or absent video");
    }
}
"""
with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "NotificationParserCheck.java"
    test.write_text(parser_java)
    subprocess.run(["javac", "-d", str(directory), str(test)], check=True)
    subprocess.run(["java", "-cp", str(directory), "NotificationParserCheck"], check=True)
print("Notification parsing checks passed")
