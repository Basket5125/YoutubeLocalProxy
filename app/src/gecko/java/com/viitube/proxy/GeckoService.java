package com.viitube.proxy;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * GeckoView in a process of its own ({@code :gecko}). GeckoView cannot be stopped and started
 * again inside one process and holds well over 100 MB while it runs, so it lives here: the
 * proxy binds this service only while it needs a token or a signature ({@link GeckoClient}),
 * and when it lets go the whole process ends and its memory goes back to the phone.
 *
 * <p>Requests come as {@link #ASK} with "kind" ("solve" or "mint"), "player", "requests",
 * "identifier" and "timeout"; the answer goes back to replyTo with the same arg1 and "json".
 * {@link #HELLO} is answered once the solver extension is ready (arg2 1) or has not become
 * ready within the time asked for (arg2 0).
 */
public final class GeckoService extends Service {

    static final int HELLO = 1;
    static final int ASK = 2;

    private static final String TAG = "GeckoService";

    private GeckoSolver solver;
    private Messenger messenger;

    @Override
    public void onCreate() {
        super.onCreate();
        android.util.Log.i(TAG, "GeckoView process started");
        solver = GeckoSolver.start(this);
        messenger = new Messenger(new Handler(Looper.getMainLooper()) {
            @Override
            public void handleMessage(final Message message) {
                // Answers are waited for off the main thread: GeckoView delivers them there.
                final Message copy = Message.obtain(message);
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        answer(copy);
                    }
                }, "GeckoService request").start();
            }
        });
    }

    @Override
    public IBinder onBind(Intent intent) {
        return messenger.getBinder();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        stopSelf();
        return false;
    }

    @Override
    public void onDestroy() {
        android.util.Log.i(TAG, "GeckoView process ends");
        super.onDestroy();
        // GeckoView cannot be shut down and kept; ending the process is what frees it.
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    private void answer(Message message) {
        Messenger back = message.replyTo;
        if (back == null) return;
        Bundle data = message.getData();
        Message reply = Message.obtain(null, message.what, message.arg1, 0);
        try {
            if (message.what == HELLO) {
                long until = System.currentTimeMillis() + data.getLong("timeout", 30000);
                while (!solver.ready() && System.currentTimeMillis() < until) {
                    Thread.sleep(100);
                }
                reply.arg2 = solver.ready() ? 1 : 0;
            } else if (message.what == ASK) {
                long timeout = data.getLong("timeout", 30000);
                JSONObject answer;
                if ("mint".equals(data.getString("kind"))) {
                    answer = solver.mint(data.getString("identifier"), timeout);
                } else {
                    answer = solver.solve(data.getString("player"),
                            new JSONArray(data.getString("requests")), timeout);
                }
                Bundle out = new Bundle();
                out.putString("json", answer.toString());
                reply.setData(out);
            } else {
                return;
            }
        } catch (Exception e) {
            Bundle out = new Bundle();
            out.putString("json", "{\"type\":\"error\",\"error\":" + JSONObject.quote(String.valueOf(e)) + "}");
            reply.setData(out);
        }
        try {
            back.send(reply);
        } catch (RemoteException ignored) {
            // The proxy went away; nothing waits for this answer.
        }
    }
}
