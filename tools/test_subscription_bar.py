#!/usr/bin/env python3
"""Check subscription channel bar styles and ALL navigation without Gradle."""

from pathlib import Path
import subprocess
import tempfile


root = Path(__file__).resolve().parents[1]
proto_dir = root / "app/src/main/java/com/viitube/proxy/proto"
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiResponses.java").read_text()
auth = (root / "app/src/main/java/com/viitube/proxy/YouTubeAuth.java").read_text()
endpoint = (root / "app/src/main/java/com/viitube/proxy/YoutubeiEndpoint.java").read_text()


def extract(signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


java = """
import com.viitube.proxy.proto.*;
import java.util.*;
class YouTubeAuth {
    static final Set<String> read = new HashSet<String>();
    static boolean channelDotRead(String channel) { return read.contains(channel); }
}
class InnertubeEndpoint {
    static class Video { String id; Video(String id) { this.id = id; } }
}
class SubscriptionBarCheck {
    static final String ALL_CHANNELS = "FEchannels";
    static final String CHANNEL_LIST_OPEN = "vtp-channel-list-open";
    static final String SUBSCRIPTION_CHANNEL_PARAMS = "vtpsubchannel:";
    static final ThreadLocal<Integer> CLIENT_VERSION = new ThreadLocal<Integer>();
    static final ThreadLocal<String> CLIENT_VERSION_FULL = new ThreadLocal<String>();
    static String avatarOrDefault(String avatar) { return avatar.isEmpty() ? "default" : avatar; }
    static String tr(String text) { return text; }
    static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
            .ContentEntry.ContentData.ContentActualData videoSections(
                    List<InnertubeEndpoint.Video> videos, long now, boolean cards, Map<String, String> avatars) {
        VideoListProto.ItemSectionRenderer section = new VideoListProto.ItemSectionRenderer();
        for (InnertubeEndpoint.Video video : videos) {
            section.addIcsContent(new VideoListProto.ItemSectionRenderer.IcsContents()
                    .addMessage(new VideoListProto.MessageRenderer().setText(browseRuns(video.id))));
        }
        return new VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer
                .ContentEntry.ContentData.ContentActualData().addSection(section);
    }
""" + "\n".join(extract(s) for s in (
    "    static void setClientVersion(int major, String version) {",
    "    static boolean isClient143853() {",
    "    static boolean useModernFeedLayout() {",
    "    private static com.viitube.proxy.proto.ChannelBarProto channelBar(",
    "    static byte[] subscriptionChannelFeed(",
    "    static byte[] nativeChannelList(",
    "    private static boolean channelHasNewContent(",
    "    private static byte[] channelListSpacing(",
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
    static void spacing(ProtoReader list) throws Exception {
        ProtoReader space = field(field(field(list, 1), 119956144), 11);
        check(space.readTag() == 8 && space.readInt32() == 1, "native spacer enabled");
        check(space.readTag() == 21 && Float.intBitsToFloat(space.readFixed32()) == 4f, "top inset");
        check(space.readTag() == 29 && Float.intBitsToFloat(space.readFixed32()) == 4f, "bottom inset");
        check(space.readTag() == 37 && Float.intBitsToFloat(space.readFixed32()) == 0f, "no line");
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
        spacing(list);
        ProtoReader filter = field(field(list, 1), 117271479);
        spacing(list);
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
        list = channelList(page, false);
        spacing(list);
        ProtoReader manage = field(field(field(list, 1), 117271479), 2);
        ProtoReader destination = field(field(field(manage, 65153809), 9), 48687626);
        check(destination.readTag() == 18 && destination.readString().equals("FEchannels"), "Manage page");
        check(destination.readTag() == 26 && destination.readString().equals("vtpchannels:0:1"),
              "Manage enables native controls");
        for (int sort = 0; sort < 3; sort++) {
            list = channelList(nativeChannelList(channels, sort, false, true), true);
            spacing(list);
            field(list, 1); // Skip filter.
            spacing(list);
            ProtoReader section = field(field(list, 1), 50195462);
            String[][] expected = {{"UCz", "UCa", "UCb"}, {"UCa", "UCz", "UCb"}, {"UCa", "UCb", "UCz"}};
            for (String id : expected[sort]) {
                ProtoReader row = field(field(section, 1), 48694381);
                check(field(row, 1) != null, "compact native name");
                check(field(row, 2) != null, "native avatar");
                ProtoReader nav = field(field(row, 3), 48687626);
                check(nav.readTag() == 18 && nav.readString().equals(id), "channel destination");
                check(nav.readTag() == 26 && nav.readString().equals(CHANNEL_LIST_OPEN),
                      "channel visit identifies the local dot");
                ProtoReader status = field(row, 8);
                check(status.readTag() == 8 && status.readInt32() == 1, "dummy dot by default");
                check(field(row, 11) == null, "view mode has no unsubscribe button");
            }
            check(!section.hasMore(), "all channels exactly once");
        }
        list = channelList(nativeChannelList(channels, 2, true, true), true);
        spacing(list);
        field(list, 1);
        spacing(list);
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
        YouTubeAuth.read.add("UCa");
        list = channelList(nativeChannelList(channels, 0, false, false), false);
        spacing(list); field(list, 1); spacing(list);
        ProtoReader rows = field(field(list, 1), 50195462);
        ProtoReader first = field(field(rows, 1), 48694381);
        ProtoReader second = field(field(rows, 1), 48694381);
        ProtoReader firstStatus = field(first, 8);
        ProtoReader secondStatus = field(second, 8);
        check(firstStatus.readTag() == 8 && firstStatus.readInt32() == 1, "other dots stay visible");
        check(secondStatus.readTag() == 8 && secondStatus.readInt32() == 0, "visited dot stays hidden");
    }
    static void filteredFeed() throws Exception {
        String id = "UCabcdefghijklmnopqrstuv";
        String[] channel = {id, "Creator", "avatar"};
        List<String[]> channels = Collections.singletonList(channel);
        setClientVersion(14, "14.38.53");
        ProtoReader avatar = field(field(menu(channelBar(channels)), 1), 48474525);
        ProtoReader dest = field(field(avatar, 3), 48687626);
        check(dest.readTag() == 18 && dest.readString().equals("FEsubscriptions"), "filter route");
        check(dest.readTag() == 26 && dest.readString().equals(SUBSCRIPTION_CHANNEL_PARAMS + id),
              "selected channel in filter parameters");
        List<InnertubeEndpoint.Video> videos = Arrays.asList(
                new InnertubeEndpoint.Video("v1"), new InnertubeEndpoint.Video("v2"));
        byte[] response = subscriptionChannelFeed(channel, channels, videos, Collections.emptyMap(),
                0, "vtp1|sc|2|" + id, true);
        VideoListProto.Root parsed = VideoListProto.Root.parseFrom(response);
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer tab =
                parsed.getContents(0).getBrowseData(0).getTab(0).getTabRender(0);
        check(tab.getTabTitle().equals("Creator") && tab.getTabIdentifier().equals("FEsubscriptions"),
              "filtered native tab title");
        ProtoReader data = field(field(field(field(field(reader(response), 9), 58173949), 1),
                58174010), 4);
        ProtoReader list = field(data, 49399797);
        ProtoReader header = field(field(list, 1), 117271479);
        ProtoReader button = field(field(header, 2), 65153809);
        navigation(field(button, 9), id);
        check(field(field(list, 1), 50195462) != null, "first filtered video");
        check(field(field(list, 1), 50195462) != null, "second filtered video");
        ProtoReader next = field(field(list, 2), 52047593);
        check(next.readTag() == 10 && next.readString().equals("vtp1|sc|2|" + id), "next page");
        check(field(list, 5) != null, "subscription channel bar retained");
        response = subscriptionChannelFeed(channel, channels, Collections.emptyList(),
                Collections.emptyMap(), 0, "", false);
        check(field(field(reader(response), 10), 49399797) != null, "continuation shape");
        response = subscriptionChannelFeed(channel, channels, Collections.emptyList(),
                Collections.emptyMap(), 0, "", true);
        data = field(field(field(field(field(reader(response), 9), 58173949), 1), 58174010), 4);
        list = field(data, 49399797);
        field(list, 1);
        check(field(field(list, 1), 50195462) != null, "empty feed is explicit");
        setClientVersion(14, "14.37.00");
        avatar = field(field(menu(channelBar(channels)), 1), 48474525);
        navigation(field(avatar, 3), id);
    }
    public static void main(String[] args) throws Exception {
        channelLists();
        filteredFeed();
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

assert 'YouTubeAuth.markChannelDotRead(channelId)' in endpoint
assert 'YoutubeiResponses.CHANNEL_LIST_OPEN.equals(params)' in endpoint
assert 'params.startsWith(YoutubeiResponses.SUBSCRIPTION_CHANNEL_PARAMS)' in endpoint
assert 'if (selected == null) throw new java.io.IOException' in endpoint
assert 'ChannelEndpoint.loadUploads(channelId, offset + PAGE_SIZE, config)' in endpoint
assert '.remove("channel").remove("hidden_notifications").remove("read_channel_dots")' in auth


def extract_auth(signature):
    start = auth.index(signature)
    return auth[start:auth.index("\n    }", start) + len("\n    }")]


auth_java = """
import java.util.*;
class NotificationActions { static void clear() {} }
class DotPreferences {
    final Map<String, Object> values = new HashMap<String, Object>();
    boolean succeeds = true;
    Set<String> getStringSet(String key, Set<String> fallback) {
        Object value = values.get(key);
        return value == null ? fallback : (Set<String>) value;
    }
    DotPreferences edit() { return this; }
    DotPreferences putStringSet(String key, Set<String> value) {
        if (succeeds) values.put(key, new HashSet<String>(value)); return this;
    }
    DotPreferences putString(String key, String value) { values.put(key, value); return this; }
    DotPreferences remove(String key) { values.remove(key); return this; }
    boolean commit() { return succeeds; }
}
class ChannelDotStateCheck {
    static DotPreferences prefs = new DotPreferences();
    static boolean signed = true;
    static String datasyncId = "", accountName = "", accountEmail = "";
    static boolean signedIn() { return signed; }
""" + "\n".join(extract_auth(s) for s in (
    "    static synchronized boolean channelDotRead(",
    "    static synchronized void markChannelDotRead(",
    "    static synchronized void saveAccount(",
)) + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        check(!channelDotRead("UCa"), "new channel starts with dummy dot");
        markChannelDotRead("UCa");
        check(channelDotRead("UCa") && !channelDotRead("UCb"), "only opened channel is read");
        markChannelDotRead("UCa");
        check(channelDotRead("UCa"), "repeated visits are safe");
        signed = false;
        try {
            markChannelDotRead("UCb");
            throw new AssertionError("signed out visit accepted");
        } catch (java.io.IOException expected) {}
        signed = true;
        prefs.succeeds = false;
        try {
            markChannelDotRead("UCb");
            throw new AssertionError("failed save accepted");
        } catch (java.io.IOException expected) {}
        check(!channelDotRead("UCb"), "failed save does not clear a dot");
        prefs.succeeds = true;
        saveAccount("account1", "", "");
        check(channelDotRead("UCa"), "same session retains read status");
        saveAccount("account2", "", "");
        check(!channelDotRead("UCa"), "account switch clears local dots");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "ChannelDotStateCheck.java"
    test.write_text(auth_java)
    subprocess.run(["javac", "-d", str(directory), str(test)], check=True)
    subprocess.run(["java", "-cp", str(directory), "ChannelDotStateCheck"], check=True)
print("Channel dot state checks passed")
