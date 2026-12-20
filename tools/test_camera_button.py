#!/usr/bin/env python3
"""Check the signed-in top bar and account menu without Gradle."""

from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
proto_dir = root / "app/src/main/java/com/viitube/proxy/proto"
source = (root / "app/src/main/java/com/viitube/proxy/YoutubeiEndpoint.java").read_text()


def extract(signature):
    start = source.index(signature)
    return source[start:source.index("\n    }", start) + len("\n    }")]


constants = source[source.index("    private static final int MOBILE_TOPBAR_RENDERER"):
                   source.index("    private static byte[] topbar(")]
account_constants = source[source.index("    private static final int ACCOUNT_SECTION_LIST_RENDERER"):
                           source.index("    private static final String DEFAULT_AVATAR")]
java = """
import com.viitube.proxy.proto.*;
class CameraButtonCheck {
    static class Config {
        static boolean second;
        static boolean newAccount;
        static boolean premium;
        boolean getBool(String name, boolean fallback) {
            if (name.equals("second_create_menu")) return second;
            if (name.equals("new_account_menu")) return newAccount;
            if (name.equals("home_music_originals")) return premium;
            return fallback;
        }
    }
    static class YouTubeAuth {
        static String accountName() { return "Name"; }
        static String accountPhoto() { return ""; }
        static String datasyncId() { return "identity"; }
        static String email = "example@example.test";
        static String storedEmail() { return email; }
    }
    static class ChannelEndpoint {
        static class ChannelInfo { String subscribers = count; }
        static String count = "2,370 subscribers";
        static ChannelInfo fetchProfileInfo(String id, Config config) { return new ChannelInfo(); }
    }
    static class YoutubeiResponses {
        static boolean modern;
        static String tr(String s) { return s; }
        static String largeAvatar(String s) { return s; }
        static boolean isClient143853() { return modern; }
    }
    static final String DEFAULT_AVATAR = "default";
    static String signedInEmail(Config config) { return "example@example.test"; }
    static String channel = "UCchannel";
    static String ownChannel(Config config) { return channel; }
    static final String TAG = "test";
""" + account_constants + constants + "\n".join(extract(s) for s in (
    "    private static byte[] stringMessage(",
    "    private static byte[] formattedString(",
    "    private static byte[] thumbnail(",
    "    private static byte[] bytesField(",
    "    private static byte[] accountSection(",
    "    private static byte[] topbar(",
    "    private static byte[] creationEntry(",
    "    private static byte[] creationOption(",
    "    private static byte[] menuLink(",
    "    private static byte[] menuUrl(",
    "    private static byte[] icon(",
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
        throw new AssertionError("missing field " + number);
    }
    static void topbarFor(int version, int endpoint) throws Exception {
        byte[] bytes = topbar(new Config(), version);
        ProtoReader bar = new ProtoReader(bytes, 0, bytes.length);
        ProtoReader camera = field(field(bar, 4), TOPBAR_BUTTON);
        ProtoReader icon = field(camera, 8);
        check(icon.readTag() == 8 && icon.readInt32() == 141, "camera icon");
        ProtoReader nav = field(camera, 9);
        check(nav.readTag() == (endpoint << 3 | 2), "camera endpoint for " + version);
        check(nav.readBytes().length == 0 && !nav.hasMore(), "empty camera endpoint");
        ProtoReader label = field(camera, 10);
        check(label.readTag() == 10 && label.readString().equals("Upload"), "camera label");
        ProtoReader search = field(field(bar, 4), TOPBAR_BUTTON);
        field(field(search, 9), SEARCH_ENDPOINT);
        field(field(bar, 4), TOPBAR_AVATAR);
    }
    static void text(ProtoReader r, String expected) throws Exception {
        ProtoReader run = field(r, 1);
        check(run.readTag() == 10 && run.readString().equals(expected), expected);
    }
    static void item(ProtoReader section, String title, int iconType, int endpoint)
            throws Exception {
        ProtoReader link = field(field(section, 1), COMPACT_LINK);
        ProtoReader icon = field(link, 1);
        check(icon.readTag() == 8 && icon.readInt32() == iconType, title + " icon");
        text(field(link, 3), title);
        if (endpoint != 0) field(field(link, 4), endpoint);
        check(!link.hasMore(), title + " endpoint");
    }
    static void accountMenu(boolean channelAvailable) throws Exception {
        YoutubeiResponses.modern = true;
        channel = channelAvailable ? "UCchannel" : "";
        byte[] bytes = topbar(new Config(), 14);
        ProtoReader bar = new ProtoReader(bytes, 0, bytes.length);
        field(bar, 4);
        field(bar, 4);
        ProtoReader avatar = field(field(bar, 4), TOPBAR_AVATAR);
        ProtoReader menu = field(field(avatar, 3), MULTI_PAGE_MENU);
        check(avatar.readTag() == (12 << 3) && !avatar.readBool(), "Premium wordmark disabled");
        ProtoReader header = field(field(menu, 1), ACTIVE_ACCOUNT_HEADER);
        text(field(header, 1), "Name");
        field(header, 2);
        check(!header.hasMore(), "email omitted");
        ProtoReader first = field(field(menu, 2), MENU_SECTION);
        item(first, "Your channel", 258, channelAvailable ? BROWSE_ENDPOINT : 0);
        ProtoReader studio = field(field(first, 1), COMPACT_LINK);
        ProtoReader studioIcon = field(studio, 1);
        check(studioIcon.readTag() == 8 && studioIcon.readInt32() == 34, "Studio icon");
        text(field(studio, 3), "YouTube Studio");
        ProtoReader studioUrl = field(field(studio, 4), 49679253);
        check(studioUrl.readTag() == 10 && studioUrl.readString().equals("https://studio.youtube.com/"),
                "Studio URL");
        item(first, "Time watched", 149, 0);
        item(first, "Get YouTube Premium", 117, 0);
        item(first, "Paid memberships", 501, 0);
        item(first, "Switch account", 182, SIGN_IN_ENDPOINT);
        item(first, "Turn on Incognito", 504, 0);
        check(!first.hasMore(), "first section ends before divider");
        ProtoReader second = field(field(menu, 2), MENU_SECTION);
        item(second, "Settings", 44, SETTINGS_ENDPOINT);
        item(second, "Terms & privacy policy", 573, 0);
        item(second, "Help & feedback", 80, 0);
        check(!second.hasMore(), "no sign out");
        text(field(field(field(menu, 6), MENU_TITLE), 2), "Account");
        check(!menu.hasMore(), "only two sections and title");
    }
    static void olderMenu() throws Exception {
        YoutubeiResponses.modern = false;
        channel = "UCchannel";
        byte[] bytes = topbar(new Config(), 12);
        ProtoReader bar = new ProtoReader(bytes, 0, bytes.length);
        field(bar, 4);
        field(bar, 4);
        ProtoReader menu = field(field(field(field(bar, 4), TOPBAR_AVATAR), 3), MULTI_PAGE_MENU);
        ProtoReader header = field(field(menu, 1), ACTIVE_ACCOUNT_HEADER);
        text(field(header, 1), "Name");
        text(field(header, 7), "example@example.test");
        ProtoReader section = field(field(menu, 2), MENU_SECTION);
        item(section, "My channel", 258, BROWSE_ENDPOINT);
        item(section, "Switch account", 182, SIGN_IN_ENDPOINT);
        item(section, "Settings", 44, SETTINGS_ENDPOINT);
        item(section, "Sign out", 381, SIGN_OUT_ENDPOINT);
        check(!section.hasMore() && !menu.hasMore(), "older menu unchanged");
    }
    static void url(ProtoReader r, String expected) throws Exception {
        ProtoReader endpoint = field(r, 49679253);
        check(endpoint.readTag() == 10 && endpoint.readString().equals(expected), "URL " + expected);
    }
    static void urlItem(ProtoReader section, String title, int iconType, String expected) throws Exception {
        ProtoReader link = field(field(section, 1), COMPACT_LINK);
        ProtoReader icon = field(link, 1);
        check(icon.readTag() == 8 && icon.readInt32() == iconType, title + " icon");
        text(field(link, 3), title);
        url(field(link, 4), expected);
        check(!link.hasMore(), title + " navigation only");
    }
    static void newAccountMenu() throws Exception {
        YoutubeiResponses.modern = true;
        Config.newAccount = true;
        channel = "UCchannel";
        byte[] raw = topbar(new Config(), 14);
        ProtoReader bar = new ProtoReader(raw, 0, raw.length);
        field(bar, 4);
        field(bar, 4);
        ProtoReader menu = field(field(field(field(bar, 4), TOPBAR_AVATAR), 3), MULTI_PAGE_MENU);
        ProtoReader header = field(field(menu, 1), ACTIVE_ACCOUNT_HEADER);
        text(field(header, 1), "Name");
        field(header, 2);
        text(field(header, 9), "example@example.test");
        text(field(header, 11), "Manage your Google Account");
        check(!header.hasMore(), "native new header fields");
        ProtoReader first = field(field(menu, 2), MENU_SECTION);
        item(first, "Your channel", 258, BROWSE_ENDPOINT);
        urlItem(first, "Time watched", 149, "https://www.youtube.com/account_time_watched");
        urlItem(first, "Get YouTube TV", 369, "https://tv.youtube.com/");
        urlItem(first, "Get YouTube Premium", 117, "https://www.youtube.com/premium");
        urlItem(first, "Paid memberships", 501, "https://www.youtube.com/paid_memberships");
        item(first, "Switch account", 182, SIGN_IN_ENDPOINT);
        item(first, "Turn on Incognito", 504, 0);
        check(!first.hasMore(), "first section complete");
        ProtoReader second = field(field(menu, 2), MENU_SECTION);
        item(second, "Settings", 44, SETTINGS_ENDPOINT);
        urlItem(second, "Help & feedback", 80, "https://support.google.com/youtube/");
        check(!second.hasMore(), "second section complete");
        ProtoReader footer = field(field(menu, 5), MENU_FOOTER);
        text(field(footer, 1), "Privacy Policy");
        text(field(footer, 2), "Terms of Service");
        url(field(footer, 4), "https://policies.google.com/privacy");
        url(field(footer, 5), "https://www.youtube.com/t/terms");
        text(field(field(field(menu, 6), MENU_TITLE), 2), "Account");
        check(!menu.hasMore(), "new menu complete");
        YouTubeAuth.email = "";
        raw = topbar(new Config(), 14);
        bar = new ProtoReader(raw, 0, raw.length);
        field(bar, 4);
        field(bar, 4);
        menu = field(field(field(field(bar, 4), TOPBAR_AVATAR), 3), MULTI_PAGE_MENU);
        header = field(field(menu, 1), ACTIVE_ACCOUNT_HEADER);
        field(header, 1);
        field(header, 2);
        text(field(header, 11), "Manage your Google Account");
        YouTubeAuth.email = "example@example.test";
        olderMenu();
        Config.newAccount = false;
    }
    static void premiumAppearance(boolean newMenu) throws Exception {
        YoutubeiResponses.modern = true;
        Config.newAccount = newMenu;
        Config.premium = true;
        byte[] raw = topbar(new Config(), 14);
        ProtoReader bar = new ProtoReader(raw, 0, raw.length);
        field(bar, 4);
        field(bar, 4);
        ProtoReader avatar = field(field(bar, 4), TOPBAR_AVATAR);
        ProtoReader menu = field(field(avatar, 3), MULTI_PAGE_MENU);
        check(avatar.readTag() == (12 << 3) && avatar.readBool(), "native Premium wordmark flag");
        ProtoReader header = field(field(menu, 1), ACTIVE_ACCOUNT_HEADER);
        field(header, 1);
        field(header, 2);
        text(field(header, 9), "example@example.test");
        text(field(header, 11), "Manage your Google Account");
        text(field(header, 7), "YouTube Premium");
        check(!header.hasMore(), "native status-strip fields");
        ProtoReader first = field(field(menu, 2), MENU_SECTION);
        item(first, "Your channel", 258, BROWSE_ENDPOINT);
        if (!newMenu) {
            ProtoReader studio = field(field(first, 1), COMPACT_LINK);
            field(studio, 1);
            text(field(studio, 3), "YouTube Studio");
        }
        if (newMenu) {
            urlItem(first, "Time watched", 149, "https://www.youtube.com/account_time_watched");
            urlItem(first, "Get YouTube TV", 369, "https://tv.youtube.com/");
            urlItem(first, "Paid memberships", 501, "https://www.youtube.com/paid_memberships");
        } else {
            item(first, "Time watched", 149, 0);
            item(first, "Paid memberships", 501, 0);
        }
        item(first, "Switch account", 182, SIGN_IN_ENDPOINT);
        item(first, "Turn on Incognito", 504, 0);
        check(!first.hasMore(), "Premium purchase row removed");
        YoutubeiResponses.modern = false;
        raw = topbar(new Config(), 12);
        bar = new ProtoReader(raw, 0, raw.length);
        field(bar, 4);
        field(bar, 4);
        avatar = field(field(bar, 4), TOPBAR_AVATAR);
        field(avatar, 2);
        field(avatar, 3);
        check(!avatar.hasMore(), "older client has no Premium flag");
        Config.premium = false;
        Config.newAccount = false;
    }
    static void accountDetails() throws Exception {
        YoutubeiResponses.modern = true;
        channel = "UCchannel";
        byte[] raw = accountSection(new Config());
        ProtoReader section = new ProtoReader(raw, 0, raw.length);
        ProtoReader item = field(field(section, 1), ACCOUNT_ITEM_RENDERER);
        ProtoReader account = field(field(item, 1), ACCOUNT_ITEM);
        text(field(account, 4), "Name");
        field(account, 12);
        text(field(account, 13), "2,370 subscribers");
        text(field(field(field(item, 7), ACCOUNT_GROUP_HEADER), 1), "example@example.test");
        YouTubeAuth.email = "";
        ChannelEndpoint.count = "";
        raw = accountSection(new Config());
        section = new ProtoReader(raw, 0, raw.length);
        item = field(field(section, 1), ACCOUNT_ITEM_RENDERER);
        account = field(field(item, 1), ACCOUNT_ITEM);
        field(account, 12);
        check(!account.hasMore(), "unknown subscriber count omitted");
        field(item, 5);
        check(!item.hasMore(), "unknown email omitted");
        YoutubeiResponses.modern = false;
        YouTubeAuth.email = "example@example.test";
        ChannelEndpoint.count = "2,370 subscribers";
        raw = accountSection(new Config());
        section = new ProtoReader(raw, 0, raw.length);
        item = field(field(section, 1), ACCOUNT_ITEM_RENDERER);
        account = field(field(item, 1), ACCOUNT_ITEM);
        field(account, 12);
        check(!account.hasMore(), "older client has no new account fields");
        field(item, 5);
        check(!item.hasMore(), "older client has no email heading");
    }
    static void creationOption(ProtoReader sheet, String title, int iconValue, boolean video)
            throws Exception {
        ProtoReader button = field(field(sheet, 1), TOPBAR_BUTTON);
        text(field(button, 5), title);
        ProtoReader icon = field(button, 8);
        check(icon.readTag() == 8 && icon.readInt32() == iconValue, title + " icon");
        ProtoReader nav = field(button, 9);
        if (video) field(nav, CAMERA_ENDPOINT);
        check(!nav.hasMore(), title + " endpoint");
    }
    static void createMenu() throws Exception {
        YoutubeiResponses.modern = true;
        Config.second = false;
        topbarFor(14, CAMERA_ENDPOINT);
        Config.second = true;
        byte[] raw = topbar(new Config(), 14);
        ProtoReader bar = new ProtoReader(raw, 0, raw.length);
        ProtoReader camera = field(field(bar, 4), TOPBAR_BUTTON);
        ProtoReader sheet = field(field(field(field(camera, 9), CREATION_ENTRY_ENDPOINT), 1),
                CREATION_ENTRY_RENDERER);
        creationOption(sheet, "Video", 370, true);
        creationOption(sheet, "Live", 372, false);
        creationOption(sheet, "Story", 371, false);
        creationOption(sheet, "Post", 390, false);
        text(field(sheet, 2), "Create");
        YoutubeiResponses.modern = false;
        topbarFor(14, CAMERA_ENDPOINT);
        topbarFor(12, 63555155);
        Config.second = false;
    }
    public static void main(String[] args) throws Exception {
        topbarFor(12, 63555155);
        topbarFor(13, 63555155);
        topbarFor(14, 98957793);
        topbarFor(15, 63555155);
        accountMenu(true);
        accountMenu(false);
        olderMenu();
        newAccountMenu();
        premiumAppearance(false);
        premiumAppearance(true);
        accountDetails();
        createMenu();
    }
}
"""

assert "topbar(config, version)" in source
assert "auth != null && version >= SIGN_IN_VERSION && YouTubeAuth.signedIn()" in source
assert "if (!YouTubeAuth.signedIn()) return protobuf(new byte[0]);" in source
with tempfile.TemporaryDirectory() as directory:
    directory = Path(directory)
    test = directory / "CameraButtonCheck.java"
    test.write_text(java)
    log = directory / "Log.java"
    log.write_text("""package android.util;
public class Log { public static int w(String tag, String message) { return 0; } }
""")
    subprocess.run(["javac", "-d", str(directory), *(str(p) for p in proto_dir.glob("*.java")), str(test), str(log)],
                   check=True)
    subprocess.run(["java", "-cp", str(directory), "CameraButtonCheck"], check=True)
print("Camera button and account menu checks passed")
