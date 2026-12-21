// What core.min.js expects around it (the same glue yt-dlp puts between lib and core).
function require(name) {
  const result = (lib && lib.lib ? lib.lib : lib)[name];
  if (!result) {
    throw "Missing library: " + name;
  }
  return result;
}
if (typeof structuredClone !== "function") {
  // eslint-disable-next-line no-var
  var structuredClone = function (x) { return JSON.parse(JSON.stringify(x)); };
}

// core.min.js compiles the preprocessed player with Function("_result", code) and runs it for
// every request, which takes seconds on an old phone. The functions it leaves in _result
// ({n, sig}) do not change for one player, so they are made once per player and kept.
(function () {
  const RealFunction = Function;
  const real = globalThis;
  function sandbox() {
    const store = Object.create(null);
    const own = new Proxy(store, {
      get: function (target, key) {
        if (key in target) return target[key];
        if (key === "globalThis" || key === "window" || key === "self" || key === "top"
            || key === "parent") return own;
        const value = real[key];
        // Methods of the page (setTimeout, fetch...) only run with the page as "this";
        // constructors and namespaces (Date, Math, URL) are passed as they are.
        if (typeof value === "function" && typeof key === "string" && !/^[A-Z]/.test(key)) {
          return value.bind(real);
        }
        return value;
      },
      set: function (target, key, value) {
        target[key] = value;
        return true;
      },
      has: function (target, key) {
        return key in target || key in real;
      },
    });
    return own;
  }
  const made = new Map();
  const MAX_PLAYERS = 2;
  globalThis.Function = function () {
    const args = Array.prototype.slice.call(arguments);
    if (args.length !== 2 || args[0] !== "_result") return RealFunction.apply(this, args);
    const code = args[1];
    let entry = made.get(code);
    if (!entry) {
      // The player script expects to be the page of youtube.com and sets globalThis.location
      // to it; done to this page that is a navigation, which unloads the solver. It gets a
      // global of its own: writes stay there, reads fall through to the real one.
      entry = {real: RealFunction("_result", "globalThis", "window", "self", "top", "parent",
                                  "location", code), result: null};
      made.set(code, entry);
      while (made.size > MAX_PLAYERS) made.delete(made.keys().next().value);
    }
    return function (result) {
      if (!entry.result) {
        const fresh = {n: null, sig: null};
        const own = sandbox();
        entry.real.call(own, fresh, own, own, own, own, own, undefined);
        entry.result = fresh;
      }
      result.n = entry.result.n;
      result.sig = entry.result.sig;
    };
  };
})();
