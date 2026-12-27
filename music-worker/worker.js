/**
 * Cinedor music worker (Cloudflare). Asks YouTube once and keeps the answer for every phone,
 * because YouTube allows only about 100 searches a day for the whole app.
 *
 *   GET /songs?lang=bn|hi|en   popular songs        GET /new?lang=…    songs of the last weeks
 *   GET /artist?name=…         one singer           GET /search?q=…    a search
 *   GET /playlist?id=PL…       a playlist           GET /health
 *
 * Settings in Cloudflare: secret YT_KEY (YouTube Data API v3 key), KV binding MUSIC.
 */
const API = "https://www.googleapis.com/youtube/v3/";
const DAY = 24 * 3600e3;
// YouTube lets answers be kept for 30 days at most.
const KEEP_S = 29 * 86400;
const FREE_SEARCHES = 65; // of the 100 a day; the rest is for the lists and the artists
const LANG = {
  bn: { region: "BD", songs: ["জনপ্রিয় বাংলা গান official music video", "coke studio bangla"], fresh: "নতুন বাংলা গান official music video" },
  hi: { region: "IN", songs: ["bollywood hit songs official video", "arijit singh shreya ghoshal official video song"], fresh: "new bollywood song official video" },
  en: { region: "US", songs: ["pop hits official music video english", "top english songs official music video"], fresh: "new pop song official music video" },
};
// Copies and noise that nobody wants in a list of songs. A viewer's own search still finds them.
const NOISE = /slowed|reverb|riverb|lo-?fi|\bdj\b|jhankar|mash-?up|karaoke|jukebox|nonstop|non-stop|cartoon|status|ringtone|8d audio|bass boosted|reaction|tutorial|cover version|\bai (song|cover)/i;
const OTHER_SCRIPT = /[\u0600-\u06ff\u0b80-\u0dff\u3040-\u30ff\u4e00-\u9fff\uac00-\ud7af\u0400-\u04ff]/;
const INDIAN = /[\u0900-\u0dff]/;
/** Is this song in the language of the list? The label's own word first, then the letters and the names. */
function speaks(v, l) {
  const t = (v.snippet?.title || "") + " " + (v.snippet?.channelTitle || ""), said = (v.snippet?.defaultAudioLanguage || "").slice(0, 2);
  if (l === "bn") return said === "bn" || /[\u0980-\u09ff]/.test(t) || (/\b(bangla|bengali|bangladesh)\b/i.test(t.replace(/bhoot?h bangla/gi, "")) && !/\b(hindi|haryanvi|punjabi)\b/i.test(t));
  if (l === "hi") return (!said || said === "hi" || said === "en" || said === "zx") && !OTHER_SCRIPT.test(t) && !/[\u0980-\u09ff]/.test(t) && !/telugu|tamil|kannada|malayalam|bhojpuri|haryanvi|bangla|bengali|bhajan/i.test(t);
  return (!said || said === "en" || said === "zx") && !INDIAN.test(t) && !OTHER_SCRIPT.test(t) && !/hindi|bangla|bollywood|video oficial|punjabi/i.test(t);
}

const ARTISTS = ["Habib Wahid", "Imran Mahmudul", "Tahsan Khan", "Pritom Hasan", "Ayub Bachchu", "Anupam Roy", "Arijit Singh", "Shreya Ghoshal", "Atif Aslam", "Jubin Nautiyal", "Neha Kakkar", "Sonu Nigam", "A.R. Rahman", "Badshah", "Darshan Raval", "Taylor Swift", "Ed Sheeran", "Billie Eilish", "Justin Bieber", "Dua Lipa", "The Weeknd", "Ariana Grande", "Bruno Mars", "Charlie Puth"];

const reply = (status, body, age = 0) => new Response(JSON.stringify(body), {
  status, headers: { "Content-Type": "application/json; charset=utf-8", "Access-Control-Allow-Origin": "*", "Cache-Control": age ? `public, max-age=${age}` : "no-store" },
});

async function yt(env, path, args) {
  const u = new URL(API + path);
  for (const [k, v] of Object.entries(args)) if (v) u.searchParams.set(k, v);
  u.searchParams.set("key", env.YT_KEY);
  const r = await fetch(u);
  if (!r.ok) throw new Error("youtube " + r.status);
  return r.json();
}

const seconds = (s) => { const m = /P(?:(\d+)D)?T?(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?/.exec(s || "") || []; return (+m[1] || 0) * 86400 + (+m[2] || 0) * 3600 + (+m[3] || 0) * 60 + (+m[4] || 0); };
const plain = (t) => (t || "").replace(/&amp;/g, "&").replace(/&quot;/g, '"').replace(/&#39;/g, "'").replace(/&lt;/g, "<").replace(/&gt;/g, ">");

/** Only songs that may play in the app: embeddable, public, no shorts and no hour-long mixes. */
function songsOf(items, region, wanted = () => true) {
  return items.filter((v) => {
    if (!wanted(v)) return false;
    const s = seconds(v.contentDetails?.duration), rr = v.contentDetails?.regionRestriction;
    if (v.status && (v.status.embeddable === false || (v.status.privacyStatus && v.status.privacyStatus !== "public"))) return false;
    if (v.contentDetails?.contentRating?.ytRating === "ytAgeRestricted") return false;
    if (rr?.blocked?.includes(region) || (rr?.allowed && !rr.allowed.includes(region))) return false;
    return s >= 75 && s <= 900;
  }).map((v) => {
    const t = v.snippet?.thumbnails || {};
    // maxres and medium are 16:9; "high" has black bars.
    return { id: v.id, title: plain(v.snippet?.title), channel: plain(v.snippet?.channelTitle), thumb: (t.maxres || t.medium || t.high || t.default || {}).url || "", sec: seconds(v.contentDetails?.duration) };
  });
}

async function details(env, ids, region, wanted) {
  if (!ids.length) return [];
  const d = await yt(env, "videos", { part: "snippet,contentDetails,status", id: ids.slice(0, 50).join(","), maxResults: 50 });
  return songsOf(d.items || [], region, wanted);
}

async function find(env, q, region, more = {}, wanted) {
  const d = await yt(env, "search", { part: "id", type: "video", videoCategoryId: "10", videoEmbeddable: "true", safeSearch: "strict", maxResults: 50, regionCode: region, q, ...more });
  return details(env, (d.items || []).map((i) => i.id?.videoId).filter(Boolean), region, wanted);
}

const since = (days) => new Date(Math.floor(Date.now() / DAY) * DAY - days * DAY).toISOString().slice(0, 19) + "Z";

const inList = (l) => (v) => speaks(v, l) && !NOISE.test(v.snippet?.title || "");

/** Two searches mixed one by one, no song twice and no channel that fills the list. */
function mix(lists) {
  const out = [], seen = new Set(), from = {};
  for (let i = 0; i < 50; i++) for (const l of lists) {
    const x = l[i], name = x && x.title.split("|")[0].toLowerCase().replace(/[^\p{L}\p{N}]/gu, "");
    if (!x || seen.has(x.id) || seen.has(name) || (from[x.channel] = (from[x.channel] || 0) + 1) > 8) continue;
    seen.add(x.id); seen.add(name); out.push(x);
  }
  return out;
}

async function popular(env, l) {
  const c = LANG[l];
  const got = await Promise.allSettled(c.songs.map((q) => find(env, q, c.region, { relevanceLanguage: l }, inList(l))));
  return mix(got.filter((g) => g.status === "fulfilled").map((g) => g.value));
}

const fresh = async (env, l) => mix([await find(env, LANG[l].fresh, LANG[l].region, { relevanceLanguage: l, publishedAfter: since(60) }, inList(l))]);

/** The singer's own songs: the name must stand in the title or the channel. */
async function artist(env, n) {
  const flat = (t) => (t || "").toLowerCase().replace(/[^a-z]/g, ""), name = flat(n);
  const own = (v) => flat(v.snippet?.title + v.snippet?.channelTitle).includes(name) && !NOISE.test(v.snippet?.title || "");
  return mix([await find(env, n + " songs", "BD", {}, own)]);
}

/** One search of a viewer, if the day still has some. */
async function maySearch(env) {
  if (!env.MUSIC) return false;
  const k = "count:" + new Date().toISOString().slice(0, 10), n = +(await env.MUSIC.get(k)) || 0;
  if (n >= FREE_SEARCHES) return false;
  await env.MUSIC.put(k, String(n + 1), { expirationTtl: 2 * 86400 });
  return true;
}

const running = new Map();

/** The kept answer while it is young; else a new one; else the old one. */
async function kept(env, key, maxAge, make, allowed = async () => true) {
  const old = env.MUSIC ? await env.MUSIC.get(key, "json") : null;
  if (old && Date.now() - old.at < maxAge) return old.songs;
  if (!running.has(key)) running.set(key, (async () => {
    if (!env.YT_KEY || !(await allowed())) return null;
    const songs = await make();
    // Nothing found: remember that for an hour too, so nobody pays for the same question again and again.
    const at = songs.length ? Date.now() : Date.now() - maxAge + 3600e3;
    if (env.MUSIC) await env.MUSIC.put(key, JSON.stringify({ at, songs: songs.length ? songs : old ? old.songs : [] }), { expirationTtl: KEEP_S });
    return songs;
  })().catch(() => null).finally(() => running.delete(key)));
  const now = await running.get(key);
  return now && now.length ? now : old ? old.songs : now;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url), a = url.searchParams;
    if (request.method !== "GET") return reply(405, { error: "GET only" });
    if (url.pathname === "/health") return reply(200, { ok: true, key: !!env.YT_KEY, store: !!env.MUSIC });
    const l = LANG[a.get("lang")] ? a.get("lang") : "bn";
    let songs = null;
    if (url.pathname === "/songs") songs = await kept(env, "songs2:" + l, DAY, () => popular(env, l));
    else if (url.pathname === "/new") songs = await kept(env, "new2:" + l, DAY, () => fresh(env, l));
    else if (url.pathname === "/artist") {
      const n = ARTISTS.find((x) => x === a.get("name"));
      if (!n) return reply(404, { error: "unknown artist" });
      songs = await kept(env, "artist2:" + n, 14 * DAY, () => artist(env, n));
    } else if (url.pathname === "/search") {
      const q = (a.get("q") || "").trim().toLowerCase().replace(/\s+/g, " ").slice(0, 60);
      if (q.length < 2) return reply(400, { error: "q" });
      songs = await kept(env, "q:" + q, 14 * DAY, () => find(env, q, "BD"), () => maySearch(env));
    } else if (url.pathname === "/playlist") {
      const id = a.get("id") || "";
      if (!/^[\w-]{10,60}$/.test(id)) return reply(400, { error: "id" });
      songs = await kept(env, "pl:" + id, DAY, async () => {
        const d = await yt(env, "playlistItems", { part: "contentDetails", playlistId: id, maxResults: 50 });
        return details(env, (d.items || []).map((i) => i.contentDetails?.videoId).filter(Boolean), "BD");
      });
    } else return reply(404, { error: "not found" });
    return songs ? reply(200, { songs }, 1800) : reply(503, { error: "no songs right now" });
  },
};
