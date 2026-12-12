/**
 * Cinedor Server 1 — Cloudflare Worker
 *
 * Serves the /api/v1/* endpoints the Cinedor app calls (see
 * core/src/main/java/com/example/data/remote/CinePulseApiClient.kt) by talking to the
 * MovieBox H5 API with host failover, the X-Client-Token signature and a session token.
 *
 * Secrets (Cloudflare → Worker → Settings → Variables and Secrets, type "Secret"):
 *   API_KEYS  comma-separated keys the app may send as x-api-key / ?apiKey= / ?api_key=
 *             (leave unset only for testing: then every request is allowed)
 */

const HOSTS = [
  "https://h5-api.aoneroom.com",
  "https://moviebox01.com",
  "https://movie-box.co",
  "https://themoviebox.xyz",
];
const SPORTS_HOST = "https://h5-sport-api.aoneroom.com";
const API = "/wefeed-h5api-bff";
const UA =
  "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
const REFERER = "https://movie-box.co/";
// MovieBox counts and limits requests by this address. Without it every request from Cloudflare
// looks like one visitor and is blocked (HTTP 429), so it is always sent except on one retry below.
const BD_IP = "103.106.238.10";
const VERSION = "2.0.0";

const PLATFORMS = {
  netflix: "Netflix", prime: "PrimeVideo", primevideo: "PrimeVideo", disney: "Disney",
  apple: "AppleTV", appletv: "AppleTV", viu: "Viu", hulu: "Hulu", zee5: "Zee5",
  vivamax: "Vivamax", hoichoi: "Hoichoi", showmax: "Showmax",
};
const GENRES = [
  "Action", "Adventure", "Animation", "Comedy", "Crime", "Documentary", "Drama", "Family",
  "Fantasy", "History", "Horror", "Music", "Mystery", "Romance", "Sci-Fi", "Sport",
  "Thriller", "War", "Western",
];

// ---------- small helpers ----------

function md5(str) {
  // Compact MD5 (RFC 1321) so the worker does not depend on a non-standard WebCrypto algorithm.
  const bytes = new TextEncoder().encode(str);
  const len = bytes.length;
  const words = new Array((((len + 8) >> 6) + 1) * 16).fill(0);
  for (let i = 0; i < len; i++) words[i >> 2] |= bytes[i] << ((i % 4) * 8);
  words[len >> 2] |= 0x80 << ((len % 4) * 8);
  words[words.length - 2] = len * 8;
  const S = [7, 12, 17, 22, 5, 9, 14, 20, 4, 11, 16, 23, 6, 10, 15, 21];
  const K = Array.from({ length: 64 }, (_, i) => Math.floor(Math.abs(Math.sin(i + 1)) * 2 ** 32) | 0);
  let [a0, b0, c0, d0] = [0x67452301, 0xefcdab89 | 0, 0x98badcfe | 0, 0x10325476];
  for (let blk = 0; blk < words.length; blk += 16) {
    let [a, b, c, d] = [a0, b0, c0, d0];
    for (let i = 0; i < 64; i++) {
      let f, g;
      if (i < 16) { f = (b & c) | (~b & d); g = i; }
      else if (i < 32) { f = (d & b) | (~d & c); g = (5 * i + 1) % 16; }
      else if (i < 48) { f = b ^ c ^ d; g = (3 * i + 5) % 16; }
      else { f = c ^ (b | ~d); g = (7 * i) % 16; }
      const tmp = d;
      d = c;
      c = b;
      const x = (a + f + K[i] + words[blk + g]) | 0;
      const s = S[(i >> 4) * 4 + (i % 4)];
      b = (b + ((x << s) | (x >>> (32 - s)))) | 0;
      a = tmp;
    }
    a0 = (a0 + a) | 0; b0 = (b0 + b) | 0; c0 = (c0 + c) | 0; d0 = (d0 + d) | 0;
  }
  return [a0, b0, c0, d0]
    .map((n) => Array.from({ length: 4 }, (_, i) => ((n >>> (i * 8)) & 0xff).toString(16).padStart(2, "0")).join(""))
    .join("");
}

function clientToken() {
  const ts = Math.floor(Date.now() / 1000).toString();
  return `${ts},${md5(ts.split("").reverse().join(""))}`;
}

function json(body, status = 200, extra = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "access-control-allow-origin": "*",
      // Longer cache so a successful answer is reused by many phones instead of asking MovieBox
      // again right away — this matters most while MovieBox is rate-limiting Cloudflare's IPs.
      "cache-control": status === 200 ? "public, max-age=600" : "no-store",
      ...extra,
    },
  });
}

const cleanPath = (p) => (p || "").trim().replace(/^\/+/, "") || "movie";
const detailReferer = (id, path) => (id ? `https://movie-box.co/movies/${cleanPath(path)}?id=${id}` : REFERER);
const isDigits = (s) => /^\d+$/.test(s || "");

// ---------- MovieBox upstream ----------

let preferredHost = 0;
let bearer = "";

function captureToken(res) {
  const xUser = res.headers.get("x-user");
  if (xUser) {
    try {
      const t = JSON.parse(xUser).token;
      if (t) { bearer = t; return; }
    } catch (_) {}
  }
  const cookie = res.headers.get("set-cookie") || "";
  const m = cookie.match(/(?:^|[;,]\s*)token=([^;]+)/);
  if (m && m[1]) bearer = m[1];
}

function baseHeaders(lang, referer, withBearer, withAddress = true) {
  const h = {
    "User-Agent": UA,
    Accept: "application/json",
    Referer: referer,
    Origin: new URL(referer).origin,
    "X-Client-Info": '{"timezone":"Asia/Dhaka"}',
    "X-Vip-Restrict": "0",
    "X-No-High-Risk-Restrict": "1",
    "X-Request-Lang": lang || "en",
  };
  if (withAddress) {
    h["X-Forwarded-For"] = BD_IP;
    h["X-Real-IP"] = BD_IP;
  }
  if (withBearer && bearer) h.Authorization = `Bearer ${bearer}`;
  else h["X-Client-Token"] = clientToken();
  return h;
}

async function bootstrapBearer(lang) {
  for (let i = 0; i < HOSTS.length; i++) {
    const host = HOSTS[(preferredHost + i) % HOSTS.length];
    try {
      const res = await fetch(`${host}${API}/subject/everyone-search`, {
        headers: baseHeaders(lang, REFERER, false),
        signal: AbortSignal.timeout(6000),
      });
      captureToken(res);
      if (bearer) return;
    } catch (_) {}
  }
}

/** Calls MovieBox, trying every host until one answers with a valid payload. Returns parsed JSON. */
async function mb(path, { query = {}, body = null, lang = "en", referer = REFERER, sports = false, needBearer = false, address = true } = {}) {
  if (needBearer && !bearer) await bootstrapBearer(lang);
  const hosts = sports ? [SPORTS_HOST] : HOSTS.map((_, i) => HOSTS[(preferredHost + i) % HOSTS.length]);
  const errs = [];
  let refreshed = false;
  for (const host of hosts) {
    for (let attempt = 0; attempt < 2; attempt++) {
      const url = new URL(host + API + path);
      for (const [k, v] of Object.entries(query)) if (v !== undefined && v !== "") url.searchParams.set(k, String(v));
      const headers = baseHeaders(lang, referer, !sports, address);
      const init = { headers, signal: AbortSignal.timeout(8000) };
      if (body) {
        init.method = "POST";
        init.body = JSON.stringify(body);
        headers["Content-Type"] = "application/json";
      }
      try {
        const res = await fetch(url.toString(), init);
        captureToken(res);
        const text = await res.text();
        if (!res.ok || !text) {
          if (!sports && !refreshed && (res.status === 400 || res.status === 401) && /invalid token/i.test(text)) {
            refreshed = true;
            bearer = "";
            await bootstrapBearer(lang);
            continue;
          }
          errs.push(`${host} HTTP ${res.status}${res.status === 429 ? " (rate-limited)" : ""}`);
          break;
        }
        const data = JSON.parse(text);
        if (data && (data.code === 0 || "data" in data)) {
          if (!sports) preferredHost = HOSTS.indexOf(host);
          return data;
        }
        errs.push(`${host} unexpected payload`);
        break;
      } catch (e) {
        errs.push(`${host} ${e.message}`);
        break;
      }
    }
  }
  throw new Error(`MovieBox unavailable: ${errs.join(" | ")}`);
}

/** Pings every MovieBox host directly, bypassing cache and failover, for diagnosis. */
async function diagHosts(lang) {
  const out = {};
  for (const host of HOSTS) {
    const url = new URL(host + API + "/subject/trending");
    url.searchParams.set("page", "1");
    url.searchParams.set("perPage", "3");
    try {
      const res = await fetch(url.toString(), {
        headers: baseHeaders(lang, REFERER, false),
        signal: AbortSignal.timeout(8000),
      });
      const text = await res.text();
      let detail = `HTTP ${res.status}`;
      try {
        const j = JSON.parse(text);
        detail += j.code !== undefined ? ` code=${j.code}` : "";
        if (j.message) detail += ` ${j.message}`;
        if (j.reason) detail += ` ${j.reason}`;
      } catch (_) {
        detail += ` (not JSON: ${text.slice(0, 80)})`;
      }
      out[host] = { ok: res.ok, detail };
    } catch (e) {
      out[host] = { ok: false, detail: e.message };
    }
  }
  return out;
}

const safe = async (p) => {
  try { return await p; } catch (_) { return null; }
};

const itemsOf = (resp) => {
  const d = resp && resp.data;
  if (!d) return [];
  if (Array.isArray(d)) return d;
  return d.items || d.subjectList || d.subjects || d.list || [];
};

// ---------- endpoints ----------

async function search(q, page, lang) {
  return mb("/subject/search", {
    body: { keyword: q, page: Number(page) || 1, perPage: 24, subjectType: 0 },
    lang,
    needBearer: true,
  });
}

/** Finds the MovieBox subject for a title when the app has no numeric id. */
async function findByTitle(title, lang) {
  const norm = (t) => (t || "").toLowerCase().replace(/[^a-z0-9ঀ-৿]+/g, " ").trim();
  const res = await safe(search(title, 1, lang));
  const hits = itemsOf(res);
  return hits.find((h) => norm(h.title) === norm(title)) || hits[0] || null;
}

async function resolveSubject(p, lang) {
  let id = p.get("subjectId") || "";
  let path = p.get("detailPath") || "";
  if (!isDigits(id)) {
    const title = p.get("title") || (id && !id.includes("/") ? id : "");
    if (!title) return null;
    const hit = await findByTitle(title, lang);
    if (!hit) return null;
    id = String(hit.subjectId || hit.id || "");
    path = hit.detailPath || path;
  }
  return { id, path: cleanPath(path) };
}

function filterBody(cat, genre, year, page, sort = "ForYou", country = "") {
  const channelId = { tv: 2, series: 2, drama: 2, dramas: 2, anime: 6, short: 7, shorts: 7 }[(cat || "").toLowerCase()] || 1;
  const b = { channelId, page: Number(page) || 1, perPage: 24, sort };
  if (genre && genre.toLowerCase() !== "all") b.genre = genre.charAt(0).toUpperCase() + genre.slice(1);
  if (year && year.toLowerCase() !== "all") b.year = year;
  if (country) b.country = country;
  return b;
}

async function handle(path, p) {
  const lang = p.get("lang") || "en";
  const source = (p.get("source") || "all").toLowerCase();
  const page = p.get("page") || "1";
  // Server 2 serves MovieLinkBD now; Server 1 answers only for MovieBox.
  const mlbdOnly = source === "movielinkbd";
  const empty = { code: 0, data: { items: [] } };

  switch (path) {
    case "/api/v1/status":
    case "/api/v1/health":
      return { status: "Operational", version: VERSION, server: "Cinedor Server 1" };

    case "/api/v1/diag":
      // Diagnostic only: tests all 4 MovieBox hosts directly, bypassing failover/cache.
      return { code: 0, data: await diagHosts(lang) };

    case "/api/v1/home": {
      if (mlbdOnly) return empty;
      return mb("/home", { query: { host: "movie-box.co" }, lang });
    }

    case "/api/v1/trending":
      if (mlbdOnly) return empty;
      return mb("/subject/trending", { query: { page, perPage: 28 }, lang });

    case "/api/v1/ranking":
      if (mlbdOnly) return empty;
      return mb("/ranking-list/content", { query: { id: "872031290915189720", page, perPage: 20 }, lang });

    case "/api/v1/upcoming":
      if (mlbdOnly) return empty;
      return mb("/upcoming-subject-list", { query: { page, perPage: 24 }, lang });

    case "/api/v1/updates-24h": {
      if (mlbdOnly) return empty;
      const latest = await safe(mb("/subject/filter", { body: filterBody("", "", "", 1, "Latest"), lang }));
      if (itemsOf(latest).length) return latest;
      return mb("/subject/trending", { query: { page: 1, perPage: 28 }, lang });
    }

    case "/api/v1/sports/matches":
      return mb("/live/match-list-v5", { sports: true });

    case "/api/v1/reels": {
      const [t, u] = await Promise.all([
        safe(mb("/subject/trending", { query: { page, perPage: 24 }, lang })),
        safe(mb("/upcoming-subject-list", { query: { page, perPage: 20 }, lang })),
      ]);
      const items = [...itemsOf(t), ...itemsOf(u)].filter((s) => s && s.trailer && s.trailer.videoAddress);
      return { code: 0, data: { items } };
    }

    case "/api/v1/categories":
      return {
        code: 0,
        data: {
          platforms: Object.values(PLATFORMS)
            .filter((v, i, a) => a.indexOf(v) === i)
            .map((name) => ({ name, path: `platform:${name}` })),
          genres: GENRES.map((name) => ({ name, path: `genre:${name}` })),
          categories: [
            { name: "Movies", path: "type:movies" },
            { name: "TV Series", path: "type:tv" },
            { name: "Anime", path: "type:anime" },
            { name: "Short TV", path: "type:short" },
          ],
        },
      };

    case "/api/v1/catalog": {
      if (mlbdOnly) return empty;
      const cat = p.get("category") || "";
      const [kind, value] = cat.includes(":") ? cat.split(/:(.*)/s) : ["genre", cat];
      if (kind === "platform") {
        const name = PLATFORMS[value.toLowerCase().replace(/[\s+]/g, "")] || value;
        return mb("/platform/play-list", { query: { page, perPage: 6, platform: name }, lang });
      }
      if (kind === "type") return mb("/subject/filter", { body: filterBody(value, "", "", page), lang });
      return mb("/subject/filter", { body: filterBody("", value, "", page), lang });
    }

    case "/api/v1/platform": {
      const raw = (p.get("platform") || "").toLowerCase().replace(/[\s+]/g, "");
      return mb("/platform/play-list", { query: { page, perPage: 6, platform: PLATFORMS[raw] || p.get("platform") }, lang });
    }

    case "/api/v1/filter":
      if (mlbdOnly) return empty;
      return mb("/subject/filter", {
        body: filterBody(p.get("cat"), p.get("genre"), p.get("year"), page, "ForYou", p.get("country") || ""),
        lang,
      });

    case "/api/v1/filter-options":
      return mb("/filter", { lang });

    case "/api/v1/search": {
      const q = (p.get("q") || p.get("keyword") || "").trim();
      if (!q || mlbdOnly) return empty;
      return search(q, page, lang);
    }

    case "/api/v1/suggest": {
      const q = (p.get("q") || "").trim();
      if (!q) return empty;
      return mb("/subject/search-suggest", { body: { keyword: q, perPage: 10 }, lang });
    }

    case "/api/v1/hot-search":
      return mb("/subject/everyone-search", { lang });

    case "/api/v1/details": {
      if (mlbdOnly) return { code: 404, error: "Not on Server 1" };
      const s = await resolveSubject(p, lang);
      if (!s) return { code: 404, error: "Title not found" };
      return mb("/detail", { query: { detailPath: s.path, subjectId: s.id }, lang, referer: detailReferer(s.id, s.path) });
    }

    case "/api/v1/stream": {
      if (mlbdOnly) return { code: 0, data: { streams: [] } };
      const s = await resolveSubject(p, lang);
      if (!s) return { code: 0, data: { streams: [] } };
      const query = { subjectId: s.id, se: p.get("se") || "0", ep: p.get("ep") || "0", detailPath: s.path, streamSignType: 1 };
      const opts = { query, lang, referer: detailReferer(s.id, s.path) };
      let [play, dl] = await Promise.all([safe(mb("/subject/play", opts)), safe(mb("/subject/download", opts))]);
      const none = (r, k) => !((r && r.data && r.data[k]) || []).length;
      if (none(play, "streams") && none(dl, "downloads")) {
        // No video links: ask once more without the address header.
        const plain = { ...opts, address: false };
        [play, dl] = await Promise.all([safe(mb("/subject/play", plain)), safe(mb("/subject/download", plain))]);
      }
      const pd = (play && play.data) || {};
      const dd = (dl && dl.data) || {};
      const streams = [...(pd.streams || []), ...(dd.downloads || []).map((d) => ({ ...d, format: d.format || "MP4" }))];
      const seen = new Set();
      return {
        code: 0,
        data: {
          ...pd,
          streams: streams.filter((x) => x && x.url && !seen.has(x.url) && seen.add(x.url)),
          captions: [...(pd.captions || []), ...(dd.captions || [])],
          headers: { Referer: REFERER, "User-Agent": UA },
        },
      };
    }

    case "/api/v1/captions": {
      const id = p.get("subjectId");
      const dp = cleanPath(p.get("detailPath"));
      return mb("/subject/caption", {
        query: { format: "MP4", id: p.get("streamId"), subjectId: id, detailPath: dp },
        referer: detailReferer(id, dp),
      });
    }

    case "/api/v1/related":
      return mb("/subject/detail-rec", { query: { subjectId: p.get("subjectId"), page: 1, perPage: 18 } });

    case "/api/v1/comments":
      return mb("/post/list/subject", { query: { id: p.get("subjectId"), page: 0, perPage: 20 } });

    case "/api/v1/staff": {
      const staffId = p.get("staffId");
      const [info, works] = await Promise.all([
        safe(mb("/staff/staff-related", { query: { staffId } })),
        safe(mb("/staff/subject-list", { query: { perPage: 24, page: 1, staffId } })),
      ]);
      const data = { ...((info && info.data) || {}) };
      const list = itemsOf(works);
      if (list.length) data.items = list;
      return { code: 0, data };
    }

    default:
      return null;
  }
}

function authorized(request, url, env) {
  const keys = (env.API_KEYS || "").split(",").map((k) => k.trim()).filter(Boolean);
  if (!keys.length) return true;
  const sent =
    request.headers.get("x-api-key") || url.searchParams.get("apiKey") || url.searchParams.get("api_key") || "";
  return keys.includes(sent.trim());
}

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") {
      return new Response(null, {
        headers: {
          "access-control-allow-origin": "*",
          "access-control-allow-headers": "x-api-key, content-type",
          "access-control-allow-methods": "GET, OPTIONS",
        },
      });
    }
    if (url.pathname === "/" || url.pathname === "") {
      return json({ name: "Cinedor Server 1", version: VERSION, status: "online" });
    }
    if (!url.pathname.startsWith("/api/")) return json({ error: "Not found" }, 404);
    if (!authorized(request, url, env)) return json({ error: "Missing API key" }, 401);

    // Edge cache: identical requests within 60 s are answered without calling MovieBox again.
    const cacheable = request.method === "GET" && !/\/(stream|status|health|diag)$/.test(url.pathname);
    const cacheKey = new Request(url.origin + url.pathname + "?" + [...url.searchParams]
      .filter(([k]) => k !== "apiKey" && k !== "api_key").sort().map(([k, v]) => `${k}=${encodeURIComponent(v)}`).join("&"));
    const cache = typeof caches !== "undefined" ? caches.default : null;
    if (cacheable && cache) {
      const hit = await cache.match(cacheKey);
      if (hit) return hit;
    }

    try {
      const out = await handle(url.pathname.replace(/\/+$/, ""), url.searchParams);
      if (out === null) return json({ error: "Not found" }, 404);
      if (out.code === 404) return json(out, 404);
      const res = json(out);
      if (cacheable && cache && ctx) ctx.waitUntil(cache.put(cacheKey, res.clone()));
      return res;
    } catch (e) {
      return json({ error: e.message || "Upstream error" }, 502);
    }
  },
};
