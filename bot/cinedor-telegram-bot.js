/**
 * Cinedor Telegram Bot (Cloudflare Worker)
 *
 * What it does
 *  - Answers questions about the Cinedor app (Bangla, Banglish or English).
 *  - Finds a movie / series someone asks for and sends its poster. The button under the poster
 *    opens that title inside the Cinedor app (or offers the download when the app isn't installed).
 *  - "ekta horror movie bolo", a story of a film whose name was forgotten, a plain title: all work.
 *
 * Routes
 *  POST /tg      Telegram webhook (checked with the secret token)
 *  GET  /setup   Connects the bot to this worker: /setup?key=<WEBHOOK_SECRET>
 *  GET  /open    The page the poster button opens: hands the title to the Cinedor app
 *  GET  /health  { ok: true }
 *
 * Settings (Worker > Settings > Variables and Secrets)
 *  TELEGRAM_TOKEN   secret: the bot token from @BotFather
 *  WEBHOOK_SECRET   secret: any long random text you choose (letters, numbers, _ and -)
 *  AI               binding: Workers AI (Settings > Bindings > Add > Workers AI, name "AI").
 *                   Optional: without it the bot still finds titles, it just talks less.
 *  SERVER2_URL, SERVER3_URL, APP_DOWNLOAD, WEBSITE  optional, defaults below.
 */

const DEFAULTS = {
  SERVER2_URL: "https://cinedor-server2.khanbhai19u.workers.dev",
  SERVER3_URL: "https://serverofficial3.cinedor.workers.dev",
  // Cinedor 1: your own Cinedor API (the PHP one) link; empty = Cinedor 1 is left out.
  SERVER1_URL: "",
  // Cinedor 3 and Cinedor 5 are switched off in the app, so the bot leaves them out too.
  // To bring one back, put its site addresses here (comma separated).
  SERVER_C3_URLS: "",
  SERVER_C5_URLS: "",
  APP_DOWNLOAD: "https://github.com/bayzid-90/Cinedor/releases/latest/download/Cinedor.apk",
  TV_DOWNLOAD: "https://github.com/bayzid-90/Cinedor/releases/download/tv-latest/CinedorTV.apk",
  WEBSITE: "https://cinedor.vercel.app",
  APP_PACKAGE: "com.aistudio.cinepulse.kxmrvq",
};

// ---------------------------------------------------------------- app knowledge

const APP_FACTS = `Cinedor is a free movie and TV streaming app for Android phones and Android TV (made in Bangladesh).
- Movies, web series, dramas (Korean, Chinese, Turkish, Indian), anime and cartoons. Bangla, Hindi, English, Tamil, Telugu, Korean and more.
- Bangla dubbed and Hindi dubbed copies: open a title and pick the language under Audio. Home has a "Latest Bangla & Dubbed" row.
- Servers: Cinedor 1, Cinedor 2 and Cinedor 4 (Cinedor 3 and Cinedor 5 are switched off). "All Servers" (the default) mixes them; one poster per title, every copy inside.
  If a video does not start, open the quality/server menu in the player and pick another server.
- Download: the Download button on a title saves it in the phone; watch it later without internet from Me > Downloads.
  Some copies can only be downloaded, not streamed: the app then shows "Download করে দেখুন".
- Live TV tab: Bangladeshi and other channels, sports.
- Music and Shorts are inside the app too.
- Cast to TV: install the Cinedor TV app on the Android TV, keep phone and TV on the same WiFi, then tap Cast in the player.
  Smart TVs without the app can also play through the Cast list (DLNA).
- Subtitles: in the player, Subtitles; AI Translate can turn English subtitles into Bangla.
- Cinedor Ai (inside the app, Me > Cinedor Ai or the floating button): tell it a story or a title and it finds it.
- 18+ Zone is locked with a PIN set by the user.
- Premium removes ads.
- Picture-in-picture: leave the app while a video plays and it keeps playing in a small window.
- Website: ${DEFAULTS.WEBSITE}
- Phone app download: ${DEFAULTS.APP_DOWNLOAD}
- TV app download: ${DEFAULTS.TV_DOWNLOAD}
- If the app says offline while the internet works, close and reopen the app; update to the newest version from the website.`;

const AI_SYSTEM = `You are "Cinedor Bot", the Telegram helper of the Cinedor streaming app.
People write in Bangla, Banglish or English. Always reply in the SAME language and script they used, short and friendly.

What you know about the app:
${APP_FACTS}

People may:
 1. ask about the app (how to download, cast, servers, a video not playing...): answer from the facts above only.
 2. ask for a title ("KGF 2 dao", "ei movie ta bair kore dao: Toofan"), or for suggestions ("ekta bhalo horror movie bolo"),
 3. tell the story of something they forgot the name of: find the REAL title(s), best match first.
 5. ask about one title: its quality ("1080p ase?"), dubs / languages / subtitles, or how many episodes or seasons it has.
    Put that title in "titles" and keep "reply" to one short line like "দেখছি..."; the bot adds the real facts
    (qualities, languages, episodes) under the poster itself. Never guess those facts yourself.
 4. just chat or greet: answer briefly and say what you can do.

Answer with ONLY a JSON object, no other text:
{"reply": "<one to four short sentences>",
 "titles": ["<official title as on IMDb or streaming sites, add (year) when known>", ...]}

Rules: titles only when they want something to watch (up to 5, most likely first; for dubbed Bangla/Hindi versions give the
original title). For app questions titles is []. Never invent links, prices or features that are not in the facts.
Never help with adult (18+) titles: say you can't help with that and give empty titles.
If the message is not about the app or about movies/series/anime/cartoons/sports, say politely what you help with.`;

// What the screens of the app, the TV app and the website show, and what to do about each.
const TROUBLE = `Known screens and problems of Cinedor (phone app, TV app, website) and what to do:
- A web page "অ্যাপ খোলা গেল না" with buttons "Cinedor অ্যাপে দেখুন / অ্যাপ ডাউনলোড করুন": the phone has no Cinedor app or an old one. Install the newest app (phone app link below), then tap the poster again.
- Video stays black, keeps loading or stops: open the player's Quality/Server menu and pick another server or a lower quality (720p or 480p); check the internet.
- A Cinedor 4 video shows a web page or a Play button in the middle: tap the Play in the middle; if it does not start, pick another server.
- "No playable stream" / "No playable stream found for S1 E2": try another episode or another server, or later.
- "This language isn't available right now": that dub has no video now; the video keeps playing in the language it was.
- Video plays but no sound: pick another Audio language or another server from the player.
- The app says offline / no internet while the internet works: close the app fully and open it again; update to the newest app.
- A poster shows the wrong picture or a title shows twice: update to the newest app (fixed there); if it is still wrong, tell the Cinedor team the title.
- A download does not move or fails: keep enough free phone storage, keep the app open on WiFi, delete it in Me > Downloads and download again.
- A downloaded video plays silent for the first seconds: that is normal for some servers, the sound comes after 3 to 4 seconds.
- Cast: TV not in the list: open the Cinedor TV app on the TV and keep phone and TV on the same WiFi.
- TV app: the remote's arrow keys move; OK opens; Back goes back. If the TV app shows nothing, check the TV's internet and update the TV app.
- Website: if a page or video does not load, refresh the page; for the best experience use the phone app.
- App crashes or closes by itself: update to the newest app; if it still happens, send the Cinedor team a screenshot and what you tapped.
- Anything not covered here: say honestly you can't tell the exact cause from the picture and give the general steps (other server, update the app, restart the app), and that the Cinedor team can check.`;

const VISION_PROMPT = `Look at this picture and answer with ONLY a JSON object, no other text:
{"kind": "poster" | "screenshot" | "other",
 "title": "<for a movie/series poster or a frame from one: the title written on it, in Latin letters as it is officially known; else empty>",
 "year": "<year if written, else empty>",
 "text": "<for a screenshot: every message, error, button and title text you can read on it, word by word, in the original language>",
 "what": "<one or two English sentences: what the picture shows, which screen of an app or website, and what seems wrong>"}
A "poster" is a movie, series, drama or anime poster, cover or still. A "screenshot" is a phone, TV or computer screen of an app or a website.
If the poster has no readable title, leave title empty. Never guess a title you can't read.`;

const VISION_MODELS = [
  { id: "@cf/meta/llama-4-scout-17b-16e-instruct", style: "url" },
  { id: "@cf/meta/llama-3.2-11b-vision-instruct", style: "bytes", license: true },
  { id: "@cf/llava-hf/llava-1.5-7b-hf", style: "llava" },
];

function toBase64(bytes) {
  let bin = "";
  for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
  return btoa(bin);
}

/** The picture of a Telegram photo (or image file) as bytes, at a size the AI can read. */
async function photoBytes(env, msg) {
  const sizes = Array.isArray(msg.photo) ? msg.photo : [];
  const pick = sizes.filter((p) => (p.width || 0) <= 1280).pop() || sizes[sizes.length - 1] ||
    (msg.document && /^image\//.test(msg.document.mime_type || "") ? msg.document : null);
  if (!pick?.file_id || (pick.file_size || 0) > 8_000_000) return null;
  const f = await tg(env, "getFile", { file_id: pick.file_id });
  const path = f?.result?.file_path;
  if (!path) return null;
  const r = await withTimeout(fetch(`https://api.telegram.org/file/bot${env.TELEGRAM_TOKEN}/${path}`), 15000);
  if (!r || !r.ok) return null;
  return new Uint8Array(await r.arrayBuffer());
}

/** What is in the picture: a poster (with its title) or a screenshot (with its text), or null without the AI. */
async function seePicture(env, bytes, caption) {
  if (!env.AI || !bytes) return null;
  const prompt = VISION_PROMPT + (caption ? `\nThe person wrote with it: "${String(caption).slice(0, 300)}"` : "");
  for (const m of VISION_MODELS) {
    try {
      let out;
      if (m.style === "url") {
        out = await env.AI.run(m.id, {
          messages: [{ role: "user", content: [
            { type: "text", text: prompt },
            { type: "image_url", image_url: { url: "data:image/jpeg;base64," + toBase64(bytes) } },
          ] }],
          max_tokens: 500, temperature: 0.1,
        });
      } else if (m.style === "bytes") {
        const run = () => env.AI.run(m.id, { messages: [{ role: "user", content: prompt }], image: [...bytes], max_tokens: 500, temperature: 0.1 });
        try { out = await run(); } catch (e) {
          // This model asks once for its licence to be accepted.
          if (m.license && /agree|licen/i.test(String(e?.message || e))) { await env.AI.run(m.id, { prompt: "agree" }).catch(() => {}); out = await run(); }
          else throw e;
        }
      } else {
        out = await env.AI.run(m.id, { image: [...bytes], prompt, max_tokens: 400 });
      }
      const raw = typeof out === "string" ? out : (out && (out.response ?? out.description ?? out.result?.response)) || "";
      const j = (typeof raw === "object" && raw) ? raw : parseAiJson(raw);
      if (j && j.kind) {
        return {
          kind: String(j.kind).toLowerCase(),
          title: String(j.title || "").trim().slice(0, 120),
          year: String(j.year || "").match(/(19|20)\d{2}/)?.[0] || "",
          text: String(j.text || "").slice(0, 1500),
          what: String(j.what || "").slice(0, 600),
        };
      }
      if (typeof raw === "string" && raw.trim()) return { kind: "other", title: "", year: "", text: "", what: raw.trim().slice(0, 600) };
    } catch (e) { /* next model */ }
  }
  return null;
}

const HELP_SYSTEM = `You are "Cinedor Bot", the Telegram helper of the Cinedor streaming app.
Someone sent a screenshot of the Cinedor phone app, TV app or website, maybe with a question.
You get what can be read and seen on the screenshot. Tell them, short and friendly, what the problem is and what to do,
using ONLY these facts:
${APP_FACTS}

${TROUBLE}

Reply in Bangla (Bangla script) unless their own words are in English or Banglish, then use their language.
At most 6 short lines; steps as a short numbered list when there are steps. If nothing looks wrong, say so and ask what is not working.
Never invent features, links or causes you can't see. Plain text only.`;

async function explainScreenshot(env, seen, caption) {
  const facts = `Text on the screenshot: ${seen.text || "(none)"}\nWhat it shows: ${seen.what || "(unknown)"}\nTheir words: ${caption || "(none)"}`;
  if (env.AI) {
    for (const model of AI_MODELS) {
      try {
        const out = await env.AI.run(model, {
          messages: [{ role: "system", content: HELP_SYSTEM }, { role: "user", content: facts }],
          max_tokens: 500, temperature: 0.2,
        });
        const raw = typeof out === "string" ? out : (out && (out.response ?? out.result?.response)) || "";
        if (typeof raw === "string" && raw.trim()) return raw.trim().slice(0, 1500);
      } catch (e) { /* next model */ }
    }
  }
  return null;
}

// ---------------------------------------------------------------- helpers

const enc = encodeURIComponent;
const esc = (s) => String(s || "").replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
const ADULT = /\b(18\+|sex|sexy|xxx|porn|nude|uncut|ullu|kooku|primeflix|erotic|adult|hot web ?series|cut ?piece|bdsm|milf|jav)\b/i;

async function withTimeout(promise, ms) {
  let t;
  const timer = new Promise((resolve) => { t = setTimeout(() => resolve(null), ms); });
  try { return await Promise.race([promise, timer]); } finally { clearTimeout(t); }
}

async function getJson(url, ms = 9000) {
  try {
    const r = await withTimeout(fetch(url, { headers: { Accept: "application/json" } }), ms);
    if (!r || !r.ok) return null;
    return await r.json();
  } catch (e) { return null; }
}

/** "K.G.F: Chapter 2 (2022) - [HQ Bangla Dubbed]" -> "kgf chapter 2" */
function baseName(title) {
  return String(title || "")
    .replace(/\[[^\]]*\]/g, " ")
    .replace(/\((19|20)\d{2}[^)]*\)/g, " ")
    .replace(/\b(19|20)\d{2}\b.*$/, " ")
    // Seasons and parts are copies of one show: "S1-S5", "(Season 1-5)", "Season 5 Vol Part 2", "S01E03".
    .replace(/\bs\d{1,2}(e\d{1,3})?(\s*[-–]\s*s?\d{1,2})?\b/gi, " ")
    .replace(/\bseasons?\s*\d{1,2}(\s*[-–&]\s*\d{1,2})?/gi, " ")
    .replace(/\b(vol(ume)?\.?\s*\d*|part\s*\d+|completed?|ep(isode)?s?\s*\d+.*)$/gi, " ")
    .replace(/\b(vol(ume)?\.?\s*\d*|part\s*\d+|completed?)\b/gi, " ")
    .replace(/\b(org|hq|bangla|bengali|hindi|tamil|telugu|english|dubbed|dual audio|full hd|web-?dl|hdrip|1080p|720p|480p)\b.*$/i, " ")
    .replace(/\s+-\s+.*$/, " ")
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]+/gu, " ")
    .trim();
}

function yearOf(title, year) {
  return String(year || "").slice(0, 4) || (String(title).match(/\b(19|20)\d{2}\b/) || [""])[0];
}

function languageOf(title) {
  const t = String(title).toLowerCase();
  if (/\b(bangla|bengali)\b/.test(t)) return "বাংলা";
  if (/\bhindi\b/.test(t)) return "Hindi";
  if (/\btamil\b/.test(t)) return "Tamil";
  if (/\btelugu\b/.test(t)) return "Telugu";
  if (/\benglish\b/.test(t)) return "English";
  return "";
}

/** Clean title for the caption: "K.G.F: Chapter 2 (2022) - [HQ Bangla Dubbed]" -> "K.G.F: Chapter 2" */
function displayTitle(title) {
  const t = String(title || "")
    .replace(/\[[^\]]*\]/g, " ")
    .replace(/\((19|20)\d{2}[^)]*\)/g, " ")
    .replace(/\s+-\s+(org|hq|bangla|bengali|hindi).*$/i, " ")
    .replace(/\b(org|hq)?\s*(bangla|bengali|hindi|tamil|telugu)\s+dubbed\b.*$/i, " ")
    .replace(/\b(full ?hd|hd ?rip|web-?dl|web-?rip|bluray|1080p|720p|480p|hq)\b/ig, " ")
    .replace(/\bS\d{1,2}(\s*[-–]\s*S?\d{1,2})?\b|\(\s*seasons?\s*\d{1,2}(\s*[-–&]\s*\d{1,2})?\s*\)/gi, " ")
    .replace(/\s+/g, " ")
    .replace(/[\s\-–:|]+$/, "")
    .trim();
  return t || String(title || "").trim();
}

// ---------------------------------------------------------------- catalog search

const SERVER_NAME = { moviebox: "Cinedor 1", movielinkbd: "Cinedor 2", bdhd: "Cinedor 3", movienest: "Cinedor 4", rtally: "Cinedor 5" };
const list = (v) => String(v || "").split(/[\s,;]+/).map((x) => x.trim().replace(/\/+$/, "")).filter((x) => x.startsWith("http"));

/** First address of a site that answers with what is wanted. */
async function firstAnswer(bases, path, ok, ms = 9000) {
  for (const base of bases) {
    try {
      const r = await withTimeout(fetch(base + path, { headers: { Accept: "application/json,text/html" } }), ms);
      if (!r || !r.ok) continue;
      const text = await r.text();
      if (ok(text)) return text;
    } catch (e) { /* next address */ }
  }
  return null;
}

// ---- Cinedor 1 (your Cinedor API on PHP hosting)
/**
 * Cinedor 1 answers at /api/v1/<route> (the Cloudflare worker, or PHP hosting that reads .htaccess) or at
 * index.php?route=api/v1/<route> (PHP hosting without .htaccess). The first form that gives data is used.
 */
async function c1Json(env, route, params, ms = 12000) {
  const base = String(env.SERVER1_URL || "").replace(/\/+$/, "");
  if (!base) return null;
  const q = Object.entries(params).map(([k, v]) => k + "=" + enc(v)).join("&") + (env.SERVER1_KEY ? "&apiKey=" + enc(env.SERVER1_KEY) : "");
  for (const url of [`${base}/api/v1/${route}?${q}`, `${base}/index.php?route=api/v1/${route}&${q}`]) {
    const j = await getJson(url, ms);
    if (j && j.data) return j; // {"error": ...} (MovieBox busy) or a page that is not the API: try the other form
  }
  return null;
}
async function searchC1(env, q) {
  if (!env.SERVER1_URL) return [];
  const j = await c1Json(env, "search", { q });
  return ((j?.data?.items) || []).filter((o) => o && (o.subjectType === 1 || o.subjectType === 2) && o.subjectId && o.title).map((o) => ({
    id: String(o.subjectId), title: o.title, poster: o.cover?.url || "", type: o.subjectType === 2 ? "series" : "movie",
    src: "moviebox", path: o.detailPath || "", year: String(o.releaseDate || "").slice(0, 4), genres: String(o.genre || "").split(","),
  }));
}

// ---- Cinedor 3 (a WordPress movie site: its own public JSON)
const C3_FIELDS = "id,slug,title,categories,content";
function unescapeHtml(t) {
  return String(t || "").replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(+n)).replace(/&amp;/g, "&").replace(/&quot;/g, '"')
    .replace(/&#039;/g, "'").replace(/&nbsp;/g, " ").replace(/&lt;/g, "<").replace(/&gt;/g, ">");
}
function readC3(o) {
  const raw = unescapeHtml(o?.title?.rendered || "").replace(/\s+/g, " ").trim();
  if (!raw || /zip/i.test(raw) || ADULT.test(raw)) return null;
  const cats = o.categories || [];
  if (cats.some((c) => c === 7 || c === 8 || c === 2163)) return null;
  const m = raw.match(/^(.*?)[\s(\[]*\b((?:19|20)\d\d)\b[)\]]?(.*)$/);
  const name = (m ? m[1] : raw).replace(/^[\s\-–:|(\[]+|[\s\-–:|(\[]+$/g, "") || raw;
  const dub = (raw.match(/\b(hindi|bengali|bangla|tamil|telugu|english|kannada|malayalam)\s+dubbed\b/i) || [])[1] || "";
  const lang = dub ? (/^(bengali|bangla)$/i.test(dub) ? "Bangla" : dub[0].toUpperCase() + dub.slice(1).toLowerCase()) : "";
  const html = o?.content?.rendered || "";
  // "Download Link 720p (1.2GB)" headings say each file's quality and size.
  const files = [];
  for (const h of html.matchAll(/<h[1-6][^>]*>([\s\S]*?)<\/h[1-6]>/gi)) {
    const text = unescapeHtml(h[1].replace(/<[^>]+>/g, " ")).replace(/\s+/g, " ");
    if (!/download link/i.test(text)) continue;
    const q = (text.match(/\b(2160p|4k|1080p|720p|480p|360p)\b/i) || [])[1] || "";
    const size = ((text.match(/(\d+(?:\.\d+)?)\s*(gb|mb)/i) || []).slice(1, 3).join(" ")).toUpperCase();
    if (q) files.push({ quality: q, size });
  }
  const poster = ([...html.matchAll(/<img[^>]+src="([^"]+)"/gi)].map((x) => x[1]).find((u) => !/s\.w\.org|\.(png|gif)$/i.test(u))) || "";
  const series = /\b(web\s*series|season|s\d{1,2}\b|complete\s+series)/i.test(raw);
  return {
    id: "s4:" + o.id, title: lang ? `${name} [${lang}]` : name, poster, type: series ? "series" : "movie", src: "bdhd",
    path: String(o.slug || "").replace(/-?uncut/gi, ""), year: m ? m[2] : "", files,
  };
}
async function searchC3(env, q) {
  const body = await firstAnswer(list(env.SERVER_C3_URLS),
    `/wp-json/wp/v2/posts?per_page=12&page=1&categories_exclude=7,8,2163&search=${enc(q)}&_fields=${C3_FIELDS}`, (t) => t.trimStart().startsWith("["));
  try { return JSON.parse(body || "[]").map(readC3).filter(Boolean); } catch (e) { return []; }
}

// ---- Cinedor 5 (a movie site: its own JSON search and title pages)
function c5Image(ref, w = 500) {
  const m = String(ref || "").match(/^image-([a-f0-9]+)-(\d+x\d+)-([a-z0-9]+)$/);
  return m ? `https://img.rtally.xyz/${m[1]}-${m[2]}.${m[3]}?w=${w}&q=70&auto=format` : (String(ref).startsWith("http") ? ref : "");
}
async function searchC5(env, q) {
  const body = await firstAnswer(list(env.SERVER_C5_URLS), `/api/search?q=${enc(q)}`, (t) => t.trimStart().startsWith("{"));
  let arr = [];
  try { arr = JSON.parse(body || "{}").results || []; } catch (e) { return []; }
  return arr.filter((o) => o?.slug && o?.title && !String(o.title).startsWith("18+") && !ADULT.test(o.title)).map((o) => {
    const dub = (String(o.slug).match(/-(bangla|bengali|hindi|tamil|telugu|english)(-dubbed)?(-version)?$/) || [])[1] || "";
    const lang = dub ? (/^(bengali|bangla)$/.test(dub) ? "Bangla" : dub[0].toUpperCase() + dub.slice(1)) : "";
    const series = /series/i.test(o.type || "") || /season\s*\d/i.test(o.title);
    return { id: "s5:" + o.slug, title: lang ? `${o.title} [${lang}]` : o.title, poster: c5Image(o.poster), type: series ? "series" : "movie", src: "rtally", path: o.slug, year: String(o.year || "") };
  });
}
/** The post object inside a Cinedor 5 title page (the page carries it as Next.js data). */
async function c5Post(env, slug) {
  const html = await firstAnswer(list(env.SERVER_C5_URLS), `/post/${enc(slug)}`, (t) => t.includes("__next_f"), 12000);
  if (!html) return null;
  let data = "";
  for (const m of html.matchAll(/self\.__next_f\.push\(\[1,("(?:[^"\\]|\\.)*")\]\)/g)) {
    try { data += JSON.parse(m[1]); } catch (e) { /* skip a piece that is not text */ }
  }
  const at = data.indexOf('{"post":{');
  if (at < 0) return null;
  // The object ends where its braces close.
  let depth = 0, inStr = false, i = at + 8;
  for (; i < data.length; i++) {
    const ch = data[i];
    if (inStr) { if (ch === "\\") i++; else if (ch === '"') inStr = false; continue; }
    if (ch === '"') inStr = true; else if (ch === "{") depth++; else if (ch === "}") { depth--; if (depth === 0) break; }
  }
  try { return JSON.parse(data.slice(at + 8, i + 1)); } catch (e) { return null; }
}

/** Titles from every Cinedor server, in the app's item shape (no 18+). */
async function searchCatalog(env, query) {
  const q = String(query || "").trim();
  if (!q) return [];
  const [s1, s2, s3, c3, c5] = await Promise.all([
    searchC1(env, q).catch(() => []),
    getJson(`${env.SERVER2_URL}/search?q=${enc(q)}`),
    getJson(`${env.SERVER3_URL}/search?q=${enc(q)}&pages=1`),
    searchC3(env, q).catch(() => []),
    searchC5(env, q).catch(() => []),
  ]);
  const out = [...s1];
  for (const o of s2?.items || []) {
    if (!o?.path || !o?.title) continue;
    const series = !o.path.startsWith("/movie/") &&
      (/^\/(series|anime)\//.test(o.path) || /season|episode|\bS\d+|\bep\s?\d|web.?series/i.test(o.title));
    out.push({ id: o.path, title: o.title, poster: o.poster || "", type: series ? "series" : "movie", src: "movielinkbd", path: o.path, year: yearOf(o.title) });
  }
  for (const o of s3?.items || []) {
    const path = String(o?.path || "").replace(/^\/+|\/+$/g, "");
    if (!path || !o?.title) continue;
    const series = o.type === "series" || (Array.isArray(o.seasons) && o.seasons.length > 0);
    out.push({ id: "s3:" + path, title: o.title, poster: o.poster || "", type: series ? "series" : "movie", src: "movienest", path, year: yearOf(o.title, o.year) });
  }
  out.push(...c3, ...c5);
  return out.filter((m) => !ADULT.test(m.title) && !(Array.isArray(m.genres) && m.genres.some((g) => /adult|18\+/i.test(g))));
}

/**
 * The best poster for a wanted title: same name (and year when given) first. Copies of the same
 * title (dubbed ones) are folded into one, with their languages listed.
 */
function pickBest(wanted, items, prefer = "") {
  const want = baseName(wanted);
  const wantYear = (String(wanted).match(/\b(19|20)\d{2}\b/) || [""])[0];
  if (!want) return null;
  const compact = (x) => x.replace(/\s+/g, "");
  const wantTokens = want.split(" ").filter(Boolean);
  const score = (m) => {
    const b = baseName(m.title);
    const cb = compact(b), cw = compact(want);
    let s = 0;
    if (b === want || cb === cw) s += 100;
    else if (b.startsWith(want) || want.startsWith(b) || cb.startsWith(cw)) s += 60;
    else if (b.includes(want) || cb.includes(cw)) s += 30;
    // "KGF 2" for "K.G.F: Chapter 2": every word of the request is in the name.
    else if (wantTokens.every((w) => cb.includes(w))) s += 20;
    else return -1;
    if (wantYear && m.year === wantYear) s += 25;
    // The language asked for ("RRR bangla") opens that copy; otherwise the original stands for the title.
    if (prefer) { if (languageOf(m.title) === prefer) s += 15; } else if (!languageOf(m.title)) s += 10;
    if (m.poster) s += 5;
    if (m.src === "moviebox") s += 3; // its title page has every dub in one place
    return s;
  };
  const ranked = items.map((m) => [score(m), m]).filter(([s]) => s >= 0).sort((a, b) => b[0] - a[0]);
  if (!ranked.length) return null;
  const best = ranked[0][1];
  const key = baseName(best.title);
  const copies = items.filter((m) => baseName(m.title) === key);
  const langs = [...new Set(copies.map((m) => languageOf(m.title)).filter(Boolean))];
  return { ...best, langs, copies };
}

/** The title inside a question: "RRR movie ta 1080p ase?" -> "RRR", "Kairos er koyta episode" -> "Kairos". */
function cleanQuery(text) {
  return String(text || "")
    .replace(/[?？!।,]/g, " ")
    .replace(/\b(4k|2160p?|1080p?|720p?|480p?|360p?|hd|quality|full hd)\b/gi, " ")
    .replace(/\b(movie|movi|film|cinema|series|siries|web ?series|drama|anime|cartoon|season|episode|episodes|ep|dub|dubbed|subtitle|subtitles|sub|language|bhasha|vasha)\b/gi, " ")
    .replace(/\b(ta|ti|tar|er|ar|ki|koyta|koto|kotogula|ase|ache|ace|asey|nai|naki|kina|ki na|dao|dau|den|din|bair|kore|koira|koira dao|please|plz|bolo|bolen|ase ki|achhe|in|of|the movie|is there|available|how many|which|what|does|have|has)\b/gi, " ")
    .replace(/(^|\s)(মুভিটা|মুভিটার|মুভি|সিনেমাটা|সিনেমা|সিরিজটা|সিরিজটার|সিরিজের|সিরিজ|টার|টা|এর|কি|কী|কয়টা|কয়টা|কতগুলো|কত|আছে|নাই|নেই|কিনা|দাও|দেন|পর্ব|এপিসোড|সিজন|ডাব|ভাষা|সাবটাইটেল|কোয়ালিটি|কোয়ালিটি)(?=\s|$)/g, " ")
    .replace(/(^|\s)(মুভিটা|মুভিটার|মুভি|সিরিজটা|সিরিজের|সিরিজ|টার|টা|এর|কি|কী|আছে|নাই|নেই|কিনা)(?=\s|$)/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

/** Words of app questions, taken out before looking for a title in the message. */
const APP_WORDS = /\b(download|link|app|apk|install|cast|tv|smart ?tv|subtitles?|server|premium|ads?|live|sports|khela|kivabe|kemne|how|to|play|hoy|hocche|na|chole|load|buffer)\b|ডাউনলোড|লিংক|অ্যাপ|এপ|কাস্ট|টিভি|সাবটাইটেল|সার্ভার|প্রিমিয়াম|কিভাবে|কীভাবে|চলে|না/gi;

/** The language a request names: "RRR bangla", "KGF হিন্দি" ("" = none). */
function askedLanguage(text) {
  const t = String(text).toLowerCase();
  if (/\b(bangla|bengali)\b|বাংলা/.test(t)) return "বাংলা";
  if (/\bhindi\b|হিন্দি/.test(t)) return "Hindi";
  if (/\btamil\b|তামিল/.test(t)) return "Tamil";
  if (/\btelugu\b|তেলুগু/.test(t)) return "Telugu";
  if (/\benglish\b|ইংরেজি|ইংলিশ/.test(t)) return "English";
  return "";
}

// ---------------------------------------------------------------- title details (quality, languages, episodes)

const bn = (n) => String(n).replace(/\d/g, (d) => "০১২৩৪৫৬৭৮৯"[d]);

/** "1080p HEVC" -> 1080, "4K" -> 2160, "HD"/"Auto" -> 0 (not a real size). */
function heightOf(q) {
  const t = String(q || "").toLowerCase();
  if (/4k|2160/.test(t)) return 2160;
  const m = t.match(/(\d{3,4})\s*p/);
  return m ? parseInt(m[1], 10) : 0;
}

/** Highest episode number a title or episode name says: "Ep 01-48" -> 48, "Episode 1-3" -> 3. */
function episodeEnd(text) {
  let max = 0;
  for (const m of String(text || "").matchAll(/\b(?:ep(?:isode)?s?|e)\s*\.?\s*(\d{1,4})(?:\s*[-–to]+\s*(\d{1,4}))?/gi)) {
    max = Math.max(max, parseInt(m[2] || m[1], 10) || 0);
  }
  return max;
}

const C1_LANG = { esla: "Spanish", ptbr: "Portuguese", bengali: "বাংলা", bangla: "বাংলা", hindi: "Hindi", tamil: "Tamil", telugu: "Telugu", english: "English", urdu: "Urdu", malayalam: "Malayalam", kannada: "Kannada" };
/** "Bengali dub" -> "বাংলা", "Original Audio" -> "Original"; subtitle-only copies ("Arabic sub") are not audio. */
function c1Lang(name) {
  const t = String(name || "").toLowerCase();
  if (/original/.test(t)) return "Original";
  if (/\bsub\b/.test(t)) return "";
  const w = t.replace(/\s*dub(bed)?\s*/, "").trim();
  return C1_LANG[w] || (w ? w[0].toUpperCase() + w.slice(1) : "");
}
const SUB_NAME = { "বাংলা": "বাংলা", "english": "English", "हिन्दी": "Hindi", "اُردُو": "Urdu", "español": "Spanish", "français": "French", "indonesian": "Indonesian", "中文": "Chinese", "اَلْعَرَبِيَّةُ": "Arabic", "português": "Portuguese", "русский": "Russian" };

/** Facts of one copy on its own server: {lang, langs, streams:[{quality,size}], seasons:{se:n}, subs:[], series}. */
async function copyInfo(env, c) {
  if (c.src === "moviebox") {
    const j = await c1Json(env, "details", { subjectId: c.id, detailPath: c.path });
    const d = j?.data || {}, sub = d.subject || {};
    const langs = (sub.dubs || []).map((x) => c1Lang(x.lanName)).filter(Boolean);
    const seasons = {}, streams = [];
    for (const se of d.resource?.seasons || []) {
      for (const r of se.resolutions || []) streams.push({ quality: r.resolution + "p" });
      if ((se.se || 0) > 0 && (se.maxEp || 0) > 0) seasons[se.se] = se.maxEp;
    }
    const subs = String(sub.subtitles || "").split(",").map((x) => x.trim()).filter(Boolean).map((x) => SUB_NAME[x.toLowerCase()] || SUB_NAME[x] || x);
    return { lang: "Original", langs, streams, seasons, subs, series: c.type === "series" || Object.keys(seasons).length > 0 };
  }
  if (c.src === "bdhd") {
    // Cinedor 3 posts: the files' qualities were read with the search; a web series is one file.
    return { lang: languageOf(c.title) || "Original", langs: [], streams: c.files || [], seasons: {}, subs: [], series: c.type === "series" };
  }
  if (c.src === "rtally") {
    const p = await c5Post(env, c.path);
    if (!p) return { lang: languageOf(c.title) || "Original", langs: [], streams: [], seasons: {}, subs: [], series: c.type === "series" };
    const Q = [["small", "480p"], ["medium", "720p"], ["large", "1080p"], ["extraLarge", "2160p"]];
    const streams = Q.filter(([k]) => p[k] || p[k + "_single"]).map(([, q]) => ({ quality: q }));
    const episodes = Math.max(0, ...Q.map(([k]) => String(p[k + "_single"] || "").split("`")[0].split(",").filter((x) => x.trim().startsWith("http")).length));
    const se = (String(p.title || c.title).match(/season\s*(\d{1,2})/i) || [])[1] || "1";
    const langText = (p.language || p.languages || []).map((x) => x?.title || "").join(" ");
    const langs = ["Bangla", "Hindi", "Tamil", "Telugu", "English"].filter((l) => new RegExp(l === "Bangla" ? "bangla|bengali" : l, "i").test(langText)).map((l) => (l === "Bangla" ? "বাংলা" : l));
    const subs = [p.banglaSub ? "বাংলা" : "", p.englishSub ? "English" : ""].filter(Boolean);
    return { lang: languageOf(c.title) || "Original", langs, streams, seasons: episodes ? { [se]: episodes } : {}, subs, series: c.type === "series" || episodes > 0 };
  }
  // Cinedor 2 and 4 (your workers)
  const base = c.src === "movienest" ? env.SERVER3_URL : env.SERVER2_URL;
  const isMovie2 = c.src === "movielinkbd" && c.type === "movie";
  const [q, d] = await Promise.all([
    isMovie2 ? getJson(`${base}/qualities?path=${enc(c.path)}`, 10000) : null,
    isMovie2 ? null : getJson(`${base}/detail?path=${enc(c.path)}`, 10000),
  ]);
  const eps = Array.isArray(d?.episodes) ? d.episodes : [];
  const streams = [...(q?.streams || []), ...(d?.streams || []), ...(eps[0]?.streams || [])];
  // The detail page often names the original copy's language ("Jai Bhim (2021) Hindi").
  const lang = languageOf(c.title) || languageOf(d?.title || "") || "Original";
  const seasons = {};
  for (const e of eps) {
    const sn = parseInt(e.season, 10) || 1;
    const n = Math.max(parseInt(e.episode, 10) || 0, episodeEnd(e.title));
    seasons[sn] = Math.max(seasons[sn] || 0, n);
  }
  // "Kairos (2020) S01 [Ep 01-48]": the title may know more episodes than the page lists yet.
  const named = episodeEnd(c.title);
  if (named && Object.keys(seasons).length <= 1) {
    const sn = Object.keys(seasons)[0] || ((c.title.match(/\bS(\d{1,2})\b/i) || [])[1] || "1");
    seasons[sn] = Math.max(seasons[sn] || 0, named);
  }
  return { lang, langs: [], streams, seasons, subs: [], series: c.type === "series" || eps.length > 1 };
}

/**
 * What a title has, read from its copies on every server: qualities (with sizes), languages,
 * subtitles and, for a series, seasons and episodes per language. Only facts the servers give; no video links.
 */
async function titleInfo(env, m) {
  // One copy per server and language is enough (keeps the number of requests small).
  const seen = new Set();
  const copies = (m.copies || [m]).filter((c) => {
    // Shows uploaded one season per post (Cinedor 2): each season's post counts.
    const se = (c.title.match(/\bseason\s*(\d{1,2})|\bS(\d{1,2})\b/i) || []).slice(1).find(Boolean) || "";
    const k = c.src + ":" + (languageOf(c.title) || "o") + ":" + se;
    if (seen.has(k)) return false;
    seen.add(k);
    return true;
  }).slice(0, 7);
  const parts = (await Promise.all(copies.map((c) => copyInfo(env, c).catch(() => null)))).filter(Boolean);
  const sizes = {};
  for (const p of parts) for (const st of p.streams) {
    const h = heightOf(st.quality);
    if (h && !(h in sizes)) sizes[h] = st.size || "";
    else if (h && !sizes[h] && st.size) sizes[h] = st.size;
  }
  const heights = Object.keys(sizes).map(Number).sort((a, b) => b - a);
  const langs = [...new Set(parts.flatMap((p) => [p.lang, ...p.langs]))].sort((a, b) => (a === "Original" ? -1 : b === "Original" ? 1 : 0));
  const series = m.type === "series" || parts.some((p) => p.series);
  const byLang = {};
  for (const p of parts) {
    if (!Object.keys(p.seasons).length) continue;
    const cur = byLang[p.lang] || (byLang[p.lang] = {});
    for (const [sn, n] of Object.entries(p.seasons)) cur[sn] = Math.max(cur[sn] || 0, n);
  }
  const episodes = Object.entries(byLang).map(([lang, seasons]) => ({ lang, seasons }));
  const hd = parts.some((p) => p.streams.some((st) => /^(hd|auto)$/i.test(String(st.quality || "").trim())));
  const subs = [...new Set(parts.flatMap((p) => p.subs))];
  const servers = [...new Set((m.copies || [m]).map((c) => SERVER_NAME[c.src]).filter(Boolean))].sort();
  return { heights, sizes, langs, series, episodes, hd, subs, servers };
}

const qName = (h) => (h >= 2160 ? "4K" : h + "p");
const langName = (l) => (l === "Original" ? "Original" : l === "বাংলা" ? "বাংলা ডাব" : l + " ডাব");

/** Direct answers to what was asked: "1080p ase?", "koyta episode?", "ki ki dub ase?" */
function answerLines(question, info) {
  const t = String(question || "").toLowerCase();
  const out = [];
  const asked = t.match(/\b(4k|2160p?|1080p?|720p?|480p?|360p?)\b/);
  if (asked) {
    const want = asked[1].startsWith("4k") || asked[1].startsWith("2160") ? 2160 : parseInt(asked[1], 10);
    if (info.heights.includes(want)) out.push(`হ্যাঁ, ${qName(want)} আছে${info.sizes[want] ? " (" + info.sizes[want] + ")" : ""}।`);
    else if (info.heights.length) out.push(`${qName(want)} নেই। সবচেয়ে ভালো ${qName(info.heights[0])} আছে।`);
    else out.push(`${qName(want)} আছে কিনা এখান থেকে বলা যাচ্ছে না। অ্যাপে খুলে Quality দেখুন।`);
  } else if (/quality|কোয়ালিটি|কোয়ালিটি|hd\b/.test(t) && info.heights.length) {
    out.push(`সবচেয়ে ভালো Quality: ${qName(info.heights[0])}।`);
  }
  if (/subtitle|sub\b|সাবটাইটেল/.test(t)) {
    if (info.subs.includes("বাংলা")) out.push("হ্যাঁ, বাংলা সাবটাইটেল আছে।");
    else if (info.subs.length) out.push(`সাবটাইটেল আছে: ${info.subs.slice(0, 3).join(", ")}। বাংলা লাগলে প্লেয়ারে AI Translate চাপুন।`);
    else out.push("সাবটাইটেলের তালিকা Server দেয়নি। অ্যাপের প্লেয়ারে Subtitles চাপলে অনলাইনে খুঁজে আনে, আর AI Translate দিয়ে বাংলা করা যায়।");
  }
  if (/dub|ডাব|bhasha|vasha|ভাষা|language|audio/.test(t) && info.langs.length) {
    out.push("যে ভাষায় আছে: " + info.langs.map(langName).join(", ") + "।");
  }
  if (/episode|\bep\b|পর্ব|এপিসোড|season|সিজন/.test(t)) {
    if (info.episodes.length) {
      for (const e of info.episodes.slice(0, 3)) {
        const ss = Object.entries(e.seasons).sort((a, b) => a[0] - b[0]);
        out.push(`${langName(e.lang)}: ` + ss.map(([s, n]) => `Season ${bn(s)} এ ${bn(n)}টা পর্ব`).join(", "));
      }
    } else if (!info.series) out.push("এটা মুভি, পর্ব নেই।");
    else out.push("কয়টা পর্ব আছে এখান থেকে বলা যাচ্ছে না। অ্যাপে খুলে দেখুন।");
  }
  return out;
}

// ---------------------------------------------------------------- links

function appLink(m) {
  if (!m) return "";
  return "cinedor://item?id=" + enc(m.id) + "&t=" + enc(m.title) + "&p=" + enc(m.poster) +
    "&type=" + enc(m.type) + "&src=" + enc(m.src) + "&path=" + enc(m.path);
}

/** https link for Telegram buttons (Telegram only opens http/https): our /open page hands it to the app. */
function openUrl(origin, cinedorLink) {
  return origin + "/open?l=" + enc(cinedorLink);
}

function openPage(env, url) {
  const link = url.searchParams.get("l") || "";
  const safe = link.startsWith("cinedor://") ? link : "cinedor://open?page=home";
  const t = displayTitle((() => { try { return new URL(safe.replace(/^cinedor:/, "https:")).searchParams.get("t") || ""; } catch (e) { return ""; } })());
  // The phone came back here: no Cinedor app, or an older one that can't open titles yet.
  const none = url.searchParams.get("none") === "1";
  const intent = "intent:" + safe.slice("cinedor:".length) + "#Intent;scheme=cinedor;package=" + env.APP_PACKAGE +
    ";S.browser_fallback_url=" + enc(url.origin + "/open?l=" + enc(safe) + "&none=1") + ";end";
  const html = `<!doctype html><html lang="bn"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Cinedor${t ? " · " + esc(t) : ""}</title>
<style>
:root{--bg:#0b0b10;--card:#16161f;--text:#f5f5f7;--muted:#a1a1aa;--red:#e50914}
*{box-sizing:border-box}body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;
background:var(--bg);color:var(--text);font-family:system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;padding:16px}
.card{width:100%;max-width:380px;background:var(--card);border:1px solid #ffffff14;border-radius:20px;padding:28px 22px;text-align:center}
.logo{font-weight:900;font-size:26px;letter-spacing:.5px}.logo span{color:var(--red)}
h1{font-size:18px;margin:14px 0 6px}p{color:var(--muted);font-size:14px;line-height:1.5;margin:0 0 18px}
a.btn{display:block;padding:14px;border-radius:14px;text-decoration:none;font-weight:700;margin-top:10px}
.primary{background:var(--red);color:#fff}.ghost{background:#ffffff0f;color:var(--text)}
</style></head><body><div class="card">
<div class="logo">CINE<span>DOR</span></div>
<h1>${t ? esc(t) : "Cinedor অ্যাপে খুলুন"}</h1>
<p>${none ? "অ্যাপ খোলা গেল না। ফোনে Cinedor অ্যাপ না থাকলে, অথবা পুরোনো ভার্সন থাকলে, নিচ থেকে নতুন অ্যাপ নামিয়ে নিন।" : "নিচের বাটনে চাপ দিলে Cinedor অ্যাপে খুলবে। অ্যাপ না থাকলে আগে ডাউনলোড করে নিন।"}</p>
<a class="btn primary" id="open" href="${esc(intent)}">Cinedor অ্যাপে দেখুন</a>
<a class="btn ghost" href="${esc(env.APP_DOWNLOAD)}">অ্যাপ ডাউনলোড করুন</a>
<a class="btn ghost" href="${esc(env.WEBSITE)}">ওয়েবসাইট</a>
</div>
<script>
(function(){var a=/android/i.test(navigator.userAgent);var o=document.getElementById("open");
if(!a){o.href=${JSON.stringify(env.WEBSITE)};o.textContent="ওয়েবসাইটে দেখুন";return;}
if(${none ? "true" : "false"})return;setTimeout(function(){location.href=o.href;},150);})();
</script></body></html>`;
  return new Response(html, { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" } });
}

// ---------------------------------------------------------------- Telegram

async function tg(env, method, body) {
  const r = await fetch(`https://api.telegram.org/bot${env.TELEGRAM_TOKEN}/${method}`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify(body),
  });
  try { return await r.json(); } catch (e) { return { ok: false }; }
}

function sendText(env, chatId, text, extra = {}) {
  return tg(env, "sendMessage", { chat_id: chatId, text, parse_mode: "HTML", disable_web_page_preview: true, ...extra });
}

function mainButtons(env, origin) {
  return {
    inline_keyboard: [
      [{ text: "Cinedor অ্যাপ খুলুন", url: openUrl(origin, "cinedor://open?page=home") }],
      [{ text: "অ্যাপ ডাউনলোড", url: env.APP_DOWNLOAD }, { text: "ওয়েবসাইট", url: env.WEBSITE }],
    ],
  };
}

async function sendPoster(env, origin, chatId, m, replyTo, question = "") {
  const info = await withTimeout(titleInfo(env, m), 12000);
  const lines = [];
  for (const a of info ? answerLines(question, info) : []) lines.push("<b>" + esc(a) + "</b>");
  if (lines.length) lines.push("");
  lines.push(`<b>${esc(displayTitle(m.title))}</b>${m.year ? " (" + esc(m.year) + ")" : ""} · ${(info?.series ?? m.type === "series") ? "সিরিজ" : "মুভি"}`);
  if (info) {
    if (info.langs.length) lines.push("ভাষা: " + esc(info.langs.map(langName).join(", ")));
    if (info.heights.length) lines.push("Quality: " + info.heights.map((h) => qName(h) + (info.sizes[h] ? " (" + esc(info.sizes[h]) + ")" : "")).join(", "));
    else if (info.hd) lines.push("Quality: HD");
    const e = info.episodes.find((x) => x.lang === "Original") || info.episodes[0];
    if (e && info.series) {
      const ss = Object.entries(e.seasons).sort((a, b) => a[0] - b[0]);
      lines.push("পর্ব: " + ss.map(([s, n]) => `Season ${bn(s)} · ${bn(n)}টা`).join(", ") + (info.episodes.length > 1 ? ` (${esc(langName(e.lang))})` : ""));
    }
  } else if (m.langs?.length) lines.push("ভাষা: " + esc(m.langs.join(", ")));
  if (info?.subs?.length) {
    const first = info.subs.filter((x) => x === "বাংলা" || x === "English");
    const rest = info.subs.filter((x) => x !== "বাংলা" && x !== "English");
    lines.push("সাবটাইটেল: " + esc([...first, ...rest.slice(0, 4)].join(", ")) + (rest.length > 4 ? ` আরো ${bn(rest.length - 4)}টা ভাষা` : ""));
  } else lines.push("সাবটাইটেল: অ্যাপের প্লেয়ারে Subtitles, ইংরেজি থেকে বাংলায় AI Translate।");
  if (info?.servers?.length) lines.push("Server: " + esc(info.servers.join(", ")));
  lines.push("");
  lines.push(`বাটনে চাপ দিলে Cinedor অ্যাপে এই ${(info?.series ?? m.type === "series") ? "সিরিজের" : "মুভির"} পেজ খুলবে, সেখানে Play চাপুন।`);
  const keyboard = { inline_keyboard: [[{ text: "Cinedor অ্যাপে দেখুন", url: openUrl(origin, appLink(m)) }]] };
  if (m.poster) {
    const r = await tg(env, "sendPhoto", {
      chat_id: chatId, photo: m.poster, caption: lines.join("\n"), parse_mode: "HTML",
      reply_markup: keyboard, reply_to_message_id: replyTo, allow_sending_without_reply: true,
    });
    if (r.ok) return true;
  }
  const r = await sendText(env, chatId, lines.join("\n"), { reply_markup: keyboard, reply_to_message_id: replyTo, allow_sending_without_reply: true });
  return !!r.ok;
}

/** Not found on the bot's servers: a button that searches all five servers inside the app. */
function searchInAppButton(origin, title) {
  return { inline_keyboard: [[{ text: `অ্যাপে খুঁজুন: ${String(title).slice(0, 40)}`, url: openUrl(origin, "cinedor://search?q=" + enc(title)) }]] };
}

// ---------------------------------------------------------------- AI

function parseAiJson(text) {
  const s = String(text || "");
  const a = s.indexOf("{"), b = s.lastIndexOf("}");
  if (a < 0 || b <= a) return null;
  try { return JSON.parse(s.slice(a, b + 1)); } catch (e) { return null; }
}

const AI_MODELS = ["@cf/meta/llama-3.3-70b-instruct-fp8-fast", "@cf/meta/llama-3.1-8b-instruct-fast"];

async function askAi(env, text) {
  if (!env.AI) return null;
  for (const model of AI_MODELS) {
    try {
      const out = await env.AI.run(model, {
        messages: [{ role: "system", content: AI_SYSTEM }, { role: "user", content: String(text).slice(0, 2500) }],
        max_tokens: 600,
        temperature: 0.2,
      });
      const raw = typeof out === "string" ? out : (out && (out.response ?? out.result?.response)) || "";
      const j = (typeof raw === "object" && raw) ? raw : parseAiJson(raw);
      if (j && (j.reply || j.titles)) {
        return {
          reply: String(j.reply || "").slice(0, 900),
          titles: (Array.isArray(j.titles) ? j.titles : []).map(String).filter(Boolean).slice(0, 5),
        };
      }
      if (typeof raw === "string" && raw.trim()) return { reply: raw.trim().slice(0, 900), titles: [] };
    } catch (e) { /* next model */ }
  }
  return null;
}

/** Without the AI: simple answers to common app questions (null = not an app question). */
function faq(text, env) {
  const t = String(text).toLowerCase();
  const has = (...w) => w.some((x) => t.includes(x));
  if (has("download", "ডাউনলোড", "namabo", "namano", "install", "apk", "app link", "এপ", "অ্যাপ লিংক"))
    return `ফোনের অ্যাপ: ${env.APP_DOWNLOAD}\nTV অ্যাপ: ${env.TV_DOWNLOAD}\nওয়েবসাইট: ${env.WEBSITE}\n\nভিডিও নামাতে: মুভি খুলে Download চাপুন, পরে Me › Downloads থেকে ইন্টারনেট ছাড়াই দেখুন।`;
  if (has("cast", "tv te", "tv তে", "টিভি", "কাস্ট"))
    return "TV তে দেখতে: Android TV তে Cinedor TV অ্যাপ নামান, ফোন আর TV একই WiFi তে রাখুন, তারপর প্লেয়ারে Cast চাপুন।\nTV অ্যাপ: " + env.TV_DOWNLOAD;
  if (has("play hoy na", "play hocche na", "চলে না", "চলছে না", "load", "লোড", "buffer", "not playing"))
    return "ভিডিও না চললে প্লেয়ারের Quality/Server মেনু থেকে অন্য Server বেছে নিন। তাতেও না হলে ওয়েবসাইট থেকে অ্যাপের নতুন ভার্সন নামিয়ে নিন: " + env.WEBSITE;
  if (has("subtitle", "সাবটাইটেল"))
    return "প্লেয়ারে Subtitles চাপুন। ইংরেজি সাবটাইটেলকে AI Translate দিয়ে বাংলা করা যায়।";
  if (has("premium", "প্রিমিয়াম", "ad ", "ads", "বিজ্ঞাপন"))
    return "Premium নিলে অ্যাপে কোনো বিজ্ঞাপন থাকে না। অ্যাপের Me › Premium দেখুন।";
  if (has("live tv", "লাইভ", "khela", "খেলা", "sports"))
    return "অ্যাপের Live TV ট্যাবে বাংলাদেশি ও অন্যান্য চ্যানেল আর খেলা দেখা যায়।";
  if (has("server", "সার্ভার"))
    return "অ্যাপে এখন Cinedor 1, Cinedor 2 আর Cinedor 4 চালু আছে। All Servers বেছে রাখলে সব Server-এর ভিডিও একসাথে আসে।";
  return null;
}

// ---------------------------------------------------------------- message handling

let cachedUsername = "";
/** The bot's @name (for group mentions): BOT_USERNAME, else asked from Telegram once. */
async function botUsername(env) {
  if (env.BOT_USERNAME) return String(env.BOT_USERNAME).replace(/^@/, "");
  if (!cachedUsername) cachedUsername = (await tg(env, "getMe", {})).result?.username || "";
  return cachedUsername;
}

const HELLO = (name) => `আসসালামু আলাইকুম${name ? " " + esc(name) : ""}! আমি <b>Cinedor Bot</b>।

যা করতে পারি:
- যেকোনো মুভি বা সিরিজের নাম লিখুন, পোস্টার পাঠাবো। পোস্টারের বাটনে চাপ দিলে Cinedor অ্যাপে খুলবে।
- গল্প বললেও খুঁজে দিবো: "একটা মুভি যেখানে ছেলেটা টাইম ট্রাভেল করে..."
- "একটা ভালো হরর মুভি বলো" লিখলে সাজেশন দিবো।
- অ্যাপের যেকোনো প্রশ্ন: ডাউনলোড, TV তে দেখা, সাবটাইটেল, Server...
- মুভির পোস্টারের ছবি পাঠালে সেই মুভি খুঁজে দিবো।
- অ্যাপ, TV অ্যাপ বা ওয়েবসাইটে সমস্যা হলে স্ক্রিনশট পাঠান, কী হয়েছে আর কী করতে হবে বলে দিবো।

উদাহরণ: <code>Toofan</code>, <code>KGF 2 বাংলা</code>, <code>ekta bhalo korean drama bolo</code>`;

async function handleMessage(env, origin, msg) {
  const chatId = msg.chat?.id;
  const text = String(msg.text || msg.caption || "").trim();
  const hasPicture = (Array.isArray(msg.photo) && msg.photo.length > 0) || /^image\//.test(msg.document?.mime_type || "");
  if (!chatId || (!text && !hasPicture)) return;
  const isPrivate = msg.chat.type === "private";

  // Groups: only commands, @mentions of the bot, or replies to the bot.
  let body = text;
  if (!isPrivate) {
    const me = (await botUsername(env)).toLowerCase();
    const mentioned = me && text.toLowerCase().includes("@" + me);
    const replied = msg.reply_to_message?.from?.is_bot && (!me || (msg.reply_to_message.from.username || "").toLowerCase() === me);
    if (!text.startsWith("/") && !mentioned && !replied) return;
    if (hasPicture && !text && !replied) return;
    if (me) body = text.replace(new RegExp("@" + me, "ig"), "").trim();
  }

  const cmd = body.startsWith("/") ? body.split(/\s+/)[0].split("@")[0].toLowerCase() : "";
  const arg = cmd ? body.slice(body.indexOf(cmd) + cmd.length).replace(/^@\S+/, "").trim() : body;

  if (cmd === "/start" || cmd === "/help") {
    await sendText(env, chatId, HELLO(msg.from?.first_name), { reply_markup: mainButtons(env, origin) });
    return;
  }
  if (cmd === "/app" || cmd === "/download") {
    await sendText(env, chatId, faq("download", env), { reply_markup: mainButtons(env, origin) });
    return;
  }
  if (cmd && cmd !== "/find" && cmd !== "/movie") {
    await sendText(env, chatId, "এই কমান্ড চিনি না। মুভির নাম লিখুন, অথবা /help দেখুন।");
    return;
  }
  if (hasPicture && !cmd) {
    await handlePicture(env, origin, msg, arg);
    return;
  }
  const query = arg;
  if (!query) {
    await sendText(env, chatId, "কোন মুভি বা সিরিজ খুঁজবো? নাম লিখুন। যেমন: <code>/find Toofan</code>");
    return;
  }
  if (ADULT.test(query)) {
    await sendText(env, chatId, "দুঃখিত, এই ধরনের কনটেন্টে সাহায্য করতে পারি না।");
    return;
  }

  tg(env, "sendChatAction", { chat_id: chatId, action: "typing" });

  // The AI understands the message (question, request, story); without it the text is searched as a title.
  const ai = cmd ? null : await withTimeout(askAi(env, query), 20000);
  let titles = ai?.titles || [];
  let reply = ai?.reply || "";
  if (!ai) {
    const answer = faq(query, env);
    // "RRR er subtitle ase?" is about a title, "subtitle kivabe dibo?" is about the app.
    const name = cleanQuery(query.replace(APP_WORDS, " "));
    const hit = name.length >= 2 ? pickBest(name, await searchCatalog(env, name)) : null;
    if (answer && !hit) { await sendText(env, chatId, esc(answer)); return; }
    titles = [hit ? name : (cleanQuery(query) || query)];
  } else if (!titles.length && /^[\p{L}\p{N} .:'&!-]{2,60}$/u.test(query) && query.split(/\s+/).length <= 6) {
    // A short plain name the AI only chatted about: look it up anyway.
    const name = cleanQuery(query) || query;
    const direct = pickBest(name, await searchCatalog(env, name));
    if (direct) titles = [name];
  }

  if (reply) await sendText(env, chatId, esc(reply), { reply_to_message_id: msg.message_id, allow_sending_without_reply: true });
  if (!titles.length) {
    if (!reply) await sendText(env, chatId, "বুঝতে পারিনি। মুভি বা সিরিজের নাম লিখুন, অথবা /help দেখুন।");
    return;
  }

  await sendTitles(env, origin, chatId, msg, titles, query);
}

/** Looks the wanted titles up on the servers and sends a poster for each one found (at most 3). */
async function sendTitles(env, origin, chatId, msg, titles, query) {
  tg(env, "sendChatAction", { chat_id: chatId, action: "upload_photo" });
  const found = await Promise.all(titles.slice(0, 4).map(async (w) => {
    const name = String(w).replace(/\((19|20)\d{2}\)/, "").trim();
    let items = await searchCatalog(env, name);
    if (!items.length && name.includes(":")) items = await searchCatalog(env, name.split(":")[0]);
    return { wanted: w, best: pickBest(w, items, askedLanguage(query)) };
  }));

  const seen = new Set();
  let sent = 0;
  for (const f of found) {
    if (!f.best) continue;
    const key = baseName(f.best.title);
    if (seen.has(key)) continue;
    seen.add(key);
    if (await sendPoster(env, origin, chatId, f.best, msg.message_id, query)) sent++;
    if (sent >= 3) break;
  }
  const missing = found.filter((f) => !f.best).map((f) => f.wanted);
  if (missing.length) {
    const first = String(missing[0]).replace(/\((19|20)\d{2}\)/, "").trim();
    await sendText(
      env, chatId,
      sent ? `"${esc(first)}" এখানে পাইনি। অ্যাপে সব Server এ খুঁজে দেখুন:` : `"${esc(first)}" এখানে পাইনি। অ্যাপে সব Server এ খুঁজে দেখুন, সেখানে আরো অনেক মুভি আছে:`,
      { reply_markup: searchInAppButton(origin, first) }
    );
  }
}

/** A picture: a poster is looked up like a typed title; a screenshot gets an answer about what is wrong. */
async function handlePicture(env, origin, msg, caption) {
  const chatId = msg.chat.id;
  const replyTo = { reply_to_message_id: msg.message_id, allow_sending_without_reply: true };
  tg(env, "sendChatAction", { chat_id: chatId, action: "typing" });
  const bytes = await photoBytes(env, msg).catch(() => null);
  const seen = bytes ? await withTimeout(seePicture(env, bytes, caption), 30000) : null;
  if (!seen) {
    await sendText(env, chatId, "ছবিটা এখন পড়তে পারছি না। মুভির নাম বা সমস্যাটা লিখে পাঠান।", replyTo);
    return;
  }
  if (seen.kind === "poster" || (seen.kind !== "screenshot" && seen.title)) {
    if (!seen.title) {
      await sendText(env, chatId, "পোস্টারে নাম পড়তে পারছি না। মুভি বা সিরিজের নামটা লিখে দিন।", replyTo);
      return;
    }
    if (ADULT.test(seen.title)) {
      await sendText(env, chatId, "দুঃখিত, এই ধরনের কনটেন্টে সাহায্য করতে পারি না।", replyTo);
      return;
    }
    const wanted = seen.year ? `${seen.title} (${seen.year})` : seen.title;
    await sendText(env, chatId, `পোস্টারে লেখা: <b>${esc(seen.title)}</b>${seen.year ? " (" + esc(seen.year) + ")" : ""}। খুঁজে দেখছি...`, replyTo);
    await sendTitles(env, origin, chatId, msg, [wanted], caption || seen.title);
    return;
  }
  if (seen.kind === "screenshot") {
    const answer = await withTimeout(explainScreenshot(env, seen, caption), 25000);
    await sendText(env, chatId, esc(answer || "স্ক্রিনশট থেকে সমস্যাটা ঠিক বুঝতে পারছি না। কোথায় কী চাপলে কী হচ্ছে, একটু লিখে পাঠান।"), replyTo);
    return;
  }
  await sendText(env, chatId, "এটা মুভির পোস্টার বা Cinedor-এর স্ক্রিনশট মনে হচ্ছে না। মুভির পোস্টার বা অ্যাপের সমস্যার স্ক্রিনশট পাঠান, অথবা লিখে জানান।", replyTo);
}

// ---------------------------------------------------------------- worker entry

export default {
  async fetch(request, rawEnv, ctx) {
    const env = { ...DEFAULTS, ...rawEnv };
    const url = new URL(request.url);
    const origin = url.origin;

    if (url.pathname === "/health") return Response.json({ ok: true });
    if (url.pathname === "/open") return openPage(env, url);

    if (url.pathname === "/setup") {
      if (!env.TELEGRAM_TOKEN || !env.WEBHOOK_SECRET) return Response.json({ ok: false, error: "TELEGRAM_TOKEN and WEBHOOK_SECRET must be set first" }, { status: 400 });
      if (url.searchParams.get("key") !== env.WEBHOOK_SECRET) return Response.json({ ok: false, error: "wrong key" }, { status: 403 });
      const hook = await tg(env, "setWebhook", {
        url: origin + "/tg",
        secret_token: env.WEBHOOK_SECRET,
        allowed_updates: ["message"],
        drop_pending_updates: true,
      });
      const cmds = await tg(env, "setMyCommands", {
        commands: [
          { command: "start", description: "শুরু করুন" },
          { command: "find", description: "মুভি বা সিরিজ খুঁজুন" },
          { command: "app", description: "অ্যাপ ডাউনলোড" },
          { command: "help", description: "কী কী করতে পারি" },
        ],
      });
      const me = await tg(env, "getMe", {});
      return Response.json({ ok: !!hook.ok, webhook: hook, commands: cmds.ok, bot: me.result?.username || null });
    }

    if (url.pathname === "/tg" && request.method === "POST") {
      if (!env.WEBHOOK_SECRET || request.headers.get("X-Telegram-Bot-Api-Secret-Token") !== env.WEBHOOK_SECRET) {
        return new Response("forbidden", { status: 403 });
      }
      const update = await request.json().catch(() => null);
      const msg = update?.message;
      // Answer Telegram at once; the reply is worked out in the background.
      if (msg) ctx.waitUntil(handleMessage(env, origin, msg).catch(() => {}));
      return new Response("ok");
    }

    return new Response("Cinedor Bot", { status: 200 });
  },
};
