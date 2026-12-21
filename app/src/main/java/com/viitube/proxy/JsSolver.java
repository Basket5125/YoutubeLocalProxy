package com.viitube.proxy;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Signs the stream links of YouTube's web clients. Their links come with a scrambled signature
 * ("s") and a throttling parameter ("n"); only YouTube's own player script turns them into the
 * values the server accepts. That needs a JavaScript engine, which only the gecko flavor of this
 * app carries (GeckoView, see {@code GeckoSolver}); in the classic flavor {@link #available()} is
 * always false and links of that kind stay unused, as before.
 */
final class JsSolver {

    /** Runs the solver script: the answer to one request of the yt-dlp EJS protocol. */
    interface Engine {
        boolean ready();

        /** {"type":"result","responses":[...]} for the given player script and requests. */
        JSONObject solve(String playerUrl, JSONArray requests, long timeoutMs) throws Exception;

        /** {"type":"token","token":...} - a proof-of-origin token for the identifier. */
        JSONObject mint(String identifier, long timeoutMs) throws Exception;
    }

    private static volatile Engine engine;

    /** The first answer preprocesses the 2-3 MB player script, which takes seconds on a phone. */
    private static final long TIMEOUT_MS = 30000;
    private static final int MAX_KEPT = 400;

    private static final Map<String, String> SOLVED = new LinkedHashMap<String, String>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > MAX_KEPT;
        }
    };

    /** A player script the solver failed on is not tried again for a while (each try takes seconds). */
    private static final long FAILED_RETRY_MS = 10L * 60 * 1000;
    private static volatile String failedPlayer = "";
    private static volatile long failedAt;

    private JsSolver() {}

    static void use(Engine solver) {
        engine = solver;
    }

    /** Whether this build carries an engine (gecko flavor, not switched off), running or not. */
    static boolean installed() {
        return engine != null;
    }

    /** Whether the engine runs now (GeckoView is started only to mint a token). */
    static boolean available() {
        Engine solver = engine;
        return solver != null && solver.ready();
    }

    /**
     * The real signature and "n" of one link in a single call ({sig, n}, either may be null
     * when it was not asked for); null when the solver failed.
     */
    static String[] solve(String playerUrl, String scrambled, String challenge) {
        Engine solver = engine;
        if (solver == null || playerUrl == null) return null;
        String sigKey = playerUrl + "|sig|" + scrambled;
        String nKey = playerUrl + "|n|" + challenge;
        String sig = null;
        String n = null;
        synchronized (SOLVED) {
            if (scrambled != null) sig = SOLVED.get(sigKey);
            if (challenge != null) n = SOLVED.get(nKey);
        }
        boolean needSig = scrambled != null && sig == null;
        boolean needN = challenge != null && n == null;
        if (!needSig && !needN) return new String[]{sig, n};
        if (playerUrl.equals(failedPlayer) && System.currentTimeMillis() - failedAt < FAILED_RETRY_MS) {
            return null;
        }
        try {
            JSONArray requests = new JSONArray();
            if (needSig) requests.put(request("sig", scrambled));
            if (needN) requests.put(request("n", challenge));
            JSONObject output = solver.solve(playerUrl, requests, TIMEOUT_MS);
            if (!"result".equals(output.optString("type"))) {
                String error = output.optString("error");
                android.util.Log.w("JsSolver", "not solved: " + error);
                // A script the solver cannot read is left alone for a while; a failed download
                // of it is not a reason to.
                if (!error.contains("NetworkError") && !error.startsWith("HTTP ")) {
                    failedPlayer = playerUrl;
                    failedAt = System.currentTimeMillis();
                }
                return null;
            }
            JSONArray responses = output.getJSONArray("responses");
            int at = 0;
            if (needSig) sig = answer(responses.getJSONObject(at++), scrambled, "sig");
            if (needN) n = answer(responses.getJSONObject(at), challenge, "n");
            if ((needSig && sig == null) || (needN && n == null)) return null;
            synchronized (SOLVED) {
                if (needSig) SOLVED.put(sigKey, sig);
                if (needN) SOLVED.put(nKey, n);
            }
            return new String[]{sig, n};
        } catch (Exception e) {
            android.util.Log.w("JsSolver", "not solved: " + e);
            return null;
        }
    }

    /** Has the solver read a new player script ahead of the first video that needs it. */
    static void warm(final String playerUrl) {
        if (!available() || playerUrl == null) return;
        Thread warm = new Thread(new Runnable() {
            @Override
            public void run() {
                long started = System.currentTimeMillis();
                if (solve(playerUrl, "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789ab", "abcdefghijklmnop") != null) {
                    android.util.Log.i("JsSolver", "player script read in "
                            + (System.currentTimeMillis() - started) + "ms");
                }
            }
        }, "JsSolver warm-up");
        warm.setPriority(Thread.MIN_PRIORITY);
        warm.start();
    }

    private static JSONObject request(String type, String challenge) throws Exception {
        return new JSONObject().put("type", type).put("challenges", new JSONArray().put(challenge));
    }

    private static String answer(JSONObject response, String challenge, String type) {
        if (!"result".equals(response.optString("type"))) {
            android.util.Log.w("JsSolver", type + " not solved: " + response.optString("error"));
            return null;
        }
        JSONObject data = response.optJSONObject("data");
        String value = data == null ? "" : data.optString(challenge, "");
        return value.isEmpty() ? null : value;
    }

    /** Minting the first token runs YouTube's BotGuard program: tens of seconds on a phone. */
    private static final long MINT_TIMEOUT_MS = 60000;

    /** A proof-of-origin token for an identifier (a visitor id or a video id), or "". */
    static String mint(String identifier) {
        Engine solver = engine;
        if (solver == null || identifier == null || identifier.isEmpty()) return "";
        try {
            long started = System.currentTimeMillis();
            JSONObject output = solver.mint(identifier, MINT_TIMEOUT_MS);
            String token = output.optString("token", "");
            if (token.isEmpty()) {
                android.util.Log.w("JsSolver", "no token: " + output.optString("error"));
            } else {
                android.util.Log.i("JsSolver", "minted a token (" + token.length() + " characters) in "
                        + (System.currentTimeMillis() - started) + "ms");
            }
            return token;
        } catch (Exception e) {
            android.util.Log.w("JsSolver", "no token: " + e);
            return "";
        }
    }
}
