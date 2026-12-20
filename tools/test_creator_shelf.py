#!/usr/bin/env python3
"""Check the 2019 Trending creator shelf and channel selection without Gradle."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
proto_dir = root / "app/src/main/java/com/viitube/proxy/proto"
responses = (root / "app/src/main/java/com/viitube/proxy/YoutubeiResponses.java").read_text()
endpoint = (root / "app/src/main/java/com/viitube/proxy/YoutubeiEndpoint.java").read_text()


def extract(source, signature, start=0):
    start = source.index(signature, start)
    return source[start:source.index("\n    }", start) + len("\n    }")]


tab = "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs tab("
second_tab = responses.index(tab, responses.index(tab) + 1)
java = """
import com.viitube.proxy.proto.*;
import java.util.*;
class CreatorShelfCheck {
    static final String TAG = "test", CATEGORY_PARAMS = "vtpcat:";
    static boolean client2019 = true;
    static boolean isClient143853() { return client2019; }
    static String tr(String s) { return s; }
    static String relativeTime(String s, long now) { return s; }
    static String lengthText(String s) { return s; }
    static long parseCount(String s) { return Long.parseLong(s); }
    static String shortCount(long n, String unit) { return n + " " + unit; }
    static String hqThumbnail(String id) { return "https://example.com/" + id; }
    static class Config {}
    static class Context {}
    static class InnertubeEndpoint {
        static boolean complete = true;
        static boolean enrichVideos(List<Video> videos, Config config, Context context) { return complete; }
        static class Video {
            String id = "", title = "", channel = "", channelId = "", channelAvatar = "";
            String views = "0", published = "", duration = "", thumbnail = "";
            Video(String id, String title) { this.id = id; this.title = title; }
        }
    }
    static class ChannelEndpoint {
        static final Map<String, Uploads> channels = new HashMap<String, Uploads>();
        static final Set<String> failures = new HashSet<String>();
        static class Uploads { List<InnertubeEndpoint.Video> videos = new ArrayList<InnertubeEndpoint.Video>(); }
        static Uploads loadUploads(String id, int limit, Config config) throws Exception {
            if (failures.contains(id)) throw new Exception("unavailable");
            Uploads uploads = channels.get(id);
            return uploads == null ? new Uploads() : uploads;
        }
    }
    static class YoutubeiResponses {
        static class CreatorShelf {
            String channelId, channelName, avatar;
            List<InnertubeEndpoint.Video> videos;
            boolean metadataComplete;
        }
    }
    static final Map<String, String> NO_AVATARS = Collections.emptyMap();
    static byte[] videoMenu(String id, String title) { return null; }
    static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
            .ContentEntry.ContentData.ContentActualData videoSections(
                    List<InnertubeEndpoint.Video> videos, long now, boolean cards, Map<String, String> avatars) {
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData content = tabContent();
        for (InnertubeEndpoint.Video v : videos) {
            content.addSection(new VideoListProto.ItemSectionRenderer().addIcsContent(
                new VideoListProto.ItemSectionRenderer.IcsContents().addVideo(
                    new VideoListProto.CompactVideoRenderer().setVideoId(v.id))));
        }
        return content;
    }
""" + "\n".join((
    extract(responses, "    private static VideoListProto.TextRuns browseRuns("),
    extract(responses, "    private static VideoListProto.Thumbnails browseThumbnails("),
    extract(responses, "    private static VideoListProto.BrowseNavigation browseNavigation("),
    extract(responses, "    private static VideoListProto.Root browseRoot()"),
    extract(responses, tab),
    extract(responses, tab, second_tab),
    extract(responses, "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry.ContentData sectionList("),
    extract(responses, "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer\n            .ContentEntry.ContentData.ContentActualData tabContent()"),
    extract(responses, "    private static byte[] finishBrowse("),
    extract(responses, "    private static VideoListProto.Root.HeaderRender textHeader("),
    extract(responses, "    private static byte[] rawField("),
    extract(responses, "    static final class CreatorShelf {"),
    extract(responses, "    static byte[] videoList(String identifier, String title, List<InnertubeEndpoint.Video> videos,\n                            long now, boolean feedCards, java.util.Map<String, String> avatars,\n                            com.viitube.proxy.proto.ChannelBarProto bar,\n                            com.viitube.proxy.proto.ProtoMessage sectionHeader, CreatorShelf creator)"),
    extract(responses, "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer\n            .ContentEntry.ContentData.ContentActualData creatorShelfPart("),
    extract(responses, "    private static byte[] creatorShelfVideo("),
    extract(responses, "    private static byte[] creatorShelfVideo(InnertubeEndpoint.Video video, String creatorName, long now,\n"),
    extract(endpoint, "    private static YoutubeiResponses.CreatorShelf loadCreatorShelf("),
    extract(endpoint, "    private static boolean shouldLoadCreatorShelf("),
)) + """
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static ProtoReader reader(byte[] data) { return new ProtoReader(data, 0, data.length); }
    static ProtoReader field(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return r.readMessage();
            r.skip(tag);
        }
        return null;
    }
    static String text(ProtoReader r, int n) throws Exception {
        ProtoReader run = field(field(r, n), 1);
        check(run.readTag() == 10, "run text field");
        return run.readString();
    }
    static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
            .ContentEntry.ContentData result(String id, List<InnertubeEndpoint.Video> videos, CreatorShelf shelf)
            throws Exception {
        return VideoListProto.Root.parseFrom(videoList(id, id, videos, 0, false, NO_AVATARS, null, null, shelf))
            .getContents(0).getBrowseData(0).getTab(0).getTabRender(0).getContentsEntry(0).getContentArray(0);
    }
    static String videoId(VideoListProto.ItemSectionRenderer section) {
        return section.getIcsContent(0).getVideo(0).getVideoId();
    }
    public static void main(String[] args) throws Exception {
        String uc1 = "UC1111111111111111111111", uc2 = "UC2222222222222222222222";
        InnertubeEndpoint.Video one = new InnertubeEndpoint.Video("aaaaaaaaaaa", "One");
        InnertubeEndpoint.Video two = new InnertubeEndpoint.Video("bbbbbbbbbbb", "Two");
        InnertubeEndpoint.Video three = new InnertubeEndpoint.Video("ccccccccccc", "Three");
        InnertubeEndpoint.Video four = new InnertubeEndpoint.Video("fffffffffff", "Four");
        List<InnertubeEndpoint.Video> trending = Arrays.asList(one, two, three, four);
        InnertubeEndpoint.Video upload = new InnertubeEndpoint.Video("ddddddddddd", "Upload");
        upload.views = "1234"; upload.published = "2 days ago"; upload.duration = "4:00";
        CreatorShelf shelf = new CreatorShelf();
        shelf.channelId = uc2; shelf.channelName = "Creator"; shelf.avatar = "https://example.com/avatar";
        InnertubeEndpoint.Video secondUpload = new InnertubeEndpoint.Video("eeeeeeeeeee", "Another upload");
        shelf.videos = Arrays.asList(upload, secondUpload);
        var data = result("Trending", trending, shelf);
        check(data.getCCount() == 3 && data.getC(0).getSectionCount() == 3
                && data.getC(1).getSectionCount() == 1 && data.getC(1).getShelfCount() == 0
                && data.getC(2).getSectionCount() == 1, "carousel position without expandable shelf");
        check(data.getC(1).getSection(0).getIcsContent(0).getHorizontalCards() != null,
                "native horizontal card list survives parsing");
        check(videoId(data.getC(0).getSection(0)).equals(one.id)
                && videoId(data.getC(0).getSection(1)).equals(two.id)
                && videoId(data.getC(0).getSection(2)).equals(three.id)
                && videoId(data.getC(2).getSection(0)).equals(four.id), "feed order");
        check(result("Trending", Arrays.asList(one, two, three), shelf).getCCount() == 2,
                "shelf after exactly three videos without empty trailing section");
        check(result("Trending", trending, null).getCCount() == 1, "missing shelf");
        check(result("FEmusic", trending, shelf).getCCount() == 1, "music isolation");
        client2019 = false;
        check(result("Trending", trending, shelf).getCCount() == 1, "version isolation");
        client2019 = true;
        check(result("Trending", Arrays.asList(one), shelf).getCCount() == 1, "short feed");
        check(result("Trending", Arrays.asList(one, two), shelf).getCCount() == 1, "two-video feed");

        byte[] raw = creatorShelfPart(shelf, 0).toByteArray();
        ProtoReader contents = field(field(field(reader(raw), 50195462), 1), 88962895);
        ProtoReader header = field(field(contents, 4), 120280839);
        check(text(header, 1).equals("Creator"), "native header title");
        contents = field(field(field(reader(raw), 50195462), 1), 88962895);
        header = field(field(contents, 4), 120280839);
        ProtoReader avatar = field(field(field(header, 3), 100346611), 1);
        avatar = field(avatar, 1);
        check(avatar.readTag() == 10 && avatar.readString().equals(shelf.avatar), "avatar");
        contents = field(field(field(reader(raw), 50195462), 1), 88962895);
        header = field(field(contents, 4), 120280839);
        ProtoReader nav = field(field(header, 10), 48687626);
        check(nav.readTag() == 18 && nav.readString().equals(uc2), "channel navigation");
        contents = field(field(field(reader(raw), 50195462), 1), 88962895);
        header = field(field(contents, 4), 120280839);
        ProtoReader badge = field(field(header, 9), 90380189);
        check(text(badge, 1).equals("Creator on the Rise"), "native badge");
        ProtoReader list = field(field(field(reader(raw), 50195462), 1), 88962895);
        ProtoReader card = field(field(list, 1), 120168182);
        check(text(card, 3).equals("Upload"), "video title");
        check(text(card, 4).equals("Creator"), "creator below video title");
        card = field(field(list, 1), 120168182);
        check(text(card, 3).equals("Another upload"), "second card");
        check(text(card, 4).equals("Creator"), "creator on second card");
        byte[] cardBytes = creatorShelfVideo(upload, shelf.channelName, 0);
        check(text(reader(cardBytes), 5).equals("1234 views · 2 days ago"), "video metadata");
        ProtoReader overlay = field(field(reader(cardBytes), 12), 121720768);
        check(text(overlay, 1).equals("4:00"), "duration overlay");
        ProtoReader watch = field(field(reader(cardBytes), 7), 48687757);
        check(watch.readTag() == 10 && watch.readString().equals(upload.id), "watch navigation");
        upload.views = "0";
        check(text(reader(creatorShelfVideo(upload, shelf.channelName, 0)), 5).equals("2 days ago"), "unknown views omitted");

        check(shouldLoadCreatorShelf(true, false, "", ""), "main trending enabled");
        check(!shouldLoadCreatorShelf(false, false, "", "")
                && !shouldLoadCreatorShelf(true, true, "", "")
                && !shouldLoadCreatorShelf(true, false, "Gaming", "vtpcat:Gaming")
                && !shouldLoadCreatorShelf(true, false, "", "vtpcat:unknown"), "scope isolation");
        one.channelId = "bad"; one.channel = "Invalid";
        two.channelId = uc1; two.channel = "Unavailable";
        three.channelId = uc2; three.channel = "Creator"; three.channelAvatar = shelf.avatar;
        ChannelEndpoint.failures.add(uc1);
        ChannelEndpoint.Uploads uploads = new ChannelEndpoint.Uploads();
        uploads.videos.add(new InnertubeEndpoint.Video("invalid", "Bad"));
        uploads.videos.add(upload);
        ChannelEndpoint.channels.put(uc2, uploads);
        InnertubeEndpoint.complete = false;
        YoutubeiResponses.CreatorShelf selected = loadCreatorShelf(trending, new Config(), new Context());
        check(selected != null && selected.channelId.equals(uc2) && selected.videos.size() == 1
                && selected.videos.get(0) == upload && !selected.metadataComplete, "fallback and incomplete metadata");
        ChannelEndpoint.channels.clear();
        check(loadCreatorShelf(trending, new Config(), new Context()) == null, "missing uploads");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "CreatorShelfCheck.java"
    test.write_text(java)
    log = directory / "android/util/Log.java"
    log.parent.mkdir(parents=True)
    log.write_text("package android.util; public class Log { "
                   "public static int w(String t, String m, Throwable e) { return 0; } "
                   "public static int i(String t, String m) { return 0; } }")
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")),
                    str(log), str(test)], check=True)
    subprocess.run(["java", "-cp", str(directory), "CreatorShelfCheck"], check=True)
print("Creator shelf checks passed")
