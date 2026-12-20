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
        String videoId = "", browseId = "", postParams = "", commentId = "";
        String key = "";
        boolean unread;
    }
}
class NotificationCommentPage {
    final String video, post, comment;
    NotificationCommentPage(String video, String post, String comment) {
        this.video = video; this.post = post; this.comment = comment;
    }
    boolean valid() { return !comment.isEmpty() && (!video.isEmpty() || !post.isEmpty()); }
    String browseId() { return "comment-page"; }
}
class NotificationActions {
    static String remember(String key) { return key.isEmpty() ? "" : "action"; }
}
class InboxCheck {
    static boolean client143853;
    static boolean isClient143853() { return client143853; }
    static final int ICON_PIVOT_HOME = 406, ICON_PIVOT_TRENDING = 407,
        ICON_PIVOT_SUBSCRIPTIONS = 408, ICON_PIVOT_INBOX = 534, ICON_PIVOT_LIBRARY = 410;
    static String tr(String s) { return s; }
    static final int PERFORM_COMMENT_ACTION = 65929205;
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
    "    private static byte[] notificationMenu(",
    "    static byte[] inbox(",
    "    private static byte[] rawField(",
    "    static byte[] homeWithInboxBadge(",
    "    private static byte[] stringField(",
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
        check(!old.getItems(2).getItem(0).hasNewContentIndicator(), "older bar has no dot");
        YouTubeAuth.signedIn = false;
        check(pivotBar(14).getItemsCount() == 4, "signed-out bottom bar");
        check(!pivotBar(14).getItems(2).getItem(0).hasNewContentIndicator(), "signed-out has no dot");
        YouTubeAuth.signedIn = true;
        AndroidGuideProto.Root.Items.PivotBarRenderer bar =
                AndroidGuideProto.Root.Items.PivotBarRenderer.parseFrom(pivotBar(14).toByteArray());
        check(bar.getItemsCount() == 5, "new bottom bar");
        AndroidGuideProto.PivotBarItem.PivotBarItemRenderer entry = bar.getItems(3).getItem(0);
        check(entry.getPivotIdentifier().equals("FEshared"), "native inbox identifier");
        check(entry.getNavigation(0).getData(0).getBrowseId().equals("FEshared"), "inbox route");
        check(entry.getTitle(0).getRun(0).getText().equals("Inbox"), "inbox title");
        check(entry.getIcon(0).getIconType() == 534, "envelope icon");
        check(bar.getItems(2).getItem(0).getNewContentIndicator().getState() == 1,
                "native subscriptions dot");
        for (int i : new int[]{0, 1, 3, 4})
            check(!bar.getItems(i).getItem(0).hasNewContentIndicator(), "no extra dot");
        byte[] home = new VideoListProto.Root().addContext(
                new VideoListProto.Root.ContextType().setMaxAgeSeconds(300)).toByteArray();
        check(homeWithInboxBadge(home, 13, true) == home, "no badge for older clients");
        check(homeWithInboxBadge(home, 14, false) == home, "no badge for signed-out clients");
        byte[] badgeBytes = homeWithInboxBadge(home, 14, true);
        ProtoReader badgeCommand = field(new ProtoReader(badgeBytes, 0, badgeBytes.length), 29);
        ProtoReader update = field(badgeCommand, 102200546);
        check(update.readTag() == 10 && update.readString().equals("FEshared"), "inbox badge target");
        check(update.readTag() == 32 && update.readInt64() == 5, "inbox badge count");
        check(update.readTag() == 40 && update.readInt32() > 0, "inbox badge timestamp");
        check(!update.hasMore(), "no extra badge fields");
        VideoListProto.Root parsedHome = VideoListProto.Root.parseFrom(badgeBytes);
        check(parsedHome.getContextCount() == 1 && parsedHome.getContext(0).getMaxAgeSeconds() == 300,
                "home response preserved");
        check(parsedHome.getOnResponseCommandCount() == 1, "badge command round trip");
        InnertubeEndpoint.Notification item = new InnertubeEndpoint.Notification();
        item.id = "id"; item.message = "New video"; item.time = "1 hour ago";
        item.avatar = "avatar"; item.thumbnail = "thumbnail"; item.videoId = "abcdefghijk";
        item.key = item.id; item.unread = true;
        VideoListProto.Root page = VideoListProto.Root.parseFrom(inbox(Arrays.asList(item), "No notifications."));
        check(page.getHeaderCount() == 0, "use native logo toolbar");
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
        client143853 = true;
        VideoListProto.Root nativePage = VideoListProto.Root.parseFrom(inbox(Arrays.asList(item), "No notifications."));
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry
                .ContentData nativeMessages = nativePage.getContents(0).getBrowseData(0)
                .getTab(0).getTabRender(0).getContentsEntry(0).getContentArray(0);
        check(nativeMessages.getCCount() == 4, "friends, notice, conversation and shared videos are separate entries");
        for (int i = 0; i < 2; i++)
            check(nativeMessages.getC(i).getSectionCount() == 1, "one renderer per section-list entry");
        for (int i = 0; i < 2; i++) {
            VideoListProto.ItemSectionRenderer part = nativeMessages.getC(i).getSection(0);
            check(part.getIcsContentCount() == 1, "one native row per section");
            byte[] partBytes = part.toByteArray();
            ProtoReader divider = field(new ProtoReader(partBytes, 0, partBytes.length), 10);
            check(divider.readTag() == 8 && divider.readBool(), "native divider enabled");
            if (i == 0) {
                check(divider.readTag() == 29 && Float.intBitsToFloat(divider.readFixed32()) == 4f,
                        "extra space between Friends and divider");
            } else {
                check(!divider.hasMore(), "notice divider unchanged");
            }
            byte[] messageBytes = part.getIcsContent(0).toByteArray();
            ProtoReader message = field(new ProtoReader(messageBytes, 0, messageBytes.length), 58508690);
            ProtoReader layout = field(message, 8);
            check(layout.readTag() == 8 && layout.readInt32() == 2, "native horizontal message");
        }
        byte[] friendsBytes = nativeMessages.getC(0).getSection(0).getIcsContent(0).toByteArray();
        ProtoReader friends = field(new ProtoReader(friendsBytes, 0, friendsBytes.length), 58508690);
        ProtoReader friendsRun = field(field(field(field(friends, 6), 101425885), 1), 1);
        check(friendsRun.readTag() == 10 && friendsRun.readString().equals("FRIENDS"), "uppercase friends");
        check(friendsRun.readTag() == 16 && friendsRun.readInt32() == 1, "bold friends");
        check(friendsRun.readTag() == 64 && friendsRun.readInt32() == 0xFF167AC6, "blue friends");
        byte[] nativeNoticeBytes = nativeMessages.getC(1).getSection(0).getIcsContent(0).toByteArray();
        ProtoReader nativeNotice = field(new ProtoReader(nativeNoticeBytes, 0, nativeNoticeBytes.length), 58508690);
        text(field(nativeNotice, 1), "Messages on YouTube will be going away after 18 September 2019");
        ProtoReader nativeButton = field(field(nativeNotice, 5), 65153809);
        check(nativeButton.readTag() == 8 && nativeButton.readInt32() == 2, "native blue button style");
        text(field(nativeButton, 5), "LEARN MORE");
        ProtoReader help = field(field(nativeButton, 9), 49679253);
        check(help.readTag() == 10 && help.readString().equals("https://support.google.com/youtube/"),
                "YouTube Help endpoint");
        byte[] sectionBytes = nativeMessages.getC(2).toByteArray();
        ProtoReader conversationSection = field(new ProtoReader(sectionBytes, 0, sectionBytes.length), 78383204);
        ProtoReader conversation = field(field(conversationSection, 2), 78383206);
        ProtoReader avatar = field(field(conversation, 1), 1);
        check(avatar.readTag() == 10 && avatar.readString().equals(
                "http://127.0.0.1:8080/proxy/icon/youtube-profile.jpg"), "local conversation avatar");
        text(field(conversation, 2), "YouTube");
        text(field(conversation, 6), "Introducing a new way to share");
        text(field(conversation, 11), "2 years ago");
        check(conversation.readTag() == (17 << 3 | 2)
                && conversation.readString().equals("local-youtube-introduction"), "local conversation id");
        check(!conversation.hasMore(), "no unsupported conversation action");
        VideoListProto.ItemSectionRenderer promoSection = nativeMessages.getC(3).getSection(0);
        byte[] promoSectionBytes = promoSection.toByteArray();
        ProtoReader promoFields = new ProtoReader(promoSectionBytes, 0, promoSectionBytes.length);
        boolean suppressesDivider = false;
        while (promoFields.hasMore()) {
            int tag = promoFields.readTag();
            if (tag == (8 << 3)) suppressesDivider = promoFields.readBool();
            else promoFields.skip(tag);
        }
        check(suppressesDivider, "no divider below shared videos notice");
        byte[] nativePromoBytes = promoSection.getIcsContent(0).toByteArray();
        ProtoReader nativePromo = field(new ProtoReader(nativePromoBytes, 0, nativePromoBytes.length), 94317419);
        text(field(nativePromo, 2), "Your shared videos will show up here.");
        client143853 = false;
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
        check(nativeRow.readTag() == (28 << 3) && nativeRow.readInt32() == 1, "unread state");
        ProtoReader menu = field(field(nativeRow, 11), 66439850);
        ProtoReader hide = field(field(menu, 1), 66441108);
        text(field(hide, 1), "Hide");
        ProtoReader commands = field(field(hide, 3), 174116574);
        ProtoReader request = field(field(commands, 1), PERFORM_COMMENT_ACTION);
        check(request.readTag() == 10 && request.readString().equals("action"), "local hide action");
        field(field(commands, 1), 77297742);
        item.videoId = ""; item.browseId = "UCabcdefghijklmnopqrstuv";
        byte[] channelRow = notificationSection(Arrays.asList(item), "No notifications.")
                .getIcsContent(0).toByteArray();
        ProtoReader channel = field(new ProtoReader(channelRow, 0, channelRow.length), 65099882);
        ProtoReader browse = field(field(channel, 6), 48687626);
        check(browse.readTag() == 18 && browse.readString().equals(item.browseId), "browse endpoint");
        item.unread = false;
        byte[] readRow = notificationSection(Arrays.asList(item), "No notifications.")
                .getIcsContent(0).toByteArray();
        ProtoReader read = field(new ProtoReader(readRow, 0, readRow.length), 65099882);
        while (read.hasMore()) {
            int tag = read.readTag();
            if (tag == (28 << 3)) {
                check(read.readInt32() == 0, "read state");
                break;
            }
            read.skip(tag);
        }
        item.videoId = "abcdefghijk"; item.commentId = "Ugx123.reply"; item.browseId = "";
        byte[] commentRow = notificationSection(Arrays.asList(item), "No notifications.")
                .getIcsContent(0).toByteArray();
        ProtoReader commentNav = field(field(new ProtoReader(commentRow, 0, commentRow.length), 65099882), 6);
        ProtoReader command = field(commentNav, 48687626);
        check(command.readTag() == 18 && command.readString().equals("comment-page"), "comment browse endpoint");
        for (String message : new String[]{"No notifications.", "Couldn't load notifications."}) {
            VideoListProto.AccountTabLink empty = notificationSection(Collections.emptyList(), message)
                    .getIcsContent(0).getAccountLink(0);
            check(empty.getText(0).getRun(0).getText().equals(message), "empty/error state");
        }
    }
}
"""

assert 'id.equals("FEshared") || id.equals("FEproxy_inbox")' in endpoint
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
class NotificationCommentPage {
    static String postParams(String channel, String post) {
        return channel.equals("UCabcdefghijklmnopqrstuv") && post.equals("Ugpost123") ? "post-params" : "";
    }
}
class NotificationParserCheck {
    static class JSONObject {
        Map<String, Object> values = new LinkedHashMap<>();
        JSONObject put(String k, Object v) { values.put(k, v); return this; }
        Object opt(String k) { return values.get(k); }
        JSONObject optJSONObject(String k) { Object v = opt(k); return v instanceof JSONObject ? (JSONObject)v : null; }
        JSONArray optJSONArray(String k) { Object v = opt(k); return v instanceof JSONArray ? (JSONArray)v : null; }
        String optString(String k, String fallback) { Object v = opt(k); return v instanceof String ? (String)v : fallback; }
        boolean has(String k) { return values.containsKey(k); }
        boolean optBoolean(String k, boolean fallback) { Object v = opt(k); return v instanceof Boolean ? (Boolean)v : fallback; }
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
    "    private static String findFirst(",
    "    private static String findCommentContinuation(",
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
        JSONObject unread = row("one", "video", video);
        unread.optJSONObject("notificationRenderer").put("read", false);
        JSONArray input = new JSONArray().put(unread)
                .put(row("one", "duplicate", video)).put(row("two", "channel", channel))
                .put(row("three", "bad id", bad)).put(row("four", "no destination", null));
        List<Notification> result = new ArrayList<>();
        collectNotifications(new JSONObject().put("items", input), result, new HashSet<String>());
        check(result.size() == 4, "deduplicate without dropping non-video notifications");
        check(result.get(0).videoId.equals("abcdefghijk"), "video destination");
        check(result.get(0).unread && result.get(1).unread, "unread and omitted false status");
        check(result.get(1).browseId.equals("UCabcdefghijklmnopqrstuv"), "channel destination");
        check(result.get(2).videoId.isEmpty() && result.get(3).videoId.isEmpty(), "invalid or absent video");
        JSONObject videoLink = new JSONObject().put("watchEndpoint", new JSONObject().put("videoId", "abcdefghijk"))
                .put("commandMetadata", new JSONObject().put("webCommandMetadata",
                        new JSONObject().put("url", "/watch?v=abcdefghijk&lc=Ugx123.reply")));
        JSONObject postLink = new JSONObject().put("browseEndpoint",
                new JSONObject().put("browseId", "FEpost_detail").put("params", "post-params"))
                .put("commandMetadata", new JSONObject().put("webCommandMetadata",
                        new JSONObject().put("url", "/post/Ug123?lc=Ugx456")));
        JSONObject read = row("five", "read", videoLink);
        read.optJSONObject("notificationRenderer").put("read", true);
        result.clear();
        collectNotifications(new JSONArray().put(read).put(row("six", "post", postLink)), result,
                new HashSet<String>());
        check(!result.get(0).unread && result.get(0).commentId.equals("Ugx123.reply"), "read video reply");
        check(result.get(1).commentId.equals("Ugx456") && result.get(1).postParams.equals("post-params"),
                "post comment destination");
        JSONObject inboxVideo = new JSONObject().put("getCommentsFromInboxCommand",
                new JSONObject().put("videoId", "abcdefghijk").put("linkedCommentId", "Ugx789.reply"));
        JSONObject inboxPost = new JSONObject().put("getCommentsFromInboxCommand",
                new JSONObject().put("externalChannelId", "UCabcdefghijklmnopqrstuv")
                        .put("postId", "Ugpost123").put("linkedCommentId", "Ugx456"));
        JSONObject watchComment = new JSONObject().put("watchEndpoint",
                new JSONObject().put("videoId", "abcdefghijk").put("linkedCommentId", "Ugx111"));
        result.clear();
        collectNotifications(new JSONArray().put(row("seven", "comment", inboxVideo))
                        .put(row("eight", "post comment", new JSONObject().put("innertubeCommand", inboxPost)))
                        .put(row("nine", "watch comment", watchComment)),
                result, new HashSet<String>());
        check(result.get(0).videoId.equals("abcdefghijk") && result.get(0).commentId.equals("Ugx789.reply"),
                "inbox command video comment");
        check(result.get(1).postParams.equals("post-params") && result.get(1).commentId.equals("Ugx456"),
                "wrapped inbox command post comment");
        check(result.get(2).commentId.equals("Ugx111"), "watch endpoint linked comment");
        JSONObject section = new JSONObject().put("sectionIdentifier", "comment-item-section")
                .put("contents", new JSONArray().put(new JSONObject().put("continuationItemRenderer",
                        new JSONObject().put("continuationEndpoint", new JSONObject()
                                .put("continuationCommand", new JSONObject().put("token", "comment-token"))))));
        check(findCommentContinuation(new JSONObject().put("itemSectionRenderer", section), "")
                .equals("comment-token"), "watch comment section continuation");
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

actions_java = """
package com.viitube.proxy;
import com.viitube.proxy.proto.*;
import java.util.*;
import java.io.IOException;
class YouTubeAuth {
    static boolean signed = true;
    static Set<String> hidden = new HashSet<>();
    static boolean signedIn() { return signed; }
    static boolean notificationHidden(String key) { return hidden.contains(key); }
    static void hideNotification(String key) throws IOException {
        if (!signed) throw new IOException("signed out");
        hidden.add(key);
    }
}
class InnertubeEndpoint {
    static class Notification {
        String key = "";
    }
}
class AccountActions { static final byte[] DONE = {1}; }
class NotificationActionsCheck {
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static byte[] body(String token) {
        ProtoWriter writer = new ProtoWriter();
        writer.writeString(2, token);
        return writer.toByteArray();
    }
    public static void main(String[] args) throws Exception {
        InnertubeEndpoint.Notification one = new InnertubeEndpoint.Notification();
        one.key = "one";
        InnertubeEndpoint.Notification two = new InnertubeEndpoint.Notification();
        two.key = "two";
        List<InnertubeEndpoint.Notification> items = Arrays.asList(one, two);
        String token = NotificationActions.remember(one.key);
        check(NotificationActions.answer("comment/perform_comment_action", body("other")) == null,
                "ordinary comment actions are untouched");
        check(NotificationActions.answer("comment/perform_comment_action", body(token)) == AccountActions.DONE,
                "hide handled locally");
        check(NotificationActions.visible(items).equals(Arrays.asList(two)), "hide persists in saved state");
        NotificationActions.clear();
        check(NotificationActions.visible(items).equals(Arrays.asList(two)), "hidden after token reset");
        try {
            NotificationActions.answer("comment/perform_comment_action", body(token));
            throw new AssertionError("expired token accepted");
        } catch (IOException expected) { }
        String signedOutToken = NotificationActions.remember(two.key);
        YouTubeAuth.signed = false;
        try {
            NotificationActions.answer("comment/perform_comment_action", body(signedOutToken));
            throw new AssertionError("signed out action accepted");
        } catch (IOException expected) { }
        check(!YouTubeAuth.hidden.contains("two"), "signed out cannot hide");
    }
}
"""
with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "NotificationActionsCheck.java"
    test.write_text(actions_java)
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")),
                    str(root / "app/src/main/java/com/viitube/proxy/NotificationActions.java"),
                    str(test)], check=True)
    subprocess.run(["java", "-cp", str(directory), "com.viitube.proxy.NotificationActionsCheck"], check=True)
print("Notification action checks passed")
