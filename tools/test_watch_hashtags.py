#!/usr/bin/env python3
"""Check native watch hashtag runs without Gradle."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
proto_dir = root / "app/src/main/java/com/viitube/proxy/proto"
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiResponses.java").read_text()


def extract(signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


slim = extract("    private static AndroidFullNextProto.SlimVideoMetadataRenderer slimMetadata(")
assert ".setTitle(watchTitle(video.title, video.description))" in slim
assert "slim.setDescription(watchDescription(description))" in slim
assert "slim.setAllowTwoTitleLines(true)" in slim

java = """
import com.viitube.proxy.proto.*;
import java.util.*;
class WatchHashtagsCheck {
    static final ThreadLocal<Integer> CLIENT_VERSION = new ThreadLocal<Integer>();
    static final ThreadLocal<String> CLIENT_VERSION_FULL = new ThreadLocal<String>();
    private static final java.util.regex.Pattern LINK = java.util.regex.Pattern.compile(
        "(?i)\\\\b(?:https?://|www\\\\.)[^\\\\s<>\\\\\\"]+|\\\\b[a-z0-9][a-z0-9.-]*\\\\.[a-z]{2,6}/[^\\\\s<>\\\\\\"]*");
    private static final java.util.regex.Pattern HASHTAG = java.util.regex.Pattern.compile(
        "(?<![\\\\p{L}\\\\p{M}\\\\p{N}_#])#[\\\\p{L}\\\\p{M}\\\\p{N}_]+");
    private static final int HASHTAG_BLUE = 0xff065fd4;
""" + "\n".join(extract(s) for s in (
    "    static void setClientVersion(int major, String version) {",
    "    static boolean isClient143853() {",
    "    private static List<String[]> linkPieces(",
    "    private static AndroidFullNextProto.TextRuns linkedRuns(",
    "    private static List<String> descriptionHashtags(",
    "    private static void addHashtagRuns(",
    "    private static AndroidFullNextProto.TextRuns watchTitle(",
    "    private static AndroidFullNextProto.TextRuns watchDescription(",
    "    private static AndroidFullNextProto.TextRuns nextRuns(",
)) + """
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static String text(AndroidFullNextProto.TextRuns runs) {
        StringBuilder text = new StringBuilder();
        for (AndroidFullNextProto.TextRuns.TextRun run : runs.getRunList())
            text.append(run.getText());
        return text.toString();
    }
    static ProtoReader field(ProtoReader r, int number) throws Exception {
        while (r.hasMore()) {
            int tag = r.readTag();
            if ((tag >>> 3) == number) return r.readMessage();
            r.skip(tag);
        }
        return null;
    }
    static void tag(AndroidFullNextProto.TextRuns.TextRun run, String expected) throws Exception {
        byte[] bytes = run.toByteArray();
        ProtoReader r = new ProtoReader(bytes, 0, bytes.length);
        check(r.readTag() == 10 && r.readString().equals(expected), "tag text");
        ProtoReader endpoint = field(field(r, 5), 48687709);
        check(endpoint.readTag() == 10 && endpoint.readString().equals(expected), "tag search");
        check(r.readTag() == 64 && r.readInt32() == 0xff065fd4, "tag color");
        check(!r.hasMore(), "no bold tag");
    }
    public static void main(String[] args) throws Exception {
        setClientVersion(14, "14.38.53");
        String description = "See https://example.com/#fragment #Music, #日本語 #music #third #fourth!";
        AndroidFullNextProto.TextRuns title = watchTitle("Video title", description);
        check(text(title).equals("#Music #日本語 #third\\nVideo title"), "first three unique tags");
        AndroidFullNextProto.SlimVideoMetadataRenderer renderer =
            new AndroidFullNextProto.SlimVideoMetadataRenderer()
                .setTitle(title).setAllowTwoTitleLines(true);
        byte[] rendererBytes = renderer.toByteArray();
        ProtoReader rendererReader = new ProtoReader(rendererBytes, 0, rendererBytes.length);
        check(field(rendererReader, 3) != null, "native title");
        check(rendererReader.readTag() == (19 << 3) && rendererReader.readInt32() == 1,
              "title remains visible when collapsed");
        check(Arrays.equals(rendererBytes,
            AndroidFullNextProto.SlimVideoMetadataRenderer.parseFrom(rendererBytes).toByteArray()),
            "title and line setting survive round trip");
        tag(title.getRun(0), "#Music");
        tag(title.getRun(2), "#日本語");
        tag(title.getRun(4), "#third");
        AndroidFullNextProto.TextRuns body = watchDescription(description);
        check(text(body).equals(description), "description unchanged");
        int tags = 0;
        for (AndroidFullNextProto.TextRuns.TextRun run : body.getRunList()) {
            if (run.getText().startsWith("#")) {
                tag(run, run.getText());
                tags++;
            }
        }
        check(tags == 5, "all description hashtags, not URL fragments");
        byte[] bytes = body.toByteArray();
        check(Arrays.equals(bytes, AndroidFullNextProto.TextRuns.parseFrom(bytes).toByteArray()),
              "colored links survive round trip");
        check(text(watchTitle("A #tag", "#other")).equals("A #tag"), "title tags are not duplicated");
        check(text(watchTitle("Title", "No tags https://example.com/#fragment")).equals("Title"),
              "no invented tags");
        check(descriptionHashtags("word#not ##no #yes").equals(Arrays.asList("#yes")), "boundaries");
        setClientVersion(14, "14.38.52");
        check(text(watchTitle("Title", "#tag")).equals("Title"), "other clients unchanged");
        check(watchDescription("#tag").getRunCount() == 1, "other descriptions unchanged");
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "WatchHashtagsCheck.java"
    test.write_text(java)
    subprocess.run(
        ["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test)],
        check=True,
    )
    subprocess.run(["java", "-cp", str(directory), "WatchHashtagsCheck"], check=True)
print("Watch hashtag checks passed")
