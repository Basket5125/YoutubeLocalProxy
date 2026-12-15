#!/usr/bin/env python3
"""Check decorative watch filters without Gradle."""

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
class WatchFilterChipsCheck {
    static final ThreadLocal<Integer> CLIENT_VERSION = new ThreadLocal<Integer>();
    static final ThreadLocal<String> CLIENT_VERSION_FULL = new ThreadLocal<String>();
    static String tr(String s) { return s; }
""" + "\n".join(extract(s) for s in (
    "    static void setClientVersion(int major, String version) {",
    "    static boolean isClient143853() {",
    "    private static byte[] rawField(",
    "    private static byte[] formattedBytes(",
    "    private static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults\n            .SingleColumnWatchNextResultsContents.Results.ResultsContents listEntry()",
    "    private static void addWatchFilterChips(",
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
    static AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
            .SingleColumnWatchNextResultsContents.Results results(String channel) {
        AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                .SingleColumnWatchNextResultsContents.Results results =
                new AndroidFullNextProto.Root.Contents.SingleColumnWatchNextResults
                        .SingleColumnWatchNextResultsContents.Results();
        addWatchFilterChips(results, channel);
        results.addContent(listEntry().addShelf(new AndroidFullNextProto.ShelfRenderer()));
        return results;
    }
    static void chips(String channel, String[] labels) throws Exception {
        byte[] bytes = results(channel).toByteArray();
        ProtoReader results = new ProtoReader(bytes, 0, bytes.length);
        ProtoReader chipShelf = field(field(results, 1), 51845067);
        check(field(field(chipShelf, 5), 51431404) != null, "horizontal shelf contents");
        check(chipShelf.readTag() == (23 << 3) && chipShelf.readInt32() == 1,
                "shelf header enabled");
        ProtoReader cloud = field(field(field(chipShelf, 39), 188360221), 1);
        cloud = field(cloud, 90823135);
        check(cloud != null, "chip cloud above shelf");
        for (int i = 0; i < labels.length; i++) {
            ProtoReader chip = field(field(cloud, 1), 91394224);
            String label = null;
            boolean selected = false;
            while (chip.hasMore()) {
                int tag = chip.readTag();
                if ((tag >>> 3) == 2) {
                    ProtoReader text = field(chip.readMessage(), 1);
                    check(text.readTag() == 10, "run text");
                    label = text.readString();
                } else if ((tag >>> 3) == 9) selected = chip.readInt32() != 0;
                else {
                    check((tag >>> 3) != 3, "no chip command");
                    chip.skip(tag);
                }
            }
            check(labels[i].equals(label), "chip label");
            check(selected == (i == 0), "only All selected");
        }
        check(!cloud.hasMore(), "no extra chips");
        check(field(field(results, 1), 51845067) != null, "related shelf preserved");
    }
    public static void main(String[] args) throws Exception {
        setClientVersion(14, "14.38.53");
        chips("Creator", new String[]{"All", "Related", "From Creator", "Recently uploaded"});
        chips("", new String[]{"All", "Related", "Recently uploaded"});
        setClientVersion(14, "14.38.52");
        byte[] old = results("Creator").toByteArray();
        check(field(field(new ProtoReader(old, 0, old.length), 1), 51845067) != null,
                "other versions keep their shelf");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "WatchFilterChipsCheck.java"
    test.write_text(java)
    subprocess.run(
        ["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test)],
        check=True,
    )
    subprocess.run(["java", "-cp", str(directory), "WatchFilterChipsCheck"], check=True)
print("Watch filter chip checks passed")
