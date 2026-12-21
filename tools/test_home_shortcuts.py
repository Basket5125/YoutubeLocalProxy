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

def extract_endpoint(signature):
    start = endpoint.index(signature)
    return endpoint[start:endpoint.index("\n    }", start) + len("\n    }")]


tab = "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs tab("
second_tab = source.index(tab, source.index(tab) + 1)
route_start = endpoint.index('        if ("FEwhat_to_watch".equals(id) && YoutubeiResponses.isClient143853()')
route = endpoint[route_start:endpoint.index(
    "\n        YoutubeiResponses.HomeExtras homeTopics", route_start)]
java = """
import com.viitube.proxy.proto.*;
import java.util.*;
class HomeShortcutsCheck {
    static final int PIVOT_BAR_VERSION = 12;
    static final String HOME_TOPIC_PARAMS = "vtphome:";
    static final String[] TRENDING_CATEGORIES = {"Music", "Gaming", "News", "Movies"};
    static boolean client2019;
    static boolean isClient143853() { return client2019; }
    static String tr(String s) { return s; }
    static class InnertubeEndpoint {
        static String searched = "";
        static boolean fail = false;
        static boolean empty = false;
        static class SearchPage { List<Video> videos = new ArrayList<>(); }
        static List<Video> recentlyUploaded(int count, Config config) throws Exception {
            if (fail) throw new Exception("search unavailable");
            searched = "recent";
            return Arrays.asList(new Video("recent"));
        }
        static SearchPage searchPage(String query, int start, int count, Config config, Context context)
                throws Exception {
            if (fail) throw new Exception("search unavailable");
            searched = query;
            SearchPage page = new SearchPage();
            if (!empty) page.videos.add(new Video("filtered"));
            return page;
        }
        static class Video {
            String id;
            Video(String id) { this.id = id; }
        }
    }
    static class HomeExtras {
        List<String> topics = new ArrayList<>();
        String selectedTopic = "";
        boolean showHomeShortcuts = true;
        List<ChannelEndpoint.Post> posts = new ArrayList<>();
        List<InnertubeEndpoint.Video> subscriptionVideos = new ArrayList<>();
        List<String[]> channels = new ArrayList<>();
        String continuation;
    }
    static class ChannelEndpoint { static class Post {} }
    static class HomePosts {
        List<ChannelEndpoint.Post> items = Collections.emptyList();
        boolean complete = true;
    }
    static HomePosts homePosts(List<InnertubeEndpoint.Video> videos, Config config) {
        return new HomePosts();
    }
    static VideoListProto.CommunityPostThreadRenderer communityPost(ChannelEndpoint.Post post) {
        return new VideoListProto.CommunityPostThreadRenderer();
    }
    static class YoutubeiResponses {
        static final String HOME_TOPIC_PARAMS = HomeShortcutsCheck.HOME_TOPIC_PARAMS;
        static class HomeExtras extends HomeShortcutsCheck.HomeExtras {}
        static boolean isClient143853() { return client2019; }
        static byte[] home(int version, List<InnertubeEndpoint.Video> videos, List<InnertubeEndpoint.Video> second,
                long now, Map<String, String> avatars, boolean signedIn, HomeExtras extras) {
            return HomeShortcutsCheck.home(version, videos, second, now, avatars, signedIn, extras);
        }
        static byte[] homeWithInboxBadge(byte[] response, int version, boolean signedIn) { return response; }
    }
    static class YouTubeAuth {
        static boolean signedIn() { return false; }
        static String accountName() { return ""; }
    }
    static class Config {
        static boolean shortcuts = true;
        boolean getBool(String key, boolean fallback) {
            check(key.equals("home_music_originals") && fallback, "shortcut setting and default");
            return shortcuts;
        }
    }
    static class Context {}
    static class Request {
        String params;
        Request(String params) { this.params = params; }
        String getParams() { return params; }
    }
    static class TasteProfile {
        static TasteProfile get(Context context) { return new TasteProfile(); }
        List<String> searches(int count) { return Arrays.asList("Space"); }
    }
    static final long PROFILE_MAX_AGE_MS = 30000;
    static final Map<String, byte[]> cache = new HashMap<>();
    static byte[] cached(Context context, String key, long age) { return cache.get(key); }
    static void store(Context context, String key, byte[] answer) { cache.put(key, answer); }
    static String feedCardCacheSuffix() { return ""; }
    static Map<String, String> feedAvatars(List<InnertubeEndpoint.Video> videos, Config config) {
        return Collections.emptyMap();
    }
    static byte[] protobuf(byte[] answer) { return answer; }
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
    extract("    private static byte[] rawField("),
    extract("    private static byte[] iconBytes("),
    extract("    private static VideoListProto.Root browseRoot()"),
    extract(tab),
    extract(tab, second_tab),
    extract("    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry.ContentData sectionList("),
    extract("    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer\n            .ContentEntry.ContentData.ContentActualData tabContent()"),
    extract("    private static byte[] finishBrowse("),
    extract("    private static VideoListProto.Root.HeaderRender textHeader("),
    extract("    private static VideoListProto.AccountTabLink browseLink("),
    extract("    static byte[] home(int clientMajorVersion,"),
    extract("    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer\n            .ContentEntry.ContentData.ContentActualData homeVideoSections("),
    extract("    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer\n            .ContentEntry.ContentData.ContentActualData homeTopics("),
    extract("    private static byte[] homeTopicChip("),
    extract("    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer\n            .ContentEntry.ContentData.ContentActualData homeShortcuts()"),
    extract("    private static byte[] homeShortcutButton("),
    extract_endpoint("    private static YoutubeiResponses.HomeExtras homeTopicExtras("),
)) + """
    static byte[] routedTopic(String id, Request request) throws Exception {
        int version = 14;
        String gl = "US";
        long now = 0;
        Config config = new Config();
        Context context = new Context();
""" + route + """
        return null;
    }
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static byte[] field(byte[] bytes, int number) throws Exception {
        return field(bytes, number, 0);
    }
    static byte[] field(byte[] bytes, int number, int occurrence) throws Exception {
        ProtoReader reader = new ProtoReader(bytes, 0, bytes.length);
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if ((tag >>> 3) == number && occurrence-- == 0) return reader.readBytes();
            reader.skip(tag);
        }
        return null;
    }
    static int integer(byte[] bytes, int number) throws Exception {
        ProtoReader reader = new ProtoReader(bytes, 0, bytes.length);
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if ((tag >>> 3) == number) return reader.readInt32();
            reader.skip(tag);
        }
        return 0;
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
                HomeExtras extras = homeTopicExtras("", new Config());
                byte[] result = home(version, videos, videos, 0, Collections.emptyMap(), signedIn, extras);
                var tab = VideoListProto.Root.parseFrom(result).getContents(0).getBrowseData(0)
                        .getTab(0).getTabRender(0).getContentsEntry(0).getContentArray(0);
                check(tab.getCCount() == (client2019 ? 3 : 1), "only 2019 Home has native controls");
                var feed = tab.getC(client2019 ? 2 : 0);
                check(feed.getSectionCount() == 2, "feed videos retained");
                check(feed.getSection(0).getIcsContent(0).getVideo(0).getVideoId().equals("one")
                        && feed.getSection(1).getIcsContent(0).getVideo(0).getVideoId().equals("two"),
                        "feed order retained");
                if (!client2019) continue;
                var section = tab.getC(1).getSection(0);
                check(section.getIcsContentCount() == 1, "one native horizontal row");
                var contents = section.getIcsContent(0);
                check(contents.getAccountLinkCount() == 0, "no gray-tinted compact links");
                byte[] buttons = contents.getHorizontalButtons();
                // aqwb's APK message descriptor encodes its button field as U+EB11, U+1F11.
                int apkButtonField = (0xEB11 & 0x1FFF) | (0x1F11 << 13);
                byte[] music = field(field(buttons, 1), apkButtonField);
                byte[] originals = field(field(buttons, 1, 1), apkButtonField);
                check(music != null && originals != null, "APK button wrapper field");
                check(field(buttons, 1, 2) == null, "exactly two buttons");
                check(stringField(field(field(music, 5), 1), 1).equals("Music app")
                        && integer(field(music, 8), 1) == 448, "Music title and native red icon");
                check(stringField(field(field(originals, 5), 1), 1).equals("Originals")
                        && integer(field(originals, 8), 1) == 401, "Originals title and native red icon");
                check(integer(music, 1) == 17 && integer(originals, 1) == 17,
                        "native transparent button backdrop");
                check(field(buttons, 2) == null && field(music, 20) == null,
                        "native theme without custom tint or palette");
                byte[] separator = field(section.toByteArray(), 10);
                check(integer(separator, 1) == 1, "explicit separator layout");
                ProtoReader separatorReader = new ProtoReader(separator, 0, separator.length);
                while (separatorReader.hasMore()) {
                    int tag = separatorReader.readTag();
                    if ((tag >>> 3) == 2) check(separatorReader.readFixed32() == 0, "no thick divider");
                    else separatorReader.skip(tag);
                }
                byte[] deep = VideoListProto.BrowseNavigation.parseFrom(field(music, 9)).getAppDeepLink();
                check(stringField(deep, 1).equals("com.google.android.apps.youtube.music"), "Music package");
                check(stringField(deep, 2).equals("https://music.youtube.com/"), "Music URI");
                fallback(deep, 4);
                check(field(deep, 5) == null, "fallback is not invoked twice");
                check(Arrays.equals(contents.toByteArray(), VideoListProto.ItemSectionRenderer.IcsContents
                        .parseFrom(contents.toByteArray()).toByteArray()), "native row survives round trip");
                var originalsNavigation = VideoListProto.BrowseNavigation.parseFrom(field(originals, 9));
                check(originalsNavigation.getData().getBrowseId().equals("UCqVDpXKLmKeBU_yyt_QkItQ")
                        && originalsNavigation.getData().getCanonicalBaseUrl()
                        .equals("/channel/UCqVDpXKLmKeBU_yyt_QkItQ"), "Originals channel navigation");
                byte[] cloud = tab.getC(0).getChipCloud();
                byte[] all = field(field(cloud, 1), 91394224);
                byte[] baking = field(field(cloud, 1, 1), 91394224);
                check(integer(cloud, 5) == 1 && integer(field(all, 1), 1) == 6, "native scrolling filter backdrop");
                check(integer(all, 9) == 1 && integer(baking, 9) == 0, "All selected by default");
                var allNavigation = VideoListProto.BrowseNavigation.parseFrom(field(all, 3));
                check(allNavigation.getData().getBrowseId().equals("FEwhat_to_watch")
                        && allNavigation.getData().getParams().isEmpty(), "All restores Home");
                var bakingNavigation = VideoListProto.BrowseNavigation.parseFrom(field(baking, 3));
                check(bakingNavigation.getData().getParams().equals("vtphome:Baking"), "topic filter endpoint");
                check(Arrays.equals(tab.getC(0).toByteArray(), VideoListProto.Root.ResponseBody
                        .SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry.ContentData.ContentActualData
                        .parseFrom(tab.getC(0).toByteArray()).toByteArray()), "chip cloud round trip");
            }
        }
        HomeExtras selected = homeTopicExtras("Movies", new Config());
        check(selected.topics.equals(Arrays.asList("Baking", "DIY Projects", "Recently Uploaded",
                "Music", "Gaming", "News", "Movies")), "fixed ordered topics without search history");
        byte[] selectedCloud = homeTopics(selected).getChipCloud();
        check(integer(field(field(selectedCloud, 1), 91394224), 9) == 0
                && integer(field(field(selectedCloud, 1, 7), 91394224), 9) == 1, "selected topic chip");
        String[] labels = {"All", "Baking", "DIY Projects", "Recently Uploaded", "Music", "Gaming", "News", "Movies"};
        for (int i = 0; i < labels.length; i++) {
            byte[] chip = field(field(selectedCloud, 1, i), 91394224);
            check(stringField(field(field(chip, 2), 1), 1).equals(labels[i]), "chip order and label");
        }
        check(field(selectedCloud, 1, labels.length) == null, "no search-history chips");
        client2019 = true;
        List<InnertubeEndpoint.Video> many = Arrays.asList(
                new InnertubeEndpoint.Video("1"), new InnertubeEndpoint.Video("2"),
                new InnertubeEndpoint.Video("3"), new InnertubeEndpoint.Video("4"),
                new InnertubeEndpoint.Video("5"), new InnertubeEndpoint.Video("6"),
                new InnertubeEndpoint.Video("7"));
        HomeExtras withPosts = homeTopicExtras("", new Config());
        withPosts.posts.add(new ChannelEndpoint.Post());
        withPosts.posts.add(new ChannelEndpoint.Post());
        withPosts.posts.add(new ChannelEndpoint.Post());
        var mixed = VideoListProto.Root.parseFrom(home(14, many, many, 0, Collections.emptyMap(),
                false, withPosts)).getContents(0).getBrowseData(0).getTab(0).getTabRender(0)
                .getContentsEntry(0).getContentArray(0).getC(2);
        check(mixed.getSectionCount() == 9, "one post after every three videos");
        for (int i = 0; i < 9; i++) {
            var item = mixed.getSection(i).getIcsContent(0);
            if (i == 3 || i == 7) check(item.getPostCount() == 1, "native post position");
            else check(item.getVideoCount() == 1, "video order preserved around posts");
        }
        withPosts.posts.clear();
        withPosts.posts.add(new ChannelEndpoint.Post());
        mixed = VideoListProto.Root.parseFrom(home(14, many, many, 0, Collections.emptyMap(),
                false, withPosts)).getContents(0).getBrowseData(0).getTab(0).getTabRender(0)
                .getContentsEntry(0).getContentArray(0).getC(2);
        check(mixed.getSectionCount() == 8 && mixed.getSection(3).getIcsContent(0).getPostCount() == 1,
                "remaining videos retained when posts run out");
        byte[] filtered = routedTopic("FEwhat_to_watch", new Request("vtphome:Baking"));
        check(InnertubeEndpoint.searched.equals("Baking"), "topic selection actually searches");
        var filteredData = VideoListProto.Root.parseFrom(filtered).getContents(0).getBrowseData(0)
                .getTab(0).getTabRender(0).getContentsEntry(0).getContentArray(0);
        check(filteredData.getC(2).getSection(0).getIcsContent(0).getVideo(0).getVideoId().equals("filtered"),
                "filtered videos replace Home");
        check(integer(field(field(filteredData.getC(0).getChipCloud(), 1, 1), 91394224), 9) == 1,
                "routed selection survives response");
        InnertubeEndpoint.searched = "";
        check(Arrays.equals(filtered, routedTopic("FEwhat_to_watch", new Request("vtphome:Baking")))
                && InnertubeEndpoint.searched.isEmpty(), "topic-specific cache");
        routedTopic("FEwhat_to_watch", new Request("vtphome:Music"));
        check(InnertubeEndpoint.searched.equals("Music"), "different topic does not reuse cache");
        routedTopic("FEwhat_to_watch", new Request("vtphome:Recently Uploaded"));
        check(InnertubeEndpoint.searched.equals("recent"), "recent uses upload-date sorting");
        Config.shortcuts = false;
        var noShortcuts = VideoListProto.Root.parseFrom(routedTopic("FEwhat_to_watch", new Request("vtphome:Baking")))
                .getContents(0).getBrowseData(0).getTab(0).getTabRender(0).getContentsEntry(0).getContentArray(0);
        check(noShortcuts.getCCount() == 2 && noShortcuts.getC(1).getSectionCount() == 1,
                "disabled row removed from filtered Home including cached responses");
        var plain = VideoListProto.Root.parseFrom(home(14, videos, videos, 0, Collections.emptyMap(),
                false, homeTopicExtras("", new Config()))).getContents(0).getBrowseData(0)
                .getTab(0).getTabRender(0).getContentsEntry(0).getContentArray(0);
        check(plain.getCCount() == 2 && plain.getC(0).getChipCloud() != null, "disabled row leaves chips and feed");
        Config.shortcuts = true;
        var restored = VideoListProto.Root.parseFrom(routedTopic("FEwhat_to_watch", new Request("vtphome:Baking")))
                .getContents(0).getBrowseData(0).getTab(0).getTabRender(0).getContentsEntry(0).getContentArray(0);
        check(restored.getCCount() == 3 && restored.getC(1).getSection(0).getIcsContent(0)
                .getHorizontalButtons() != null, "re-enabled row restored from correct cache");
        check(routedTopic("FEtrending", new Request("vtphome:Baking")) == null
                && routedTopic("FEwhat_to_watch", new Request("")) == null, "Home-only routing and All");
        client2019 = false;
        check(routedTopic("FEwhat_to_watch", new Request("vtphome:Baking")) == null, "other clients unchanged");
        client2019 = true;
        try {
            routedTopic("FEwhat_to_watch", new Request("vtphome:"));
            throw new AssertionError("invalid topic accepted");
        } catch (IllegalArgumentException expected) {}
        try {
            routedTopic("FEwhat_to_watch", new Request("vtphome:Space"));
            throw new AssertionError("historical search accepted");
        } catch (IllegalArgumentException expected) {}
        InnertubeEndpoint.fail = true;
        try {
            routedTopic("FEwhat_to_watch", new Request("vtphome:DIY Projects"));
            throw new AssertionError("search failure swallowed");
        } catch (Exception expected) { check(expected.getMessage().equals("search unavailable"), "surface errors"); }
        InnertubeEndpoint.fail = false;
        InnertubeEndpoint.empty = true;
        var emptyData = VideoListProto.Root.parseFrom(routedTopic("FEwhat_to_watch", new Request("vtphome:DIY Projects")))
                .getContents(0).getBrowseData(0).getTab(0).getTabRender(0).getContentsEntry(0).getContentArray(0);
        check(emptyData.getC(2).getSection(0).getIcsContent(0).getMessage(0)
                .getText().getRun(0).getText().equals("No videos found"), "native empty state");
    }
}
"""

assert endpoint.count('YoutubeiResponses.isClient143853() ? "_controls6postdetail_" + homeTopics.showHomeShortcuts : ""') == 2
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
