#!/usr/bin/env python3
"""Check the 2019 Home shortcuts and their native navigation without Gradle."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
proto_dir = root / "app/src/main/java/com/viitube/proxy/proto"
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiResponses.java").read_text()
endpoint = (root / "app/src/main/java/com/viitube/proxy/YoutubeiEndpoint.java").read_text()


def extract(signature, start=0):
    start = source.index(signature, start)
    return source[start:source.index("\n    }", start) + len("\n    }")]


tab = "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs tab("
second_tab = source.index(tab, source.index(tab) + 1)
java = """
import com.viitube.proxy.proto.*;
import java.util.*;
class HomeShortcutsCheck {
    static final int PIVOT_BAR_VERSION = 12;
    static boolean client2019;
    static boolean isClient143853() { return client2019; }
    static String tr(String s) { return s; }
    static class InnertubeEndpoint {
        static class Video {
            String id;
            Video(String id) { this.id = id; }
        }
    }
    static class HomeExtras {
        List<InnertubeEndpoint.Video> subscriptionVideos = new ArrayList<>();
        List<String[]> channels = new ArrayList<>();
    }
    static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs homeShelves(
            List<InnertubeEndpoint.Video> videos, long now, Map<String, String> avatars,
            int icon, boolean signedIn, HomeExtras extras) {
        return tab("FEwhat_to_watch", "Home", true, icon, videoSections(videos, now));
    }
    static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs accountTab(
            boolean signedIn, HomeExtras extras) {
        return tab("FEaccount", "Account", false, 0, tabContent());
    }
    static ProtoMessage channelBar(List<String[]> channels) { return null; }
    static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
            .ContentEntry.ContentData.ContentActualData videoSections(
                    List<InnertubeEndpoint.Video> videos, long now) {
        return videoSections(videos, now, false, Collections.emptyMap());
    }
    static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
            .ContentEntry.ContentData.ContentActualData videoSections(
                    List<InnertubeEndpoint.Video> videos, long now, boolean cards, Map<String, String> avatars) {
        var content = tabContent();
        for (InnertubeEndpoint.Video video : videos) {
            content.addSection(new VideoListProto.ItemSectionRenderer().addIcsContent(
                new VideoListProto.ItemSectionRenderer.IcsContents().addVideo(
                    new VideoListProto.CompactVideoRenderer().setVideoId(video.id))));
        }
        return content;
    }
""" + "\n".join((
    extract("    private static VideoListProto.TextRuns browseRuns(String text)"),
    extract("    private static VideoListProto.BrowseNavigation browseNavigation("),
    extract("    private static VideoListProto.Root browseRoot()"),
    extract(tab),
    extract(tab, second_tab),
    extract("    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry.ContentData sectionList("),
    extract("    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer\n            .ContentEntry.ContentData.ContentActualData tabContent()"),
    extract("    private static byte[] finishBrowse("),
    extract("    private static VideoListProto.Root.HeaderRender textHeader("),
    extract("    private static VideoListProto.AccountTabLink browseLink("),
    extract("    static byte[] home(int clientMajorVersion,"),
    extract("    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer\n            .ContentEntry.ContentData.ContentActualData homeShortcuts()"),
)) + """
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static byte[] field(byte[] bytes, int number) throws Exception {
        ProtoReader reader = new ProtoReader(bytes, 0, bytes.length);
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if ((tag >>> 3) == number) return reader.readBytes();
            reader.skip(tag);
        }
        return null;
    }
    static String stringField(byte[] bytes, int number) throws Exception {
        ProtoReader reader = new ProtoReader(bytes, 0, bytes.length);
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if ((tag >>> 3) == number) return reader.readString();
            reader.skip(tag);
        }
        return null;
    }
    static void fallback(byte[] deepLink, int fieldNumber) throws Exception {
        VideoListProto.BrowseNavigation nav = VideoListProto.BrowseNavigation.parseFrom(
                field(deepLink, fieldNumber));
        check(nav.hasUrl() && nav.getUrl().getUrl().equals("https://music.youtube.com/"), "browser fallback");
    }
    public static void main(String[] args) throws Exception {
        List<InnertubeEndpoint.Video> videos = Arrays.asList(
                new InnertubeEndpoint.Video("one"), new InnertubeEndpoint.Video("two"));
        for (boolean signedIn : new boolean[]{true, false}) {
            for (int version : new int[]{13, 14, 15}) {
                client2019 = version == 14;
                byte[] result = home(version, videos, videos, 0, Collections.emptyMap(), signedIn, new HomeExtras());
                var tab = VideoListProto.Root.parseFrom(result).getContents(0).getBrowseData(0)
                        .getTab(0).getTabRender(0).getContentsEntry(0).getContentArray(0);
                check(tab.getCCount() == (client2019 ? 2 : 1), "only 2019 Home has shortcut section");
                var feed = tab.getC(client2019 ? 1 : 0);
                check(feed.getSectionCount() == 2, "feed videos retained");
                check(feed.getSection(0).getIcsContent(0).getVideo(0).getVideoId().equals("one")
                        && feed.getSection(1).getIcsContent(0).getVideo(0).getVideoId().equals("two"),
                        "feed order retained");
                if (!client2019) continue;
                var section = tab.getC(0).getSection(0);
                check(section.getIcsContentCount() == 2, "two native rows");
                var music = section.getIcsContent(0).getAccountLink(0);
                var originals = section.getIcsContent(1).getAccountLink(0);
                check(music.getText(0).getRun(0).getText().equals("Music app")
                        && music.getIconData().getIconType() == 448, "Music title and native icon");
                check(originals.getText(0).getRun(0).getText().equals("Originals")
                        && originals.getIconData().getIconType() == 401, "Originals title and native icon");
                byte[] deep = music.getNavigation().getAppDeepLink();
                check(stringField(deep, 1).equals("com.google.android.apps.youtube.music"), "Music package");
                check(stringField(deep, 2).equals("https://music.youtube.com/"), "Music URI");
                fallback(deep, 4);
                check(field(deep, 5) == null, "fallback is not invoked twice");
                check(Arrays.equals(music.toByteArray(), VideoListProto.AccountTabLink
                        .parseFrom(music.toByteArray()).toByteArray()), "deep link survives round trip");
                check(originals.getNavigation().getData().getBrowseId().equals("UCqVDpXKLmKeBU_yyt_QkItQ")
                        && originals.getNavigation().getData().getCanonicalBaseUrl()
                        .equals("/channel/UCqVDpXKLmKeBU_yyt_QkItQ"), "Originals channel navigation");
            }
        }
    }
}
"""

assert endpoint.count('YoutubeiResponses.isClient143853() ? "_shortcuts1" : ""') == 2
with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "HomeShortcutsCheck.java"
    test.write_text(java)
    log = directory / "android/util/Log.java"
    log.parent.mkdir(parents=True)
    log.write_text("package android.util; public class Log { "
                   "public static int w(String t, String m, Throwable e) { return 0; } "
                   "public static int i(String t, String m) { return 0; } }")
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")),
                    str(log), str(test)], check=True)
    subprocess.run(["java", "-cp", str(directory), "HomeShortcutsCheck"], check=True)
