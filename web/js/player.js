// Full-screen web player: HLS through hls.js (via the Cinedor 2 relay), MP4 directly.
import { relay, cfg, store } from "./api.js";

const box = document.getElementById("player");
const video = document.getElementById("video");
const pTitle = document.getElementById("pTitle");
const pQuality = document.getElementById("pQuality");
const pMsg = document.getElementById("pMsg");
const pNext = document.getElementById("pNext");
const pClose = document.getElementById("pClose");

let hls = null;
let now = null; // { key, options, live, onNext, onProgress }
let lastSave = 0;
let backTo = null;

export const qNum = (q) => {
  const m = String(q || "").match(/(\d{3,4})/);
  return m ? Number(m[1]) : /4k|uhd/i.test(q) ? 2160 : /auto/i.test(q) ? 9999 : 0;
};

function msg(text, err) {
  pMsg.hidden = !text;
  pMsg.textContent = text || "";
  pMsg.classList.toggle("err", !!err);
}

export function play(title, options, extra = {}) {
  backTo = document.activeElement;
  box.hidden = false;
  document.body.style.overflow = "hidden";
  pTitle.textContent = title;
  pNext.hidden = !extra.onNext;
  const seen = new Set();
  const list = options.filter((o) => o && o.url && !seen.has(o.label) && seen.add(o.label))
    .sort((a, b) => qNum(b.label) - qNum(a.label));
  if (!list.length) { msg("এই ভিডিওটি এখন পাওয়া যাচ্ছে না। পরে আবার চেষ্টা করুন বা অ্যাপে দেখুন।", true); pQuality.innerHTML = ""; return; }
  now = { key: extra.key, options: list, live: !!extra.live, onNext: extra.onNext, onProgress: extra.onProgress };
  pQuality.innerHTML = list.map((o, i) => '<option value="' + i + '">' + o.label.replace(/[<>&"]/g, "") + "</option>").join("");
  pQuality.hidden = list.length < 2;
  // "Auto" first when there is one, else 1080p or the best below it (starts fast).
  let start = list.findIndex((o) => /auto/i.test(o.label));
  if (start < 0) start = list.findIndex((o) => qNum(o.label) <= 1080);
  if (start < 0) start = 0;
  pQuality.value = String(start);
  const at = extra.key ? (store.get("cd_pos", {})[extra.key] || 0) : 0;
  load(list[start], at, 0);
  pClose.focus();
}

function load(opt, at, tries, direct) {
  msg("লোড হচ্ছে…");
  if (hls) { hls.destroy(); hls = null; }
  video.onerror = null;
  video.onloadedmetadata = null;
  video.removeAttribute("src");
  const fail = () => {
    if (opt.hls && !direct && window.Hls && Hls.isSupported() && !opt.relayOnly) { load(opt, at, tries, true); return; }
    const i = Number(pQuality.value);
    if (now && i + 1 < now.options.length && tries < 4) {
      pQuality.value = String(i + 1);
      load(now.options[i + 1], video.currentTime || at, tries + 1);
    } else {
      msg("ভিডিওটি এখন চলছে না। অন্য কোয়ালিটি বেছে নিন অথবা Cinedor অ্যাপে দেখুন।", true);
    }
  };
  // Live channels try their own address first; films go through the relay first.
  if (direct === undefined && now && now.live) direct = true;
  const onReady = () => { msg(""); if (at > 5 && !now.live) video.currentTime = at; video.play().catch(() => {}); };
  if (opt.hls && window.Hls && Hls.isSupported()) {
    hls = new Hls({
      maxBufferLength: 30,
      // Give up fast on a copy that does not load, so the next one is tried quickly.
      manifestLoadingMaxRetry: 1, levelLoadingMaxRetry: 1, fragLoadingMaxRetry: 2,
      xhrSetup(xhr, url) { if (!direct && url.indexOf(cfg.s2) !== 0) xhr.open("GET", relay(url, opt.ref), true); },
    });
    hls.on(Hls.Events.ERROR, (_, e) => { if (e.fatal) fail(); });
    hls.on(Hls.Events.MANIFEST_PARSED, onReady);
    hls.loadSource(opt.url);
    hls.attachMedia(video);
  } else {
    video.src = opt.hls && !direct ? relay(opt.url, opt.ref) : opt.url;
    video.onloadedmetadata = onReady;
    video.onerror = fail;
  }
}

pQuality.addEventListener("change", () => {
  if (!now) return;
  load(now.options[Number(pQuality.value)], video.currentTime || 0, 0);
});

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
video.addEventListener("ended", () => { if (now && now.onNext) now.onNext(); });
pNext.addEventListener("click", () => { if (now && now.onNext) now.onNext(); });

export function closePlayer() {
  if (box.hidden) return;
  if (hls) { hls.destroy(); hls = null; }
  video.pause();
  video.removeAttribute("src");
  video.load();
  box.hidden = true;
  document.body.style.overflow = "";
  now = null;
  if (backTo && backTo.focus) backTo.focus();
}
pClose.addEventListener("click", closePlayer);
document.addEventListener("keydown", (e) => {
  if (box.hidden) return;
  if (e.key === "Escape" || e.key === "Backspace" && document.activeElement !== pQuality) { e.preventDefault(); closePlayer(); }
  if (e.key === " " && document.activeElement !== pQuality) { e.preventDefault(); video.paused ? video.play() : video.pause(); }
  if (e.key === "ArrowRight" && document.activeElement === video) video.currentTime += 10;
  if (e.key === "ArrowLeft" && document.activeElement === video) video.currentTime -= 10;
});
