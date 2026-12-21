package com.viitube.proxy;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.MessageDigest;
import java.util.Locale;
import java.util.Map;

/**
 * A signed-in YouTube session, the way a browser holds one: the Google session cookies of
 * youtube.com (SID, HSID, SSID, SAPISID...) and the account's DATASYNC_ID. Requests made with the
 * web clients are then signed like youtube.com signs its own: the cookies, and an
 * {@code Authorization: SAPISIDHASH} header computed from SAPISID, the time and the origin.
 *
 * <p>The session is kept in this app's private preferences, not in config.json, so it never
 * ends up in a crash report or a copied config.
 */
final class YouTubeAuth {

    private static final String PREFS = "youtube_auth";
    /** The cookies a signed-in youtube.com request carries. */
    static final String[] COOKIES = {"SID", "HSID", "SSID", "APISID", "SAPISID",
            "__Secure-1PSID", "__Secure-3PSID", "__Secure-1PAPISID", "__Secure-3PAPISID",
            "SIDCC", "__Secure-1PSIDCC", "__Secure-3PSIDCC", "LOGIN_INFO"};

    private static volatile SharedPreferences prefs;
    private static volatile String cookieHeader = "";
    private static volatile String sapisid = "";
    private static volatile String datasyncId = "";
    private static volatile String accountName = "";
    private static volatile String accountEmail = "";

    private YouTubeAuth() { }

    /** Loads the saved session; called when the service and the settings start. */
    static synchronized void init(Context context) {
        if (prefs != null) return;
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        cookieHeader = prefs.getString("cookies", "");
        sapisid = prefs.getString("sapisid", "");
        datasyncId = prefs.getString("datasync", "");
        accountName = prefs.getString("name", "");
        accountEmail = prefs.getString("email", "");
    }

    /**
     * Set for the request being answered when the app itself is signed out (it sent no token):
     * then nothing in that answer may come from the account, even though the proxy holds one.
     */
    private static final ThreadLocal<Boolean> ANONYMOUS = new ThreadLocal<Boolean>();

    static void setAnonymous(boolean anonymous) {
        if (anonymous) ANONYMOUS.set(Boolean.TRUE); else ANONYMOUS.remove();
    }

    static boolean isAnonymousRequest() {
        return Boolean.TRUE.equals(ANONYMOUS.get());
    }

    static boolean signedIn() {
        if (Boolean.TRUE.equals(ANONYMOUS.get())) return false;
        return !sapisid.isEmpty() && !cookieHeader.isEmpty();
    }

    static String accountName() {
        return accountName;
    }

    /** DATASYNC_ID of the signed-in account, the identity token the account switcher selects by. */
    static String datasyncId() {
        return datasyncId;
    }

    private static volatile String accountPhoto;

    /** The account's picture (youtube.com's accountPhoto), "" when not known yet. */
    static String accountPhoto() {
        if (accountPhoto == null) accountPhoto = prefs == null ? "" : prefs.getString("photo", "");
        return accountPhoto;
    }

    static synchronized void savePhoto(String url) {
        accountPhoto = url == null ? "" : url;
        if (prefs != null) prefs.edit().putString("photo", accountPhoto).commit();
    }

    /** The email as saved, "" when it was never learned. */
    static String storedEmail() {
        return accountEmail;
    }

    static synchronized void saveEmail(String email) {
        accountEmail = email == null ? "" : email;
        if (prefs != null) prefs.edit().putString("email", accountEmail).commit();
    }

    /** The account's email, for the synthetic account the apps list; a fallback when unknown. */
    static String accountEmail() {
        if (!accountEmail.isEmpty()) return accountEmail;
        if (accountName.contains("@")) return accountName;
        return "me@youtube.local";
    }

    /**
     * Saves a session from a WebView's cookie string ("a=b; c=d"). Only the Google session cookies
     * are kept; false when the string has no signed-in session in it (no SAPISID or SID).
     */
    static synchronized boolean saveFromCookies(String cookies) {
        Map<String, String> found = new java.util.LinkedHashMap<String, String>();
        if (cookies != null) {
            for (String part : cookies.split(";")) {
                int eq = part.indexOf('=');
                if (eq <= 0) continue;
                String name = part.substring(0, eq).trim();
                String value = part.substring(eq + 1).trim();
                for (String wanted : COOKIES) {
                    if (wanted.equals(name)) found.put(name, value);
                }
            }
        }
        String apisid = found.containsKey("SAPISID") ? found.get("SAPISID") : found.get("__Secure-3PAPISID");
        if (apisid == null || apisid.isEmpty() || !found.containsKey("SID")) return false;
        if (!found.containsKey("SAPISID")) found.put("SAPISID", apisid);
        if (!found.containsKey("__Secure-3PAPISID")) found.put("__Secure-3PAPISID", apisid);
        StringBuilder header = new StringBuilder();
        for (Map.Entry<String, String> entry : found.entrySet()) {
            if (header.length() > 0) header.append("; ");
            header.append(entry.getKey()).append('=').append(entry.getValue());
        }
        cookieHeader = header.toString();
        sapisid = apisid;
        ownChannel = "";
        CommentActions.clear();
        NotificationActions.clear();
        InnertubeEndpoint.clearCommentMemory();
        ChannelEndpoint.clearCommunity();
        prefs.edit().putString("cookies", cookieHeader).putString("sapisid", sapisid)
                .remove("channel").remove("hidden_notifications_list").remove("read_channel_dots_list").commit();
        InnertubeEndpoint.forgetAccountLists();
        return true;
    }

    static synchronized void saveAccount(String datasync, String name, String email) {
        if (!datasyncId.isEmpty() && datasync != null && !datasyncId.equals(datasync)) {
            NotificationActions.clear();
            prefs.edit().remove("hidden_notifications_list").remove("read_channel_dots_list").commit();
        }
        datasyncId = datasync == null ? "" : datasync;
        accountName = name == null ? "" : name;
        accountEmail = email == null ? "" : email;
        prefs.edit().putString("datasync", datasyncId).putString("name", accountName)
                .putString("email", accountEmail).commit();
    }

    static synchronized void signOut() {
        CommentActions.clear();
        NotificationActions.clear();
        InnertubeEndpoint.clearCommentMemory();
        ChannelEndpoint.clearCommunity();
        cookieHeader = "";
        sapisid = "";
        datasyncId = "";
        accountName = "";
        accountEmail = "";
        accountPhoto = "";
        ownChannel = "";
        if (prefs != null) prefs.edit().clear().commit();
        // The lists read with the session (subscriptions, playlists, feeds) were its own.
        InnertubeEndpoint.forgetAccountLists();
    }

    private static volatile String ownChannel;

    /** The account's own channel id (UC...), "" when not known yet. */
    static String ownChannel() {
        if (ownChannel == null) ownChannel = prefs == null ? "" : prefs.getString("channel", "");
        return ownChannel;
    }

    /**
     * A set of strings kept in the preferences as one line, one entry per line: the preferences'
     * own string sets only exist from Android 3.0, and this app runs on 2.3.
     */
    private static java.util.Set<String> stringSet(String key) {
        java.util.Set<String> set = new java.util.HashSet<String>();
        String value = prefs.getString(key, "");
        for (String part : value.split("\n")) if (!part.isEmpty()) set.add(part);
        return set;
    }

    private static boolean putStringSet(String key, java.util.Set<String> set) {
        StringBuilder value = new StringBuilder();
        for (String part : set) value.append(part).append('\n');
        return prefs.edit().putString(key, value.toString()).commit();
    }

    static synchronized boolean notificationHidden(String key) {
        return prefs != null && stringSet("hidden_notifications_list").contains(key);
    }

    static synchronized void hideNotification(String key) throws java.io.IOException {
        if (!signedIn() || prefs == null) throw new java.io.IOException("Notification session unavailable");
        java.util.Set<String> hidden = new java.util.HashSet<String>(
                stringSet("hidden_notifications_list"));
        hidden.add(key);
        if (!putStringSet("hidden_notifications_list", hidden))
            throw new java.io.IOException("Could not save hidden notification");
    }

    static synchronized boolean channelDotRead(String channelId) {
        return prefs != null && stringSet("read_channel_dots_list").contains(channelId);
    }

    static synchronized void markChannelDotRead(String channelId) throws java.io.IOException {
        if (!signedIn() || prefs == null) throw new java.io.IOException("Channel session unavailable");
        java.util.Set<String> read = new java.util.HashSet<String>(
                stringSet("read_channel_dots_list"));
        if (read.add(channelId) && !putStringSet("read_channel_dots_list", read))
            throw new java.io.IOException("Could not save channel dot state");
    }

    static synchronized void saveOwnChannel(String channelId) {
        ownChannel = channelId == null ? "" : channelId;
        if (prefs != null) prefs.edit().putString("channel", ownChannel).commit();
    }

    /**
     * Adds the session to a request for {@code origin} ("https://www.youtube.com"): the cookies,
     * SAPISIDHASH over "[datasync ]time SAPISID origin", the origin and the account index.
     */
    static void sign(Map<String, String> headers, String origin) {
        if (!signedIn()) return;
        long now = System.currentTimeMillis() / 1000;
        String user = lastPart(datasyncId);
        String input = (user.isEmpty() ? "" : user + " ") + now + " " + sapisid + " " + origin;
        headers.put("Cookie", cookieHeader);
        headers.put("Authorization", "SAPISIDHASH " + now + "_" + sha1(input) + (user.isEmpty() ? "" : "_u"));
        headers.put("Origin", origin);
        headers.put("X-Origin", origin);
        headers.put("X-Goog-AuthUser", "0");
    }

    /** The cookie header alone, for plain page requests. */
    static String cookieHeader() {
        return cookieHeader;
    }

    /** DATASYNC_ID is "channel||user" or "user||"; the hash takes its last non-empty part. */
    private static String lastPart(String datasync) {
        String result = "";
        for (String part : datasync.split("\\|\\|")) {
            if (!part.isEmpty()) result = part;
        }
        return result;
    }

    private static String sha1(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(text.getBytes("UTF-8"));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) hex.append(String.format(Locale.US, "%02x", b & 0xff));
            return hex.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
