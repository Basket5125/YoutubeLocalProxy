#!/usr/bin/env python3
"""Check the channel tab and its native empty message without the Android build."""

from pathlib import Path
import subprocess
import tempfile


root = Path(__file__).resolve().parents[1]
proto_dir = root / "app/src/main/java/com/viitube/proxy/proto"
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiResponses.java").read_text()


def extract(signature, start=0):
    start = source.index(signature, start)
    return source[start:source.index("\n    }", start) + len("\n    }")]


tab_signature = (
    "    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs tab("
)
first_tab = source.index(tab_signature)
second_tab = source.index(tab_signature, first_tab + 1)
java = """
import com.viitube.proxy.proto.*;
import java.util.*;
class FeaturedChannelsCheck {
    static String tr(String s) { return s; }
    static VideoListProto.ChannelRenderer browseChannel(String[] channel) {
        return new VideoListProto.ChannelRenderer().setId(channel[0]);
    }
""" + "\n".join((
    extract("    private static VideoListProto.TextRuns browseRuns("),
    extract(tab_signature, first_tab),
    extract(tab_signature, second_tab),
    extract("    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer.ContentEntry.ContentData sectionList("),
    extract("    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.TabRenderer\n            .ContentEntry.ContentData.ContentActualData tabContent()"),
    extract("    private static VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs featuredChannelsTab("),
)) + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    static VideoListProto.ItemSectionRenderer section(List<String[]> channels, boolean loaded)
            throws Exception {
        VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs tab =
                VideoListProto.Root.ResponseBody.SingleColumnBrowseResultsRenderer.Tabs.parseFrom(
                        featuredChannelsTab(channels, loaded).toByteArray());
        check(tab.getTabRender(0).getTabIdentifier().equals("Channels"), "tab identifier");
        return tab.getTabRender(0).getContentsEntry(0).getContentArray(0).getC(0).getSection(0);
    }

    public static void main(String[] args) throws Exception {
        List<String[]> channels = new ArrayList<String[]>();
        VideoListProto.ItemSectionRenderer empty = section(channels, true);
        check(empty.getIcsContentCount() == 1, "empty message count");
        VideoListProto.ItemSectionRenderer.IcsContents entry = empty.getIcsContent(0);
        check(entry.getMessageCount() == 1 && entry.getMessage(0).getText().getRun(0).getText()
                .equals("This channel doesn't feature any other channels."), "empty text");
        byte[] bytes = entry.toByteArray();
        ProtoReader wire = new ProtoReader(bytes, 0, bytes.length);
        check(wire.readTag() >>> 3 == 58508690, "native message renderer");
        ProtoReader message = wire.readMessage();
        check(message.readTag() == 10, "message text field");
        check(section(channels, false).getIcsContent(0).getMessage(0).getText().getRun(0)
                .getText().equals("Couldn't load featured channels."), "unavailable state");
        channels.add(new String[]{"UC1", "First", "", ""});
        channels.add(new String[]{"UC1", "Duplicate", "", ""});
        channels.add(new String[]{"UC2", "Second", "", ""});
        VideoListProto.ItemSectionRenderer populated = section(channels, true);
        check(populated.getIcsContentCount() == 2, "deduplicate channels");
        check(populated.getIcsContent(0).getChannel(0).getId().equals("UC1"), "first channel");
        check(populated.getIcsContent(1).getChannel(0).getId().equals("UC2"), "second channel");
        check(populated.getIcsContent(0).getMessageCount() == 0, "no empty message");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "FeaturedChannelsCheck.java"
    test.write_text(java)
    subprocess.run(
        ["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test)],
        check=True,
    )
    subprocess.run(["java", "-cp", str(directory), "FeaturedChannelsCheck"], check=True)
print("Featured channels tab checks passed")
