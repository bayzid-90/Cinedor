// Full-screen web player.
// Films: MP4 copies play directly; HLS goes through the Cinedor 2 relay. Copies the browser cannot
// show (HEVC on most desktop browsers plays sound with no picture) are tried last.
import { relay, cfg, store } from "./api.js";

const box = document.getElementById("player");
const video = document.getElementById("video");
const pTitle = document.getElementById("pTitle");
const pQualBtn = document.getElementById("pQualBtn");
const pQualText = document.getElementById("pQualText");
const pMenu = document.getElementById("pMenu");
const pDown = document.getElementById("pDown");
const pMsg = document.getElementById("pMsg");
const pNext = document.getElementById("pNext");
const pClose = document.getElementById("pClose");
const $ = (id) => document.getElementById(id);
const pTap = $("pTap"), pFlash = $("pFlash"), pBig = $("pBig"), pPlay = $("pPlay"), pMute = $("pMute"), pTime = $("pTime"), pLive = $("pLive");
const pSeek = $("pSeek"), pFill = $("pFill"), pBuf = $("pBuf"), pSpeedBtn = $("pSpeedBtn"), pPip = $("pPip"), pFull = $("pFull");
const pBack10 = $("pBack10"), pFwd10 = $("pFwd10");

let hls = null;
let now = null; // { key, options, at, live, onNext, onProgress }
let lastSave = 0;
let backTo = null;

export const qNum = (q) => {
  const m = String(q || "").match(/(\d{3,4})/);
  return m ? Number(m[1]) : /4k|uhd/i.test(q) ? 2160 : /auto/i.test(q) ? 9999 : 0;
};
export const isHevc = (label) => /hevc|x265|h\.?265/i.test(label || "");
export const hevcOk = (() => {
  try {
    const v = document.createElement("video");
    return !!(v.canPlayType('video/mp4; codecs="hvc1.1.6.L93.B0"') ||
      (window.MediaSource && MediaSource.isTypeSupported('video/mp4; codecs="hvc1.1.6.L93.B0"')));
  } catch (e) { return false; }
})();

const esc = (s) => String(s || "").replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));
function msg(text, err) {
  pMsg.hidden = !text;
  pMsg.innerHTML = text ? (err ? "" : '<span class="spin"></span>') + "<span>" + esc(text) + "</span>" : "";
  pMsg.classList.toggle("err", !!err);
}

// Which copy to try first: one the browser can show, best quality first; HLS (needs the relay) after.
// Phones start at 720p (starts much faster than 1080p); a quality picked by hand is remembered.
function target() {
  const saved = Number(store.get("cd_q", 0));
  return saved || (Math.min(screen.width, screen.height) < 700 || innerWidth < 900 ? 720 : 1080);
}
function rank(o) {
  if (now && now.live) return 0;
  const q = qNum(o.label), t = target();
  let r = q === 9999 ? 400 : q <= t ? t - q : (q - t) * 2;
  if (o.hls) r += 5000;
  if (isHevc(o.label) && !hevcOk) r += 20000;
  return r;
}

/** Opens the player with a spinner while the copies are still being found. */
export function preparePlayer(title, extra = {}) {
  place(extra);
  pTitle.textContent = title;
  msg("Loading…");
}
function place(extra) {
  if (extra.inline) { extra.inline.appendChild(box); box.classList.add("inline"); }
  else { document.body.appendChild(box); box.classList.remove("inline"); document.body.style.overflow = "hidden"; }
  box.hidden = false;
  showControls();
}
export function play(title, options, extra = {}) {
  backTo = document.activeElement;
  // On a title page the player sits inside the page; live TV opens full screen.
  place(extra);
  pTitle.textContent = title;
  box.classList.toggle("live", !!extra.live);
  pLive.hidden = !extra.live;
  video.playbackRate = 1;
  pSpeedBtn.textContent = "1x";
  pNext.hidden = !extra.onNext;
  closeMenu();
  const seen = new Set();
  const list = options.filter((o) => o && o.url && !seen.has(o.url) && seen.add(o.url));
  now = { key: extra.key, dl: extra.dl || [], options: list, live: !!extra.live, onNext: extra.onNext, onProgress: extra.onProgress, cur: -1 };
  list.sort((a, b) => rank(a) - rank(b));
  if (!list.length) {
    pQualBtn.hidden = true; pDown.hidden = true;
    msg("This video isn’t available right now. Try again later or watch in the app.", true);
    return;
  }
  const at = extra.key ? (store.get("cd_pos", {})[extra.key] || 0) : 0;
  load(0, at, 0);
  pClose.focus();
}

let menuKind = "";
function drawMenu() {
  pQualBtn.hidden = !now || now.options.length < 2;
  const o = now && now.options[now.cur];
  pQualText.textContent = o ? o.label : "";
  // A plain-named copy (Cinedor 3) of the nearest quality is used for the download when there is one.
  const q = o ? qNum(o.label) : 0;
  const alt = now && now.dl.length ? now.dl.slice().sort((a, b) => Math.abs(qNum(a.quality) - q) - Math.abs(qNum(b.quality) - q))[0] : null;
  // Only a Recommended (plain-name) file downloads from the player; other copies are in the app.
  pDown.hidden = !o || now.live || !alt;
  if (alt) pDown.href = alt.url;
  if (!pMenu.hidden && menuKind === "q") openMenu("q");
}
function openMenu(kind) {
  menuKind = kind;
  if (kind === "q") {
    const opts = now ? now.options.map((x, i) => ({ x, i })).sort((a, b) => qNum(b.x.label) - qNum(a.x.label)) : [];
    pMenu.innerHTML = '<p class="menu-title">Quality</p>' + opts.map(({ x, i }) =>
      '<button type="button" role="menuitemradio" aria-checked="' + (i === now.cur) + '" data-i="' + i + '"' + (i === now.cur ? ' class="on"' : "") + ">" +
      "<b>" + esc(x.label) + "</b>" +
      "<span>" + esc([x.size, isHevc(x.label) && !hevcOk ? "May show no picture here" : "", x.hls ? "Auto" : ""].filter(Boolean).join(" · ")) + "</span></button>").join("");
    pMenu.querySelectorAll("[data-i]").forEach((b) => (b.onclick = () => {
      closeMenu();
      const q = qNum(now.options[Number(b.dataset.i)].label);
      if (q && q !== 9999) store.set("cd_q", q);
      load(Number(b.dataset.i), video.currentTime || 0, 0, undefined, true);
    }));
  } else {
    pMenu.innerHTML = '<p class="menu-title">Speed</p>' + [0.5, 0.75, 1, 1.25, 1.5, 2].map((r) =>
      '<button type="button" role="menuitemradio" data-r="' + r + '"' + (video.playbackRate === r ? ' class="on"' : "") + "><b>" + (r === 1 ? "Normal" : r + "x") + "</b></button>").join("");
    pMenu.querySelectorAll("[data-r]").forEach((b) => (b.onclick = () => {
      video.playbackRate = Number(b.dataset.r);
      pSpeedBtn.textContent = b.dataset.r + "x";
      closeMenu();
    }));
  }
  pMenu.hidden = false;
  box.classList.add("menu-open");
  (kind === "q" ? pQualBtn : pSpeedBtn).setAttribute("aria-expanded", "true");
  (pMenu.querySelector(".on") || pMenu.querySelector("button"))?.focus();
}
function closeMenu() {
  pMenu.hidden = true;
  box.classList.remove("menu-open");
  pQualBtn.setAttribute("aria-expanded", "false");
  pSpeedBtn.setAttribute("aria-expanded", "false");
  showControls();
}
pQualBtn.addEventListener("click", (e) => { e.stopPropagation(); pMenu.hidden || menuKind !== "q" ? openMenu("q") : closeMenu(); });
pSpeedBtn.addEventListener("click", (e) => { e.stopPropagation(); pMenu.hidden || menuKind !== "s" ? openMenu("s") : closeMenu(); });

function load(i, at, tries, direct, chosen) {
  const opt = now.options[i];
  now.cur = i;
  drawMenu();
  msg("Loading…");
  if (hls) { hls.destroy(); hls = null; }
  video.onerror = null;
  video.onloadedmetadata = null;
  video.removeAttribute("src");
  const fail = () => {
    if (!now || now.cur !== i) return;
    if (opt.hls && direct === false && window.Hls && Hls.isSupported()) { load(i, at, tries, true, chosen); return; }
    // A copy the person picked that fails: say so instead of jumping elsewhere.
    if (!chosen && i + 1 < now.options.length && tries < 6) { load(i + 1, video.currentTime || at, tries + 1); return; }
    msg(now && now.live ? "This channel isn’t playing right now. Try another channel, or watch in the Cinedor app." : "This video isn’t playing. Pick another quality, or watch in the Cinedor app.", true);
  };
  const ready = () => {
    if (!now || now.cur !== i) return;
    // Sound but no picture: this browser cannot show this copy.
    if (!now.live && video.videoWidth === 0 && video.videoHeight === 0 && !opt.hls) { fail(); return; }
    msg("");
    if (at > 5 && !now.live) { try { video.currentTime = at; } catch (e) {} }
    video.play().catch(() => {});
  };
  // Live channels try their own address first; film HLS goes through the relay first.
  if (direct === undefined) direct = now.live;
  if (opt.hls && window.Hls && Hls.isSupported()) {
    hls = new Hls({
      maxBufferLength: 30,
      manifestLoadingMaxRetry: 1, levelLoadingMaxRetry: 1, fragLoadingMaxRetry: 1,
      xhrSetup(xhr, url) { if (!direct && url.indexOf(cfg.s2) !== 0) xhr.open("GET", relay(url, opt.ref), true); },
    });
    hls.on(Hls.Events.ERROR, (_, e) => { if (e.fatal) fail(); });
    hls.on(Hls.Events.MANIFEST_PARSED, ready);
    hls.loadSource(opt.url);
    hls.attachMedia(video);
  } else {
    video.onloadedmetadata = ready;
    video.onerror = fail;
    video.src = opt.hls && !direct ? relay(opt.url, opt.ref) : opt.url;
  }
}

// Silent start: the first 3.5 seconds of a film play without sound (the source's voice line
// sits there), also after a jump back to the start. A video the viewer muted stays muted.
const SILENT_SECONDS = 3.5;
let autoMuted = false;
function silentStart() {
  if (!now || now.live) { if (autoMuted) { video.muted = false; autoMuted = false; } return; }
  if (video.currentTime < SILENT_SECONDS) {
    if (!video.muted) { video.muted = true; autoMuted = true; }
  } else if (autoMuted) {
    video.muted = false;
    autoMuted = false;
  }
}
["play", "playing", "seeking", "seeked", "timeupdate", "loadedmetadata"].forEach((ev) => video.addEventListener(ev, silentStart));
video.addEventListener("volumechange", () => { if (autoMuted && !video.muted) autoMuted = false; });

video.addEventListener("timeupdate", () => {
  if (!now || now.live || !now.key || !video.duration) return;
  const t = Date.now();
  if (t - lastSave < 4000) return;
  lastSave = t;
  const pos = store.get("cd_pos", {});
  pos[now.key] = video.currentTime > video.duration - 30 ? 0 : Math.floor(video.currentTime);
  store.set("cd_pos", pos);
  if (now.onProgress) now.onProgress(video.currentTime / video.duration);
});
video.addEventListener("waiting", () => { if (now && !pMsg.classList.contains("err")) msg("Loading…"); });
video.addEventListener("playing", () => { if (!pMsg.classList.contains("err")) msg(""); });
video.addEventListener("ended", () => { if (now && now.onNext) now.onNext(); });
pNext.addEventListener("click", () => { if (now && now.onNext) now.onNext(); });

export function closePlayer() {
  if (box.hidden) return;
  const wasInline = box.classList.contains("inline");
  const holder = wasInline && box.parentElement ? box.parentElement.closest(".watch") : null;
  if (fsEl()) { try { (document.exitFullscreen || document.webkitExitFullscreen).call(document); } catch (e) {} }
  if (hls) { hls.destroy(); hls = null; }
  video.pause();
  video.onerror = null;
  video.onloadedmetadata = null;
  video.removeAttribute("src");
  video.load();
  box.hidden = true;
  box.classList.remove("inline");
  document.body.appendChild(box);
  if (holder) holder.hidden = true;
  closeMenu();
  document.body.style.overflow = "";
  now = null;
  if (!wasInline && backTo && backTo.focus) backTo.focus();
}
pClose.addEventListener("click", closePlayer);
document.addEventListener("click", (e) => {
  if (!pMenu.hidden && !pMenu.contains(e.target) && !pQualBtn.contains(e.target) && !pSpeedBtn.contains(e.target)) closeMenu();
});
document.addEventListener("keydown", (e) => {
  if (box.hidden || (box.classList.contains("inline") && !box.contains(document.activeElement))) return;
  if (e.key === "Escape" || e.key === "Backspace" || e.key === "GoBack") {
    e.preventDefault();
    if (!pMenu.hidden) { closeMenu(); pQualBtn.focus(); } else closePlayer();
    return;
  }
  if (document.activeElement === video || document.activeElement === document.body) {
    if (e.key === " " || e.key === "Enter") { e.preventDefault(); video.paused ? video.play() : video.pause(); }
    if (e.key === "ArrowRight") { e.preventDefault(); video.currentTime += 10; }
    if (e.key === "ArrowLeft") { e.preventDefault(); video.currentTime -= 10; }
    if (e.key === "f") toggleFull();
    if (e.key === "m") video.muted = !video.muted;
    showControls();
  }
});

// ---------- own controls ----------
const fmt = (t) => {
  if (!Number.isFinite(t) || t < 0) t = 0;
  const h = Math.floor(t / 3600), m = Math.floor(t / 60) % 60, sec = Math.floor(t % 60);
  return (h ? h + ":" + String(m).padStart(2, "0") : m) + ":" + String(sec).padStart(2, "0");
};
let seeking = false;
function drawTime() {
  const d = video.duration;
  const t = seeking ? (Number(pSeek.value) / 1000) * (d || 0) : video.currentTime;
  pTime.textContent = fmt(t) + " / " + fmt(d);
  const pct = d ? (t / d) * 100 : 0;
  pFill.style.width = pct + "%";
  if (!seeking) pSeek.value = String(Math.round(pct * 10));
  let end = 0;
  for (let i = 0; i < video.buffered.length; i++) if (video.buffered.start(i) <= video.currentTime + 1) end = Math.max(end, video.buffered.end(i));
  pBuf.style.width = d ? Math.min(100, (end / d) * 100) + "%" : "0";
}
["timeupdate", "durationchange", "progress", "loadedmetadata", "seeked"].forEach((ev) => video.addEventListener(ev, drawTime));
pSeek.addEventListener("input", () => { seeking = true; drawTime(); showControls(); });
pSeek.addEventListener("change", () => {
  seeking = false;
  if (video.duration) video.currentTime = (Number(pSeek.value) / 1000) * video.duration;
});
function drawPlay() {
  box.classList.toggle("paused", video.paused);
  const label = video.paused ? "Play" : "Pause";
  pPlay.setAttribute("aria-label", label);
  pBig.setAttribute("aria-label", label);
}
["play", "pause", "playing", "ended"].forEach((ev) => video.addEventListener(ev, () => { drawPlay(); showControls(); }));
const toggle = () => { if (video.paused) video.play().catch(() => {}); else video.pause(); };
pPlay.onclick = toggle;
pBig.onclick = (e) => { e.stopPropagation(); toggle(); };
function jump(sec) {
  if (!now || now.live) return;
  video.currentTime = Math.max(0, Math.min((video.duration || 0) - 1, video.currentTime + sec));
  pFlash.textContent = (sec > 0 ? "+" : "") + sec + "s";
  pFlash.className = "p-flash " + (sec > 0 ? "right" : "left");
  pFlash.hidden = false;
  clearTimeout(jump.t);
  jump.t = setTimeout(() => { pFlash.hidden = true; }, 600);
}
pBack10.onclick = (e) => { e.stopPropagation(); jump(-10); showControls(); };
pFwd10.onclick = (e) => { e.stopPropagation(); jump(10); showControls(); };
function drawMute() { box.classList.toggle("muted", video.muted); pMute.setAttribute("aria-label", video.muted ? "Unmute" : "Mute"); }
video.addEventListener("volumechange", drawMute);
pMute.onclick = () => { video.muted = !video.muted; if (!video.muted && autoMuted) autoMuted = false; };

// Full screen on the whole player (keeps our controls); phones turn sideways when they can.
const fsEl = () => document.fullscreenElement || document.webkitFullscreenElement;
function toggleFull() {
  if (fsEl()) { (document.exitFullscreen || document.webkitExitFullscreen).call(document); return; }
  const req = box.requestFullscreen || box.webkitRequestFullscreen;
  if (req) {
    Promise.resolve(req.call(box)).then(() => { try { screen.orientation.lock("landscape").catch(() => {}); } catch (e) {} }).catch(() => {});
  } else if (video.webkitEnterFullscreen) video.webkitEnterFullscreen();
}
pFull.onclick = toggleFull;
document.addEventListener("fullscreenchange", () => { box.classList.toggle("full", !!fsEl()); if (!fsEl()) { try { screen.orientation.unlock(); } catch (e) {} } });
document.addEventListener("webkitfullscreenchange", () => box.classList.toggle("full", !!fsEl()));
video.addEventListener("dblclick", toggleFull);

pPip.hidden = !(document.pictureInPictureEnabled && video.requestPictureInPicture);
pPip.onclick = () => { (document.pictureInPictureElement ? document.exitPictureInPicture() : video.requestPictureInPicture()).catch(() => {}); };

// Controls fade out while playing; a tap or mouse move brings them back.
let hideT = 0;
function showControls() {
  box.classList.add("show");
  clearTimeout(hideT);
  hideT = setTimeout(() => { if (!video.paused && pMenu.hidden && !seeking) box.classList.remove("show"); }, 3200);
}
box.addEventListener("mousemove", showControls);
box.addEventListener("keydown", showControls);
// Tap: show or hide the controls. Double tap on the left or right side: back or forward 10 s.
let lastTap = 0, tapT = 0;
pTap.addEventListener("click", (e) => {
  const t = Date.now();
  const r = box.getBoundingClientRect();
  const side = e.clientX - r.left < r.width / 3 ? -1 : e.clientX - r.left > (r.width * 2) / 3 ? 1 : 0;
  if (t - lastTap < 300 && side) { clearTimeout(tapT); lastTap = 0; jump(side * 10); return; }
  lastTap = t;
  clearTimeout(tapT);
  tapT = setTimeout(() => {
    if (e.pointerType === "mouse" || !matchMedia("(hover: none)").matches) { toggle(); showControls(); return; }
    if (box.classList.contains("show") && !video.paused) { box.classList.remove("show"); } else showControls();
  }, side ? 260 : 0);
});
video.addEventListener("contextmenu", (e) => e.preventDefault());
drawPlay();
drawMute();
