#!/usr/bin/env python3
"""Exercise the native playlist picker, mutations and watch Save toggle on the JVM."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
src = root / "app/src/main/java/com/viitube/proxy"
actions = (src / "AccountActions.java").read_text()
responses = (src / "YoutubeiResponses.java").read_text()


def extract(source, signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


json_object = """
package org.json;
import java.util.*;
public class JSONObject {
    final Map<String,Object> data = new LinkedHashMap<String,Object>();
    public JSONObject put(String k, Object v) { data.put(k,v); return this; }
    public Object opt(String k) { return data.get(k); }
    public boolean has(String k) { return data.containsKey(k); }
    public String optString(String k, String d) { Object v=opt(k); return v instanceof String ? (String)v : d; }
    public JSONObject optJSONObject(String k) { Object v=opt(k); return v instanceof JSONObject ? (JSONObject)v : null; }
    public JSONArray optJSONArray(String k) { Object v=opt(k); return v instanceof JSONArray ? (JSONArray)v : null; }
    public Iterator<String> keys() { return data.keySet().iterator(); }
}
"""
json_array = """
package org.json;
import java.util.*;
public class JSONArray {
    final List<Object> data = new ArrayList<Object>();
    public JSONArray put(Object v) { data.add(v); return this; }
    public int length() { return data.size(); }
    public Object opt(int i) { return i < data.size() ? data.get(i) : null; }
    public JSONObject optJSONObject(int i) { Object v=opt(i); return v instanceof JSONObject ? (JSONObject)v : null; }
}
"""
java = """
import com.viitube.proxy.proto.*;
import java.util.*;
import java.util.regex.Pattern;
import org.json.*;
class PlaylistSavingCheck {
    static final String TAG = "test";
    static final int ICON_ADDTO = 46;
    static final int ICON_PLAYLIST_ADD_CHECK = 212;
    static final Pattern VIDEO_ID = Pattern.compile("[A-Za-z0-9_-]{11}");
    static final Pattern PLAYLIST_ID = Pattern.compile("WL|LL|(?:PL|FL|OL|RD|UU)[A-Za-z0-9_-]{10,}");
    static final Map<String,Set<String>> SAVED = new HashMap<String,Set<String>>();
    static class Config {}
    static class YouTubeAuth {
        static boolean signed = true;
        static String account = "one";
        static boolean signedIn() { return signed; }
        static String datasyncId() { return account; }
    }
    static class YoutubeiResponses {
        static boolean modern = true;
        static boolean isClient143853() { return modern; }
        static String tr(String s) { return s; }
    }
    static class AccountActions {
        static boolean isSaved(String id) { return PlaylistSavingCheck.isSaved(id); }
    }
    static class InnertubeEndpoint {
        static JSONObject response = new JSONObject(), sent;
        static boolean invalidated;
        static JSONObject context(Config c) { return new JSONObject(); }
        static JSONObject request(String path, JSONObject p, Config c) { sent=p; return response; }
        static void forgetAccountLists() { invalidated=true; }
    }
    static class PlaylistEndpoint {
        static String forgotten;
        static void forget(String id) { forgotten=id; }
    }
    static boolean isClient143853() { return YoutubeiResponses.modern; }
    static String tr(String s) { return s; }
""" + "\n".join(extract(actions, sig) for sig in (
    "    private static String savedKey(",
    "    static boolean isSaved(",
    "    private static List<JSONObject> playlistOptions(",
    "    private static byte[] playlistEditEndpoint(",
    "    private static byte[] addToPlaylist(",
    "    private static byte[] createPlaylist(",
    "    private static List<String> topLevelStrings(",
    "    private static JSONObject playlistEditPayload(",
    "    private static void editPlaylist(",
    "    private static void collect(Object",
    "    private static String text(",
    "    private static byte[] formatted(",
    "    static List<String> strings(",
    "    private static void collect(byte[]",
    "    private static String printable(",
    "    private static long[] varint(",
)) + "\n" + "\n".join(extract(responses, sig) for sig in (
    "    private static AndroidFullNextProto.ToggleButtonRenderer saveToggle(",
    "    private static AndroidFullNextProto.SlimMetadataButton saveButton(",
    "    private static AndroidFullNextProto.SlimMetadataButton slimButton(int icon, String text,\n",
    "    private static AndroidFullNextProto.TextRuns nextRuns(",
    "    private static byte[] rawField(",
)) + """
    static void check(boolean v, String message) { if (!v) throw new AssertionError(message); }
    static byte[] field(byte[] b, int n) throws Exception {
        ProtoReader r=new ProtoReader(b,0,b.length);
        while (r.hasMore()) { int t=r.readTag(); if (t==(n<<3|2)) return r.readBytes(); r.skip(t); }
        return null;
    }
    static int number(byte[] b,int n) throws Exception {
        ProtoReader r=new ProtoReader(b,0,b.length);
        while (r.hasMore()) { int t=r.readTag(); if (t==(n<<3)) return r.readInt32(); r.skip(t); }
        return -1;
    }
    static String title(byte[] b) throws Exception { return new String(field(field(b,1),1),"UTF-8"); }
    static byte[] editRequest(byte[] endpoint) throws Exception {
        byte[] edit=field(endpoint,60666189);
        ProtoWriter context=new ProtoWriter(); context.writeString(1,"wrongVideo1");
        ProtoWriter request=new ProtoWriter();
        request.writeBytes(1,context.toByteArray());
        request.writeBytes(2,field(edit,2)); request.writeBytes(3,field(edit,1));
        return request.toByteArray();
    }
    static void mutation(byte[] endpoint, boolean remove) throws Exception {
        JSONObject p=playlistEditPayload(editRequest(endpoint),new Config());
        JSONObject a=p.optJSONArray("actions").optJSONObject(0);
        check(p.optString("playlistId","").equals("WL"),"mutation playlist");
        check(a.optString("action","").equals(remove ? "ACTION_REMOVE_VIDEO_BY_VIDEO_ID" : "ACTION_ADD_VIDEO"),"mutation type");
        check(a.optString(remove ? "removedVideoId" : "addedVideoId","").equals("abcdefghijk"),"mutation video");
    }
    public static void main(String[] args) throws Exception {
        JSONObject selected=new JSONObject().put("playlistId","WL")
                .put("title",new JSONObject().put("simpleText","Watch later")).put("containsSelectedVideos","ALL");
        JSONObject unselected=new JSONObject().put("playlistId","PLabcdefghijkl")
                .put("title",new JSONObject().put("simpleText","Other")).put("containsSelectedVideos","NONE");
        JSONObject options=new JSONObject().put("contents",new JSONArray()
                .put(new JSONObject().put("playlistAddToOptionRenderer",selected))
                .put(new JSONObject().put("playlistAddToOptionRenderer",unselected)));
        InnertubeEndpoint.response=options;
        ProtoWriter context=new ProtoWriter(); context.writeString(1,"wrongVideo1");
        ProtoWriter input=new ProtoWriter(); input.writeBytes(1,context.toByteArray()); input.writeString(2,"abcdefghijk");
        byte[] picker=field(field(addToPlaylist(input.toByteArray(),new Config()),2),88978004);
        check(InnertubeEndpoint.sent.optJSONArray("videoIds").opt(0).equals("abcdefghijk"),"picker uses video ID, not context");
        byte[] header=field(field(picker,2),82258301);
        check(title(field(header,1)).equals("Save video to..."),"native picker title");
        byte[] button=field(field(header,2),65153809);
        check(title(field(button,5)).equals("NEW PLAYLIST"),"native create action title");
        check(number(button,1)==-1,"no padded native button style");
        check(number(field(button,8),1)==560,"native small blue plus icon beside new playlist");
        check(number(field(button,20),1)==12 && number(field(button,20),2)==12,"native blue text and icon theme");
        byte[] create=field(field(button,9),85650004);
        check(new String(field(create,1),"UTF-8").equals("abcdefghijk"),"new playlist carries video");
        byte[] entry=field(field(picker,1),74079946);
        check(number(entry,5)==3,"selected native checkbox");
        byte[] removeAction=field(field(field(entry,8),60666189),2);
        check(new String(field(removeAction,17),"UTF-8").equals("abcdefghijk"),"native removal event carries video ID");
        mutation(field(entry,7),false); mutation(field(entry,8),true);
        ProtoWriter unsupported=new ProtoWriter();
        unsupported.writeString(3,"abcdefghijk"); unsupported.writeInt32(6,35);
        ProtoWriter badRequest=new ProtoWriter();
        badRequest.writeBytes(2,unsupported.toByteArray()); badRequest.writeString(3,"WL");
        try { playlistEditPayload(badRequest.toByteArray(),new Config()); throw new AssertionError("unsupported action accepted"); }
        catch(java.io.IOException expected) {}
        ProtoReader rows=new ProtoReader(picker,0,picker.length);
        int seen=0;
        while(rows.hasMore()) {
            int t=rows.readTag();
            if(t==10) {
                byte[] row=field(rows.readBytes(),74079946);
                check(number(row,5)==(seen++==0 ? 3 : 1),"native checkbox state per playlist");
            } else rows.skip(t);
        }
        check(seen==2,"both playlists");
        byte[] saved=field(saveButton("abcdefghijk").toByteArray(),186676672);
        check(field(field(saved,1),69487224)!=null,"native controller video target");
        byte[] toggle=field(field(saved,2),79971800);
        check(number(toggle,3)==1,"initial account saved state");
        check(title(field(toggle,6)).equals("Save") && title(field(toggle,9)).equals("Saved"),"native toggle labels");
        check(number(field(toggle,8),1)==212,"native saved checkmark");
        check(field(field(toggle,7),69487224)!=null && field(field(toggle,10),69487224)!=null,"both taps open picker");
        AndroidFullNextProto.SlimVideoMetadataRenderer metadata=new AndroidFullNextProto.SlimVideoMetadataRenderer()
                .addButtons(saveButton("abcdefghijk"));
        byte[] watchButton=field(metadata.toByteArray(),6);
        check(field(field(watchButton,186676672),2)!=null,"watch metadata includes native save renderer");
        byte[] parsedButton=AndroidFullNextProto.SlimVideoMetadataRenderer.parseFrom(metadata.toByteArray())
                .getButtons(0).toByteArray();
        check(field(field(parsedButton,186676672),2)!=null,"save renderer survives metadata parsing");
        YouTubeAuth.account="two";
        check(!isSaved("abcdefghijk"),"saved state isolated across accounts");
        YouTubeAuth.account="one";
        InnertubeEndpoint.response=new JSONObject();
        editPlaylist(editRequest(field(entry,7)),new Config());
        JSONObject added=InnertubeEndpoint.sent.optJSONArray("actions").optJSONObject(0);
        check(added.optString("addedVideoId","").equals("abcdefghijk"),"checking saves the selected video");
        check(InnertubeEndpoint.sent.optString("playlistId","").equals("WL"),"checking saves to selected playlist");
        InnertubeEndpoint.invalidated=false;
        PlaylistEndpoint.forgotten=null;
        SAVED.put(savedKey("abcdefghijk"),new HashSet<String>(Arrays.asList("WL")));
        InnertubeEndpoint.response=new JSONObject().put("actionResults",new JSONArray()
                .put(new JSONObject().put("status","STATUS_FAILED")));
        try { editPlaylist(editRequest(field(entry,8)),new Config()); throw new AssertionError("failed removal accepted"); }
        catch(java.io.IOException expected) {}
        check(!InnertubeEndpoint.invalidated,"rejected removal must not invalidate as success");
        check(PlaylistEndpoint.forgotten==null && isSaved("abcdefghijk"),"rejected removal retains cached state");
        InnertubeEndpoint.response=new JSONObject();
        editPlaylist(editRequest(field(entry,8)),new Config());
        check(InnertubeEndpoint.invalidated && !SAVED.containsKey(savedKey("abcdefghijk")),"successful mutation invalidates state");
        check("WL".equals(PlaylistEndpoint.forgotten),"successful mutation invalidates playlist cache");
        ProtoWriter newPlaylist=new ProtoWriter();
        newPlaylist.writeString(2,"Favorites"); newPlaylist.writeString(3,"abcdefghijk");
        newPlaylist.writeInt32(4,0);
        InnertubeEndpoint.invalidated=false;
        try { createPlaylist(newPlaylist.toByteArray(),new Config()); throw new AssertionError("missing new playlist accepted"); }
        catch(java.io.IOException expected) {}
        check(!InnertubeEndpoint.invalidated,"failed creation does not invalidate");
        InnertubeEndpoint.response=new JSONObject().put("playlistId","PLabcdefghijkl");
        check(new String(field(createPlaylist(newPlaylist.toByteArray(),new Config()),2),"UTF-8")
                .equals("PLabcdefghijkl"),"created playlist returned to native dialog");
        check(InnertubeEndpoint.sent.optString("title","").equals("Favorites")
                && InnertubeEndpoint.sent.optString("privacyStatus","").equals("PRIVATE")
                && InnertubeEndpoint.sent.optJSONArray("videoIds").opt(0).equals("abcdefghijk"),"new playlist saves current video");
        InnertubeEndpoint.response=options;
        YoutubeiResponses.modern=false;
        picker=field(field(addToPlaylist(input.toByteArray(),new Config()),2),88978004);
        check(field(picker,2)==null && number(field(field(picker,1),74079946),5)==-1,"legacy picker unchanged");
        check(field(saveButton("abcdefghijk").toByteArray(),124608017)!=null,"legacy watch button unchanged");
        System.out.println("Native playlist saving checks passed");
    }
}
"""

with tempfile.TemporaryDirectory() as tmp:
    work = Path(tmp)
    files = {"JSONObject.java": json_object, "JSONArray.java": json_array,
             "PlaylistSavingCheck.java": java, "Log.java": """
package android.util;
public class Log {
    public static int i(String t,String s) { return 0; }
    public static int w(String t,String s) { return 0; }
}
"""}
    for name, content in files.items():
        (work / name).write_text(content)
    subprocess.run(["javac", "-d", tmp, *map(str, work.glob("*.java")),
                    *map(str, (src / "proto").glob("*.java"))], check=True)
    subprocess.run(["java", "-cp", tmp, "PlaylistSavingCheck"], check=True)
