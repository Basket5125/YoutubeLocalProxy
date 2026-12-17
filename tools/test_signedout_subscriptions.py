#!/usr/bin/env python3
"""Check the signed-out subscriptions response without Gradle."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
proto_dir = root / "app/src/main/java/com/viitube/proxy/proto"
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiResponses.java").read_text()
endpoint = (root / "app/src/main/java/com/viitube/proxy/YoutubeiEndpoint.java").read_text()
icons = (root / "app/src/main/java/com/viitube/proxy/IconEndpoint.java").read_text()


def extract(signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


java = """
import com.viitube.proxy.proto.*;
import java.util.*;
class SignedOutSubscriptionsCheck {
    static final int ICON_PIVOT_SUBSCRIPTIONS = 408, ICON_TAB_TRENDING = 67, ICON_MIX = 17;
    static final ThreadLocal<Integer> CLIENT_VERSION = new ThreadLocal<Integer>();
    static final ThreadLocal<String> CLIENT_VERSION_FULL = new ThreadLocal<String>();
    static String fallback;
    static String tr(String s) { return s; }
    static VideoListProto.AccountTabLink browseLink(String text, int icon, String browseId) {
        if (browseId == null) fallback = text;
        return new VideoListProto.AccountTabLink();
    }
    static byte[] linkPage(String id, String title, List<VideoListProto.AccountTabLink> links) {
        return new byte[0];
    }
""" + "\n".join(extract(s) for s in (
    "    static void setClientVersion(int major, String version) {",
    "    static boolean isClient143853() {",
    "    static boolean useModernFeedLayout() {",
    "    private static VideoListProto.TextRuns browseRuns(String text) {",
    "    private static VideoListProto.Thumbnails browseThumbnails(",
    "    private static VideoListProto.Root browseRoot() {",
    "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs tab(",
    "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs tab(\n            String identifier, String title, boolean selected, int icon,\n            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer\n                    .ContentEntry.ContentData.ContentActualData content, String continuationToken) {",
    "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry.ContentData sectionList(",
    "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer\n            .ContentEntry.ContentData.ContentActualData tabContent() {",
    "    private static byte[] finishBrowse(",
    "    private static VideoListProto.Root.HeaderRender textHeader(",
    "    private static byte[] subscriptionsPromo() {",
    "    static byte[] subscriptions(boolean signedIn) {",
    "    private static byte[] rawField(",
    "    private static byte[] formattedBytes(",
    "    private static byte[] iconBytes(",
)) + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static ProtoReader field(byte[] bytes, int number) throws Exception {
        return field(new ProtoReader(bytes, 0, bytes.length), number);
    }
    static byte[] bytesField(byte[] bytes, int number) throws Exception {
        ProtoReader r = new ProtoReader(bytes, 0, bytes.length);
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) {
                check((tag & 7) == 2, "message wire type");
                return r.readBytes();
            }
            r.skip(tag);
        }
        throw new AssertionError("missing field " + number);
    }
    static ProtoReader field(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) {
                check((tag & 7) == 2, "message wire type");
                return r.readMessage();
            }
            r.skip(tag);
        }
        throw new AssertionError("missing field " + number);
    }
    static void text(ProtoReader r, String expected) throws Exception {
        ProtoReader run = field(r, 1);
        check(run.readTag() == 10 && run.readString().equals(expected), expected);
    }
    static void promo(byte[] bytes, boolean nativeArt) throws Exception {
        text(field(bytes, 1), "Don't miss new videos");
        text(field(bytes, 2), "Sign in to see updates from your favourite YouTube channels");
        if (nativeArt) {
            ProtoReader icon = field(field(bytes, 7), 1);
            check(icon.readTag() == 10 && icon.readString().equals(
                "http://127.0.0.1:8080/proxy/icon/subscriptions-original-2019.png"),
                "native subscription artwork");
        } else {
            ProtoReader icon = field(field(bytes, 7), 1);
            check(icon.readTag() == 10 && icon.readString().equals(
                "http://127.0.0.1:8080/proxy/icon/subscriptions-2019.png"), "subscription artwork");
        }
        ProtoReader button = field(field(field(bytes, 8), 65153809), 17);
        ProtoReader colors = field(button, 118483990);
        check(colors.readTag() == 8 && colors.readInt32() == 0xff065fd4, "blue background");
        check(colors.readTag() == 16 && colors.readInt32() == 0xffffffff, "white text");
        text(field(field(field(bytes, 8), 65153809), 5), "SIGN IN");
        field(field(field(field(bytes, 8), 65153809), 9), 49706687);
    }
    public static void main(String[] args) throws Exception {
        setClientVersion(14, "14.38.53");
        byte[] response = subscriptions(false);
        VideoListProto.Root root = VideoListProto.Root.parseFrom(response);
        byte[] item = root.getContents(0).getBrowseData(0).getTab(0).getTabRender(0)
                .getContentsEntry(0).getContentArray(0).getC(0).getSection(0).getIcsContent(0).toByteArray();
        promo(bytesField(item, 94317419), true);
        check(java.util.Arrays.equals(item, VideoListProto.ItemSectionRenderer.IcsContents.parseFrom(item).toByteArray()),
              "promo survives round trip");
        check(subscriptions(true).length == 0 && fallback.equals("No subscription videos available."),
              "signed-in empty feed does not ask for sign-in");
        for (int version : new int[]{13, 14, 15, 20}) {
            setClientVersion(version, version + ".01.00");
            VideoListProto.Root modern = VideoListProto.Root.parseFrom(subscriptions(false));
            byte[] content = modern.getContents(0).getBrowseData(0).getTab(0).getTabRender(0)
                    .getContentsEntry(0).getContentArray(0).getC(0).getSection(0).getIcsContent(0).toByteArray();
            promo(bytesField(content, 94317419), false);
            check(subscriptions(true).length == 0 && fallback.equals("No subscription videos available."),
                  version + " signed-in fallback");
        }
        setClientVersion(12, "12.45.56");
        check(subscriptions(false).length == 0, "older client uses old page");
        setClientVersion(6, "");
        check(subscriptions(false).length == 0, "unknown client uses old page");
    }
}
"""

assert "YoutubeiResponses.subscriptions(YouTubeAuth.signedIn())" in endpoint
assert 'name.equals("subscriptions-2019.png")' in icons
assert 'name.equals("subscriptions-original-2019.png")' in icons
assert 'if (subscriptions == null) subscriptions = drawSubscriptions();' in icons
with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "SignedOutSubscriptionsCheck.java"
    test.write_text(java)
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test)],
                   check=True)
    subprocess.run(["java", "-cp", str(directory), "SignedOutSubscriptionsCheck"], check=True)
print("Signed-out subscription checks passed")
