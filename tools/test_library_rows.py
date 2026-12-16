#!/usr/bin/env python3
"""Check Library playlist rows and navigation without Gradle."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
proto_dir = root / "app/src/main/java/com/viitube/proxy/proto"
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiResponses.java").read_text()


def extract(signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


java = """
import com.viitube.proxy.proto.*;
import java.util.*;
class LibraryRowsCheck {
    static final ThreadLocal<Integer> CLIENT_VERSION = new ThreadLocal<Integer>();
    static final ThreadLocal<String> CLIENT_VERSION_FULL = new ThreadLocal<String>();
    static final int ICON_WATCH_LATER = 3, ICON_LIKES_PLAYLIST = 16, ICON_DOWNLOAD = 147;
    static final int CREATE_PLAYLIST_ENDPOINT = 85650004;
    static final String DEFAULT_PLAYLIST_THUMB = "https://i.ytimg.com/img/no_thumbnail.jpg";
    static final String ADD_ICON_URL = "http://127.0.0.1:8080/proxy/icon/add.png";
    static class IconEndpoint { static final int BLUE = 0xff167ac6; }
    static String tr(String s) { return s; }
    static boolean isPolish() { return false; }
    static byte[] library() { return new byte[0]; }
""" + "\n".join(extract(s) for s in (
    "    static void setClientVersion(int major, String version) {",
    "    static boolean useModernFeedLayout() {",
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
    "    private static byte[] coloredText(",
    "    private static VideoListProto.ItemSectionRenderer.IcsContents libraryRow(",
    "    private static VideoListProto.ItemSectionRenderer.IcsContents libraryCompactRow(",
    "    private static VideoListProto.ItemSectionRenderer.IcsContents libraryShortcut(",
    "    static String videoCount(",
    "    static byte[] library(List<String[]> playlists, boolean signedIn, String ownChannel) {",
    "    private static byte[] rawField(",
    "    private static byte[] iconBytes(",
)) + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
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
        return null;
    }
    static ProtoReader reader(byte[] bytes) {
        return new ProtoReader(bytes, 0, bytes.length);
    }
    static ProtoReader item(VideoListProto.Root root, int section, int index) {
        return reader(root.getContents(0).getBrowseData(0).getTab(0).getTabRender(0)
                .getContentsEntry(0).getContentArray(0).getC(section).getSection(0)
                .getIcsContent(index).toByteArray());
    }
    static void text(ProtoReader row, int fieldNumber, String expected) throws Exception {
        ProtoReader run = field(field(row, fieldNumber), 1);
        check(run.readTag() == 10 && run.readString().equals(expected), expected);
    }
    static void navigation(ProtoReader row, String id) throws Exception {
        ProtoReader nav = field(field(row, 4), 48687626);
        check(nav.readTag() == 18 && nav.readString().equals(id), "navigation " + id);
    }
    static void shortcut(VideoListProto.Root root, int index, String title, int icon,
                         String destination, String subtitle) throws Exception {
        text(field(item(root, 0, index), 48602820), 1, title);
        ProtoReader row = field(item(root, 0, index), 48602820);
        if (subtitle != null) text(row, 2, subtitle);
        else check(field(field(item(root, 0, index), 48602820), 2) == null, title + " no fake subtitle");
        ProtoReader image = field(field(field(row, 3), 94583035), 1);
        check(image.readTag() == 8 && image.readInt32() == icon, title + " icon");
        if (destination == null)
            check(field(row, 4) == null, title + " is decorative");
        else navigation(row, destination);
    }
    public static void main(String[] args) throws Exception {
        List<String[]> playlists = new ArrayList<String[]>();
        playlists.add(new String[]{"WL", "ignored", "2", ""});
        playlists.add(new String[]{"LL", "ignored", "1297", ""});
        playlists.add(new String[]{"PL1", "Playlist", "5", "https://example.com/image.jpg"});
        playlists.add(new String[]{"PL2", "Empty", "0", ""});
        for (int version : new int[]{13, 14, 20}) {
            setClientVersion(version, version == 14 ? "14.38.53" : version + ".01.00");
            VideoListProto.Root root = VideoListProto.Root.parseFrom(library(playlists, true, "UCowner"));
            VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData groups = root.getContents(0).getBrowseData(0).getTab(0)
                    .getTabRender(0).getContentsEntry(0).getContentArray(0);
            check(groups.getCCount() == 2 && groups.getC(0).getSectionCount() == 1
                  && groups.getC(1).getSectionCount() == 1, "separate section-list entries");
            shortcut(root, 0, "History", 2, "FEhistory", null);
            shortcut(root, 1, "Downloads", 147, null, "20 recommendations");
            shortcut(root, 2, "My videos", 658, "UCowner", null);
            shortcut(root, 3, "Purchases", 4, null, null);
            shortcut(root, 4, "Watch later", 3, "VLWL", "2 videos");
            check(root.getContents(0).getBrowseData(0).getTab(0).getTabRender(0)
                  .getContentsEntry(0).getContentArray(0).getC(1).getSection(0)
                  .getIcsContentCount() == 4, "Watch later not duplicated in playlists");
            check(field(item(root, 1, 0), 79129962) != null, "create playlist preserved");
            ProtoReader row = field(item(root, 1, 2), 48602820);
            text(row, 1, "Playlist");
            text(row, 2, "5 videos");
            ProtoReader square = field(field(row, 3), 72426385);
            ProtoReader thumbnail = field(field(square, 1), 1);
            check(thumbnail.readTag() == 10 && thumbnail.readString().equals("https://example.com/image.jpg"),
                  "square crop image source");
            navigation(row, "VLPL1");
            ProtoReader liked = field(item(root, 1, 1), 48602820);
            text(liked, 1, "Liked videos");
            text(liked, 2, "1,297 videos");
            ProtoReader icon = field(field(field(liked, 3), 94583035), 1);
            check(icon.readTag() == 8 && icon.readInt32() == 16, "liked icon");
            navigation(liked, "VLLL");
            ProtoReader empty = field(item(root, 1, 3), 48602820);
            text(empty, 1, "Empty");
            text(empty, 2, "No videos");
            ProtoReader fallback = field(field(field(field(empty, 3), 72426385), 1), 1);
            check(fallback.readTag() == 10 && fallback.readString().equals(DEFAULT_PLAYLIST_THUMB),
                  "empty playlist thumbnail fallback");
            navigation(empty, "VLPL2");
            byte[] raw = root.getContents(0).getBrowseData(0).getTab(0).getTabRender(0)
                .getContentsEntry(0).getContentArray(0).getC(1).getSection(0)
                .getIcsContent(2).toByteArray();
            check(Arrays.equals(raw, VideoListProto.ItemSectionRenderer.IcsContents.parseFrom(raw).toByteArray()),
                  "compact list round trip");
        }
        setClientVersion(12, "12.45.56");
        VideoListProto.Root old = VideoListProto.Root.parseFrom(library(playlists, true, "UCowner"));
        check(field(item(old, 0, 3), 79129962) != null, "older client keeps compact link");
        check(field(item(old, 0, 3), 48602820) == null, "older client does not get new renderer");
        setClientVersion(14, "14.38.53");
        VideoListProto.Root noPlaylists = VideoListProto.Root.parseFrom(
                library(Collections.<String[]>emptyList(), true, ""));
        shortcut(noPlaylists, 2, "My videos", 658, null, null);
        shortcut(noPlaylists, 4, "Watch later", 3, "VLWL", null);
        check(library(Collections.<String[]>emptyList(), false, "").length == 0,
              "signed-out library keeps existing fallback");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "LibraryRowsCheck.java"
    test.write_text(java)
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test)],
                   check=True)
    subprocess.run(["java", "-cp", str(directory), "LibraryRowsCheck"], check=True)
print("Library row checks passed")
