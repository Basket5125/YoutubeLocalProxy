package com.viitube.proxy;

import android.content.Context;

/**
 * The JavaScript engine of the gecko flavor (GeckoView), unless switched off. Nothing starts
 * here: GeckoView runs in its own process only while a token is minted ({@link GeckoClient}).
 */
final class JsEngines {
    private JsEngines() {}

    static void start(Context context, Config config) {
        if (!config.getBool("js_engine", true)) return;
        JsSolver.use(new GeckoClient(context));
    }
}
