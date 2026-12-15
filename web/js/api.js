// Data for the website: the app's config (Admin panel), Cinedor 2 and Cinedor 4.
// Items everywhere look like: { src, id, path, title, name, year, poster, kind, lang, dub }

const CONFIG_URL = "https://firestore.googleapis.com/v1/projects/cinedor-60aac/databases/(default)/documents/config/app?key=AIzaSyCddEpMsakf5vHeLlHuJLMPUCC50uTYOpY";
const DEFAULT_S2 = "https://cinedor-server2.khanbhai19u.workers.dev";
const DEFAULT_S4 = "https://serverofficial3.cinedor.workers.dev";
// A test page may point the site at other workers before it loads.
const OVERRIDE = (typeof window !== "undefined" && window.CINEDOR_OVERRIDES) || {};

export const enc = encodeURIComponent;

export const store = {
  get(k, d) { try { const v = localStorage.getItem(k); return v == null ? d : JSON.parse(v); } catch (e) { return d; } },
  set(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch (e) {} },
};

async function getJson(url, ms = 15000) {
  const ctl = new AbortController();
  const t = setTimeout(() => ctl.abort(), ms);
  try {
    const r = await fetch(url, { signal: ctl.signal });
    if (!r.ok) return null;
    return await r.json();
  } catch (e) {
    return null;
  } finally {
    clearTimeout(t);
  }
}

// Small memory + session cache so moving between pages is instant.
const mem = new Map();
async function cached(key, minutes, fn) {
  const hit = mem.get(key);
  if (hit && Date.now() - hit.at < minutes * 60000) return hit.value;
  try {
    const s = JSON.parse(sessionStorage.getItem("c:" + key) || "null");
    if (s && Date.now() - s.at < minutes * 60000) { mem.set(key, s); return s.value; }
  } catch (e) {}
  const p = fn();
  mem.set(key, { at: Date.now(), value: p });
  const value = await p;
  if (value == null || (Array.isArray(value) && !value.length)) { mem.delete(key); return value; }
  mem.set(key, { at: Date.now(), value });
  try { sessionStorage.setItem("c:" + key, JSON.stringify({ at: Date.now(), value })); } catch (e) {}
  return value;
}

// ---------- config ----------
export const cfg = { s2: OVERRIDE.s2 || DEFAULT_S2, s4: OVERRIDE.s4 || DEFAULT_S4, s4On: true, raw: {} };

export async function loadConfig() {
  const saved = store.get("cd_cfg", null);
  if (saved) apply(saved);
  const j = await getJson(CONFIG_URL, 10000);
  try {
    const raw = JSON.parse(j.fields.json.stringValue);
    store.set("cd_cfg", raw);
    apply(raw);
  } catch (e) {}
  return cfg;
}

function apply(raw) {
  cfg.raw = raw || {};
  const clean = (u) => String(u || "").trim().replace(/\/+$/, "");
  if (!OVERRIDE.s2 && clean(raw.server2Url).startsWith("http")) cfg.s2 = clean(raw.server2Url);
  if (!OVERRIDE.s4 && clean(raw.server3Url).startsWith("http")) cfg.s4 = clean(raw.server3Url);
  const on = raw.serversOn || {};
  cfg.s4On = on.server3 !== false;
}

export function sectionOn(name) {
  const s = (cfg.raw && cfg.raw.sections) || {};
  return s[name] !== false;
}

// ---------- names ----------
const LANG_WORDS = [
  ["Bangla", /\b(bangla|bengali)\b/i], ["Hindi", /\bhindi\b/i], ["Tamil", /\btamil\b/i],
  ["Telugu", /\btelugu\b/i], ["English", /\benglish\b/i], ["Korean", /\bkorean\b/i],
];

export function cleanName(t) {
  return String(t || "")
    .replace(/\[[^\]]*\]|\{[^}]*\}/g, " ")
    .replace(/\b(org\s+)?(bangla|bengali|hindi|tamil|telugu|english|korean)\s+(dubbed|dub)\b.*$/i, " ")
    .replace(/\((19|20)\d{2}\)/g, " ")
    .replace(/\b(full\s*hd|hdtc|hdts|hdcam|hdrip|web-?dl|web-?rip|bluray|brrip|dvdrip|hevc|x26[45]|10bit|1080p|720p|480p|4k|uhd|org|dual audio|multi audio|esub|a special look|best quality.*|new)\b/gi, " ")
    .replace(/\[[^\]]*$/, " ")
    .replace(/\s{2,}/g, " ")
    .trim()
    .replace(/[\s,&+|:–-]+$/, "")
    .replace(/(\S)\s+(bangla|bengali|hindi|english|tamil|telugu)$/i, "$1");
}

export function yearOf(t) { const m = String(t || "").match(/\b(19|20)\d{2}\b/); return m ? m[0] : ""; }
export function seasonOf(t) { const m = String(t || "").match(/\bS(?:eason)?\s?0*(\d{1,2})\b/i); return m ? Number(m[1]) : 0; }
export function langOf(t) { for (const [n, re] of LANG_WORDS) if (re.test(t)) return n; return ""; }
export function isDub(t) { return /dubbed|\bdub\b|dual audio/i.test(t); }
export function keyOf(t) {
  return String(t || "").toLowerCase()
    .replace(/\[[^\]]*\]|\([^)]*\)/g, " ")
    .replace(/\b(19|20)\d{2}\b/g, " ")
    .replace(/[^a-z0-9ঀ-৿]+/g, " ")
    .trim();
}
const matchKey = (it) => keyOf(cleanName(it.title)) + "|" + (it.year || "") + "|" + seasonOf(it.title);

// ---------- Admin title edits ----------
function edits() { return (cfg.raw && cfg.raw.titleEdits) || {}; }
function editFor(title) {
  const map = edits();
  const k = keyOf(title);
  if (map["t:" + k]) return map["t:" + k];
  if (map[k]) return map[k];
  for (const e of Object.values(map)) if (e && e.title && keyOf(e.title) === k) return e;
  return null;
}
function withEdits(list) {
  if (!Object.keys(edits()).length) return list;
  return list.flatMap((it) => {
    const e = editFor(it.title);
    if (!e) return [it];
    if (e.hidden) return [];
    const link = (v) => (typeof v === "string" && v.startsWith("http") ? v : "");
    return [{ ...it, name: e.title ? e.title : it.name, poster: link(e.poster) || it.poster, story: e.overview || "", caption: e.caption || "" }];
  });
}
export function storyEdit(title) { const e = editFor(title); return (e && e.overview) || ""; }

// ---------- 18+ filter ----------
const ADULT_WORDS = /\b(18\+|adult|short\s*films?|uncut|hot\s+(web|short)|ullu|kooku|primeplay|xprime|hunters|rabbit\s+movies|bindastimes|nueflicks|nuefliks|besharams|fugi|moodx|navarasa)\b/i;
let adult = null;
async function adultSet() {
  if (adult) return adult;
  const saved = store.get("cd_adult", null);
  if (saved && Date.now() - saved.at < 6 * 3600000) { adult = new Set(saved.ids); return adult; }
  adult = new Set(saved ? saved.ids : []);
  if (cfg.s4On) {
    getJson(cfg.s4 + "/all?path=" + enc("/adult") + "&pages=20", 30000).then((j) => {
      const ids = ((j && j.items) || []).map((x) => x.id || x.path).filter(Boolean);
      if (ids.length) { ids.forEach((i) => adult.add(i)); store.set("cd_adult", { at: Date.now(), ids }); }
    });
  }
  return adult;
}
function clean(list) {
  const a = adult || new Set();
  return withEdits(list.filter((it) => !ADULT_WORDS.test(it.title) && !(it.src === "s4" && a.has(it.id))));
}

// ---------- Cinedor 2 ----------
function fromS2(x) {
  const path = x.path || "";
  const kind = path.startsWith("/series/") ? "series" : path.startsWith("/anime/") ? "anime" : path.startsWith("/drama/") ? (seasonOf(x.title) ? "series" : "movie") : "movie";
  return {
    src: "s2", id: path, path, title: x.title || "", name: cleanName(x.title) || x.title, year: yearOf(x.title),
    poster: x.poster || "", kind: /\bS\d{1,2}\b|season/i.test(x.title) ? "series" : kind,
    lang: langOf(x.title), dub: isDub(x.title),
  };
}
export async function s2Home() {
  return cached("s2home", 15, async () => ((await getJson(cfg.s2 + "/home")) || {}).items?.map(fromS2) || []).then(clean);
}
export async function s2List(page) {
  return cached("s2list" + page, 15, async () => {
    const j = await getJson(cfg.s2 + "/list?page=" + page);
    return j ? { items: (j.items || []).map(fromS2), more: (j.maxPage || 0) > page } : null;
  }).then((r) => (r ? { ...r, items: clean(r.items) } : { items: [], more: false }));
}
export async function s2Search(q) {
  return cached("s2q" + q, 10, async () => ((await getJson(cfg.s2 + "/search?q=" + enc(q))) || {}).items?.map(fromS2) || []).then(clean);
}
export async function s2Detail(path) {
  return cached("s2d" + path, 20, () => getJson(cfg.s2 + "/detail?path=" + enc(path), 25000));
}
export async function s2Qualities(path, se, ep) {
  const j = await getJson(cfg.s2 + "/qualities?path=" + enc(path) + (ep ? "&season=" + se + "&ep=" + ep : ""), 20000);
  return (j && j.streams) || [];
}
export function relay(url, ref) { return cfg.s2 + "/stream?url=" + enc(url) + "&ref=" + enc(ref || ""); }

// ---------- Cinedor 4 ----------
const GOOGLE_THUMB = /encrypted-tbn|gstatic\.com\/images/i;
function fromS4(x) {
  const t = x.title || "";
  return {
    src: "s4", id: x.id || x.path, path: x.path || x.id, title: t, name: cleanName(t) || t, year: x.year || yearOf(t),
    poster: x.poster || "", kind: x.type === "series" || x.type === "tv" ? "series" : x.type === "anime" ? "anime" : "movie",
    lang: langOf(t), dub: isDub(t),
  };
}
export async function s4List(path, page = 1) {
  if (!cfg.s4On) return { items: [], more: false };
  await adultSet();
  const r = await cached("s4" + path + page, 15, async () => {
    const j = await getJson(cfg.s4 + (path === "/home" ? "/home?page=" + page : "/list?path=" + enc(path) + "&page=" + page), 20000);
    return j ? { items: (j.items || []).map(fromS4), more: !!j.hasMore } : null;
  });
  return r ? { items: clean(r.items), more: r.more } : { items: [], more: false };
}
export async function s4Search(q) {
  if (!cfg.s4On) return [];
  await adultSet();
  return cached("s4q" + q, 10, async () => ((await getJson(cfg.s4 + "/search?q=" + enc(q), 20000)) || {}).items?.map(fromS4) || []).then(clean);
}
export async function s4Detail(path) {
  return cached("s4d" + path, 20, () => getJson(cfg.s4 + "/detail?path=" + enc(path), 25000));
}

// ---------- merge: one poster per title ----------
// Cinedor 2 copies come first (they play on the web); a Google thumbnail poster takes a better one.
export function merge(...lists) {
  const out = new Map();
  for (const list of lists) for (const it of list || []) {
    const k = matchKey(it);
    const have = out.get(k);
    if (!have) { out.set(k, { ...it, also: [] }); continue; }
    have.also.push(it);
    if ((!have.poster || isGoogleThumb(have.poster)) && it.poster && !isGoogleThumb(it.poster)) have.poster = it.poster;
    if (!have.dub && it.dub) have.dub = true;
    if (!have.lang && it.lang) have.lang = it.lang;
  }
  return [...out.values()];
}
const isGoogleThumb = (u) => GOOGLE_THUMB.test(u);

// Looks for the same title on Cinedor 2 (it plays on the web).
export async function findOnS2(it) {
  const hits = await s2Search(it.name);
  const k = matchKey(it);
  return hits.find((h) => matchKey(h) === k)
    || hits.find((h) => keyOf(h.name) === keyOf(it.name) && (!h.year || !it.year || h.year === it.year) && seasonOf(h.title) === seasonOf(it.title))
    || null;
}

export async function searchAll(q) {
  const [a, b] = await Promise.all([s2Search(q), s4Search(q)]);
  const all = merge(a, b);
  const words = keyOf(q).split(" ").filter(Boolean);
  const score = (it) => {
    const k = keyOf(it.name);
    if (k === keyOf(q)) return 0;
    if (k.startsWith(keyOf(q))) return 1;
    return words.every((w) => k.includes(w)) ? 2 : 3;
  };
  return all.sort((x, y) => score(x) - score(y));
}

// ---------- Live TV ----------
export function parseM3u(text, group) {
  const out = [];
  let cur = null;
  for (const line of String(text || "").split(/\r?\n/)) {
    const l = line.trim();
    if (l.startsWith("#EXTINF")) {
      const name = l.slice(l.lastIndexOf(",") + 1).trim();
      const logo = (l.match(/tvg-logo="([^"]*)"/) || [])[1] || "";
      cur = { name, logo, group };
    } else if (l.startsWith("#EXTVLCOPT")) {
      const ref = l.match(/http-referr?er=(.*)$/i);
      if (cur && ref) cur.referer = ref[1].trim();
    } else if (l && !l.startsWith("#") && cur) {
      cur.url = l;
      out.push(cur);
      cur = null;
    }
  }
  return out;
}

export async function channels() {
  return cached("tv", 60, async () => {
    const files = [["tv/tv_channels.m3u", "বাংলাদেশ"], ["tv/tv_bdxi.m3u", "আরও চ্যানেল"], ["tv/tv_more.m3u", "আন্তর্জাতিক"]];
    const extra = cfg.raw.tvPlaylistUrl ? [[cfg.raw.tvPlaylistUrl, "আরও চ্যানেল"]] : [];
    const logos = await fetch("tv/logos.json").then((r) => r.json()).catch(() => ({}));
    const texts = await Promise.all(files.concat(extra).map(async ([u, g]) => {
      try { const r = await fetch(u); return r.ok ? parseM3u(await r.text(), g) : []; } catch (e) { return []; }
    }));
    const admin = (cfg.raw.tvChannels || []).filter((c) => c && c.url && !c.hidden).map((c) => ({
      name: c.name || "Channel", url: c.url, logo: c.logo || "", group: c.group || "বাংলাদেশ", referer: c.referer || "",
    }));
    // One entry per channel name (the first, usually best, copy), extra copies kept as backups.
    const byName = new Map();
    for (const c of admin.concat(...texts)) {
      const k = c.name.replace(/\((\d{3,4}p|sd|hd|fhd)\)|\[[^\]]*\]/gi, "").trim().toLowerCase();
      if (!k) continue;
      if (!byName.has(k)) byName.set(k, { ...c, name: c.name.replace(/\s*\((\d{3,4}p|sd|hd|fhd)\)/gi, "").replace(/\s*\[[^\]]*\]/g, "").trim(), backups: [] });
      else byName.get(k).backups.push(c);
    }
    const out = [...byName.values()];
    for (const c of out) if (!c.logo) c.logo = logos[c.name.toLowerCase()] || "";
    return out;
  });
}
