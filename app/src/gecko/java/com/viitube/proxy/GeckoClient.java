package com.viitube.proxy;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The proxy's side of {@link GeckoService}: starts the GeckoView process when a token (or a
 * signature) is asked for and lets it end a minute after the last request, so GeckoView's
 * memory is in use only for the seconds it works, not all the time the proxy runs.
 *
 * <p>{@link #ready()} is true only while the process runs; the web clients' links are then
 * signed with it, and otherwise skipped as in the classic flavor. A token is the one thing that
 * starts it.
 */
final class GeckoClient implements JsSolver.Engine {

    private static final String TAG = "GeckoClient";
    /** How long the process is kept after the last request. */
    private static final long IDLE_MS = 60000;
    /** GeckoView's start and the solver extension's, on an old phone. */
    private static final long START_MS = 45000;

    private final Context context;
    private final Handler replies;
    private final Messenger replyTo;
    private final Map<Integer, Waiter> waiting = new HashMap<Integer, Waiter>();

    private Messenger service;
    private Connection connection;
    private CountDownLatch connected;
    private volatile boolean ready;
    private volatile long lastUse;
    private int busy;
    private int nextId;

    private static final class Waiter {
        final CountDownLatch done = new CountDownLatch(1);
        Message answer;
    }

    GeckoClient(Context context) {
        this.context = context.getApplicationContext();
        HandlerThread thread = new HandlerThread("GeckoClient");
        thread.start();
        replies = new Handler(thread.getLooper()) {
            @Override
            public void handleMessage(Message message) {
                Waiter waiter;
                synchronized (waiting) {
                    waiter = waiting.remove(Integer.valueOf(message.arg1));
                }
                if (waiter == null) return;
                waiter.answer = Message.obtain(message);
                waiter.done.countDown();
            }
        };
        replyTo = new Messenger(replies);
    }

    @Override
    public boolean ready() {
        return ready;
    }

    @Override
    public JSONObject solve(String playerUrl, JSONArray requests, long timeoutMs) throws Exception {
        Bundle data = new Bundle();
        data.putString("kind", "solve");
        data.putString("player", playerUrl);
        data.putString("requests", requests.toString());
        return ask(data, timeoutMs);
    }

    @Override
    public JSONObject mint(String identifier, long timeoutMs) throws Exception {
        Bundle data = new Bundle();
        data.putString("kind", "mint");
        data.putString("identifier", identifier);
        return ask(data, timeoutMs);
    }

    private JSONObject ask(Bundle data, long timeoutMs) throws Exception {
        synchronized (this) {
            busy++;
        }
        try {
            Messenger target = open();
            data.putLong("timeout", timeoutMs);
            Message answer = send(target, GeckoService.ASK, data, timeoutMs + 5000);
            String json = answer.getData().getString("json");
            return new JSONObject(json == null ? "{\"type\":\"error\",\"error\":\"no answer\"}" : json);
        } finally {
            synchronized (this) {
                busy--;
                lastUse = System.currentTimeMillis();
            }
            closeLater();
        }
    }

    /** The running service, started (and waited for) if it is not. */
    private Messenger open() throws Exception {
        CountDownLatch latch;
        synchronized (this) {
            if (ready && service != null) return service;
            if (connection == null) {
                android.util.Log.i(TAG, "starting GeckoView");
                connected = new CountDownLatch(1);
                connection = new Connection();
                if (!context.bindService(new Intent(context, GeckoService.class), connection,
                        Context.BIND_AUTO_CREATE)) {
                    connection = null;
                    throw new java.io.IOException("GeckoView process did not start");
                }
            }
            latch = connected;
        }
        long started = System.currentTimeMillis();
        if (!latch.await(START_MS, TimeUnit.MILLISECONDS)) {
            throw new java.io.IOException("GeckoView process did not start in " + START_MS + "ms");
        }
        Messenger target;
        synchronized (this) {
            target = service;
        }
        if (target == null) throw new java.io.IOException("GeckoView process ended");
        Bundle hello = new Bundle();
        hello.putLong("timeout", START_MS);
        Message answer = send(target, GeckoService.HELLO, hello, START_MS + 5000);
        if (answer.arg2 != 1) throw new java.io.IOException("the solver did not start");
        synchronized (this) {
            if (service == target) ready = true;
        }
        android.util.Log.i(TAG, "GeckoView ready in " + (System.currentTimeMillis() - started) + "ms");
        return target;
    }

    private Message send(Messenger target, int what, Bundle data, long timeoutMs) throws Exception {
        Waiter waiter = new Waiter();
        int id;
        synchronized (waiting) {
            id = ++nextId;
            waiting.put(Integer.valueOf(id), waiter);
        }
        Message message = Message.obtain(null, what, id, 0);
        message.setData(data);
        message.replyTo = replyTo;
        target.send(message);
        if (!waiter.done.await(timeoutMs, TimeUnit.MILLISECONDS)) {
            synchronized (waiting) {
                waiting.remove(Integer.valueOf(id));
            }
            throw new java.io.IOException("GeckoView did not answer in " + timeoutMs + "ms");
        }
        return waiter.answer;
    }

    /** Lets the process go once nothing has asked for a minute. */
    private void closeLater() {
        replies.postDelayed(new Runnable() {
            @Override
            public void run() {
                synchronized (GeckoClient.this) {
                    if (connection == null || busy > 0) return;
                    if (System.currentTimeMillis() - lastUse < IDLE_MS) return;
                    android.util.Log.i(TAG, "GeckoView idle, ending its process");
                    try {
                        context.unbindService(connection);
                    } catch (IllegalArgumentException ignored) {
                        // Already unbound.
                    }
                    connection = null;
                    service = null;
                    ready = false;
                }
            }
        }, IDLE_MS + 1000);
    }

    private final class Connection implements ServiceConnection {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            synchronized (GeckoClient.this) {
                if (connection != this) return;
                service = new Messenger(binder);
                connected.countDown();
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            synchronized (GeckoClient.this) {
                if (connection != this) return;
                android.util.Log.w(TAG, "GeckoView process died");
                try {
                    context.unbindService(this);
                } catch (IllegalArgumentException ignored) {
                    // Already unbound.
                }
                connection = null;
                service = null;
                ready = false;
                if (connected != null) connected.countDown();
            }
        }
    }
}
