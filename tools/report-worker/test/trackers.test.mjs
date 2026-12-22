// node --test (no packages): known crash types -> a comment on their tracker issue, the limits, the comment's privacy
import test from "node:test";
import assert from "node:assert/strict";
import { classify, buildComment, ramTier, crashingFrames, stillReported, TRACKERS, TYPED_MAX, MEM_KEY_LINES } from "../src/trackers.js";
import { handle, safe, validate, deviceKey, LIMITS } from "../src/worker.js";

const DIAG = ["=== App ===", "DS Forever 1.0.33 (1482), package app.dsforever.companion", "=== Device ===",
  "RAM: 3248 MB free of 7191 MB, low at 216 MB",
  "Thor model: AYN Thor (8 GB); lighter mode true; low-memory graphics on",
  "Exits Android recorded (newest first): 2",
  "  2026-11-17 13:52:42 (12 min ago): LOW_MEMORY (status 0, importance 100, process main, pss 1256 MB): lmk",
  "  2026-11-16 10:00:00 (1 days ago): USER_REQUESTED (status 0, importance 400, process main, pss 10 MB)",
  "seen by a@b.co from 10.1.2.3"].join("\n");

const NATIVE = (lib) => [
  "log 11-17 14:05:41.166 I WCCASC : retrying damaged local entry from loose cache",
  "", "===== crashes/crash-2026-11-17-135242.txt =====",
  "Reason: native-crash (5), status 11", "", "---------- Trace ----------", "Native crash (the tombstone, decoded)",
  "Signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault address 0x8d80", "",
  'The crashing thread: tid 17980 "kit-pack-2"',
  `  #00 pc 000000000004fc98  /data/app/~~lockrKNmEeQfNbgbQ96Vlw==/app.dsforever.companion-tSddC3uMqX2ISqi295JiNw==/lib/arm64/${lib}`,
  `  #01 pc 000000000005b68c  /data/app/~~lockrKNmEeQfNbgbQ96Vlw==/app.dsforever.companion-tSddC3uMqX2ISqi295JiNw==/lib/arm64/${lib}`,
  "", "===== crashes/crash-2026-11-10-100000.txt =====", "Reason: native-crash (5)", "The crashing thread: tid 1",
  "  #00 pc 0000 /system/lib64/libc.so",
].join("\n");

const ANR = ["log tail", "===== crashes/anr-2026-11-12.txt =====", "Reason: anr (6)", "---------- Trace ----------",
  '"main" prio=5 tid=1 Blocked', "  at com.jrees.wowcompanion.MapView.onDraw(MapView.kt:812)", "  - waiting to lock <0x0a1b>"].join("\n");

const report = (words, extra = {}) => ({
  version: "1.0.33 (1482)", addons: "set 399", device: "AYN AYN Thor, Android 13", words,
  report: "DS Forever problem report", logs: "log line", diag: DIAG, recorded: false, ...extra,
});
const AUTO = "Automatic crash report: ";
const LOWMEM = AUTO + "Android closed DS Forever because the device ran low on memory. The game was running (in the world, 12 min in).";

const ids = (r) => classify(validate(r).report)?.id ?? null;

test("the known types, and what stays unknown", () => {
  assert.equal(ids(report(LOWMEM)), "low-memory-kill");
  assert.equal(ids(report(AUTO + "DS Forever stopped responding. The game was running (still loading, 1 min in).", { logs: ANR })), "anr");
  assert.equal(ids(report(AUTO + "DS Forever crashed (native code).", { logs: NATIVE("libcasc.so") })), "libcasc-native-crash");
  // a native crash elsewhere (the newest record's crashing thread is not libcasc; an OLDER record's libc does not decide it either)
  assert.equal(ids(report(AUTO + "DS Forever crashed (native code).", { logs: NATIVE("libfoo.so") })), null);
  assert.equal(ids(report(AUTO + "DS Forever crashed (native code).")), null);                    // no record at all
  assert.equal(ids(report(AUTO + "DS Forever crashed. The game was running (in the world, 3 min in).")), null);
  assert.equal(ids(report(AUTO + "DS Forever was stopped by a signal.")), null);
  // typed: the sign-in waves (the titles of #237 #485 #423 #118 #105, and #165 #235 #271 #438 #527)
  for (const w of ["cannot connect, error BLZ51914400", "cannot login with blz51914400 error", "Dont log in (BLZ51914400)",
    "cant get passed  captcha errorblz51914400", "errror whn loggin in error codeblz51914400"]) assert.equal(ids(report(w)), "blz51914400-sign-in", w);
  for (const w of ["Cant login. I'm getting a CAPCA test then an error after typing in.", "Cant login, dc on authenticator code into captcha dc",
    "i cannot get past the captcha", "cannot login captcha error loop", "try to enter code from authenticator and just keeps telling me disconnected",
    "instant disconnection at login authentication"]) assert.equal(ids(report(w)), "captcha-authenticator-disconnect", w);
  // not these: other problems, a long description, a report recorded in detail, an "automatic" one of the sign-in words
  for (const w of ["the world map pictures wont load", "you have been disconnected", "game says disconnected no matter what",
    "the captcha screen looks great"]) assert.equal(ids(report(w)), null, w);
  assert.equal(ids(report("BLZ51914400 " + "and much more about the bags room ".repeat(10))), null);
  assert.ok("BLZ51914400 ".length + 340 > TYPED_MAX);
  assert.equal(ids(report("cannot connect, error BLZ51914400", { recorded: true })), null);
  assert.equal(ids(report(AUTO + "BLZ51914400")), null);
  assert.equal(new Set(TRACKERS.map((t) => t.issue)).size, TRACKERS.length);
});

test("the crashing thread's frames and the RAM tier", () => {
  assert.equal(crashingFrames(NATIVE("libcasc.so")).length, 2);
  assert.deepEqual(crashingFrames("no record"), []);
  assert.equal(ramTier(DIAG), "8 GB");
  assert.equal(ramTier("RAM: 1 MB free of 11265 MB, low at 1 MB"), "12 GB");
  assert.equal(ramTier("RAM: 1 MB free of 15255 MB, low at 1 MB"), "16 GB");
  assert.equal(ramTier(""), "?");
});

test("the comment: short, the signature and the facts, never the logs or anything personal", () => {
  const r = validate(report(LOWMEM + " Mail me at a@b.co, @someone", { logs: "SECRET LOG LINE " + NATIVE("libcasc.so") })).report;
  const t = classify(r);
  const c = buildComment(r, t, safe, 3);
  assert.ok(c.includes("`low-memory-kill`"));
  assert.ok(c.includes("| 1.0.33 (1482) | set 399 | AYN AYN Thor, Android 13 | 8 GB |"));
  assert.ok(c.includes("> Automatic crash report: Android closed DS Forever"));
  assert.ok(c.includes("RAM: 3248 MB free of 7191 MB") && c.includes(": LOW_MEMORY (status 0"), "the key lines");
  assert.ok(!c.includes("USER_REQUESTED"), "only the low-memory exits");
  assert.ok(c.includes("_3 more reports of this since the last comment"));
  assert.ok(!c.includes("SECRET LOG LINE") && !c.includes("a@b.co") && !c.includes("10.1.2.3") && !/@someone/.test(c));
  assert.ok(c.length < 3_000, `${c.length}`);
  // the libcasc crash's key lines: the signal and the frames, without the install folder's random names
  const n = validate(report(AUTO + "DS Forever crashed (native code).", { logs: NATIVE("libcasc.so") })).report;
  const nc = buildComment(n, classify(n), safe);
  assert.ok(nc.includes("Signal 11 (SIGSEGV)") && nc.includes("#00 pc 000000000004fc98 lib/arm64/libcasc.so"));
  assert.ok(!nc.includes("/data/app/") && !nc.includes("more report"));
  // the ANR's main thread
  const a = validate(report(AUTO + "DS Forever stopped responding.", { logs: ANR })).report;
  assert.ok(buildComment(a, classify(a), safe).includes("MapView.onDraw"));
});

// ------------------------------------------------------------------ the receiver end to end (GitHub and KV faked)

class FakeKV {
  constructor() { this.m = new Map(); }
  async get(k) { return this.m.get(k) ?? null; }
  async put(k, v) { this.m.set(k, v); }
}
const env = (extra = {}) => ({ GITHUB_TOKEN: "t", GITHUB_REPO: "Jreese702/DS-Forever", APP_KEY: "k", LIMITS: new FakeKV(), ...extra });
const req = (body, ip = "203.0.113.9") => new Request("https://r.example/report", {
  method: "POST", body: JSON.stringify(body), headers: { "Content-Type": "application/json", "X-DSF-Key": "k", "CF-Connecting-IP": ip },
});
const RELEASES = [["1.0.62", "2026-12-21T05:46:37Z"], ["1.0.61", "2026-12-18T21:25:09Z"], ["1.0.43", "2026-11-29T02:00:00Z"],
  ["1.0.42", "2026-11-27T19:07:15Z"], ["1.0.41", "2026-11-26T19:00:00Z"], ["1.0.34", "2026-11-18T05:10:51Z"], ["1.0.33", "2026-11-17T04:56:39Z"]]
  .map(([v, at]) => ({ tag_name: `v${v}`, published_at: at, draft: false, prerelease: false }));
function fakeGitHub(calls, { commentStatus = 201, tracker = { state: "open", closed_at: null }, looks = [], lookStatus = 200, patchStatus = 200 } = {}) {
  globalThis.fetch = async (url, init) => {
    if (init.method === "GET") {                       // the look at the tracker and at the releases: not one of the writes counted
      assert.equal(init.body, undefined, "a GET carries no body");
      looks.push(url);
      return new Response(JSON.stringify(url.includes("/releases") ? RELEASES : tracker), { status: lookStatus });
    }
    if (init.method === "PATCH") {
      calls.push({ url, method: "PATCH", body: JSON.parse(init.body) });
      return new Response(patchStatus === 200 ? '{"state":"open"}' : '{"message":"Resource not accessible"}', { status: patchStatus });
    }
    calls.push({ url, body: JSON.parse(init.body) });
    if (url.endsWith("/issues")) return new Response(JSON.stringify({ number: 600, html_url: "https://github.com/x/issues/600" }), { status: 201 });
    if (url.includes("/comments")) {
      if (commentStatus !== 201) return new Response('{"message":"Issue is locked"}', { status: commentStatus });
      return new Response(JSON.stringify({ html_url: `${url.replace("api.github.com/repos", "github.com")}#c1` }), { status: 201 });
    }
    return new Response("{}", { status: 500 });
  };
}
const NOW = Date.UTC(2026, 10, 18, 9);

test("a known type comments on its tracker; the app hears the tracker's number", async () => {
  const calls = []; fakeGitHub(calls);
  const res = await handle(req(report(LOWMEM)), env(), NOW);
  assert.equal(res.status, 201);
  const out = await res.json();
  assert.equal(out.number, 56);
  assert.equal(out.tracker, "low-memory-kill");
  assert.equal(out.commented, true);
  assert.equal(calls.length, 1);
  assert.ok(calls[0].url.endsWith("/repos/Jreese702/DS-Forever/issues/56/comments"));
  assert.ok(calls[0].body.body.includes("`low-memory-kill`"));
});

test("the limits: one per device per tracker a day, a few per tracker an hour, the rest counted and named in the next comment", async () => {
  const calls = []; fakeGitHub(calls);
  const e = env();
  assert.equal((await handle(req(report(LOWMEM), "198.51.100.1"), e, NOW)).status, 201);
  // the same device again that day: counted, no GitHub call, still the tracker's number
  const again = await handle(req(report(LOWMEM), "198.51.100.1"), e, NOW + 3 * 3_600_000);
  assert.equal(again.status, 200);
  assert.deepEqual(await again.json(), { number: 56, url: "https://github.com/Jreese702/DS-Forever/issues/56", tracker: "low-memory-kill", commented: false });
  assert.equal(calls.length, 1);
  // the same device on ANOTHER tracker: its own comment
  assert.equal((await handle(req(report("cannot connect, error BLZ51914400"), "198.51.100.1"), e, NOW)).status, 201);
  assert.equal(calls.length, 2);
  // other devices in one hour: perTrackerPerHour comments, then counted
  calls.length = 0;
  const hour = NOW + 5 * 3_600_000;
  for (let i = 0; i < LIMITS.perTrackerPerHour + 3; i++) await handle(req(report(LOWMEM), `192.0.2.${i}`), e, hour);
  assert.equal(calls.length, LIMITS.perTrackerPerHour);
  // the next hour's comment says how many were only counted since the LAST comment (the 3 over the hour's cap; the same-device
  // one earlier was before the hour's first comment)
  calls.length = 0;
  assert.equal((await handle(req(report(LOWMEM), "192.0.2.200"), e, hour + 3_600_000)).status, 201);
  assert.ok(calls[0].body.body.includes("_3 more reports of this since the last comment"), calls[0].body.body);
  // and the one after starts again from none
  calls.length = 0;
  await handle(req(report(LOWMEM), "192.0.2.201"), e, hour + 3_600_000);
  assert.ok(!calls[0].body.body.includes("more report"));
  // the next day the first device comments again
  calls.length = 0;
  assert.equal((await handle(req(report(LOWMEM), "198.51.100.1"), e, NOW + 86_400_000)).status, 201);
  assert.equal(calls.length, 1);
  // no address in any key
  assert.ok([...e.LIMITS.m.keys()].filter((k) => !k.startsWith("ip:")).every((k) => !k.includes("198.51") && !k.includes("192.0.2")));
  assert.equal(await deviceKey("1.2.3.4", "x"), await deviceKey("1.2.3.4", "x"));
  assert.notEqual(await deviceKey("1.2.3.4", "x"), await deviceKey("1.2.3.4", "y"));
});

test("unknown types, a switched-off routing and a failed comment open an issue as before", async () => {
  const calls = []; fakeGitHub(calls);
  let res = await handle(req(report(AUTO + "DS Forever crashed.")), env(), NOW);
  assert.equal(res.status, 201);
  assert.equal((await res.json()).number, 600);
  assert.ok(calls[0].url.endsWith("/issues"));
  calls.length = 0;
  res = await handle(req(report(LOWMEM)), env({ TRACKERS: "off" }), NOW);
  assert.equal((await res.json()).number, 600);
  assert.equal(calls.length, 1);
  // a locked tracker: the comment fails, the report becomes its own issue (nothing lost), counted once in the day's total
  const failing = []; fakeGitHub(failing, { commentStatus: 403 });
  const e = env();
  res = await handle(req(report(LOWMEM)), e, NOW);
  assert.equal(res.status, 201);
  assert.equal((await res.json()).number, 600);
  assert.equal(failing.length, 2);
  assert.equal(e.LIMITS.m.get(`all:${Math.floor(NOW / 86_400_000)}`), "1");
});

test("the per-address limit still holds for known types; counted reports do not use the day's GitHub budget", async () => {
  fakeGitHub([]);
  const e = env();
  for (let i = 0; i < LIMITS.perIpPerHour; i++) await handle(req(report(LOWMEM)), e, NOW);
  assert.equal((await handle(req(report(LOWMEM)), e, NOW)).status, 429);
  assert.equal(e.LIMITS.m.get(`all:${Math.floor(NOW / 86_400_000)}`), "1", "one comment, four only counted");
});

test("memory work #56 (D5): a low-memory comment quotes the killed run's memory in short, after the exits", () => {
  const mem = ["Mem stamp: dsf 1763600000 pss 390 j 31 n 210 gx 40 game 4120 free 216 gpu 880 | scenes 41 kit 6",
    "Mem event: 18:44:10 relief (world): let go voice 300 MB, safepath 24 MB; java 140 -> 31 MB; psi some 2.10 full 0.40",
    "Mem line: 18:50:03 pss 380 (j 30 n 205 gx 40) game 4100 free 260 | scenes 41 kit 6",
    "Mem line: 18:50:08 pss 385 (j 31 n 207 gx 40) game 4110 free 230 | scenes 41 kit 6",
    "Mem line: 18:50:13 pss 390 (j 31 n 210 gx 40) game 4120 free 216 | scenes 41 kit 6"];
  const diag = DIAG + "\n" + mem.join("\n");
  const r = validate(report(LOWMEM, { diag })).report;
  const c = buildComment(r, classify(r), safe, 0);
  assert.ok(c.includes(": LOW_MEMORY (status 0"), "the exits still");
  for (const l of mem) assert.ok(c.includes(l), l);
  // issue 56 (12-18): the stamp ahead of the exit list, the samples after it
  assert.ok(c.indexOf("Mem stamp: ") < c.indexOf("LOW_MEMORY (status 0"), "the stamp first");
  assert.ok(c.indexOf("LOW_MEMORY (status 0") < c.indexOf("Mem event: "), "then the exits, then the samples");
  // an older app's diagnostics: no memory lines, the comment as before
  const old = buildComment(validate(report(LOWMEM)).report, classify(validate(report(LOWMEM)).report), safe, 0);
  assert.ok(!old.includes("Mem "));
});

const NL = String.fromCharCode(10);
test("issue 56 (12-16): a low-memory comment quotes the exit's description and the last sample's kill priority", () => {
  const mem = ["Mem stamp: dsf 1763600000 pss 390 j 31 n 210 gx 40 game 4120 | +3 fr 310 fc 1800 sh 120 sf 3100 a50 i125 f- g880 | av 2615",
    "Mem exit: lmk (low memory killer): min2x adj 50; importance 125, pss 900 MB",
    "Mem kill: 18:50:13 who adj 50 max 200 imp 125 rc 0 trim 0 fo -; vm as 0 pd 3400 rfa 120 pi 30 po 400 cs 2",
    "Mem line: 18:50:13 pss 390 (j 31 n 210 gx 40) game 4120 free 216 | scenes 41 kit 6"];
  const r = validate(report(LOWMEM, { diag: DIAG + NL + mem.join(NL) })).report;
  const c = buildComment(r, classify(r), safe, 0);
  for (const l of mem) assert.ok(c.includes(l), l);
});
test("issue 56 (12-18): the kill's own lines come first and survive a long list of samples", () => {
  // the app (12-18) puts them in their own section near the top; an older app's order (samples first) is reordered here too
  const samples = Array.from({ length: 20 }, (_, i) => `Mem event: 18:${10 + i}:10 relief (world): let go voice ${i} MB`);
  const own = ["Mem stamp: dsf 1 pss 404 game 2715 | +0 fr 667 | av 7228",
    "Mem exit: -; importance 100, pss 404 MB",
    "Mem kill: 06:45:47 who adj 0 imp 100 rc 0 trim 15 fo wr; vm as 0 pd 0 rfa 173 rff 900 mj 40 pi 190 po 0 cs 0 ks 9000 kt 8000"];
  const r = validate(report(LOWMEM, { diag: [DIAG, ...samples, ...own].join(NL) })).report;
  const t = classify(r);
  const keys = t.keys(r);
  assert.deepEqual(keys.slice(2, 5), own, "right after RAM and the Thor model");
  assert.ok(keys.length <= t.maxKeys);
  assert.equal(keys.filter((l) => l.startsWith("Mem ")).length, MEM_KEY_LINES, "18 memory lines in all");
  const c = buildComment(r, t, safe, 0);
  for (const l of own) assert.ok(c.includes(l), l);
  // 12-21: more than fit = the NEWEST stay (the lines right before the kill), the oldest go
  for (const l of samples.slice(-15)) assert.ok(c.includes(l), l);
  assert.ok(!c.includes(samples[4]), "the oldest are the ones cut");
  assert.ok(c.indexOf(own[2]) < c.indexOf(": LOW_MEMORY (status 0"));
});
test("11-23: the low-memory comment carries the Low-memory graphics line, the memory owners, and a freeze comment 20 lines", () => {
  // the app's real line (StartupDiag.interiors): the old /^low-memory graphics / pattern never matched it
  const r = validate(report(LOWMEM)).report;
  const c = buildComment(r, classify(r), safe, 0);
  assert.ok(c.includes("Thor model: AYN Thor (8 GB); lighter mode true; low-memory graphics on"), c);
  const owners = ["Mem owners: 18:45:00 owners (pss+swap MB): scudo 180, kgsl 140, anon 60; rest 40; 3456 maps in 38 ms",
    "Mem owners: 18:50:00 owners (pss+swap MB): scudo 260, kgsl 150, anon 61; rest 41; 3480 maps in 40 ms"];
  const mem = ["Mem stamp: dsf 1763600000 pss 390 j 31 n 210 gx 40 game 4120 gpu 880 | +3 fr 310 fc 1800 sh 120 sf 3100 | av 2615 2610",
    ...Array.from({ length: 12 }, (_, i) => `Mem event: 18:${40 + i}:10 relief (world): let go voice ${i} MB`), ...owners];
  const r2 = validate(report(LOWMEM, { diag: DIAG + NL + mem.join(NL) })).report;
  const c2 = buildComment(r2, classify(r2), safe, 0);
  assert.ok(c2.includes(mem[0]), "the stamp");
  // 18 memory lines (issue 56, 12-21: was 14, which cut the second owners line): all fifteen fit
  assert.ok(c2.includes(owners[0]));
  assert.ok(c2.includes(owners[1]));
  // a freeze: 20 key lines, the garbage collector's thread among them
  const frames = Array.from({ length: 22 }, (_, i) => `  at java.lang.Runtime${i}.x(R.java:${i})`);
  const anr = ["log tail", "===== crashes/anr-2026-11-23.txt =====", "Reason: anr (6)", "Description: Input dispatching timed out", "---------- Trace ----------",
    '"main" prio=5 tid=1 Waiting', ...frames.slice(0, 5), "", '"HeapTaskDaemon" daemon prio=5 tid=7 Waiting', "  at dalvik.system.VMRuntime.runHeapTasks(Native method)",
    "", '"WCMEM" prio=5 tid=12 Native', ...frames.slice(5)].join(NL);
  const r3 = validate(report(AUTO + "DS Forever stopped responding. The game was running.", { logs: anr })).report;
  const t = classify(r3);
  assert.equal(t.id, "anr");
  const keys = t.keys(r3);
  assert.equal(keys.length, 20);
  assert.ok(keys.some((l) => l.startsWith('"HeapTaskDaemon"')));
  // review 11-23: every thread's name line, so a later thread's frames never read as the main thread's
  assert.ok(keys.some((l) => l.startsWith('"WCMEM" prio=5 tid=12')), keys.join(NL));
  assert.ok(keys.indexOf('"WCMEM" prio=5 tid=12 Native') < keys.findIndex((l) => l.includes("Runtime5.x")));
  const c3 = buildComment(r3, t, safe, 0);
  assert.ok(c3.includes("Runtime14.x"), "past the old 12-line cut");
});

test("issue 56 (12-21): a full 1.0.62 report keeps every memory line, the last ones before the kill too", () => {
  // what the app sends at most (MemWatch.keyLines): the kill's own three, then in time order the launch's four, six trims and reliefs,
  // two owners and three samples - beside a full exit list
  const own = ["Mem stamp: dsf 1 pss 404 game 2715 | +0 fr 667 | av 7228", "Mem exit: -; importance 100, pss 404 MB", "Mem kill: 06:45:47 who adj 0 imp 100"];
  const rest = [...Array.from({ length: 4 }, (_, i) => `Mem event: 16:20:3${i} launch: video memory cap ${3072 + i} MB`),
    ...Array.from({ length: 6 }, (_, i) => `Mem event: 16:21:0${i} relief (world): let go plans ${i} MB`),
    ...Array.from({ length: 2 }, (_, i) => `Mem owners: 16:21:1${i} owners (pss+swap MB): scudo 9${i}`),
    ...Array.from({ length: 3 }, (_, i) => `Mem line: 16:21:4${i} pss 33${i} game 3082 free 4157`)];
  const exits = Array.from({ length: 12 }, (_, i) => `  2026-12-21 16:0${i % 10}:29 (${i} min ago): LOW_MEMORY (status 0, importance 100, process main, pss ${400 + i} MB)`);
  const diag = ["RAM: 7033 MB free of 11265 MB, low at 216 MB", "Thor model: Thor Pro (12 GB); lighter mode true; low-memory graphics on",
    ...own, "Exits Android recorded (newest first): 12", ...exits, ...rest].join(NL);
  const r = validate(report(LOWMEM, { version: "1.0.62 (1689)", diag })).report;
  const t = classify(r);
  const c = buildComment(r, t, safe, 0);
  for (const l of [...own, ...rest]) assert.ok(c.includes(l), l);
  assert.ok(c.includes("pss 406 MB") && !c.includes("pss 407 MB"), "the seven newest exits: a long list never pushes the samples out");
  assert.ok(t.keys(r).length <= t.maxKeys, `${t.keys(r).length}`);
});

test("12-21: which report reopens a closed tracker: the version it was closed on, or a later one", () => {
  const closed = "2026-11-27T19:40:47Z";                                   // issue 153, half an hour after 1.0.42 came out
  assert.equal(stillReported("1.0.62 (1689)", closed, RELEASES), true, "a later release");
  assert.equal(stillReported("1.0.43 (1560)", closed, RELEASES), true);
  assert.equal(stillReported("1.0.42 (1550)", closed, RELEASES), true, "the release it was closed on: its fix did not hold");
  assert.equal(stillReported("1.0.41 (1540)", closed, RELEASES), false, "an older one is what the closing was about");
  assert.equal(stillReported("1.0.33 (1482)", closed, RELEASES), false);
  assert.equal(stillReported("1.0.20 (1400)", closed, RELEASES), false, "not in the list = old");
  // a test build carries its release's name; nonsense and missing pieces never reopen
  assert.equal(stillReported("1.0.62 (1690)", "2026-12-21T06:00:00Z", RELEASES), true);
  assert.equal(stillReported("1.0.61 (1685)", "2026-12-21T06:00:00Z", RELEASES), false);
  for (const [v, at, list] of [["", closed, RELEASES], ["1.0.62", null, RELEASES], ["1.0.62", closed, null], ["1.0.62", closed, []], ["1.0.62", closed, { message: "x" }]])
    assert.equal(stillReported(v, at, list), false);
  // a draft or a pre-release is not out
  assert.equal(stillReported("1.0.63", closed, [{ tag_name: "v1.0.63", published_at: "2026-12-23T00:00:00Z", draft: true }, ...RELEASES]), false);
});

test("12-21: a closed tracker is reopened after the comment; an open one and an older version's report leave it alone", async () => {
  const closed = { state: "closed", closed_at: "2026-11-27T19:40:47Z" };
  const freeze = (v) => report(AUTO + "DS Forever stopped responding. The game was running (in the world, 2 min in).", { version: v, logs: ANR });
  let calls = [], looks = []; fakeGitHub(calls, { tracker: closed, looks });
  let res = await handle(req(freeze("1.0.62 (1689)")), env(), NOW);
  assert.equal(res.status, 201);
  assert.deepEqual({ ...(await res.json()), url: "" }, { number: 153, url: "", tracker: "anr", commented: true });
  assert.equal(calls.length, 2);
  assert.ok(calls[0].url.endsWith("/issues/153/comments"), "the comment first");
  assert.equal(calls[1].method, "PATCH");
  assert.ok(calls[1].url.endsWith("/repos/Jreese702/DS-Forever/issues/153"));
  assert.deepEqual(calls[1].body, { state: "open", state_reason: "reopened" });
  assert.equal(looks.length, 2, "the tracker, then the releases");
  // an older version: its comment, no more
  calls = []; fakeGitHub(calls, { tracker: closed });
  assert.equal((await handle(req(freeze("1.0.41 (1540)")), env(), NOW)).status, 201);
  assert.equal(calls.length, 1);
  // an open tracker: one look, the releases are not asked for
  calls = []; looks = []; fakeGitHub(calls, { looks });
  assert.equal((await handle(req(freeze("1.0.62 (1689)")), env(), NOW)).status, 201);
  assert.equal(calls.length, 1); assert.equal(looks.length, 1);
  // a report that is only counted looks at nothing
  const e = env(); calls = []; looks = []; fakeGitHub(calls, { tracker: closed, looks });
  await handle(req(freeze("1.0.62 (1689)")), e, NOW); const n = looks.length;
  assert.equal((await handle(req(freeze("1.0.62 (1689)")), e, NOW)).status, 200);
  assert.equal(looks.length, n);
});

test("12-21: a look or a reopening that fails never loses the report or makes a second one", async () => {
  const closed = { state: "closed", closed_at: "2026-11-27T19:40:47Z" };
  const freeze = report(AUTO + "DS Forever stopped responding.", { version: "1.0.62 (1689)", logs: ANR });
  for (const how of [{ lookStatus: 500 }, { patchStatus: 403 }]) {
    const calls = []; fakeGitHub(calls, { tracker: closed, ...how });
    const res = await handle(req(freeze), env(), NOW);
    assert.equal(res.status, 201);
    assert.equal((await res.json()).number, 153, "still the tracker's number");
    assert.ok(!calls.some((c) => c.url.endsWith("/issues")), "no issue of its own");
  }
});
