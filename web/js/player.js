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
function rank(o) {
  if (now && now.live) return 0;
  let r = qNum(o.label);
  if (o.hls) r -= 5000;
  if (isHevc(o.label) && !hevcOk) r -= 20000;
  return -r;
}

export function play(title, options, extra = {}) {
  backTo = document.activeElement;
  // On a title page the player sits inside the page; live TV opens full screen.
  if (extra.inline) { extra.inline.appendChild(box); box.classList.add("inline"); }
  else { document.body.appendChild(box); box.classList.remove("inline"); document.body.style.overflow = "hidden"; }
  box.hidden = false;
  pTitle.textContent = title;
  pNext.hidden = !extra.onNext;
  closeMenu();
  const seen = new Set();
  const list = options.filter((o) => o && o.url && !seen.has(o.url) && seen.add(o.url));
  now = { key: extra.key, options: list, live: !!extra.live, onNext: extra.onNext, onProgress: extra.onProgress, cur: -1 };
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

function drawMenu() {
  pQualBtn.hidden = !now || now.options.length < 2;
  const o = now && now.options[now.cur];
  pQualText.textContent = o ? o.label : "";
  // Download the copy that is playing (MP4 only; live TV and HLS cannot be saved as one file).
  pDown.hidden = !o || o.hls || now.live;
  if (o && !o.hls) pDown.href = o.url;
  const opts = now ? now.options.map((x, i) => ({ x, i })).sort((a, b) => qNum(b.x.label) - qNum(a.x.label)) : [];
  pMenu.innerHTML = '<p class="menu-title">Quality</p>' + opts.map(({ x, i }) =>
    '<button type="button" role="menuitemradio" aria-checked="' + (i === now.cur) + '" data-i="' + i + '"' + (i === now.cur ? ' class="on"' : "") + ">" +
    "<b>" + esc(x.label) + "</b>" +
    "<span>" + esc([x.size, isHevc(x.label) && !hevcOk ? "May show no picture in this browser" : "", x.hls ? "Auto" : ""].filter(Boolean).join(" · ")) + "</span></button>").join("");
  pMenu.querySelectorAll("[data-i]").forEach((b) => (b.onclick = () => {
    closeMenu();
    load(Number(b.dataset.i), video.currentTime || 0, 0, undefined, true);
  }));
}
function closeMenu() { pMenu.hidden = true; pQualBtn.setAttribute("aria-expanded", "false"); }
pQualBtn.addEventListener("click", () => {
  const open = pMenu.hidden;
  pMenu.hidden = !open;
  pQualBtn.setAttribute("aria-expanded", String(open));
  if (open) (pMenu.querySelector(".on") || pMenu.querySelector("button"))?.focus();
});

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
    msg("This video isn’t playing. Pick another quality above, or watch in the Cinedor app.", true);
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
  if (!pMenu.hidden && !pMenu.contains(e.target) && !pQualBtn.contains(e.target)) closeMenu();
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
  }
});
