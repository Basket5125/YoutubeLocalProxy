#!/usr/bin/env python3
"""Check subscription channel bar styles and ALL navigation without Gradle."""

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
class SubscriptionBarCheck {
    static final String ALL_CHANNELS = "FEchannels";
    static final ThreadLocal<Integer> CLIENT_VERSION = new ThreadLocal<Integer>();
    static final ThreadLocal<String> CLIENT_VERSION_FULL = new ThreadLocal<String>();
    static String avatarOrDefault(String avatar) { return avatar.isEmpty() ? "default" : avatar; }
    static String tr(String text) { return text; }
""" + "\n".join(extract(s) for s in (
    "    static void setClientVersion(int major, String version) {",
    "    static boolean useModernFeedLayout() {",
    "    private static com.viitube.proxy.proto.ChannelBarProto channelBar(",
    "    static byte[] nativeChannelList(",
    "    private static boolean channelHasNewContent(",
    "    private static byte[] channelListFilter(",
    "    private static byte[] channelListButton(",
    "    private static VideoListProto.TextRuns browseRuns(",
    "    private static VideoListProto.Thumbnails browseThumbnails(",
    "    private static VideoListProto.BrowseNavigation browseNavigation(",
    "    private static VideoListProto.Root browseRoot(",
    "    private static VideoListProto.Root.HeaderRender textHeader(",
    "    private static byte[] finishBrowse(",
    "    private static byte[] rawField(",
    "    private static byte[] formattedBytes(",
)) + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static ProtoReader field(ProtoReader reader, int target) throws Exception {
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if ((tag >>> 3) == target) {
                check((tag & 7) == 2, "message wire type");
                return reader.readMessage();
            }
            reader.skip(tag);
        }
        return null;
    }
    static ProtoReader menu(ChannelBarProto bar) throws Exception {
        byte[] bytes = bar.toByteArray();
        return field(new ProtoReader(bytes, 0, bytes.length), 48479645);
    }
    static void navigation(ProtoReader nav, String expected) throws Exception {
        ProtoReader data = field(nav, 48687626);
        check(data.readTag() == 18 && data.readString().equals(expected), "browse endpoint");
    }
    static ProtoReader reader(byte[] bytes) { return new ProtoReader(bytes, 0, bytes.length); }
    static ProtoReader channelList(byte[] bytes, boolean reload) throws Exception {
        if (reload) return field(field(reader(bytes), 10), 49399797);
        ProtoReader tab = field(field(field(field(reader(bytes), 9), 58173949), 1), 58174010);
        check(tab.readTag() == 18 && tab.readString().equals("Channel list"), "list title");
        return field(field(tab, 4), 49399797);
    }
    static void channelLists() throws Exception {
        List<String[]> channels = Arrays.asList(
                new String[]{"UCz", "Zebra", "z", "0"},
                new String[]{"UCa", "Alpha", "a", "1"},
                new String[]{"UCb", "Beta", "b"});
        byte[] page = nativeChannelList(channels, 0, false, false);
        VideoListProto.Root parsed = VideoListProto.Root.parseFrom(page);
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer parsedTab =
                parsed.getContents(0).getBrowseData(0).getTab(0).getTabRender(0);
        check(parsedTab.getNavigationDataCount() == 0, "tab id is not a malformed navigation endpoint");
        check(parsedTab.getTabIdentifier().equals("FEchannels"), "native tab identifier");
        check(parsedTab.getTabTitle().equals("Channel list"), "native toolbar title");
        check(field(reader(page), 13) != null, "native toolbar header");
        ProtoReader list = channelList(page, false);
        ProtoReader filter = field(field(list, 1), 117271479);
        ProtoReader menu = field(field(filter, 6), 76818770);
        for (int i = 0; i < 3; i++) {
            ProtoReader item = field(menu, 1);
            check(item.readTag() == 10, "native sort label");
            check(item.readString().equals(new String[]{"Most relevant", "New activity", "A-Z"}[i]),
                  "sort label");
            check(item.readTag() == 16 && item.readInt32() == (i == 0 ? 1 : 0), "selected sort");
            ProtoReader reload = field(field(item, 3), 60487319);
            check(reload.readTag() == 10 && reload.readString().equals("vtp1|cl|0|" + i + ":0"),
                  "functional reload token");
        }
        ProtoReader manage = field(field(field(channelList(page, false), 1), 117271479), 2);
        ProtoReader destination = field(field(field(manage, 65153809), 9), 48687626);
        check(destination.readTag() == 18 && destination.readString().equals("FEchannels"), "Manage page");
        check(destination.readTag() == 26 && destination.readString().equals("vtpchannels:0:1"),
              "Manage enables native controls");
        for (int sort = 0; sort < 3; sort++) {
            list = channelList(nativeChannelList(channels, sort, false, true), true);
            field(list, 1); // Skip filter.
            ProtoReader section = field(field(list, 1), 50195462);
            String[][] expected = {{"UCz", "UCa", "UCb"}, {"UCa", "UCz", "UCb"}, {"UCa", "UCb", "UCz"}};
            for (String id : expected[sort]) {
                ProtoReader row = field(field(section, 1), 48694381);
                check(field(row, 1) != null, "compact native name");
                check(field(row, 2) != null, "native avatar");
                navigation(field(row, 3), id);
                ProtoReader status = field(row, 8);
                check(status.readTag() == 8 && status.readInt32() == (id.equals("UCa") ? 1 : 0),
                      "only upstream new content gets blue dot");
                check(field(row, 11) == null, "view mode has no unsubscribe button");
            }
            check(!section.hasMore(), "all channels exactly once");
        }
        list = channelList(nativeChannelList(channels, 2, true, true), true);
        field(list, 1);
        ProtoReader row = field(field(field(field(list, 1), 50195462), 1), 48694381);
        ProtoReader action = field(field(field(row, 11), 65153809), 9);
        ProtoReader unsubscribe = field(action, 68997401);
        check(unsubscribe.readTag() == 10 && unsubscribe.readString().equals("UCa"),
              "Manage invokes native unsubscribe for the selected channel");
        ProtoReader done = field(field(reader(channelListFilter(2, true)), 2), 65153809);
        destination = field(field(done, 9), 48687626);
        check(destination.readTag() == 18 && destination.readString().equals("FEchannels"), "Done page");
        check(destination.readTag() == 26 && destination.readString().equals("vtpchannels:2:0"),
              "Done preserves selected sort");
        check(channels.get(0)[0].equals("UCz"), "sorting does not mutate cached guide order");
    }
    public static void main(String[] args) throws Exception {
        channelLists();
        List<String[]> channels = new ArrayList<String[]>();
        channels.add(new String[]{"UC1", "Creator", "https://example.com/avatar"});
        setClientVersion(14, "14.38.53");
        ChannelBarProto bar = channelBar(channels);
        ProtoReader m = menu(bar);
        ProtoReader avatar = field(field(m, 1), 48474525);
        check(field(avatar, 1) != null, "channel picture");
        navigation(field(avatar, 3), "UC1");
        ProtoReader title = field(field(avatar, 8), 1);
        check(title.readTag() == 10 && title.readString().equals("Creator"), "channel name");
        ProtoReader style = field(m, 2);
        check(style.readTag() == 8 && style.readInt32() == 3, "large labeled style");
        ProtoReader button = field(field(m, 6), 65153809);
        ProtoReader styled = field(field(menu(bar), 6), 65153809);
        check(styled.readTag() == 8 && styled.readInt32() == 13, "blue button style");
        ProtoReader label = field(field(button, 5), 1);
        check(label.readTag() == 10 && label.readString().equals("ALL"), "ALL label");
        navigation(field(button, 9), "FEchannels");
        navigation(field(menu(bar), 3), "FEchannels");

        setClientVersion(12, "12.45.56");
        m = menu(channelBar(channels));
        navigation(field(m, 3), "FEchannels");
        check(field(m, 6) == null, "older arrow navigation");
        check(field(menu(channelBar(channels)), 2) == null, "older style unchanged");
        for (int version : new int[]{13, 14, 15, 20}) {
            setClientVersion(version, version + ".01.00");
            m = menu(channelBar(channels));
            check(field(m, 6) != null, version + " uses ALL button");
            navigation(field(menu(channelBar(channels)), 3), "FEchannels");
            ProtoReader versionStyle = field(menu(channelBar(channels)), 2);
            check(versionStyle.readTag() == 8 && versionStyle.readInt32() == 3,
                  version + " uses labeled pictures");
        }
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "SubscriptionBarCheck.java"
    test.write_text(java)
    subprocess.run(
        ["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test)],
        check=True,
    )
    subprocess.run(["java", "-cp", str(directory), "SubscriptionBarCheck"], check=True)
print("Subscription bar checks passed")
