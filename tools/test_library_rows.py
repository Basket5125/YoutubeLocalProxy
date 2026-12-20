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
    static final int ICON_SHARE = 100, ICON_ADDTO = 46, ADD_TO_PLAYLIST_ENDPOINT = 69487224;
    static final int SHELF_COLLAPSED = 3, SHELF_MAX = 9, VERTICAL_LIST = 51431404, SHELF_VIDEO = 60373625;
    static final int CREATE_PLAYLIST_ENDPOINT = 85650004;
    static final String DEFAULT_PLAYLIST_THUMB = "https://i.ytimg.com/img/no_thumbnail.jpg";
    static final String ADD_ICON_URL = "http://127.0.0.1:8080/proxy/icon/add.png";
    static class IconEndpoint { static final int BLUE = 0xff167ac6; }
    static class YouTubeAuth { static boolean signedIn() { return true; } }
    static class InnertubeEndpoint {
        static class Video {
            String id, title, channel = "Channel", views = "123", published = "", duration = "1:23", thumbnail = "";
            Video(String id, String title) { this.id = id; this.title = title; }
        }
    }
    static String tr(String s) { return s; }
    static boolean isPolish() { return false; }
    static byte[] library() { return new byte[0]; }
    static long parseCount(String s) { return Long.parseLong(s); }
    static String shortCount(long n, String unit) { return n + " " + unit; }
    static String relativeTime(String s, long now) { return s; }
    static String lengthText(String s) { return s; }
    static String hqThumbnail(String id) { return "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg"; }
""" + "\n".join(extract(s) for s in (
    "    static void setClientVersion(int major, String version) {",
    "    static boolean isClient143853() {",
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
    "    private static VideoListProto.AccountTabLink browseLink(",
    "    static String unwatchedCount(",
    "    private static VideoListProto.ItemSectionRenderer.IcsContents libraryShortcut(",
    "    static String videoCount(",
    "    static byte[] library(List<String[]> playlists, boolean signedIn, String ownChannel,",
    "    static byte[] library(List<String[]> playlists, boolean signedIn, String ownChannel,\n                          List<InnertubeEndpoint.Video> history, long now, int sort) {",
    "    private static byte[] librarySectionSeparator(",
    "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer\n            .ContentEntry.ContentData.ContentActualData libraryRecent(",
    "    private static byte[] creatorShelfVideo(InnertubeEndpoint.Video video, String creatorName, long now,\n",
    "    private static byte[] shelfVideo(",
    "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer\n            .ContentEntry.ContentData.ContentActualData shelfPart(String title, String subtitle,\n                                                                  String avatar, String channelId,",
    "    private static boolean shareIntentKnown() {",
    "    static byte[] videoMenu(",
    "    private static byte[] formattedBytes(",
    "    private static byte[] stringField(",
    "    private static AndroidFullNextProto.ButtonEndpoint shareEndpoint(",
    "    private static AndroidFullNextProto.ButtonEndpoint nativeShareEndpoint(",
    "    private static byte[] rawField(",
    "    private static byte[] iconBytes(",
)) + """
    static final String SORT_PARAMS = "vtpsort:";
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
    static ProtoReader recentList(byte[] response) throws Exception {
        ProtoReader r = reader(response);
        for (int n : new int[]{9, 58173949, 1, 58174010, 4, 49399797, 1, 50195462, 1, 88962895})
            r = field(r, n);
        return r;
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
        if (isClient143853() && subtitle != null) {
            ProtoReader row = field(item(root, 0, index), 48602820);
            check(row != null, title + " is a two-line native row");
            text(row, 1, title);
            text(field(item(root, 0, index), 48602820), 2, subtitle);
            ProtoReader icons = field(field(field(item(root, 0, index), 48602820), 3), 94583035);
            icons = field(icons, 1);
            check(icons.readTag() == 8 && icons.readInt32() == icon, title + " icon");
            ProtoReader nav = field(field(item(root, 0, index), 48602820), 4);
            check((destination == null) == (nav == null), title + " navigation");
            if (destination != null) navigation(field(item(root, 0, index), 48602820), destination);
            return;
        }
        ProtoReader row = field(item(root, 0, index), 79129962);
        check(row != null && field(item(root, 0, index), 48602820) == null, title + " is a slim account link");
        ProtoReader icons = field(field(item(root, 0, index), 79129962), 1);
        check(icons.readTag() == 8 && icons.readInt32() == icon, title + " icon");
        text(field(item(root, 0, index), 79129962), 3, title);
        check((destination == null) == (field(field(item(root, 0, index), 79129962), 4) == null),
                title + " navigation");
        if (subtitle != null) text(field(item(root, 0, index), 79129962), 13, subtitle);
        else check(field(field(item(root, 0, index), 79129962), 13) == null, title + " no fake subtitle");
    }
    static byte[] library(List<String[]> playlists, boolean signedIn, String channel) {
        return library(playlists, signedIn, channel, Collections.<InnertubeEndpoint.Video>emptyList(), 0);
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
            shortcut(root, 4, "Watch later", 3, "VLWL", "2 unwatched videos");
            check(root.getContents(0).getBrowseData(0).getTab(0).getTabRender(0)
                  .getContentsEntry(0).getContentArray(0).getC(1).getSection(0)
                  .getIcsContentCount() == 4, "Watch later not duplicated in playlists");
            check(field(item(root, 1, 0), 79129962) != null, "create playlist preserved");
            if (isClient143853()) {
                ProtoReader playlistSpacing = field(reader(groups.getC(0).getSection(0).toByteArray()), 10);
                check(playlistSpacing != null && playlistSpacing.readTag() == 8
                        && playlistSpacing.readBool(), "native spacing separator enabled");
                check(playlistSpacing.readTag() == 21
                        && Float.intBitsToFloat(playlistSpacing.readFixed32()) == 4f,
                        "small gap below Watch later");
                check(playlistSpacing.readTag() == 29
                        && Float.intBitsToFloat(playlistSpacing.readFixed32()) == 12f,
                        "larger gap before Playlists header");
            }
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
        List<InnertubeEndpoint.Video> history = Arrays.asList(
                new InnertubeEndpoint.Video("first", "First video"),
                new InnertubeEndpoint.Video("second", "Second video"));
        byte[] response = library(playlists, true, "UCowner", history, 0);
        VideoListProto.Root recent = VideoListProto.Root.parseFrom(response);
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData groups = recent.getContents(0).getBrowseData(0).getTab(0)
                    .getTabRender(0).getContentsEntry(0).getContentArray(0);
        check(groups.getCCount() == 3 && groups.getC(0).getSectionCount() == 1
                && groups.getC(1).getSectionCount() == 1 && groups.getC(2).getSectionCount() == 1,
                "recent, shortcuts and playlists are separate ordered sections");
        byte[] sectionBytes = groups.getC(0).getSection(0).toByteArray();
        ProtoReader separator = field(reader(sectionBytes), 10);
        check(separator != null && separator.readTag() == 8 && separator.readBool(),
                "native Recent separator enabled");
        check(separator.readTag() == 21 && Float.intBitsToFloat(separator.readFixed32()) == 0f,
                "Recent separator has no top inset");
        check(separator.readTag() == 29 && Float.intBitsToFloat(separator.readFixed32()) == 8f,
                "space above History");
        ProtoReader playlistSpacing = field(reader(groups.getC(1).getSection(0).toByteArray()), 10);
        check(playlistSpacing != null && playlistSpacing.readTag() == 8 && playlistSpacing.readBool(),
                "native separator after History shelf");
        check(playlistSpacing.readTag() == 21 && Float.intBitsToFloat(playlistSpacing.readFixed32()) == 4f,
                "small gap below Watch later");
        check(playlistSpacing.readTag() == 29 && Float.intBitsToFloat(playlistSpacing.readFixed32()) == 12f,
                "larger gap before Playlists header");
        ProtoReader recentHeader = field(field(recentList(response), 4), 120280839);
        text(recentHeader, 1, "Recent");
        ProtoReader list = recentList(response);
        for (String id : new String[]{"first", "second"}) {
            ProtoReader wrapper = field(list, 1);
            check(wrapper.readTag() == (120168182 << 3 | 2), "native video card");
            byte[] cardBytes = wrapper.readBytes();
            ProtoReader card = reader(cardBytes);
            ProtoReader thumb = field(field(card, 2), 1);
            check(thumb.readTag() == 10 && thumb.readString().contains("/" + id + "/"), "thumbnail");
            text(card, 3, id.equals("first") ? "First video" : "Second video");
            text(card, 4, "Channel");
            check(field(reader(cardBytes), 5) == null, "recent card omits unrelated views and age");
            text(card, 6, "1:23");
            ProtoReader watch = field(field(card, 7), 48687757);
            check(watch.readTag() == 10 && watch.readString().equals(id), "watch endpoint");
            check(field(card, 14) != null, "recent video menu");
            text(field(field(reader(cardBytes), 12), 121720768), 1, "1:23");
        }
        check(field(list, 1) == null, "recent item count");
        List<InnertubeEndpoint.Video> many = new ArrayList<InnertubeEndpoint.Video>(history);
        for (int i = 0; i < 10; i++) many.add(new InnertubeEndpoint.Video("v" + i, "Video"));
        ProtoReader limited = recentList(library(playlists, true, "UCowner", many, 0));
        for (int i = 0; i < 9; i++) check(field(limited, 1) != null, "shelf item " + i);
        check(field(limited, 1) == null, "shelf limit");
        VideoListProto.Root sorted = VideoListProto.Root.parseFrom(library(playlists, true, "UCowner",
                Collections.<InnertubeEndpoint.Video>emptyList(), 0, 1));
        text(field(item(sorted, 1, 1), 48602820), 1, "Empty");
        text(field(item(sorted, 1, 2), 48602820), 1, "Liked videos");
        text(field(item(sorted, 1, 3), 48602820), 1, "Playlist");
        ProtoReader sortList = reader(library(playlists, true, "UCowner",
                Collections.<InnertubeEndpoint.Video>emptyList(), 0, 1));
        for (int n : new int[]{9, 58173949, 1, 58174010, 4, 49399797}) sortList = field(sortList, n);
        field(sortList, 1);
        ProtoReader sortSection = field(field(sortList, 1), 50195462);
        ProtoReader header = field(field(sortSection, 5), 199213812);
        text(header, 1, "Playlists");
        ProtoReader menu = field(field(header, 2), 76818770);
        ProtoReader recentOption = field(menu, 1);
        check(recentOption.readTag() == 10 && recentOption.readString().equals("Recently added"),
                "recent sort option");
        ProtoReader recentNav = field(field(recentOption, 5), 48687626);
        check(recentNav.readTag() == 18 && recentNav.readString().equals("FElibrary"), "recent sort destination");
        check(recentNav.readTag() == 26 && recentNav.readString().equals("vtpsort:0"), "recent sort params");
        ProtoReader azOption = field(menu, 1);
        check(azOption.readTag() == 10 && azOption.readString().equals("A-Z"), "A-Z sort option");
        check(azOption.readTag() == 16 && azOption.readBool(), "A-Z selected");
        ProtoReader azNav = field(field(azOption, 5), 48687626);
        check(azNav.readTag() == 18 && azNav.readString().equals("FElibrary"), "A-Z sort destination");
        check(azNav.readTag() == 26 && azNav.readString().equals("vtpsort:1"), "A-Z sort params");
        check(unwatchedCount("1").equals("1 unwatched video"), "singular unwatched count");
        check(unwatchedCount("0").equals("No unwatched videos"), "zero unwatched count");
        setClientVersion(12, "12.45.56");
        VideoListProto.Root oldWithHistory = VideoListProto.Root.parseFrom(library(playlists, true, "UCowner", history, 0));
        check(oldWithHistory.getContents(0).getBrowseData(0).getTab(0).getTabRender(0)
                .getContentsEntry(0).getContentArray(0).getCCount() == 1, "no recent on older clients");
        setClientVersion(14, "14.38.53");
        check(library(Collections.<String[]>emptyList(), false, "", history, 0).length == 0,
                "signed-out history is not shown");
        VideoListProto.Root signedOut = VideoListProto.Root.parseFrom(library(playlists, false, "", history, 0));
        check(signedOut.getContents(0).getBrowseData(0).getTab(0).getTabRender(0)
                .getContentsEntry(0).getContentArray(0).getC(0).getSectionCount() == 1,
                "signed-out playlists do not show account history");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "LibraryRowsCheck.java"
    test.write_text(java)
    base64 = directory / "Base64.java"
    base64.write_text("""package android.util;
public class Base64 {
    public static final int URL_SAFE = 8, NO_WRAP = 2;
    public static String encodeToString(byte[] data, int flags) {
        return java.util.Base64.getUrlEncoder().encodeToString(data);
    }
}
""")
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test), str(base64)],
                   check=True)
    subprocess.run(["java", "-cp", str(directory), "LibraryRowsCheck"], check=True)
print("Library row checks passed")
