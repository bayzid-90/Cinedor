// Cinedor "Server 2" worker.
// Deploy as a NEW Cloudflare Worker (Workers & Pages > Create > Worker), paste this file, Deploy.
// Then send the worker link (https://<name>.<you>.workers.dev) so the app can use it as Server 2.
//
// Routes (all GET, JSON):
//   /home                 -> { items: [ {title, path, poster} ] }
//   /search?q=...         -> { items: [...] }
//   /detail?path=...      -> { title, poster, synopsis, referer, streams: [{url, quality, type}],
//                              episodes: [{season, episode, title, path}] }
//   /stream?url=...&ref=  -> the video itself, fetched with the right Referer (for websites)
//   /health               -> { ok: true }

const HOSTS = [
  "https://movielinkbd.com",
  "https://movielinkbd.one",
  "https://movielinkbd.at",
  "https://movielinkbd.tv",
];
const UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, OPTIONS",
  "Access-Control-Allow-Headers": "Range, Content-Type",
};

function json(body, status = 200, cacheSeconds = 0) {
  const headers = { ...CORS, "Content-Type": "application/json; charset=utf-8" };
  if (cacheSeconds > 0) headers["Cache-Control"] = `public, max-age=${cacheSeconds}`;
  return new Response(JSON.stringify(body), { status, headers });
}

// A page that is really a bot check ("Just a moment...") is treated as a failure, not content.
function isBotCheck(html) {
  return /<title>\s*Just a moment|cf-chl-|challenge-platform/i.test(html);
}

let lastGoodHost = null;
let mirrors = []; // current content addresses found on the official "genuine address" page

async function getPage(url, ref) {
  const r = await fetch(url, {
    headers: { "User-Agent": UA, Referer: ref || url, Accept: "text/html,application/xhtml+xml" },
    redirect: "follow",
    cf: { cacheTtl: 120, cacheEverything: true },
  });
  const html = await r.text();
  return { ok: r.ok && !isBotCheck(html), status: r.status, html, finalUrl: r.url, botCheck: isBotCheck(html) };
}

// The official site now only lists the genuine addresses; collect every *.movielinkbd.* link on it.
async function discoverMirrors() {
  if (mirrors.length) return mirrors;
  const found = new Set();
  for (const host of HOSTS) {
    try {
      const p = await getPage(host + "/");
      if (!p.ok) continue;
      const re = /https?:\/\/([a-z0-9-]+\.)*movielinkbd\.[a-z.]+/gi;
      for (const m of p.html.match(re) || []) {
        const origin = new URL(m).origin;
        if (!HOSTS.includes(origin)) found.add(origin);
      }
      // Some pages put the address only in text, e.g. "tgzhck.movielinkbd.at"
      for (const m of p.html.match(/\b[a-z0-9-]{3,}\.movielinkbd\.[a-z]{2,}\b/gi) || []) {
        const origin = "https://" + m.toLowerCase();
        if (!HOSTS.includes(origin)) found.add(origin);
      }
    } catch (e) {}
  }
  mirrors = [...found].slice(0, 12);
  return mirrors;
}

async function candidateHosts() {
  const list = [...(await discoverMirrors()), ...HOSTS];
  return lastGoodHost ? [lastGoodHost, ...list.filter((h) => h !== lastGoodHost)] : list;
}

// Finds a host whose page for `path` has real content (needContent: has title cards).
async function fetchWorking(path, needContent = false) {
  const errors = [];
  for (const host of await candidateHosts()) {
    try {
      const p = await getPage(host + path, host + "/");
      if (!p.ok) { errors.push(`${host}: ${p.status}${p.botCheck ? " (bot check)" : ""}`); continue; }
      const finalHost = new URL(p.finalUrl).origin;
      if (needContent && parseCards(p.html, finalHost).length === 0) { errors.push(`${host}: no titles`); continue; }
      lastGoodHost = host;
      return { html: p.html, host: finalHost };
    } catch (e) {
      errors.push(`${host}: ${e.message}`);
    }
  }
  throw new Error("All hosts failed: " + errors.join("; "));
}

function abs(u, host) {
  if (!u) return "";
  if (u.startsWith("//")) return "https:" + u;
  if (u.startsWith("http")) return u;
  return host + (u.startsWith("/") ? u : "/" + u);
}

function decode(s) {
  return String(s || "")
    .replace(/&amp;/g, "&").replace(/&quot;/g, '"').replace(/&#0?39;|&apos;/g, "'")
    .replace(/&lt;/g, "<").replace(/&gt;/g, ">")
    .replace(/&ndash;/g, "–").replace(/&mdash;/g, "—").replace(/&nbsp;/g, " ").replace(/&hellip;/g, "…")
    .replace(/&#(\d+);/g, (_, n) => String.fromCharCode(+n)).replace(/&#x([0-9a-f]+);/gi, (_, n) => String.fromCharCode(parseInt(n, 16)))
    .replace(/\s+/g, " ").trim();
}

function parseCards(html, host) {
  const items = [];
  const seen = new Set();
  const add = (href, title, img) => {
    title = decode(title);
    if (!href || !title || title.length < 2) return;
    if (/^(#|javascript:|mailto:)/i.test(href)) return;
    let path;
    try { const u = new URL(href, host); if (!/movielinkbd/i.test(u.hostname) && href.startsWith("http")) return; path = u.pathname + u.search; } catch (e) { return; }
    if (path === "/" || /\/(search|category|genre|page|tag|login|register|about|contact|dmca|privacy)\b/i.test(path)) return;
    if (seen.has(path)) return;
    seen.add(path);
    items.push({ title, path, poster: abs(img, host) });
  };
  // 1) Cards with class "movie-card"
  const parts = html.split(/<div\s+class=["'][^"']*movie-card[^"']*["'][^>]*>/i).slice(1);
  for (const chunk of parts.slice(0, 80)) {
    add((chunk.match(/href=["']([^"']+)["']/i) || [])[1] || "",
        (chunk.match(/<img[^>]*\b(?:title|alt)=["']([^"']+)["']/i) || [])[1] || "",
        (chunk.match(/(?:data-src|data-lazy-src|src)=["']([^"']+\.(?:jpe?g|png|webp)[^"']*)["']/i) || [])[1] || "");
  }
  // 2) Any link that wraps a poster image (other site layouts)
  if (items.length === 0) {
    const re = /<a\b[^>]*href=["']([^"']+)["'][^>]*>([\s\S]{0,800}?)<\/a>/gi;
    let m;
    while ((m = re.exec(html)) && items.length < 80) {
      const inner = m[2];
      const img = (inner.match(/<img[^>]*(?:data-src|data-lazy-src|src)=["']([^"']+)["']/i) || [])[1];
      if (!img || /logo|icon|avatar|banner-ad|\.svg/i.test(img)) continue;
      const title = (inner.match(/<img[^>]*\b(?:alt|title)=["']([^"']+)["']/i) || [])[1]
        || decode(inner.replace(/<[^>]+>/g, " "));
      add(m[1], title, img);
    }
  }
  return items;
}

// Find video links anywhere inside the player's data (whatever shape it has).
function collectStreams(node, out = [], label = "") {
  if (node == null) return out;
  if (typeof node === "string") {
    const s = node.trim();
    if (/^https?:\/\/\S+\.(mp4|m3u8)(\?\S*)?$/i.test(s) || /^https?:\/\/\S+\/(hls|manifest)\S*$/i.test(s)) {
      const type = /m3u8|hls|manifest/i.test(s) ? "hls" : "mp4";
      const q = (label.match(/(2160|1440|1080|720|480|360|240)p?/i) || s.match(/(2160|1440|1080|720|480|360|240)p/i) || [])[1];
      out.push({ url: s, quality: q ? q + "p" : (type === "hls" ? "Auto" : "HD"), type });
    }
    return out;
  }
  if (Array.isArray(node)) { node.forEach((v) => collectStreams(v, out, label)); return out; }
  if (typeof node === "object") {
    for (const [k, v] of Object.entries(node)) {
      const lbl = typeof node.label === "string" ? node.label : typeof node.quality === "string" ? node.quality : k;
      collectStreams(v, out, lbl);
    }
  }
  return out;
}

// Episode links on a series page, e.g. ".../season-1-episode-3" or "?ep=3".
function parseEpisodes(html, host) {
  const eps = [];
  const seen = new Set();
  const re = /<a[^>]+href=["']([^"']+)["'][^>]*>([\s\S]{0,200}?)<\/a>/gi;
  let m;
  while ((m = re.exec(html)) && eps.length < 400) {
    const href = m[1];
    const text = decode(m[2].replace(/<[^>]+>/g, " "));
    const hay = href + " " + text;
    const ep = (hay.match(/(?:episode|ep)[\s\-_=.]*(\d{1,4})/i) || [])[1];
    if (!ep) continue;
    const se = (hay.match(/(?:season|s)[\s\-_=.]*(\d{1,3})/i) || [])[1] || "1";
    const path = href.startsWith("http") ? new URL(href).pathname + new URL(href).search : href;
    const key = se + ":" + ep;
    if (seen.has(key)) continue;
    seen.add(key);
    eps.push({ season: +se, episode: +ep, title: text || `Episode ${ep}`, path });
  }
  return eps.sort((a, b) => a.season - b.season || a.episode - b.episode);
}

// Reads `window.__PD2 = {...}` from the site's player page (balanced braces, so nested data is kept).
function readPD2(html) {
  const at = html.search(/window\.__PD2\s*=\s*\{/);
  if (at < 0) return null;
  const start = html.indexOf("{", at);
  let depth = 0, inStr = false, esc = false;
  for (let i = start; i < html.length; i++) {
    const c = html[i];
    if (inStr) { if (esc) esc = false; else if (c === "\\") esc = true; else if (c === '"') inStr = false; continue; }
    if (c === '"') inStr = true;
    else if (c === "{") depth++;
    else if (c === "}") { depth--; if (depth === 0) { try { return JSON.parse(html.slice(start, i + 1)); } catch (e) { return null; } } }
  }
  return null;
}

function pdStreams(o) {
  const out = [];
  if (o && typeof o.master === "string" && o.master.startsWith("http")) out.push({ url: o.master, quality: "Auto", type: "hls" });
  if (o && typeof o.mp4 === "string" && o.mp4.startsWith("http")) out.push({ url: o.mp4, quality: "HD", type: "mp4" });
  return out;
}

// Direct video files linked on a title page, with the quality from the link text or address.
function downloadLinks(html, host) {
  const out = [];
  const re = /<a[^>]+href=["']([^"']+)["'][^>]*>([\s\S]{0,300}?)<\/a>/gi;
  let m;
  while ((m = re.exec(html)) && out.length < 40) {
    const href = abs(m[1], host);
    if (!/^https?:\/\//i.test(href)) continue;
    if (!/\.(mp4|mkv)(\?|#|$)/i.test(href)) continue;
    const text = decode(m[2].replace(/<[^>]+>/g, " "));
    const q = ((text + " " + href).match(/(2160|1440|1080|720|480|360)p/i) || [])[1];
    out.push({ url: href, quality: q ? q + "p" : "HD", type: "mp4" });
  }
  return out;
}

// The title page's "Download [720p • 1.3 GB]" buttons keep their address coded (data-dl + data-ds +
// data-dr). This is the same decoding the page's own script does.
function decLink(b, s, r) {
  try {
    let x = parseInt(s, 16) >>> 0;
    for (let i = 0; i < r; i++) x = (Math.imul(x, 1103515245) + 12345) >>> 0;
    const raw = atob(b);
    let o = "";
    for (let j = 0; j < raw.length; j++) {
      x = (Math.imul(x, 1103515245) + 12345) >>> 0;
      o += String.fromCharCode(raw.charCodeAt(j) ^ ((x >>> 16) & 255));
    }
    return o;
  } catch (e) { return ""; }
}

function downloadButtons(html, max = 12) {
  const out = [];
  const re = /<a\b([^>]*\bdata-dl=[^>]*)>([\s\S]{0,2500}?)<\/a>/gi;
  let m;
  while ((m = re.exec(html)) && out.length < max) {
    const at = (n) => (m[1].match(new RegExp("\\b" + n + "=[\"']([^\"']*)[\"']", "i")) || [])[1] || "";
    const path = decLink(at("data-dl"), at("data-ds"), parseInt(at("data-dr") || "0", 10) || 0);
    const text = decode(m[2].replace(/<[^>]+>/g, " ")).replace(/\s+/g, " ").trim();
    if (path) out.push({ text, path });
  }
  return out;
}

const unesc = (u) => (u || "").replace(/&amp;/g, "&");

// Every link of a page with its text and (when it has one) the site's own server tag.
function anchorList(html) {
  return [...html.matchAll(/<a\b([^>]*)>([\s\S]{0,800}?)<\/a>/gi)].map((x) => {
    const attr = (n) => (x[1].match(new RegExp("\\b" + n + "=[\"']([^\"']*)[\"']", "i")) || [])[1] || "";
    return {
      href: unesc(attr("href")),
      host: attr("data-host"),
      text: decode(x[2].replace(/<[^>]+>/g, " ")).replace(/\s+/g, " ").trim(),
    };
  });
}

// A series page lists its downloads episode by episode ("Episode 102" -> 720p / 1080p buttons), one
// "ep-card" per episode. Returns [{season, episode, rs, re, buttons:[{text,path}]}].
function episodeCards(html) {
  const starts = [...html.matchAll(/<div\b[^>]*\bclass=["'][^"']*\bep-card\b[^"']*["'][^>]*>/gi)];
  return starts.map((st, i) => {
    const at = (n) => (st[0].match(new RegExp("\\b" + n + "=[\"']([^\"']*)[\"']", "i")) || [])[1] || "";
    const end = i + 1 < starts.length ? starts[i + 1].index : st.index + 6000;
    return {
      season: parseInt(at("data-season-number"), 10) || 0,
      episode: parseInt(at("data-episode-number"), 10) || 0,
      rs: parseInt(at("data-range-start"), 10) || 0,
      re: parseInt(at("data-range-end"), 10) || 0,
      buttons: downloadButtons(html.slice(st.index, end), 8),
    };
  });
}

// The direct file address on a download page: the page's own server buttons (MP4 fast / instant cloud /
// FSL turbo) or any video file address inside it.
function directFrom(anchors, text) {
  const ok = (a) => /^https?:\/\//.test(a.href) && !/mlbd-1dm-guide|\/\/t\.me|telegram/i.test(a.href);
  for (const h of ["mp4-fast", "instant", "fsl-turbo", "fsl"]) {
    const a = anchors.find((x) => x.host === h && ok(x));
    if (a) return a.href;
  }
  const ext = anchors.find((a) => ok(a) && /\.(?:mp4|mkv)(?:\?|#|$)/i.test(a.href) && !/guide/.test(a.href));
  if (ext) return ext.href;
  const m = (text.match(/https?:\/\/[^"'\s<>\\]+\.(?:mp4|mkv)[^"'\s<>\\]*/i) || [])[0];
  if (m && !/mlbd-1dm-guide/.test(m)) return unesc(m);
  const f = (text.match(/https?:\/\/cdn\.fnckcdn\.com\/d\/[^"'\s<>\\]+/i) || [])[0];
  return f ? unesc(f) : "";
}

async function getFilePage(u, headers, jar) {
  const r = await fetch(u, { headers: { ...headers, ...(jar.length ? { Cookie: jar.join("; ") } : {}) } });
  const sc = r.headers.getSetCookie ? r.headers.getSetCookie() : [];
  sc.forEach((c) => jar.push(c.split(";")[0]));
  return r.text();
}

// One quality button -> its direct video file. Download pages offer different servers (MP4 / one click /
// FSL): each is tried in turn until one gives a real file address.
async function resolveButton(b, host, path) {
  try {
    const u1 = b.path.startsWith("http") ? b.path : host + b.path;
    const jar = [];
    const headers = { "User-Agent": UA, Referer: host + path };
    const t1 = await getFilePage(u1, headers, jar);
    const a1 = anchorList(t1);
    let url = directFrom(a1, "");
    if (!url) {
      const tries = [
        a1.find((a) => a.host === "mp4-entry") || a1.find((a) => /^\/file\//.test(a.href) && /MP4/i.test(a.text)),
        a1.find((a) => a.host === "oneclick"),
        a1.find((a) => a.host === "fsl"),
      ].filter(Boolean);
      for (const entry of tries) {
        const u2 = abs(entry.href, host);
        const t2 = await getFilePage(u2, { ...headers, Referer: u1 }, jar);
        const a2 = anchorList(t2);
        url = directFrom(a2, t2);
        if (!url) {
          // One more step when this page only leads on to another server page.
          const nxt = a2.find((a) => /^\/file\//.test(a.href) && ["mp4-fast", "instant", "fsl", "fsl-turbo", "oneclick", "mp4-entry"].includes(a.host));
          if (nxt) {
            const t3 = await getFilePage(abs(nxt.href, host), { ...headers, Referer: u2 }, jar);
            url = directFrom(anchorList(t3), t3);
          }
        }
        if (url) break;
      }
    }
    if (!/^https?:\/\//.test(url) || /mlbd-1dm-guide/.test(url)) return null;
    const q = (b.text.match(/(2160|1440|1080|720|480|360)p/i) || [])[1];
    const size = (b.text.match(/([\d.]+\s*(?:GB|MB))/i) || [])[1] || "";
    // "720p HEVC" and "720p" are different files: keep the tag so both are listed.
    const variant = /HEVC|x265|10\s?-?bit/i.test(b.text) ? " HEVC" : "";
    return { url, quality: (q ? q + "p" : /4K/i.test(b.text) ? "2160p" : "Best") + variant, type: "mp4", size };
  } catch (e) { return null; }
}

// A title's own download files (480p / 720p / 1080p / 4K / Best Quality) as direct MP4 addresses.
// Movie: its buttons. Series: pass the episode (and season) to get THAT episode's buttons.
async function qualityStreams(path, ep = 0, season = 0) {
  const { html, host } = await fetchWorking(path);
  const isQuality = (b) => /\b(2160|1440|1080|720|480|360)p\b|4K|best/i.test(b.text) && !/combined|pack|zip/i.test(b.text);
  let buttons;
  // A page is a series only when it really has episode cards (movie pages just mention ".ep-card" in a script).
  const cards = episodeCards(html);
  if (cards.length) {
    if (ep <= 0) return [];
    // This episode's own card(s); a card that covers several episodes ("Episode 53-56") is one file for all
    // of them, so it is not used for a single episode.
    let m = cards.filter((c) => (c.episode === ep || c.rs === ep) && (!c.rs || !c.re || c.rs === c.re));
    if (m.length > 1 && season > 0) {
      const f = m.filter((c) => c.season === season);
      if (f.length) m = f;
    }
    const seenPaths = new Set();
    buttons = m.flatMap((c) => c.buttons).filter((b) => !seenPaths.has(b.path) && seenPaths.add(b.path)).filter(isQuality);
  } else {
    buttons = downloadButtons(html).filter(isQuality);
  }
  const got = await Promise.all(buttons.map((b) => resolveButton(b, host, path)));
  const seen = new Set();
  return got.filter((x) => x && !seen.has(x.url) && seen.add(x.url));
}

async function detail(path) {
  const { html, host } = await fetchWorking(path);
  const title = decode((html.match(/<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)/i) || html.match(/<title>([^<]+)/i) || [])[1] || "")
    .replace(/\s*\|\s*MovieLinkBD.*$/i, "").replace(/\s+Download$/i, "");
  const poster = abs((html.match(/<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)/i) || [])[1] || "", host);
  const synopsis = decode((html.match(/<meta[^>]+(?:property=["']og:description["']|name=["']description["'])[^>]+content=["']([^"']+)/i) || [])[1] || "");

  let streams = [];
  let episodes = [];
  let referer = host;
  // The site's own player (an iframe like /p/xxxx) carries the video addresses in window.__PD2.
  const iframe = (html.match(/<iframe[^>]*id=["']mlbdHdFrame["'][^>]*\bsrc=["']([^"']+)["']/i)
    || html.match(/<iframe[^>]*\bsrc=["'](\/p\/[^"']+)["']/i)
    || html.match(/<iframe[^>]*\bsrc=["']([^"']+)["']/i) || [])[1];
  if (iframe) {
    const pUrl = abs(iframe, host);
    try {
      const pRes = await fetch(pUrl, { headers: { "User-Agent": UA, Referer: host + path } });
      const pHtml = await pRes.text();
      referer = new URL(pUrl).origin;
      const pd = readPD2(pHtml);
      if (pd) {
        streams = pdStreams(pd);
        episodes = (Array.isArray(pd.episodes) ? pd.episodes : []).map((e, i) => ({
          season: +e.season || 1,
          episode: +e.number || i + 1,
          title: String(e.label || `Episode ${+e.number || i + 1}`),
          streams: pdStreams(e),
        })).filter((e) => e.streams.length);
        // A series' top-level address is usually its newest episode; keep it only for movies.
        if (episodes.length && !streams.length) streams = episodes[0].streams;
      }
      if (!streams.length) {
        streams = collectStreams(pHtml.match(/https?:\/\/[^"'\s<>]+\.(?:mp4|m3u8)[^"'\s<>]*/gi) || []);
      }
    } catch (e) {}
  }
  if (!streams.length) streams = collectStreams(html.match(/https?:\/\/[^"'\s<>]+\.(?:mp4|m3u8)[^"'\s<>]*/gi) || []);
  // Download files listed on the page (1080p / 720p / 480p…): every direct video file is added
  // too, so the app shows all of this server's qualities, not only the player's one link.
  streams = streams.concat(downloadLinks(html, host));
  const uniq = [];
  const seen = new Set();
  for (const s of streams) if (!seen.has(s.url)) { seen.add(s.url); uniq.push(s); }
  episodes.sort((a, b) => a.season - b.season || a.episode - b.episode);
  return { title, poster, synopsis, referer, streams: uniq, episodes };
}

// Only real public https video addresses may be proxied (no open proxy to anything).
function allowedStreamTarget(u) {
  try {
    const x = new URL(u);
    if (!/^https?:$/.test(x.protocol)) return false; // http only for live TV playlists/parts below
    if (/^(localhost|127\.|10\.|192\.168\.|169\.254\.|0\.)/.test(x.hostname)) return false;
    if (/\.(mp4|m3u8|ts|m4s|key|vtt|srt)(\?|$)/i.test(x.pathname + (x.search ? "?" : ""))) return true;
    if (/\/(hls|hly|video|stream|m|vseg|vsub|seg|p)\//i.test(x.pathname)) return true;
    // The known video hosts (HLS playlists there point to parts with plain paths).
    return /(^|\.)(newcdn\.autos|movielinkbdcdn\d*\.workers\.dev|hakunaymatata\.com|aoneroom\.com)$/i.test(x.hostname);
  } catch (e) { return false; }
}

export default {
  async fetch(request) {
    if (request.method === "OPTIONS") return new Response(null, { headers: CORS });
    const url = new URL(request.url);
    try {
      if (url.pathname === "/health") return json({ ok: true });
      if (url.pathname === "/debug" && url.searchParams.get("chain")) {
        // Follows one quality button step by step (movie page -> file page -> server page ...) and
        // reports each step, until a real video address (or a redirect to one) shows up.
        const mp = url.searchParams.get("chain");
        const idx = parseInt(url.searchParams.get("i") || "0", 10) || 0;
        const hostRe = new RegExp(url.searchParams.get("host") || "MP4", "i");
        const { html, host } = await fetchWorking(mp);
        const buttons = downloadButtons(html);
        const levels = [];
        const jar = [];
        let cur = buttons[idx] && buttons[idx].path;
        let ref = host + mp;
        for (let level = 1; cur && level <= 4; level++) {
          const target = cur.startsWith("http") ? cur : host + cur;
          const r = await fetch(target, {
            headers: { "User-Agent": UA, Referer: ref, ...(jar.length ? { Cookie: jar.join("; ") } : {}) },
            redirect: "manual",
          });
          const sc = r.headers.getSetCookie ? r.headers.getSetCookie() : [];
          sc.forEach((c) => jar.push(c.split(";")[0]));
          const t = await r.text();
          const loc = r.headers.get("location") || "";
          const videoUrls = [...new Set(t.match(/https?:\/\/[^"'\s<>\\]+\.(?:mp4|mkv|m3u8)[^"'\s<>\\]*/gi) || [])]
            .filter((u) => !/mlbd-1dm-guide/.test(u)).slice(0, 6);
          const attr = (a, n) => (a.match(new RegExp("\\b" + n + "=[\"']([^\"']*)[\"']", "i")) || [])[1] || "";
          const anchors = [...t.matchAll(/<a\b([^>]*)>([\s\S]{0,600}?)<\/a>/gi)].map((x) => {
            const dl = attr(x[1], "data-dl");
            return {
              href: attr(x[1], "href").slice(0, 160),
              host: attr(x[1], "data-host"),
              decoded: dl ? decLink(dl, attr(x[1], "data-ds"), parseInt(attr(x[1], "data-dr") || "0", 10) || 0).slice(0, 200) : "",
              text: decode(x[2].replace(/<[^>]+>/g, " ")).replace(/\s+/g, " ").trim().slice(0, 70),
            };
          }).filter((a) => (a.href && a.href !== "#") || a.decoded)
            .filter((a) => !/^(\/how2|https:\/\/t\.me|\/movie\/|\/mostwatch)/.test(a.href)).slice(0, 15);
          const scripts = [...t.matchAll(/<script\b[^>]*>([\s\S]*?)<\/script>/gi)].map((x) => x[1])
            .filter((x) => x.length < 80000 && /href|location|fnckcdn|download|token|fetch|ajax/i.test(x)).join("\n").replace(/\s+/g, " ").slice(0, 3000);
          const pageText = decode(t.replace(/<script[\s\S]*?<\/script>|<style[\s\S]*?<\/style>/gi, " ").replace(/<[^>]+>/g, " ")).replace(/\s+/g, " ").trim().slice(0, 500);
          const forms = [...t.matchAll(/<(?:form|button|input)\b[^>]*>/gi)].map((x) => x[0].slice(0, 220)).slice(0, 8);
          levels.push({
            level, url: target.slice(0, 130), status: r.status, location: loc.slice(0, 400), cookies: sc.length, pageText, forms, scripts,
            title: ((t.match(/<title>([^<]*)/i) || [])[1] || "").slice(0, 120), videoUrls, anchors,
            hints: [...new Set(t.match(/(?:go2link|getlink|data-final|final_url|direct|\.php)[^\n;]{0,160}/gi) || [])].slice(0, 8),
          });
          if (loc || videoUrls.length) break;
          const next = anchors.find((a) => a.decoded && hostRe.test(a.text))
            || anchors.find((a) => /^\/file\//.test(a.href) && hostRe.test(a.text + " " + a.host))
            || anchors.find((a) => a.decoded);
          if (!next) break;
          ref = target;
          cur = next.decoded || next.href;
        }
        return json({ host, picked: buttons[idx] && buttons[idx].text, levels });
      }
      if (url.pathname === "/debug" && url.searchParams.get("files")) {
        // Decodes the page's download buttons and shows what each button's own page contains.
        const mp = url.searchParams.get("files");
        const { html, host } = await fetchWorking(mp);
        const buttons = downloadButtons(html);
        const idx = parseInt(url.searchParams.get("i") || "0", 10) || 0;
        const short = [];
        for (const b of buttons.slice(0, 6)) {
          const target = b.path.startsWith("http") ? b.path : host + b.path;
          try {
            const r = await fetch(target, { headers: { "User-Agent": UA, Referer: host + mp }, redirect: "manual" });
            const t = await r.text();
            short.push({
              text: b.text, path: b.path.slice(0, 90), status: r.status, location: (r.headers.get("location") || "").slice(0, 200),
              len: t.length, videoUrls: [...new Set(t.match(/https?:\/\/[^"'\s<>\\]+\.(?:mp4|mkv|m3u8)[^"'\s<>\\]*/gi) || [])].slice(0, 4),
            });
          } catch (e) { short.push({ text: b.text, error: String(e.message || e) }); }
        }
        const report = { host, count: buttons.length, short };
        const b = buttons[idx];
        if (b) {
          const target = b.path.startsWith("http") ? b.path : host + b.path;
          try {
            const r = await fetch(target, { headers: { "User-Agent": UA, Referer: host + mp }, redirect: "manual" });
            const t = await r.text();
            report.detail = {
              text: b.text, status: r.status, len: t.length,
              dataAttrs: [...(t.match(/data-[a-z0-9-]+=["'][^"']{6,300}["']/gi) || [])].slice(0, 15),
              anchors: [...t.matchAll(/<a\b[^>]*href=["']([^"']+)["'][^>]*>([\s\S]{0,400}?)<\/a>/gi)]
                .map((x) => ({ href: x[1].slice(0, 200), text: decode(x[2].replace(/<[^>]+>/g, " ")).replace(/\s+/g, " ").trim().slice(0, 60) }))
                .filter((a) => !/^#/.test(a.href)).slice(0, 25),
              scriptHints: [...new Set(t.match(/(?:go2link|fastcloud|grabfile|countdown|setTimeout|fetch\(|XMLHttpRequest|\/api\/|location\.href|window\.open|data-dl|atob)[^\n;]{0,220}/gi) || [])].slice(0, 20),
              head: t.slice(0, 500),
            };
          } catch (e) { report.detail = { error: String(e.message || e) }; }
        }
        return json(report);
      }
      if (url.pathname === "/debug" && url.searchParams.get("grep")) {
        // Shows the page text around a word / pattern (to read the site's own script code).
        const { html } = await fetchWorking(url.searchParams.get("path") || "/");
        const w = Math.min(5000, parseInt(url.searchParams.get("w") || "1500", 10) || 1500);
        const re = new RegExp(url.searchParams.get("grep"), "gi");
        const out = [];
        let m;
        while ((m = re.exec(html)) && out.length < 3) out.push(html.slice(Math.max(0, m.index - 300), m.index + w));
        return json({ matches: out.length, out });
      }
      if (url.pathname === "/debug" && url.searchParams.get("dl")) {
        // Shows how the page's "Download [720p • 1.3 GB]" buttons (data-d1 / data-ds) become real
        // links: the page's own script code that reads them.
        const { html, host } = await fetchWorking(url.searchParams.get("dl"));
        const snip = (text, re, n = 2, w = 900) => {
          const out = [];
          const g = new RegExp(re.source, "gi");
          let m;
          while ((m = g.exec(text)) && out.length < n) out.push(text.slice(Math.max(0, m.index - w / 3), m.index + w));
          return out;
        };
        const terms = ["data-d1", "dataset.d1", "data-ds", "dataset.ds", "data-dr", "dataset.dr", "mlbd-download-button-wrap"];
        const page = {};
        for (const t of terms) page[t] = snip(html, new RegExp(t.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")), 2);
        const srcs = [...new Set([...html.matchAll(/<script[^>]+src=["']([^"']+)["']/gi)].map((m) => abs(m[1], host)))]
          .filter((u) => /movielinkbd|^\//.test(u)).slice(0, 12);
        const scripts = [];
        for (const u of srcs) {
          try {
            const r = await fetch(u, { headers: { "User-Agent": UA, Referer: host + "/" } });
            const t = await r.text();
            const hits = snip(t, /data-d1|dataset\.d1|data-ds|dataset\.ds|decrypt|CryptoJS|atob\(/i, 3, 1100);
            if (hits.length) scripts.push({ url: u, size: t.length, hits });
          } catch (e) {}
        }
        return json({ host, page, scripts });
      }
      if (url.pathname === "/debug" && url.searchParams.get("player")) {
        // Shows what the site's own video player page contains (where the video address is).
        const pPath = url.searchParams.get("player");
        const ref = url.searchParams.get("ref") || "/";
        const { host } = await fetchWorking("/", true);
        const pUrl = abs(pPath, host);
        const r = await fetch(pUrl, { headers: { "User-Agent": UA, Referer: host + ref } });
        const pHtml = await r.text();
        const pick = (re, n = 20) => [...new Set(pHtml.match(re) || [])].slice(0, n);
        const pd = pHtml.match(/window\.__PD2\s*=\s*(\{[\s\S]{0,1500})/);
        return json({
          playerUrl: pUrl, status: r.status, botCheck: isBotCheck(pHtml), length: pHtml.length,
          pd2: pd ? pd[1].slice(0, 1500) : null,
          videoUrls: pick(/https?:\/\/[^"'\s<>]+\.(?:mp4|m3u8|mkv)[^"'\s<>]*/gi),
          scripts: pick(/<script[^>]*src=["'][^"']+["']/gi, 12),
          hints: pick(/(?:file|src|source|url|hls|m3u8|mp4)["']?\s*[:=]\s*["'][^"']{6,200}["']/gi, 25),
          head: pHtml.slice(0, 800),
        });
      }
      if (url.pathname === "/debug" && url.searchParams.get("path")) {
        // Shows how one title page is built, to find where its video links are.
        const path = url.searchParams.get("path");
        const { html, host } = await fetchWorking(path);
        const pick = (re, n = 25) => [...new Set(html.match(re) || [])].slice(0, n);
        const links = [...html.matchAll(/<a\b[^>]*href=["']([^"'#]+)["'][^>]*>([\s\S]{0,120}?)<\/a>/gi)]
          .map((m) => ({ href: m[1], text: decode(m[2].replace(/<[^>]+>/g, " ")).slice(0, 60) }))
          .filter((l) => /watch|play|stream|download|embed|player|server|episode|ep[-_ ]?\d|season|link|drive|file/i.test(l.href + " " + l.text))
          .slice(0, 40);
        // Every link whose text names a quality / size (the page's "Download [720p • 1.3 GB]" buttons),
        // even when an icon sits inside the link. Shows the real address behind each button.
        const qualityLinks = [...html.matchAll(/<a\b([^>]*)>([\s\S]{0,2500}?)<\/a>/gi)]
          .map((m) => {
            const href = (m[1].match(/href=["']([^"']*)["']/i) || [])[1] || "";
            const text = decode(m[2].replace(/<[^>]+>/g, " ")).replace(/\s+/g, " ").trim();
            return { href, text: text.slice(0, 80) };
          })
          .filter((l) => /\b(2160|1440|1080|720|480|360)p\b|4K|best quality|\b(GB|MB)\b|subtitle/i.test(l.text))
          .slice(0, 20);
        const at = html.search(/Download\s*\[\s*480p/i);
        return json({
          host,
          qualityLinks,
          aroundFirstDownload: at >= 0 ? html.slice(Math.max(0, at - 400), at + 700) : "",
          iframes: pick(/<iframe[^>]+>/gi, 10),
          videoUrls: pick(/https?:\/\/[^"'\s<>]+\.(?:mp4|m3u8|mkv)[^"'\s<>]*/gi),
          dataAttrs: pick(/data-(?:src|url|link|file|video|embed|iframe|server|id)=["'][^"']{4,200}["']/gi, 30),
          scripts: pick(/<script[^>]*src=["'][^"']+["']/gi, 15),
          inlineHints: pick(/(?:__PD2|__NEXT_DATA__|playerData|sources|file|m3u8|embed)[^;\n]{0,160}/gi, 20),
          buttons: pick(/<(?:button|a)[^>]*(?:watch|play|download)[^>]*>/gi, 20),
          links,
        });
      }
      if (url.pathname === "/debug") {
        // Shows which addresses the worker found and what each one returns.
        const found = await discoverMirrors();
        const report = [];
        for (const h of [...found, ...HOSTS].slice(0, 10)) {
          try {
            const p = await getPage(h + "/");
            report.push({ host: h, status: p.status, botCheck: p.botCheck, titles: parseCards(p.html, h).length,
              pageTitle: decode((p.html.match(/<title>([^<]*)/i) || [])[1] || "").slice(0, 80),
              links: [...new Set((p.html.match(/href=["']([^"'#]+)["']/gi) || []).map((x) => x.slice(6, -1)))].slice(0, 15) });
          } catch (e) { report.push({ host: h, error: e.message }); }
        }
        return json({ mirrors: found, report });
      }
      if (url.pathname === "/home") {
        const { html, host } = await fetchWorking("/", true);
        const items = parseCards(html, host);
        return json({ items }, 200, items.length ? 600 : 0);
      }
      if (url.pathname === "/list") {
        // Every title, page by page (the site has hundreds of pages: /page/2, /page/3, ...).
        const page = Math.max(1, parseInt(url.searchParams.get("page") || "1", 10) || 1);
        const { html, host } = await fetchWorking(page > 1 ? `/page/${page}` : "/", page === 1);
        const items = parseCards(html, host);
        const pages = [...html.matchAll(/\/page\/(\d+)/g)].map((m) => +m[1]).filter((n) => n < 20000);
        const maxPage = pages.length ? Math.max(page, ...pages) : page;
        return json({ page, maxPage, items }, 200, items.length ? 900 : 0);
      }
      if (url.pathname === "/search") {
        const q = (url.searchParams.get("q") || "").trim();
        if (!q) return json({ items: [] });
        const { html, host } = await fetchWorking("/search?q=" + encodeURIComponent(q));
        const items = parseCards(html, host);
        return json({ items }, 200, items.length ? 600 : 0);
      }
      if (url.pathname === "/qualities") {
        const path = url.searchParams.get("path") || "/";
        if (!path.startsWith("/")) return json({ error: "Bad path" }, 400);
        const ep = parseInt(url.searchParams.get("ep") || "0", 10) || 0;
        const season = parseInt(url.searchParams.get("season") || "0", 10) || 0;
        const streams = await qualityStreams(path, ep, season);
        return json({ streams }, 200, streams.length ? 300 : 0);
      }
      if (url.pathname === "/detail") {
        const path = url.searchParams.get("path") || "/";
        if (!path.startsWith("/")) return json({ error: "Bad path" }, 400);
        const d = await detail(path);
        return json(d, 200, d.streams.length || d.episodes.length ? 300 : 0);
      }
      if (url.pathname === "/stream") {
        const target = url.searchParams.get("url") || "";
        if (!allowedStreamTarget(target)) return json({ error: "Not a video link" }, 400);
        const headers = { "User-Agent": UA, Referer: url.searchParams.get("ref") || HOSTS[0] + "/" };
        const range = request.headers.get("Range");
        if (range) headers.Range = range;
        const v = await fetch(target, { headers });
        const out = new Headers(v.headers);
        Object.entries(CORS).forEach(([k, val]) => out.set(k, val));
        // Website "Download" button: save the file instead of playing it.
        if (url.searchParams.get("dl") === "1") {
          const name = (url.searchParams.get("name") || "Cinedor video").replace(/[^\w\s.()\-\[\]]+/g, "").trim().slice(0, 120) || "Cinedor video";
          out.set("Content-Disposition", `attachment; filename="${name}.mp4"`);
          out.set("Content-Type", "video/mp4");
        }
        return new Response(v.body, { status: v.status, headers: out });
      }
      return json({ error: "Not found" }, 404);
    } catch (e) {
      return json({ error: String(e && e.message || e) }, 502);
    }
  },
};
