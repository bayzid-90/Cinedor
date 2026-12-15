// Cinedor website: pages and navigation (hash routes, so any static host works).
import {
  cfg, loadConfig, sectionOn, store, enc, merge, s2Home, s2List, s2Search, s2Detail, s2Qualities,
  s4List, s4Detail, findOnS2, searchAll, channels, cleanName, yearOf, langOf, isDub, storyEdit,
} from "./api.js";
import { play, qNum, closePlayer } from "./player.js";

const view = document.getElementById("view");
const PHONE_APK = "https://github.com/bayzid-90/Cinedor/releases/latest/download/Cinedor.apk";
const TV_APK = "https://github.com/bayzid-90/Cinedor/releases/download/tv-latest/CinedorTV.apk";
const PKG = "com.aistudio.cinepulse.kxmrvq";

// ---------- helpers ----------
const esc = (s) => String(s == null ? "" : s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const icon = {
  play: '<svg viewBox="0 0 24 24"><path d="M7 4.5v15l12-7.5z" fill="currentColor"/></svg>',
  down: '<svg viewBox="0 0 24 24"><path d="M12 3v12m0 0-4-4m4 4 4-4M5 20h14"/></svg>',
  plus: '<svg viewBox="0 0 24 24"><path d="M12 5v14M5 12h14"/></svg>',
  check: '<svg viewBox="0 0 24 24"><path d="m5 12 5 5 9-10"/></svg>',
  share: '<svg viewBox="0 0 24 24"><circle cx="18" cy="5" r="3"/><circle cx="6" cy="12" r="3"/><circle cx="18" cy="19" r="3"/><path d="m8.6 13.5 6.8 4M15.4 6.5l-6.8 4"/></svg>',
  phone: '<svg viewBox="0 0 24 24"><rect x="7" y="2" width="10" height="20" rx="2"/><path d="M11 18h2"/></svg>',
  tv: '<svg viewBox="0 0 24 24"><rect x="3" y="6" width="18" height="12" rx="2"/><path d="m8 2 4 4 4-4"/></svg>',
  right: '<svg viewBox="0 0 24 24"><path d="m9 6 6 6-6 6"/></svg>',
  star: '<svg viewBox="0 0 24 24"><path d="m12 3 2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1-4.4-4.3 6.1-.9z"/></svg>',
  globe: '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3c3 3.2 3 14.8 0 18M12 3c-3 3.2-3 14.8 0 18"/></svg>',
  bolt: '<svg viewBox="0 0 24 24"><path d="M13 2 4 14h7l-1 8 9-12h-7z"/></svg>',
  list: '<svg viewBox="0 0 24 24"><path d="M6 3h12v18l-6-4-6 4z"/></svg>',
};
let toastTimer = 0;
function toast(t) {
  const el = document.getElementById("toast");
  el.textContent = t;
  el.classList.add("on");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.remove("on"), 2200);
}

// Items shown on screen are kept so the title page opens instantly with the same name and poster.
const known = new Map();
const itemKey = (it) => it.src + ":" + it.path;
const titleHref = (it) => "#/t/" + it.src + "/" + enc(it.path);
function remember(list) { for (const it of list) known.set(itemKey(it), it); return list; }

const LANG_BN = { Bangla: "বাংলা", Hindi: "হিন্দি", Tamil: "তামিল", Telugu: "তেলুগু", English: "ইংরেজি", Korean: "কোরিয়ান" };
const langBn = (l) => LANG_BN[l] || l || "";
const kindLabel = { series: "সিরিজ", anime: "অ্যানিমে", movie: "" };
function card(it, extra = "") {
  const badge = it.dub ? '<span class="badge dub">' + esc(it.lang ? langBn(it.lang) + " ডাব" : "ডাবড") + "</span>"
    : it.lang && it.lang !== "English" ? '<span class="badge">' + esc(langBn(it.lang)) + "</span>" : "";
  const kind = kindLabel[it.kind] ? '<span class="kind">' + kindLabel[it.kind] + "</span>" : "";
  const pic = it.poster
    ? '<img src="' + esc(it.poster) + '" alt="" loading="lazy" decoding="async" referrerpolicy="no-referrer" onerror="this.remove()">'
    : "";
  return '<a class="card" href="' + titleHref(it) + '" aria-label="' + esc(it.name) + '">' +
    '<div class="pic"><div class="ph">' + esc(it.name) + "</div>" + pic + badge + kind + extra + "</div>" +
    '<p class="name">' + esc(it.name) + "</p>" +
    '<p class="sub">' + esc([it.year, it.caption].filter(Boolean).join(" · ") || " ") + "</p></a>";
}
const skeletons = (n) => Array.from({ length: n }, () => '<div class="skel"></div>').join("");

function setNav(name) {
  document.querySelectorAll("[data-nav]").forEach((a) => a.classList.toggle("on", a.dataset.nav === name));
}

// ---------- categories ----------
const isBangla = (it) => it.lang === "Bangla";
const CATS = {
  new: { title: "নতুন আপলোড", sub: "সবচেয়ে নতুন মুভি ও সিরিজ", s2: () => true, s4: "/home" },
  movies: { title: "মুভি", sub: "সব নতুন-পুরনো মুভি", s2: (it) => it.kind === "movie", s4: "/movies" },
  series: { title: "সিরিজ", sub: "ওয়েব সিরিজ ও টিভি শো", s2: (it) => it.kind === "series", s4: "/series" },
  anime: { title: "অ্যানিমে", sub: "জনপ্রিয় অ্যানিমে", s2: (it) => it.kind === "anime", s4: "/anime" },
  bangla: { title: "বাংলা ও ডাবড", sub: "বাংলা মুভি আর বাংলায় ডাব করা সব কিছু", s2: isBangla, s4: "/language/bengali" },
  korean: { title: "কোরিয়ান", sub: "কোরিয়ান মুভি ও ড্রামা", s2: (it) => it.lang === "Korean", s4: "/category/korean" },
  hindi: { title: "হিন্দি", sub: "বলিউড ও হিন্দি ডাবড", s2: (it) => it.lang === "Hindi", s4: "/category/bollywood" },
  south: { title: "সাউথ ইন্ডিয়ান", sub: "তামিল, তেলুগু, মালায়ালম", s2: (it) => it.lang === "Tamil" || it.lang === "Telugu", s4: "/category/south-indian" },
  hollywood: { title: "হলিউড", sub: "ইংরেজি মুভি ও সিরিজ", s2: (it) => it.lang === "English", s4: "/category/hollywood" },
};

// One page of a category from both servers, one poster per title.
async function catPage(key, page) {
  const c = CATS[key];
  const [a, b] = await Promise.all([s2List(page), s4List(c.s4, page)]);
  const s2 = a.items.filter(c.s2);
  return { items: remember(merge(s2, b.items)), more: a.more || b.more };
}

// ---------- home ----------
async function home() {
  setNav("home");
  const notice = cfg.raw.announcement;
  view.innerHTML =
    '<section class="hero" id="hero"><div class="skel" style="height:100%;aspect-ratio:auto;border-radius:0"></div></section>' +
    '<div class="pills">' +
    '<a class="pill on" href="#/">আপনার জন্য</a><a class="pill" href="#/movies">মুভি</a><a class="pill" href="#/series">সিরিজ</a>' +
    '<a class="pill" href="#/anime">অ্যানিমে</a><a class="pill" href="#/bangla">বাংলা</a><a class="pill" href="#/c/korean">কোরিয়ান</a>' +
    '<a class="pill" href="#/c/hindi">হিন্দি</a><a class="pill" href="#/c/south">সাউথ</a><a class="pill" href="#/tv">লাইভ টিভি</a></div>' +
    '<div id="rows"></div>';
  const rows = document.getElementById("rows");
  const plan = [];
  const cont = store.get("cd_cont", []);
  if (sectionOn("continueWatching") && cont.length) plan.push({ id: "cont", title: "দেখা চালিয়ে যান", items: Promise.resolve(cont), more: "#/list" });
  const pinned = (cfg.raw.pinned || []).filter((p) => p && p.title);
  if (pinned.length) plan.push({ id: "pin", title: "Cinedor বাছাই", items: pinnedItems(pinned) });
  const s2h = s2Home();
  plan.push({ id: "new", title: "নতুন আপলোড", items: Promise.all([s2h, s4List("/home", 1)]).then(([a, b]) => merge(a, b.items)), more: "#/c/new" });
  if (sectionOn("banglaLatest")) plan.push({ id: "bangla", title: "নতুন বাংলা ও ডাবড", items: Promise.all([s2h, s2List(1), s2List(2), s4List("/language/bengali", 1)]).then(([h, a, b, c]) => merge(h.filter(isBangla), a.items.filter(isBangla), b.items.filter(isBangla), c.items)), more: "#/bangla" });
  for (const k of ["series", "anime", "korean", "hindi", "south", "hollywood"]) {
    plan.push({ id: k, title: CATS[k].title, items: catPage(k, 1).then((r) => r.items), more: k === "series" || k === "anime" ? "#/" + k : "#/c/" + k });
  }
  rows.innerHTML = plan.map((r) =>
    '<section class="row" id="row-' + r.id + '"><div class="row-head"><h3>' + esc(r.title) + "</h3>" +
    (r.more ? '<a href="' + r.more + '">সব দেখুন' + icon.right + "</a>" : "") +
    '</div><div class="strip">' + skeletons(8) + "</div></section>").join("");
  for (const r of plan) {
    r.items.then((items) => {
      const sec = document.getElementById("row-" + r.id);
      if (!sec) return;
      remember(items);
      if (!items.length) { sec.remove(); return; }
      sec.querySelector(".strip").innerHTML = items.slice(0, 24).map((it) =>
        card(it, r.id === "cont" && it.pct ? '<span class="bar"><i style="width:' + Math.round(it.pct * 100) + '%"></i></span>' : "")).join("");
    });
  }
  // Hero: the newest titles with a poster.
  s2h.then((items) => hero(items.filter((x) => x.poster).slice(0, 7)));
  if (notice && notice.enabled && notice.message && store.get("cd_seen_notice", "") !== notice.id) showNotice(notice);
}

async function pinnedItems(pins) {
  const found = await Promise.all(pins.slice(0, 12).map(async (p) => {
    const hits = await searchAll(cleanName(p.title));
    const hit = hits[0];
    if (!hit) return null;
    return { ...hit, poster: p.poster || hit.poster, caption: p.caption || "" };
  }));
  return found.filter(Boolean);
}

function showNotice(n) {
  const el = document.getElementById("notice");
  el.innerHTML = "<b>" + esc(n.title || "") + "</b>" + esc(n.message) +
    ' <button class="btn" style="height:34px;margin-top:8px" type="button">' + esc(n.buttonText || "ঠিক আছে") + "</button>";
  el.hidden = false;
  el.querySelector("button").onclick = () => { el.hidden = true; store.set("cd_seen_notice", n.id || "x"); };
}

let heroTimer = 0;
function hero(list) {
  const el = document.getElementById("hero");
  if (!el) return;
  if (!list.length) { el.remove(); return; }
  remember(list);
  el.innerHTML = list.map((it, i) =>
    '<div class="slide' + (i ? "" : " on") + '"><div class="bg" style="background-image:url(\'' + esc(it.poster) + '\')"></div><div class="shade"></div>' +
    '<img class="poster" src="' + esc(it.poster) + '" alt="" referrerpolicy="no-referrer" onerror="this.remove()">' +
    '<div class="copy"><span class="tag">' + icon.star + " " + (i === 0 ? "আজকের সেরা" : "নতুন এসেছে") + "</span>" +
    "<h2>" + esc(it.name) + "</h2><p>" + esc([it.year, it.dub ? (langBn(it.lang) + " ডাবড").trim() : langBn(it.lang), kindLabel[it.kind]].filter(Boolean).join(" · ")) + "</p>" +
    '<div class="actions"><a class="btn red" href="' + titleHref(it) + '">' + icon.play + ' এখনই দেখুন</a>' +
    '<button class="btn glass" type="button" data-add="' + i + '">' + icon.plus + " আমার লিস্ট</button></div></div></div>").join("") +
    '<div class="dots">' + list.map((_, i) => '<button type="button" aria-label="স্লাইড ' + (i + 1) + '"' + (i ? "" : ' class="on"') + "></button>").join("") + "</div>" +
    '<button class="hero-arrow prev" type="button" aria-label="আগের">' + '<svg viewBox="0 0 24 24"><path d="m15 6-6 6 6 6"/></svg></button>' +
    '<button class="hero-arrow next" type="button" aria-label="পরের">' + icon.right + "</button>";
  let at = 0;
  const go = (n) => {
    const s = el.querySelectorAll(".slide"), d = el.querySelectorAll(".dots button");
    s[at].classList.remove("on"); d[at].classList.remove("on");
    at = (n + list.length) % list.length;
    s[at].classList.add("on"); d[at].classList.add("on");
  };
  el.querySelectorAll(".dots button").forEach((b, i) => (b.onclick = () => { go(i); restart(); }));
  el.querySelector(".hero-arrow.prev").onclick = () => { go(at - 1); restart(); };
  el.querySelector(".hero-arrow.next").onclick = () => { go(at + 1); restart(); };
  // Swipe left / right on phones.
  let x0 = null;
  el.addEventListener("touchstart", (e) => { x0 = e.touches[0].clientX; }, { passive: true });
  el.addEventListener("touchend", (e) => {
    if (x0 == null) return;
    const dx = e.changedTouches[0].clientX - x0;
    x0 = null;
    if (Math.abs(dx) > 40) { go(at + (dx < 0 ? 1 : -1)); restart(); }
  }, { passive: true });
  el.querySelectorAll("[data-add]").forEach((b) => (b.onclick = () => toggleList(list[Number(b.dataset.add)])));
  const restart = () => { clearInterval(heroTimer); heroTimer = setInterval(() => document.getElementById("hero") ? go(at + 1) : clearInterval(heroTimer), 6000); };
  restart();
}

// ---------- browse (infinite grid) ----------
function browse(key, nav) {
  const c = CATS[key];
  if (!c) return notFound();
  setNav(nav || key);
  view.innerHTML = '<div class="page-head"><h1>' + esc(c.title) + "</h1><p>" + esc(c.sub) + '</p></div><div class="pills" id="catPills"></div>' +
    '<div class="grid" id="grid">' + skeletons(18) + '</div><div class="more" id="more"><div class="spin"></div></div>';
  document.getElementById("catPills").innerHTML = Object.entries(CATS).map(([k, v]) =>
    '<a class="pill' + (k === key ? " on" : "") + '" href="' + (["movies", "series", "anime", "bangla"].includes(k) ? "#/" + k : "#/c/" + k) + '">' + esc(v.title) + "</a>").join("");
  const grid = document.getElementById("grid");
  const more = document.getElementById("more");
  const seen = new Set();
  let page = 0, busy = false, done = false, first = true, empty = 0;
  const token = route.token;
  async function next() {
    if (busy || done) return;
    busy = true;
    page += 1;
    const r = await catPage(key, page);
    if (token !== route.token) return;
    if (first) { grid.innerHTML = ""; first = false; }
    const fresh = r.items.filter((it) => { const k = it.name.toLowerCase() + it.year; if (seen.has(k)) return false; seen.add(k); return true; });
    grid.insertAdjacentHTML("beforeend", fresh.map((it) => card(it)).join(""));
    empty = fresh.length ? 0 : empty + 1;
    if (!r.more || empty > 3 || page > 60) { done = true; more.innerHTML = grid.children.length ? "" : '<div class="empty"><b>কিছু পাওয়া যায়নি</b>একটু পরে আবার দেখুন।</div>'; }
    busy = false;
    // Keep filling while the page is still short.
    if (!done && more.getBoundingClientRect().top < innerHeight + 600) next();
  }
  const io = new IntersectionObserver((e) => { if (e[0].isIntersecting) next(); }, { rootMargin: "800px" });
  io.observe(more);
  route.cleanup = () => io.disconnect();
  next();
}

// ---------- search ----------
function search(q) {
  setNav("search");
  view.innerHTML = '<div class="page-head"><h1>খুঁজুন</h1></div>' +
    '<form class="find" id="bigFind" style="display:flex;width:100%;height:50px;margin:12px 0 6px"><svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>' +
    '<input id="bigInput" type="search" placeholder="মুভি, সিরিজ, অ্যানিমের নাম লিখুন" value="' + esc(q) + '" aria-label="খুঁজুন"></form>' +
    '<div id="results"></div>';
  const input = document.getElementById("bigInput");
  document.getElementById("bigFind").onsubmit = (e) => { e.preventDefault(); location.hash = "#/search?q=" + enc(input.value.trim()); };
  let t = 0;
  input.oninput = () => { clearTimeout(t); t = setTimeout(() => history.replaceState(null, "", "#/search?q=" + enc(input.value.trim())) || run(input.value.trim()), 450); };
  const results = document.getElementById("results");
  const run = async (text) => {
    if (text.length < 2) {
      const recent = store.get("cd_recent", []);
      results.innerHTML = recent.length ? '<div class="row"><div class="row-head"><h3>আগে খুঁজেছেন</h3></div><div class="chips">' +
        recent.map((r) => '<a class="chip" href="#/search?q=' + enc(r) + '">' + esc(r) + "</a>").join("") + "</div></div>" :
        '<div class="empty"><b>কী দেখতে চান?</b>নামের একটা অংশ লিখলেও চলবে।</div>';
      return;
    }
    results.innerHTML = '<div class="grid" style="margin-top:16px">' + skeletons(12) + "</div>";
    const token = route.token;
    const items = remember(await searchAll(text));
    if (token !== route.token) return;
    store.set("cd_recent", [text].concat(store.get("cd_recent", []).filter((r) => r !== text)).slice(0, 10));
    results.innerHTML = items.length
      ? '<p class="note" style="margin:14px 0">' + items.length + ' টি ফলাফল</p><div class="grid">' + items.map((it) => card(it)).join("") + "</div>"
      : '<div class="empty"><b>"' + esc(text) + '" পাওয়া যায়নি</b>বানান একটু বদলে দেখুন, বা ইংরেজিতে লিখুন।</div>';
  };
  run(q);
  if (!q) input.focus();
}

// ---------- my list ----------
function myList() { return store.get("cd_list", []); }
function inList(it) { return myList().some((x) => itemKey(x) === itemKey(it)); }
function slim(it) { return { src: it.src, id: it.id, path: it.path, title: it.title, name: it.name, year: it.year, poster: it.poster, kind: it.kind, lang: it.lang, dub: it.dub }; }
function toggleList(it) {
  const had = inList(it);
  const list = myList().filter((x) => itemKey(x) !== itemKey(it));
  if (!had) list.unshift(slim(it));
  store.set("cd_list", list.slice(0, 300));
  toast(had ? "লিস্ট থেকে সরানো হয়েছে" : "আমার লিস্টে যোগ হয়েছে");
  return !had;
}
function listPage() {
  setNav("list");
  const list = remember(myList());
  const cont = remember(store.get("cd_cont", []));
  view.innerHTML = '<div class="page-head"><h1>আমার লিস্ট</h1><p>এই ব্রাউজারে সেভ থাকে।</p></div>' +
    (cont.length ? '<section class="row"><div class="row-head"><h3>দেখা চালিয়ে যান</h3></div><div class="strip">' +
      cont.map((it) => card(it, it.pct ? '<span class="bar"><i style="width:' + Math.round(it.pct * 100) + '%"></i></span>' : "")).join("") + "</div></section>" : "") +
    '<section class="row"><div class="row-head"><h3>সেভ করা</h3></div>' +
    (list.length ? '<div class="grid">' + list.map((it) => card(it)).join("") + "</div>"
      : '<div class="empty"><b>লিস্ট খালি</b>কোনো টাইটেলের পাতায় "আমার লিস্ট" চাপলে এখানে আসবে।</div>') + "</section>";
}

// ---------- title page ----------
function appLink(it) {
  const q = "id=" + enc(it.src === "s4" ? "s3:" + it.path : it.path) + "&t=" + enc(it.title || it.name) + "&p=" + enc(it.poster || "") +
    "&type=" + (it.kind === "movie" ? "movie" : it.kind === "anime" ? "anime" : "tv") + "&src=" + (it.src === "s4" ? "movienest" : "movielinkbd") + "&path=" + enc(it.path);
  return "intent://item?" + q + "#Intent;scheme=cinedor;package=" + PKG + ";S.browser_fallback_url=" + enc(location.origin + "/#/app") + ";end";
}

async function titlePage(src, path) {
  setNav("");
  const base = known.get(src + ":" + path) || store.get("cd_list", []).concat(store.get("cd_cont", [])).find((x) => x.src === src && x.path === path);
  view.innerHTML = '<div class="detail"><div class="detail-in"><div class="skel"></div><div><div class="spin" style="margin:60px auto"></div></div></div></div>';
  const token = route.token;
  let it = base, d = null, playable = null;
  if (src === "s2") {
    d = await s2Detail(path);
    if (d) it = it || { src, id: path, path, title: d.title, name: cleanName(d.title), year: yearOf(d.title), poster: d.poster, kind: path.startsWith("/series/") ? "series" : "movie", lang: langOf(d.title), dub: isDub(d.title) };
    playable = d && { path, detail: d };
  } else {
    d = await s4Detail(path);
    const x = d && d.item;
    if (x) it = it || { src, id: x.id, path, title: x.title, name: cleanName(d.title || x.title), year: x.year, poster: x.poster, kind: x.type === "series" ? "series" : "movie", lang: langOf(x.title), dub: isDub(x.title) };
    if (it) {
      const twin = await findOnS2(it);
      if (twin) { const td = await s2Detail(twin.path); if (td) playable = { path: twin.path, detail: td }; }
    }
  }
  if (token !== route.token) return;
  if (!it) { view.innerHTML = '<div class="empty"><b>এই টাইটেলটি পাওয়া যায়নি</b>হয়তো সরিয়ে ফেলা হয়েছে। <a style="color:var(--accent)" href="#/search?q=">খুঁজে দেখুন</a></div>'; return; }
  const poster = it.poster || (d && d.poster) || "";
  // The site's own text is often only "Download … in HEVC 1080p…": that is not a story.
  const siteText = (d && d.synopsis) || "";
  const story = storyEdit(it.title) || it.story || (/^download\b/i.test(siteText) ? "" : siteText);
  const pd = playable && playable.detail;
  // Seasons and episodes (Cinedor 2 lists every episode with its own video).
  const eps = (pd && pd.episodes || []).filter((e) => e.episode > 0);
  const isSeries = eps.length > 1 || (it.kind !== "movie" && eps.length > 0);
  const seasons = [...new Set(eps.map((e) => e.season || 1))].sort((a, b) => a - b);
  const state = { se: seasons[0] || 0, ep: 0 };
  const lastKey = "cd_last:" + itemKey(it);
  const last = store.get(lastKey, null);
  if (last && seasons.includes(last.se)) state.se = last.se;
  const metas = [it.year, it.dub ? (langBn(it.lang) + " ডাবড").trim() : langBn(it.lang), isSeries ? seasons.length + " সিজন · " + eps.length + " পর্ব" : kindLabel[it.kind],
    ...((d && d.qualities) || []).slice(0, 3)].filter(Boolean);
  view.innerHTML =
    '<article class="detail"><div class="bg" style="background-image:url(\'' + esc(poster) + '\')"></div><div class="detail-in">' +
    (poster ? '<img class="poster" src="' + esc(poster) + '" alt="" referrerpolicy="no-referrer" onerror="this.classList.add(\'gone\')">' : '<div class="poster"></div>') +
    "<div><span class=\"tag\">" + esc(it.kind === "movie" ? "মুভি" : kindLabel[it.kind] || "টাইটেল") + "</span><h1>" + esc(it.name) + "</h1>" +
    '<div class="meta">' + metas.map((m) => '<span class="tag">' + esc(m) + "</span>").join("") + "</div>" +
    (story ? '<p class="story">' + esc(story) + "</p>" : "") +
    '<div class="actions">' +
    (pd ? '<button class="btn red" id="playBtn" type="button">' + icon.play + (last && isSeries ? " চালিয়ে যান S" + last.se + " E" + last.ep : " এখনই দেখুন") + "</button>" : "") +
    '<button class="btn glass" id="listBtn" type="button">' + (inList(it) ? icon.check + " লিস্টে আছে" : icon.plus + " আমার লিস্ট") + "</button>" +
    (pd ? '<a class="btn glass" href="#files" id="dlJump">' + icon.down + " ডাউনলোড</a>" : "") +
    '<button class="btn glass" id="shareBtn" type="button">' + icon.share + " শেয়ার</button>" +
    '<a class="btn glass" href="' + esc(appLink(it)) + '">' + icon.phone + " অ্যাপে খুলুন</a></div></div></div></article>" +
    (isSeries ? '<section class="box"><h3>পর্ব</h3>' + (seasons.length > 1 ? '<div class="chips" id="seasons" style="margin-bottom:12px"></div>' : "") + '<div class="chips" id="eps"></div></section>' : "") +
    (pd ? '<section class="box" id="files"><h3>ডাউনলোড</h3><div id="fileList"><p class="note">' + (isSeries ? "একটি পর্ব বাছুন, তার ফাইল এখানে দেখাবে।" : "ফাইল খোঁজা হচ্ছে…") + "</p></div></section>" :
      '<section class="box"><h3>এই টাইটেলটি ওয়েবে চলে না</h3><p class="note">এর ভিডিও অন্য সাইটের নিজের প্লেয়ারে চলে, তাই এটি Cinedor অ্যাপে দেখুন। অ্যাপে প্লেয়ার, কোয়ালিটি আর ডাউনলোড সব আছে।</p>' +
      '<div class="actions" style="margin-top:14px"><a class="btn primary" href="' + esc(appLink(it)) + '">' + icon.phone + ' অ্যাপে খুলুন</a><a class="btn" href="#/app">' + icon.down + " অ্যাপ ডাউনলোড</a></div></section>") +
    '<section class="row" id="similar"></section>';

  document.getElementById("listBtn").onclick = (e) => {
    const on = toggleList(it);
    e.currentTarget.innerHTML = on ? icon.check + " লিস্টে আছে" : icon.plus + " আমার লিস্ট";
  };
  const dlJump = document.getElementById("dlJump");
  if (dlJump) dlJump.onclick = (e) => {
    e.preventDefault();
    if (isSeries && !state.ep) { state.ep = (last && last.se === state.se ? last.ep : (epList(state.se)[0] || {}).episode) || 0; drawEps(); filesFor(state.se, state.ep); }
    document.getElementById("files").scrollIntoView({ behavior: "smooth", block: "start" });
  };
  document.getElementById("shareBtn").onclick = async () => {
    const url = location.href;
    try {
      if (navigator.share) await navigator.share({ title: it.name, url });
      else { await navigator.clipboard.writeText(url); toast("লিংক কপি হয়েছে"); }
    } catch (e) {}
  };

  const epList = (se) => eps.filter((e) => (e.season || 1) === se).sort((a, b) => a.episode - b.episode);
  const seen = store.get("cd_seen:" + itemKey(it), []);
  function drawEps() {
    const sBox = document.getElementById("seasons");
    if (sBox) sBox.innerHTML = seasons.map((s) => '<button class="chip' + (s === state.se ? " on" : "") + '" type="button" data-se="' + s + '">সিজন ' + s + "</button>").join("");
    const eBox = document.getElementById("eps");
    if (!eBox) return;
    eBox.innerHTML = epList(state.se).map((e) => '<button class="chip' + (e.episode === state.ep ? " on" : "") + (seen.includes(state.se + ":" + e.episode) ? " seen" : "") +
      '" type="button" data-ep="' + e.episode + '" title="' + esc(e.title || "") + '">' + String(e.episode).padStart(2, "0") + "</button>").join("");
    if (sBox) sBox.querySelectorAll("[data-se]").forEach((b) => (b.onclick = () => { state.se = Number(b.dataset.se); state.ep = 0; drawEps(); }));
    eBox.querySelectorAll("[data-ep]").forEach((b) => (b.onclick = () => { state.ep = Number(b.dataset.ep); drawEps(); start(); }));
  }
  if (isSeries) drawEps();

  async function filesFor(se, ep) {
    const box = document.getElementById("fileList");
    if (!box) return;
    box.innerHTML = '<div class="spin"></div>';
    const list = await s2Qualities(playable.path, se, ep);
    if (!document.getElementById("fileList")) return;
    const sorted = list.filter((f) => f && f.url).sort((a, b) => qNum(b.quality) - qNum(a.quality));
    box.innerHTML = sorted.length ? '<div class="files">' + sorted.map((f) =>
      '<div class="file"><div><b>' + esc(f.quality || "HD") + "</b><br><span>" + esc([ep ? "S" + se + " E" + ep : "", f.size].filter(Boolean).join(" · ") || "MP4") + "</span></div>" +
      '<a class="btn primary" href="' + esc(f.url) + '" target="_blank" rel="noopener" download>' + icon.down + " ডাউনলোড</a></div>").join("") + "</div>"
      : '<p class="note">এর জন্য ডাউনলোড ফাইল এখন নেই। অ্যাপে আরও কপি থাকতে পারে।</p>';
  }
  if (pd && !isSeries) filesFor(0, 0);

  function streamsFor(se, ep) {
    let raw = pd.streams || [];
    if (isSeries) { const e = eps.find((x) => (x.season || 1) === se && x.episode === ep) || eps.find((x) => x.episode === ep); raw = (e && e.streams) || []; }
    return raw.filter((s) => s && s.url).map((s) => ({
      url: s.url, ref: pd.referer, label: s.quality || (s.type === "hls" ? "Auto" : "HD"), hls: s.type === "hls" || /m3u8|\/m\//.test(s.url),
    }));
  }
  async function start() {
    let se = state.se, ep = state.ep;
    if (isSeries && !ep) { ep = last && last.se === se ? last.ep : (epList(se)[0] || {}).episode; state.ep = ep; drawEps(); }
    const opts = streamsFor(se, ep);
    const more = await s2Qualities(playable.path, se, isSeries ? ep : 0);
    more.forEach((f) => f.url && opts.push({ url: f.url, label: f.quality || "HD", size: f.size || "", hls: false }));
    if (isSeries) {
      store.set(lastKey, { se, ep });
      if (!seen.includes(se + ":" + ep)) { seen.push(se + ":" + ep); store.set("cd_seen:" + itemKey(it), seen.slice(-500)); }
      drawEps();
      filesFor(se, ep);
    }
    const list = epList(se);
    const nextEp = list[list.findIndex((e) => e.episode === ep) + 1];
    const cont = { ...slim(it), pct: 0 };
    const keep = (pct) => { cont.pct = pct; store.set("cd_cont", [cont].concat(store.get("cd_cont", []).filter((x) => itemKey(x) !== itemKey(it))).slice(0, 30)); };
    keep(0);
    play(it.name + (isSeries ? " · S" + se + " E" + ep : ""), opts, {
      key: itemKey(it) + ":" + se + ":" + ep,
      onProgress: keep,
      onNext: isSeries && nextEp ? () => { state.ep = nextEp.episode; start(); } : null,
    });
  }
  const pb = document.getElementById("playBtn");
  if (pb) pb.onclick = start;

  // More like this: same kind and language.
  const key = it.lang === "Bangla" ? "bangla" : it.kind === "series" ? "series" : it.kind === "anime" ? "anime" : it.lang === "Hindi" ? "hindi" : it.lang === "Korean" ? "korean" : "movies";
  catPage(key, 1).then((r) => {
    const sec = document.getElementById("similar");
    if (!sec) return;
    const items = r.items.filter((x) => x.name !== it.name).slice(0, 18);
    if (items.length) sec.innerHTML = '<div class="row-head"><h3>এরকম আরও</h3><a href="' + (["series", "anime", "bangla", "movies"].includes(key) ? "#/" + key : "#/c/" + key) + '">সব দেখুন' + icon.right + '</a></div><div class="strip">' + items.map((x) => card(x)).join("") + "</div>";
  });
}

// ---------- live tv ----------
async function tvPage(group) {
  setNav("tv");
  view.innerHTML = '<div class="page-head"><h1>লাইভ টিভি</h1><p>বাংলাদেশ ও বিশ্বের চ্যানেল</p></div><div class="pills" id="tvPills"></div><div class="tv-grid" id="tvGrid">' +
    Array.from({ length: 18 }, () => '<div class="skel" style="aspect-ratio:1"></div>').join("") + "</div>";
  const token = route.token;
  const all = await channels();
  if (token !== route.token) return;
  const groups = [...new Set(all.map((c) => c.group))];
  const g = groups.includes(group) ? group : "";
  const shown = g ? all.filter((c) => c.group === g) : all;
  document.getElementById("tvPills").innerHTML = ['<a class="pill' + (g ? "" : " on") + '" href="#/tv">সব (' + all.length + ")</a>"]
    .concat(groups.map((x) => '<a class="pill' + (x === g ? " on" : "") + '" href="#/tv?g=' + enc(x) + '">' + esc(x) + "</a>")).join("");
  const grid = document.getElementById("tvGrid");
  grid.innerHTML = shown.map((c, i) => '<button class="channel" type="button" data-i="' + i + '"><span class="logo">' +
    (c.logo ? '<img src="' + esc(c.logo) + '" alt="" loading="lazy" referrerpolicy="no-referrer" onerror="this.remove()">' : "") +
    (c.logo ? "" : esc(c.name.slice(0, 2).toUpperCase())) + "</span>" + esc(c.name) + '<span class="live-dot">LIVE</span></button>').join("") ||
    '<div class="empty"><b>চ্যানেল পাওয়া যায়নি</b></div>';
  grid.querySelectorAll("[data-i]").forEach((b) => (b.onclick = () => {
    const c = shown[Number(b.dataset.i)];
    const copies = [c].concat(c.backups || []);
    play(c.name + " · LIVE", copies.map((x, n) => ({ url: x.url, ref: x.referer || "", label: n ? "কপি " + (n + 1) : "চ্যানেল", hls: /m3u8|\.m3u|mpegurl/i.test(x.url) || !/\.mp4/i.test(x.url) })), { live: true });
  }));
}

// ---------- app download ----------
function appPage() {
  setNav("app");
  const feats = [
    [icon.bolt, "দ্রুত ও স্মুথ", "এক ট্যাপে প্লে, বাংলা-হিন্দি-ইংরেজি সব অডিও, 480p থেকে 4K পর্যন্ত কোয়ালিটি।"],
    [icon.down, "ডাউনলোড করে দেখুন", "নেট ছাড়া দেখার জন্য ফোনেই মুভি ও পর্ব ডাউনলোড করে রাখুন।"],
    [icon.tv, "লাইভ টিভি", "বাংলাদেশের খবর, খেলা ও বিনোদনের চ্যানেল সরাসরি।"],
    [icon.globe, "সব সার্ভার এক জায়গায়", "Cinedor 1, 2, 4 — সব সার্ভারের মুভি একসাথে, এক টাইটেলে এক পোস্টার।"],
    [icon.list, "আমার লিস্ট ও ইতিহাস", "যা দেখছেন তা মনে রাখে, যেখানে থেমেছেন সেখান থেকে চালু হয়।"],
    [icon.star, "নতুন আপডেট সবার আগে", "অ্যাপের ভেতরেই আপডেট আসে, নতুন টাইটেলের নোটিফিকেশনও।"],
  ];
  view.innerHTML =
    '<section class="app-hero"><div><span class="tag">Android · Android TV</span><h1>Cinedor অ্যাপ নিন</h1>' +
    "<p>মুভি, সিরিজ, অ্যানিমে, বাংলা ডাবড আর লাইভ টিভি — ওয়েবের চেয়েও বেশি কিছু, আরও দ্রুত। একদম ফ্রি।</p>" +
    '<div class="actions"><a class="btn red" href="' + PHONE_APK + '">' + icon.phone + ' ফোন অ্যাপ ডাউনলোড</a>' +
    '<a class="btn glass" href="' + TV_APK + '">' + icon.tv + " টিভি অ্যাপ ডাউনলোড</a></div></div>" +
    '<img class="logo-big" src="/assets/logo.png" alt="Cinedor লোগো"></section>' +
    '<div class="cards3">' + feats.map((f) => '<div class="feature"><div class="ic">' + f[0] + "</div><h3>" + f[1] + "</h3><p>" + f[2] + "</p></div>").join("") + "</div>" +
    '<div class="cards3"><section class="box" style="margin:0"><h3>ফোনে ইনস্টল</h3><ol class="steps">' +
    "<li>উপরের <b>ফোন অ্যাপ ডাউনলোড</b> চাপুন।</li><li>ডাউনলোড হলে <b>Cinedor.apk</b> ফাইলটি খুলুন।</li>" +
    "<li>জিজ্ঞেস করলে <b>এই উৎস থেকে অনুমতি দিন</b> চালু করুন।</li><li><b>Install</b> চাপুন, তারপর খুলুন।</li></ol></section>" +
    '<section class="box" style="margin:0"><h3>টিভিতে ইনস্টল</h3><ol class="steps">' +
    "<li>টিভিতে <b>Downloader</b> অ্যাপ খুলুন।</li><li>এই লিংকটি লিখুন: <b style=\"word-break:break-all\">" + esc(TV_APK) + "</b></li>" +
    "<li>ডাউনলোড শেষে <b>Install</b> চাপুন।</li><li>রিমোট দিয়েই সব চালানো যায়।</li></ol></section></div>";
}

function aboutPage() {
  setNav("");
  view.innerHTML = '<div class="page-head"><h1>আমাদের কথা</h1></div><section class="box"><p class="note">' +
    "Cinedor একটি ফ্রি অ্যাপ ও ওয়েবসাইট, যেখানে নতুন মুভি, সিরিজ, অ্যানিমে, বাংলা ডাবড আর লাইভ টিভি এক জায়গায় পাওয়া যায়। " +
    "Cinedor নিজে কোনো ভিডিও রাখে না; ভিডিও অন্য সাইট থেকে আসে। কোনো টাইটেল নিয়ে আপত্তি থাকলে অ্যাপের Me → About থেকে আমাদের জানান, আমরা সরিয়ে দেব।</p></section>" +
    '<section class="box"><h3>সাহায্য</h3><p class="note">কোনো ভিডিও না চললে অন্য কোয়ালিটি বেছে দেখুন, অথবা Cinedor অ্যাপে খুলুন — অ্যাপে আরও বেশি সার্ভার আছে।</p></section>';
}

function notFound() {
  view.innerHTML = '<div class="empty"><b>পাতাটি পাওয়া যায়নি</b><a style="color:var(--accent)" href="#/">হোমে ফিরে যান</a></div>';
}

function maintenance(m) {
  view.innerHTML = '<div class="empty" style="padding:90px 16px"><b>একটু কাজ চলছে</b>' + esc(m.message || "") + "</div>";
}

// ---------- router ----------
const route = { token: 0, cleanup: null };
function router() {
  route.token += 1;
  if (route.cleanup) { route.cleanup(); route.cleanup = null; }
  clearInterval(heroTimer);
  closePlayer();
  const h = location.hash.replace(/^#/, "") || "/";
  const [p, qs] = h.split("?");
  const q = new URLSearchParams(qs || "");
  const parts = p.split("/").filter(Boolean);
  const m = cfg.raw.maintenance;
  if (m && m.enabled) { maintenance(m); return; }
  scrollTo(0, 0);
  if (!parts.length) home();
  else if (["movies", "series", "anime", "bangla"].includes(parts[0])) browse(parts[0]);
  else if (parts[0] === "c") browse(parts[1], "");
  else if (parts[0] === "search") search(q.get("q") || "");
  else if (parts[0] === "t" && parts.length >= 3) titlePage(parts[1], decodeURIComponent(parts.slice(2).join("/")));
  else if (parts[0] === "tv") tvPage(q.get("g") || "");
  else if (parts[0] === "list") listPage();
  else if (parts[0] === "app") appPage();
  else if (parts[0] === "about") aboutPage();
  else notFound();
  view.focus({ preventScroll: true });
}

// Header search and theme
document.getElementById("findForm").onsubmit = (e) => {
  e.preventDefault();
  const v = document.getElementById("findInput").value.trim();
  location.hash = "#/search?q=" + enc(v);
};
document.getElementById("themeBtn").onclick = () => {
  const dark = getComputedStyle(document.documentElement).colorScheme === "dark";
  document.documentElement.dataset.theme = dark ? "light" : "dark";
  try { localStorage.setItem("cd_theme", dark ? "light" : "dark"); } catch (e) {}
};

addEventListener("hashchange", router);
// With a saved config the page opens at once; the fresh config is read in the background.
const hadConfig = !!store.get("cd_cfg", null);
const wasDown = !!(cfg.raw.maintenance && cfg.raw.maintenance.enabled);
const ready = loadConfig();
if (hadConfig) router();
ready.then(() => {
  const down = !!(cfg.raw.maintenance && cfg.raw.maintenance.enabled);
  if (!hadConfig || down !== wasDown) router();
});
