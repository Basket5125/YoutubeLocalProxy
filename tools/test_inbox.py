#!/usr/bin/env python3
"""Check the decorative Inbox and bottom-bar navigation without Gradle."""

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
class InboxCheck {
    static final int ICON_PIVOT_HOME = 406, ICON_PIVOT_TRENDING = 407,
        ICON_PIVOT_SUBSCRIPTIONS = 408, ICON_PIVOT_INBOX = 534, ICON_PIVOT_LIBRARY = 410;
    static String tr(String s) { return s; }
""" + "\n".join(extract(s) for s in (
    "    private static VideoListProto.TextRuns browseRuns(String text) {",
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
    "    static byte[] inbox() {",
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
        AndroidGuideProto.Root.Items.PivotBarRenderer bar =
                AndroidGuideProto.Root.Items.PivotBarRenderer.parseFrom(pivotBar(14).toByteArray());
        check(bar.getItemsCount() == 5, "new bottom bar");
        AndroidGuideProto.PivotBarItem.PivotBarItemRenderer entry = bar.getItems(3).getItem(0);
        check(entry.getPivotIdentifier().equals("FEproxy_inbox"), "inbox identifier");
        check(entry.getNavigation(0).getData(0).getBrowseId().equals("FEproxy_inbox"), "inbox route");
        check(entry.getTitle(0).getRun(0).getText().equals("Inbox"), "inbox title");
        check(entry.getIcon(0).getIconType() == 534, "envelope icon");
        VideoListProto.Root page = VideoListProto.Root.parseFrom(inbox());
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
        byte[] response = inbox();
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
        VideoListProto.AccountTabLink row = tabs.getTab(1).getTabRender(0).getContentsEntry(0)
                .getContentArray(0).getC(0).getSection(0).getIcsContent(0).getAccountLink(0);
        check(row.getText(0).getRun(0).getText().equals("Notifications are not available here."),
                "notifications placeholder");
        check(!row.hasNavigation(), "notifications placeholder is not clickable");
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
