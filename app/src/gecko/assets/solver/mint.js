// Mints proof-of-origin tokens (the same steps as assets/po_token.html of the WebView minter,
// after the public bgutils-js protocol): YouTube's BotGuard program is fetched, run, its answer
// traded for an integrity token, and that token mints the proof for an identifier - the
// visitor id for the links of a session, the video id for a player request. The minter it
// gives is kept until the integrity token expires, so later tokens cost a call.
const POT_REQUEST_KEY = "O43z0dpjhgX20SCx4KAo";
const POT_API_KEY = "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw";
const POT_ENDPOINT = "https://www.youtube.com/api/jnn/v1/";

let minter = null;        // {mint: function, expires: ms}
let minterPromise = null; // the one being made

function potPost(path, body) {
  return fetch(POT_ENDPOINT + path, {
    method: "POST",
    credentials: "omit",
    headers: {
      "content-type": "application/json+protobuf",
      "x-goog-api-key": POT_API_KEY,
      "x-user-agent": "grpc-web-javascript/0.1"
    },
    body: JSON.stringify(body)
  }).then(function (response) {
    if (!response.ok) throw new Error(path + " answered " + response.status);
    return response.json();
  });
}

function base64ToBytes(value) {
  let plain = value.replace(/-/g, "+").replace(/_/g, "/");
  while (plain.length % 4 !== 0) plain += "=";
  const binary = atob(plain);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

/** The challenge is sent with every byte moved along by 97. */
function descramble(bytes) {
  const out = new Uint8Array(bytes.length);
  for (let i = 0; i < bytes.length; i++) out[i] = (bytes[i] + 97) & 0xff;
  return new TextDecoder().decode(out);
}

function bytesToBase64Url(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function waitFor(test, timeout) {
  return new Promise(function (resolve, reject) {
    let waited = 0;
    (function again() {
      if (test()) return resolve();
      waited += 50;
      if (waited >= timeout) return reject(new Error("the program offered no snapshot"));
      setTimeout(again, 50);
    })();
  });
}

/** Runs the program; it may answer where called, through its callback or with a promise. */
async function runProgram(program, globalName) {
  const vm = window[globalName];
  if (!vm || typeof vm.a !== "function") {
    throw new Error("the program did not register itself as " + globalName);
  }
  const functions = {};
  const signals = [];
  await vm.a(program, function (snapshot, shutdown) {
    functions.snapshot = snapshot;
    functions.shutdown = shutdown;
  }, true, undefined, function () {}, [[], []]);
  await waitFor(function () { return typeof functions.snapshot === "function"; }, 15000);
  const response = await new Promise(function (resolve, reject) {
    let answered = false;
    const failed = setTimeout(function () {
      if (!answered) reject(new Error("the program did not answer"));
    }, 20000);
    function done(value) {
      if (answered) return;
      answered = true;
      clearTimeout(failed);
      resolve(value);
    }
    let result;
    try {
      result = functions.snapshot(done, [undefined, undefined, signals, undefined]);
    } catch (error) {
      clearTimeout(failed);
      return reject(error);
    }
    if (result && typeof result.then === "function") {
      result.then(done, function (error) { clearTimeout(failed); reject(error); });
    }
  });
  return {response: response, signals: signals};
}

async function makeMinter() {
  const created = await potPost("Create", [POT_REQUEST_KEY]);
  // [null, "<scrambled>"] -> [messageId, script, url, hash, program, globalName, ..., state]
  const challenge = created[1] ? JSON.parse(descramble(base64ToBytes(created[1]))) : created[0];
  if (!challenge) throw new Error("the answer carried no challenge");
  let code = null;
  for (const part of challenge[1] || []) {
    if (typeof part === "string" && part.length > 0) code = part;
  }
  if (!code) throw new Error("the answer carried no program");
  (0, eval)(code); // the program registers itself as window[globalName]
  const result = await runProgram(challenge[4], challenge[5]);
  const integrity = await potPost("GenerateIT", [POT_REQUEST_KEY, result.response]);
  const token = integrity && integrity.length ? integrity[0] : null;
  if (!token) throw new Error("no integrity token in " + JSON.stringify(integrity).slice(0, 80));
  const lifetime = integrity.length > 1 && integrity[1] ? Number(integrity[1]) : 3600;
  const getMinter = result.signals.length ? result.signals[0] : null;
  if (typeof getMinter !== "function") {
    throw new Error("the program left " + result.signals.length + " signals, none a way to mint");
  }
  const mint = await getMinter(base64ToBytes(token));
  if (typeof mint !== "function") throw new Error("minting gave back a " + typeof mint);
  // Ten minutes of margin, as NewPipe keeps.
  return {mint: mint, expires: Date.now() + Math.max(60, lifetime - 600) * 1000};
}

async function currentMinter() {
  if (minter && Date.now() < minter.expires) return minter;
  if (!minterPromise) {
    minterPromise = makeMinter().then(function (made) {
      minter = made;
      return made;
    }).finally(function () { minterPromise = null; });
  }
  return minterPromise;
}

async function mintToken(identifier) {
  let made = await currentMinter();
  let minted;
  try {
    minted = await made.mint(new TextEncoder().encode(identifier));
  } catch (error) {
    // The program's state may be gone; one more try with a new one.
    minter = null;
    made = await currentMinter();
    minted = await made.mint(new TextEncoder().encode(identifier));
  }
  if (!minted) throw new Error("the minter gave nothing");
  return bytesToBase64Url(new Uint8Array(minted));
}
