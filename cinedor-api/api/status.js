// One check per call (/api/status?check=<id>), so every check gets its own time limit.
globalThis.caches ??= { default: { match: async () => undefined, put: async () => {} } };
import server1 from "../lib/server1.js";
import server2 from "../lib/server2.js";

const CF_SERVER1 = "https://serverofficial.cinedor.workers.dev";
const CF_SERVER2 = ["https://cinedor-server2.khanbhai19u.workers.dev", "https://serverofficial2.cinedor.workers.dev"];
const LIMIT_MS = 8500;

const ctx = { waitUntil() {} };
const s1 = (path) => server1.fetch(new Request("https://local" + path), { API_KEYS: "" }, ctx);
const s2 = (path) => server2.fetch(new Request("https://local" + path));
const remote = (url) => fetch(url, { headers: { "User-Agent": "CinedorStatus/1.0", Accept: "application/json" } });

function withLimit(promise) {
  return Promise.race([
    promise,
    new Promise((_, reject) => setTimeout(() => reject(new Error("timeout")), LIMIT_MS)),
  ]);
}

/** Reads a reply; throws a readable problem when it isn't a good answer. */
async function read(res) {
  const text = await res.text();
  let body = null;
  try { body = JSON.parse(text); } catch {}
  if (!res.ok) {
    const msg = (body && (body.error || body.message)) || text.slice(0, 160);
    const err = new Error(`HTTP ${res.status}: ${msg}`);
    err.status = res.status;
    throw err;
  }
  return body ?? {};
}

const count = (b, keys) => {
  for (const k of keys) {
    const v = k.split(".").reduce((o, p) => (o == null ? o : o[p]), b);
    if (Array.isArray(v)) return v.length;
  }
  return 0;
};

/** Plain explanation of a problem (Bangla + short English). */
function explain(e) {
  const m = String(e && e.message || e);
  if (/timeout/i.test(m)) return "সময়মতো উত্তর দেয়নি (timeout): সার্ভার খুব ধীর বা বন্ধ।";
  if (/429|rate.?limit/i.test(m)) return "MovieBox এই সার্ভারকে block করেছে (429 rate-limited)।";
  if (/HTTP 40[13]/.test(m)) return "ঢুকতে দিচ্ছে না (401/403): key ভুল বা block।";
  if (/HTTP 404/.test(m)) return "এই ঠিকানা পাওয়া যায়নি (404): worker এ পুরনো কোড বা ভুল ঠিকানা।";
  if (/All hosts failed|bot check/i.test(m)) return "MovieLinkBD এর কোনো ঠিকানা উত্তর দেয়নি বা bot check দিয়েছে।";
  if (/HTTP 5\d\d/.test(m)) return "সার্ভারের ভেতরে সমস্যা (5xx): পেছনের সাইট উত্তর দিচ্ছে না।";
  if (/fetch failed|ENOTFOUND|ECONN|network/i.test(m)) return "সার্ভারে পৌঁছানো যায়নি: ঠিকানা বন্ধ বা নেট সমস্যা।";
  if (/empty/i.test(m)) return "উত্তর দিয়েছে কিন্তু ভেতরে কিছু নেই (খালি লিস্ট)।";
  return "অজানা সমস্যা।";
}

const empty = (what) => { throw new Error(`empty: no ${what}`); };

const CHECKS = {
  // ---- Server 1 running on this Netlify site
  "s1-home": async () => {
    const n = count(await read(await s1("/api/v1/home")), ["data.operatingList", "data.items", "data.sections"]);
    return n ? `${n} sections on Home` : empty("home sections");
  },
  "s1-search": async () => {
    const n = count(await read(await s1("/api/v1/search?q=avatar")), ["data.items"]);
    return n ? `${n} results for "avatar"` : empty("search results");
  },
  "s1-stream": async () => {
    const b = await read(await s1("/api/v1/search?q=lucifer"));
    const it = (b.data && b.data.items || []).find((x) => x.subjectId);
    if (!it) return empty("title to test");
    const tv = it.subjectType === 2;
    const q = `subjectId=${it.subjectId}&detailPath=${encodeURIComponent(it.detailPath || "")}&se=${tv ? 1 : 0}&ep=${tv ? 1 : 0}`;
    const n = count(await read(await s1("/api/v1/stream?" + q)), ["data.streams"]);
    return n ? `${n} video links for "${it.title}"` : empty("video links");
  },
  // ---- Server 1 on Cloudflare (the app's current address)
  "cf1-search": async () => {
    const n = count(await read(await remote(CF_SERVER1 + "/api/v1/search?q=avatar")), ["data.items"]);
    return n ? `${n} results for "avatar"` : empty("search results");
  },
  // ---- Server 2 running on this Netlify site
  "s2-search": async () => {
    const n = count(await read(await s2("/search?q=pushpa")), ["items"]);
    return n ? `${n} results for "pushpa"` : empty("search results");
  },
  "s2-detail": async () => {
    const b = await read(await s2("/search?q=pushpa"));
    const it = (b.items || [])[0];
    if (!it) return empty("title to test");
    const d = await read(await s2("/detail?path=" + encodeURIComponent(it.path)));
    const n = (d.streams || []).length + (d.episodes || []).length;
    return n ? `${(d.streams || []).length} video links for "${it.title}"` : empty("video links");
  },
  // ---- Server 2 on Cloudflare (the app's current addresses)
  "cf2a-search": async () => {
    const n = count(await read(await remote(CF_SERVER2[0] + "/search?q=pushpa")), ["items"]);
    return n ? `${n} results for "pushpa"` : empty("search results");
  },
  "cf2b-search": async () => {
    const n = count(await read(await remote(CF_SERVER2[1] + "/search?q=pushpa")), ["items"]);
    return n ? `${n} results for "pushpa"` : empty("search results");
  },
};

export async function GET(request) {
  const id = new URL(request.url).searchParams.get("check") || "";
  const run = CHECKS[id];
  const headers = { "content-type": "application/json", "cache-control": "no-store", "access-control-allow-origin": "*" };
  if (!run) return new Response(JSON.stringify({ error: "unknown check", checks: Object.keys(CHECKS) }), { status: 404, headers });
  const t0 = Date.now();
  try {
    const info = await withLimit(run());
    return new Response(JSON.stringify({ id, ok: true, ms: Date.now() - t0, info }), { headers });
  } catch (e) {
    return new Response(JSON.stringify({ id, ok: false, ms: Date.now() - t0, error: String(e.message || e).slice(0, 300), problem: explain(e) }), { headers });
  }
};

