console.log("ytproxy solver: background start, Function wrapped=" + (Function.name !== "Function"));
// Answers the proxy over native messaging. A request is
//   {id, player: "https://www.youtube.com/s/player/<hash>/.../base.js",
//    requests: [{type: "sig" | "n", challenges: [...]}]}
// and the answer {id, type: "result", responses: [...]} or {id, type: "error", error}.
// The player script is fetched here once and kept preprocessed, so later answers take
// milliseconds.
const preprocessed = new Map();
const MAX_PLAYERS = 2;
// One reading of a player script at a time: a second request for it waits for the first.
const reading = new Map();

async function answer(message) {
  const url = message.player;
  while (!preprocessed.has(url) && reading.has(url)) {
    await reading.get(url).catch(function () {});
  }
  if (preprocessed.has(url)) {
    return jsc.default({type: "preprocessed", preprocessed_player: preprocessed.get(url),
                        requests: message.requests});
  }
  let done;
  reading.set(url, new Promise(function (resolve) { done = resolve; }));
  try {
    const response = await fetch(url, {credentials: "omit"});
    if (!response.ok) throw "HTTP " + response.status + " for the player script";
    const output = jsc.default({type: "player", player: await response.text(),
                                output_preprocessed: true, requests: message.requests});
    if (output.preprocessed_player) {
      preprocessed.set(url, output.preprocessed_player);
      while (preprocessed.size > MAX_PLAYERS) preprocessed.delete(preprocessed.keys().next().value);
      delete output.preprocessed_player;
    }
    return output;
  } finally {
    reading.delete(url);
    done();
  }
}

const port = browser.runtime.connectNative("ytproxy");
port.onMessage.addListener(function (message) {
  const work = message.mint !== undefined
      ? mintToken(message.mint).then(function (token) { return {type: "token", token: token}; })
      : answer(message);
  work.then(function (output) {
    output.id = message.id;
    port.postMessage(output);
  }, function (error) {
    port.postMessage({id: message.id, type: "error", error: String(error) + (error && error.stack ? "\n" + error.stack : "")});
  });
});
port.postMessage({type: "ready"});
