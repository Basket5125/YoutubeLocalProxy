package com.viitube.proxy;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import org.mozilla.geckoview.WebExtension;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The solver script (yt-dlp's EJS, in assets/solver) run by GeckoView: a built-in extension
 * whose background page talks to this class over native messaging. No page is shown and none
 * is loaded; the background page fetches the player script itself.
 */
final class GeckoSolver implements JsSolver.Engine {

    private static final String TAG = "GeckoSolver";
    private static final String EXTENSION_ID = "solver@ytproxy";
    private static final String NATIVE_APP = "ytproxy";

    private static GeckoSolver instance;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Waiter> waiting = new HashMap<String, Waiter>();
    private Context context;
    private GeckoRuntime runtime;
    private org.mozilla.geckoview.GeckoSession blank;
    private volatile WebExtension.Port port;
    private volatile boolean ready;
    private int nextId;

    private static final class Waiter {
        final CountDownLatch done = new CountDownLatch(1);
        JSONObject answer;
    }

    private GeckoSolver() {}

    /**
     * Starts GeckoView once and returns the engine; must run on the main thread of the
     * {@code :gecko} process ({@link GeckoService}), which is ended when nothing needs it.
     */
    static synchronized GeckoSolver start(Context context) {
        if (instance != null) return instance;
        instance = new GeckoSolver();
        instance.open(context.getApplicationContext());
        return instance;
    }

    private void open(Context context) {
        this.context = context;
        long started = System.currentTimeMillis();
        writeUserPrefs(context);
        try {
            GeckoRuntimeSettings settings = new GeckoRuntimeSettings.Builder()
                    .javaScriptEnabled(true)
                    .remoteDebuggingEnabled(false)
                    .consoleOutput(BuildConfig.DEBUG)
                    .aboutConfigEnabled(false)
                    // Nothing is browsed: no lookups of addresses at Google's Safe Browsing.
                    .contentBlocking(new org.mozilla.geckoview.ContentBlocking.Settings.Builder()
                            .safeBrowsing(org.mozilla.geckoview.ContentBlocking.SafeBrowsing.NONE)
                            .build())
                    .build();
            runtime = GeckoRuntime.create(context, settings);
        } catch (Throwable error) {
            android.util.Log.w(TAG, "GeckoView did not start: " + error);
            return;
        }
        // Extension background pages start once the first window has; a hidden blank page is
        // that window (nothing is drawn, it only has to exist).
        try {
            blank = new org.mozilla.geckoview.GeckoSession();
            blank.open(runtime);
            blank.loadUri("about:blank");
        } catch (Throwable error) {
            android.util.Log.w(TAG, "no blank page: " + error);
        }
        runtime.getWebExtensionController()
                .ensureBuiltIn("resource://android/assets/solver/", EXTENSION_ID)
                .accept(new GeckoResult.Consumer<WebExtension>() {
                    @Override
                    public void accept(WebExtension extension) {
                        if (extension == null) return;
                        extension.setMessageDelegate(new Messages(), NATIVE_APP);
                        android.util.Log.i(TAG, "solver extension loaded in "
                                + (System.currentTimeMillis() - started) + "ms");
                    }
                }, new GeckoResult.Consumer<Throwable>() {
                    @Override
                    public void accept(Throwable error) {
                        android.util.Log.w(TAG, "solver extension failed: " + error);
                    }
                });
    }

    private final class Messages implements WebExtension.MessageDelegate {
        @Override
        public void onConnect(WebExtension.Port connected) {
            port = connected;
            connected.setDelegate(new Answers());
        }
    }

    private final class Answers implements WebExtension.PortDelegate {
        @Override
        public void onPortMessage(Object message, WebExtension.Port from) {
            if (!(message instanceof JSONObject)) return;
            JSONObject answer = (JSONObject) message;
            if ("ready".equals(answer.optString("type"))) {
                ready = true;
                android.util.Log.i(TAG, "solver ready");
                return;
            }
            Waiter waiter;
            synchronized (waiting) {
                waiter = waiting.remove(answer.optString("id"));
            }
            if (waiter == null) return;
            waiter.answer = answer;
            waiter.done.countDown();
        }

        @Override
        public void onDisconnect(WebExtension.Port gone) {
            if (port == gone) {
                port = null;
                ready = false;
                android.util.Log.w(TAG, "solver disconnected");
            }
        }
    }

    @Override
    public boolean ready() {
        return ready && port != null;
    }

    @Override
    public JSONObject solve(String playerUrl, JSONArray requests, long timeoutMs) throws Exception {
        return send(new JSONObject().put("player", playerUrl).put("requests", requests), timeoutMs);
    }

    @Override
    public JSONObject mint(String identifier, long timeoutMs) throws Exception {
        return send(new JSONObject().put("mint", identifier), timeoutMs);
    }

    private JSONObject send(final JSONObject message, long timeoutMs) throws Exception {
        final WebExtension.Port target = port;
        if (target == null) throw new java.io.IOException("the solver is not running");
        final String id;
        Waiter waiter = new Waiter();
        synchronized (waiting) {
            id = Integer.toString(++nextId);
            waiting.put(id, waiter);
        }
        message.put("id", id);
        long started = System.currentTimeMillis();
        main.post(new Runnable() {
            @Override
            public void run() {
                target.postMessage(message);
            }
        });
        if (!waiter.done.await(timeoutMs, TimeUnit.MILLISECONDS)) {
            synchronized (waiting) {
                waiting.remove(id);
            }
            throw new java.io.IOException("the solver did not answer in " + timeoutMs + "ms");
        }
        long took = System.currentTimeMillis() - started;
        if (took > 500) android.util.Log.i(TAG, "solved in " + took + "ms");
        return waiter.answer;
    }

    /**
     * Engine settings, as user.js in the profile (GeckoView ignores configFilePath before
     * Android 5): the solver's first run takes longer than the slow-script limit, which would
     * reload its page mid-answer; nothing is drawn, so no separate graphics process; and none of
     * the background services a browser talks to Mozilla for.
     */
    private static void writeUserPrefs(Context context) {
        String[][] prefs = {
            {"dom.max_script_run_time", "0"},
            {"dom.max_chrome_script_run_time", "0"},
            {"dom.max_ext_content_script_run_time", "0"},
            {"layers.gpu-process.enabled", "false"},
            // The solver's page blocks for seconds; in a separate process the hang monitor
            // would end it (and the answer with it).
            {"extensions.webextensions.remote", "false"},
            // Background pages normally wait for the first browser window; there is none.
            {"extensions.webextensions.background-delayed-startup", "false"},
            {"dom.ipc.processHangMonitor", "false"},
            {"dom.ipc.reportProcessHangs", "false"},
            {"services.settings.server", "\"data:,\""},
            {"network.captive-portal-service.enabled", "false"},
            {"network.connectivity-service.enabled", "false"},
            {"browser.safebrowsing.malware.enabled", "false"},
            {"browser.safebrowsing.phishing.enabled", "false"},
            {"browser.safebrowsing.downloads.enabled", "false"},
            {"extensions.getAddons.cache.enabled", "false"},
            {"toolkit.telemetry.enabled", "false"},
            {"datareporting.healthreport.uploadEnabled", "false"},
        };
        StringBuilder userJs = new StringBuilder();
        for (String[] pref : prefs) {
            userJs.append("user_pref(\"").append(pref[0]).append("\", ").append(pref[1]).append(");\n");
        }
        java.io.File mozilla = new java.io.File(context.getFilesDir(), "mozilla");
        java.io.File profilesIni = new java.io.File(mozilla, "profiles.ini");
        try {
            String profile = null;
            if (profilesIni.isFile()) {
                java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader(profilesIni));
                try {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (line.startsWith("Path=")) {
                            profile = line.substring(5).trim();
                            break;
                        }
                    }
                } finally {
                    reader.close();
                }
            }
            if (profile == null || profile.isEmpty()) {
                profile = "solver.default";
                if (!mozilla.isDirectory() && !mozilla.mkdirs()) return;
                write(profilesIni, "[Profile0]\nName=default\nIsRelative=1\nPath=" + profile
                        + "\nDefault=1\n\n[General]\nStartWithLastProfile=1\nVersion=2\n");
            }
            java.io.File dir = new java.io.File(mozilla, profile);
            if (!dir.isDirectory() && !dir.mkdirs()) return;
            write(new java.io.File(dir, "user.js"), userJs.toString());
        } catch (java.io.IOException e) {
            android.util.Log.w(TAG, "engine settings not written: " + e);
        }
    }

    private static void write(java.io.File file, String text) throws java.io.IOException {
        java.io.FileOutputStream out = new java.io.FileOutputStream(file);
        try {
            out.write(text.getBytes("UTF-8"));
        } finally {
            out.close();
        }
    }
}
