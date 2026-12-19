package com.viitube.proxy;

import com.viitube.proxy.proto.ProtoReader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Locally hides notification rows without modifying the YouTube account. */
final class NotificationActions {
    private static final String PREFIX = "proxy-hide-notification-";
    private static final Map<String, String> TARGETS = new LinkedHashMap<String, String>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> entry) {
            return size() > 256;
        }
    };

    private NotificationActions() { }

    static synchronized void clear() {
        TARGETS.clear();
    }

    static synchronized String remember(String key) {
        if (key == null || key.isEmpty()) return "";
        String token = PREFIX + UUID.randomUUID().toString();
        TARGETS.put(token, key);
        return token;
    }

    static List<InnertubeEndpoint.Notification> visible(List<InnertubeEndpoint.Notification> items) {
        List<InnertubeEndpoint.Notification> visible = new ArrayList<InnertubeEndpoint.Notification>();
        for (InnertubeEndpoint.Notification item : items) {
            if (!YouTubeAuth.notificationHidden(item.key)) visible.add(item);
        }
        return visible;
    }

    static byte[] answer(String path, byte[] body) throws IOException {
        if (!"comment/perform_comment_action".equals(path)) return null;
        ProtoReader reader = new ProtoReader(body, 0, body.length);
        String action = "";
        int count = 0;
        while (reader.hasMore()) {
            int tag = reader.readTag();
            if (tag == 18) {
                String value = reader.readString();
                if (value.startsWith(PREFIX)) action = value;
                count++;
            } else {
                reader.skip(tag);
            }
        }
        if (action.isEmpty()) return null;
        synchronized (YouTubeAuth.class) {
            if (count != 1 || !YouTubeAuth.signedIn()) throw new IOException("Invalid notification action");
            synchronized (NotificationActions.class) {
                String key = TARGETS.get(action);
                if (key == null) throw new IOException("Notification is no longer available");
                YouTubeAuth.hideNotification(key);
                TARGETS.remove(action);
            }
        }
        return AccountActions.DONE;
    }
}
