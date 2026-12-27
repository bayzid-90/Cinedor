// node music-worker/worker.test.mjs
import assert from "node:assert";
import fs from "node:fs";
const src = fs.readFileSync(new URL("./worker.js", import.meta.url), "utf8");
const w = (await import("data:text/javascript," + encodeURIComponent(src))).default;
const kv = new Map(), MUSIC = { get: async (k, t) => { const v = kv.get(k) ?? null; return v && t === "json" ? JSON.parse(v) : v; }, put: async (k, v) => void kv.set(k, v) };
let calls = [], down = false, TITLE = "Bangla A &amp; B";
globalThis.fetch = async (u) => {
  u = new URL(u); calls.push(u.pathname.split("/").pop() + (u.searchParams.get("chart") ? ":chart" : ""));
  assert.equal(u.searchParams.get("key"), "K");
  if (down) return new Response("{}", { status: 403 });
  const v = (id, d, st = {}, cd = {}) => ({ id, snippet: { title: TITLE, channelTitle: "C", thumbnails: { high: { url: "h" }, medium: { url: "m" } } }, contentDetails: { duration: d, ...cd }, status: { embeddable: true, privacyStatus: "public", ...st } });
  if (u.pathname.endsWith("/search")) return Response.json({ items: [1, 2].map((i) => ({ id: { videoId: "vid" + i } })) });
  if (u.pathname.endsWith("/playlistItems")) return Response.json({ items: [{ contentDetails: { videoId: "vid1" } }] });
  return Response.json({ items: [v("good", "PT4M28S"), v("short", "PT30S"), v("mix", "PT1H2M"), v("noembed", "PT3M", { embeddable: false }), v("blocked", "PT3M", {}, { regionRestriction: { blocked: ["BD"] } }), v("adult", "PT3M", {}, { contentRating: { ytRating: "ytAgeRestricted" } })] });
};
const env = { YT_KEY: "K", MUSIC };
const get = async (p, e = env) => { const r = await w.fetch(new Request("https://x" + p), e); return [r.status, await r.json()]; };
let [s, b] = await get("/songs?lang=bn");
assert.equal(s, 200); assert.deepEqual(b.songs, [{ id: "good", title: "Bangla A & B", channel: "C", thumb: "m", sec: 268 }]);
let n = calls.length; await get("/songs?lang=bn"); assert.equal(calls.length, n, "kept");
const has = async (lang, t, n) => { TITLE = t; kv.delete("songs2:" + lang); const [, b] = await get("/songs?lang=" + lang); assert.equal((b.songs || []).length, n, lang + " " + t); };
await has("bn", "Tu Hi Disda - Bhooth Bangla | Akshay Kumar", 0); await has("bn", "Bangles (Official #Video) Sanju Rathod", 0); await has("bn", "দুষ্টু কোকিল", 1); await has("bn", "Bangla lofi song", 0);
await has("hi", "Kesariya | Brahmastra", 1); await has("hi", "Raghukula Tilaka | Telugu", 0); await has("hi", "কন্যা", 0); await has("en", "Ed Sheeran - Perfect", 1); await has("en", "मोहब्बत", 0);
TITLE = "Tum Hi Ho | Arijit Singh";
calls = []; await Promise.all([get("/search?q=Tum%20Hi%20Ho"), get("/search?q=tum hi  ho")]); assert.equal(calls.filter((c) => c === "search").length, 1, "one question for two viewers");
assert.equal((await get("/artist?name=Someone"))[0], 404); assert.equal((await get("/artist?name=Arijit%20Singh"))[0], 200); assert.equal((await get("/artist?name=Taylor%20Swift"))[1].songs.length, 0, "not the singer's song"); n = calls.length; await get("/artist?name=Taylor%20Swift"); assert.equal(calls.length, n, "nothing is remembered too");
assert.equal((await get("/playlist?id=../x"))[0], 400); assert.equal((await get("/playlist?id=PL1234567890"))[1].songs.length, 1);
for (let i = 0; i < 80; i++) await get("/search?q=song" + i);
assert.equal(kv.get("count:" + new Date().toISOString().slice(0, 10)), "65"); assert.equal((await get("/search?q=another"))[0], 503);
// YouTube says no: the old answer stays.
const o = JSON.parse(kv.get("songs2:bn")); o.at = 0; o.songs = [{ id: "good" }]; kv.set("songs2:bn", JSON.stringify(o)); down = true;
assert.equal((await get("/songs?lang=bn"))[1].songs[0].id, "good"); assert.equal((await get("/new?lang=en"))[0], 503);
const h = await get("/health"); assert.ok(!JSON.stringify(h).includes('"K"')); assert.equal((await get("/songs", {}))[0], 503);
console.log("music worker ok");
