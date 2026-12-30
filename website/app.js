// Cinedor website — solid + liquid glass edition
(function () {
  "use strict";
  const REPO = "bayzid-90/Cinedor";
  const RELEASES = "https://api.github.com/repos/" + REPO + "/releases/latest";
  const FALLBACK = "https://github.com/" + REPO + "/releases/latest/download/Cinedor.apk";
  const TMDB = "https://api.themoviedb.org/3/trending/all/week?api_key=17509a46d9802f1f5b73bf7b9d8bad7c&page=";
  const IMG = "https://image.tmdb.org/t/p/";
  const CONFIG = "https://firestore.googleapis.com/v1/projects/cinedor-60aac/databases/(default)/documents/config/app" +
    "?key=AIzaSyCddEpMsakf5vHeLlHuJLMPUCC50uTYOpY";

  const $ = (s, r) => (r || document).querySelector(s);
  const $$ = (s, r) => Array.from((r || document).querySelectorAll(s));
  const store = {
    get(k) { try { return localStorage.getItem(k); } catch (e) { return null; } },
    set(k, v) { try { localStorage.setItem(k, v); } catch (e) {} },
  };

  /* ---------------- Language (English / বাংলা) ---------------- */
  const BN = {
    nav_trending: "ট্রেন্ডিং", nav_features: "ফিচার", nav_install: "ইনস্টল", nav_faq: "প্রশ্ন", nav_download: "ডাউনলোড",
    pill: "Android আর Android TV এর জন্য ফ্রি", nav_devices: "ডিভাইস", tv_tag: "রিমোট আর মাউস",
    h1a: "মুভি, সিরিজ আর খেলা।", h1c: "সব সুন্দর করে এক অ্যাপে।",
    how_s: "১ মিনিটের গাইড", how_b: "কিভাবে ইনস্টল করবেন", tb_home: "হোম",
    lead: "হলিউড, বলিউড, বাংলা, কোরিয়ান ড্রামা, অ্যানিমে আর লাইভ খেলা দেখুন HD তে — যেকোনো ভাষার সাবটাইটেল আর অফলাইনে দেখার জন্য ডাউনলোড সহ।",
    get_on: "ডাউনলোড করুন", safe: "অফিসিয়াল ও নিরাপদ",
    qr_t: "কম্পিউটারে আছেন?", qr_s: "ফোন দিয়ে স্ক্যান করুন",
    f1t: "নতুন এপিসোড এসেছে", f1s: "এখনই দেখতে চাপুন", f2t: "ডাউনলোড হয়েছে · 1080p", f2s: "অফলাইনে দেখার জন্য রেডি",
    st1: "আল্ট্রা HD", st2: "ভাষা", st3: "সাবটাইটেল", st4: "ফ্রি",
    tr_k: "এই সপ্তাহে", tr_h: "Cinedor এর টপ ১০",
    fe_k: "কেন Cinedor", fe_h: "দেখার মজার জন্য যা যা দরকার, সব আছে",
    b1t: "স্মুথ ভিডিও প্লেয়ার", b1p: "4K পর্যন্ত কোয়ালিটি, স্লো নেটে নিজে কোয়ালিটি ঠিক করে, যেখানে থেমেছিলেন সেখান থেকে চালু, জুম আর এক লাইনের সাবটাইটেল।",
    b1sub: "ভোর হওয়ার আগেই আমি পৌঁছে যাব।",
    b2t: "সব ভাষা", b2p: "ভাষা দিয়ে খুঁজুন — বাংলা, হিন্দি, ইংলিশ, কোরিয়ান আরও অনেক।",
    b3t: "সাবটাইটেল ও ডাবিং", b3p: "AI অনুবাদ সহ যেকোনো ভাষার সাবটাইটেল, সাথে ডাব করা অডিও।",
    b4t: "অফলাইন ডাউনলোড", b4p: "পছন্দের কোয়ালিটিতে দ্রুত ডাউনলোড। পরে দেখতে নেট লাগবে না।",
    b5t: "লাইভ খেলা", b5p: "লাইভ ম্যাচ দেখুন, খেলা শুরু হলে নোটিফিকেশন পাবেন।",
    b6t: "পিকচার-ইন-পিকচার", b6p: "চ্যাট করার সময়ও ছোট উইন্ডোতে দেখতে থাকুন।",
    b7t: "কোনো রিলিজ মিস হবে না", b7p: "নতুন মুভি আর এপিসোড আসলে পোস্টার সহ নোটিফিকেশন।",
    b8t: "My List আর রিজিউম", b8p: "পরে দেখার জন্য সেভ করুন, আর যেখানে থেমেছিলেন সেখান থেকেই আবার দেখুন।",
    b9t: "Premium, কোনো বিজ্ঞাপন নেই", b9p: "ফ্রিতে দেখুন। কোড দিয়ে Premium নিলে সব বিজ্ঞাপন বন্ধ।",
    dv_k: "এক অ্যাপ, সব স্ক্রিন", dv_h: "ফোনে আর টিভিতে, দুই জায়গাতেই",
    dv_p: "ফোনের অ্যাপ আর টিভির অ্যাপে একই সব মুভি-সিরিজ। প্রতিটা নিজের স্ক্রিনের জন্য বানানো।",
    dv1: "ফোন আর ট্যাবলেট", dv1s: "Android 7.0 বা নতুন। ডাউনলোড, পিকচার-ইন-পিকচার আর Cinedor AI সহ।",
    dv3: "Android TV আর TV বক্স", sh_h: "TV অ্যাপের ভিতরে", sh1: "হোম", sh2: "লাইভ টিভি", sh3: "১০টা রঙের থিম", new_b: "নতুন",
    dv3s: "Android TV, Google TV, Fire TV আর TV বক্স। রিমোট দিয়ে সহজে চলে, মাউস দিয়েও চলে।",
    dv_dl1: "ফোনের জন্য ডাউনলোড", dv_dl3: "টিভির জন্য ডাউনলোড",
    in_tv: "টিভিতে: টিভির ফাইলটা USB স্টিকে নিন, অথবা Downloader অ্যাপ দিয়ে “টিভির জন্য ডাউনলোড” লিংকটা খুলুন, তারপর একইভাবে ইনস্টল করুন।",
    in_k: "মাত্র ১ মিনিট", in_h: "কিভাবে ইনস্টল করবেন", in_p: "Cinedor এই ওয়েবসাইট থেকে ইনস্টল করতে হয়, Play Store থেকে না।",
    s1t: "ডাউনলোড", s1p: "ডাউনলোড বাটনে চাপুন। APK ফাইলটা ছোট আর নিরাপদ।",
    s2t: "ইনস্টলের অনুমতি", s2p: "ফাইলটা খুলুন। জিজ্ঞেস করলে Settings চেপে “Allow from this source” চালু করুন।",
    s3t: "উপভোগ করুন", s3p: "Install চাপুন, তারপর Open। নতুন ভার্সন অ্যাপের ভিতর থেকেই আপডেট হবে।",
    fq_k: "প্রশ্ন", fq_h: "সাধারণ প্রশ্ন",
    q1: "Cinedor কি ফ্রি?", a1: "হ্যাঁ, ফ্রিতে দেখতে পারবেন। চাইলে Premium নিয়ে বিজ্ঞাপন বন্ধ করতে পারেন।",
    q2: "ইনস্টল করা কি নিরাপদ?", a2: "শুধু এই ওয়েবসাইট থেকে Cinedor ডাউনলোড করুন। অ্যাপ নিজে চেক করে এটা অফিসিয়াল কিনা, আর নিরাপদে আপডেট হয়।",
    q3: "কোন কোন ডিভাইসে চলে?", a3: "Android 7.0 বা নতুন যেকোনো ফোন আর ট্যাবলেটে, আর TV অ্যাপ দিয়ে Google TV, Android TV আর TV বক্সে। iPhone এ এখনো চলে না।",
    q4: "Android “blocked” বলছে — কী করব?", a4: "Play Store এর বাইরের অ্যাপে এটা স্বাভাবিক। Settings চেপে ব্রাউজার থেকে ইনস্টলের অনুমতি দিন, তারপর ফিরে এসে Install চাপুন।",
    q5: "কিভাবে আপডেট করব?", a5: "নতুন ভার্সন আসলে Cinedor এ Update উইন্ডো আসবে। Update now চাপুন — ডাউনলোড আর My List থেকে যাবে।",
    q6: "সমস্যা হলে কোথায় জানাব?", a6: "Cinedor খুলে Me → Feedback এ লিখুন। আমরা সেখানেই উত্তর দিই আর ঠিক হলে জানিয়ে দিই।",
    fn_h: "দেখা শুরু করতে রেডি?", fn_p: "ফ্রি, দ্রুত আর প্রতি সপ্তাহে আপডেট।", fn_b: "APK ডাউনলোড",
    nav_donate: "ডোনেট",
    dn_k: "Cinedor-কে সাপোর্ট করুন", dn_h: "Cinedor ফ্রি রাখতে সাহায্য করুন",
    dn_p: "Cinedor সবার জন্য ফ্রি, আর এটা বানায় ছোট একটি টিম। আপনার ডোনেশন, ২০ টাকা হলেও, সরাসরি অ্যাপের কাজেই লাগে।",
    w1t: "দ্রুত সার্ভার", w1p: "সার্ভার, স্টোরেজ আর CDN এর খরচ প্রতি মাসে লাগে। এগুলোর জন্যই ভিডিও দ্রুত চলে, বাফারিং কম হয়।",
    w2t: "প্রতি সপ্তাহে নতুন টাইটেল", w2p: "নতুন মুভি, K-Drama আর অ্যানিমে খুঁজে, যাচাই করে যোগ করতে সময় আর টাকা দুটোই লাগে।",
    w3t: "নতুন ফিচার", w3p: "Cinedor AI, আরও ভালো প্লেয়ার, সাবটাইটেল, ডাউনলোড, সারা বছর ধরে বানানো আর টেস্ট করা হয়।",
    w4t: "কম বিজ্ঞাপন, নিরাপদ অ্যাপ", w4p: "ডোনেশন থাকলে বিজ্ঞাপন কম রাখা যায়, আপনার প্রাইভেসি বাঁচে, আর ডেটা কখনো বিক্রি করতে হয় না।",
    dn_t: "৩টা সহজ ধাপে ডোনেট করুন", dn_any: "যেকোনো পরিমাণ সাহায্য করে। আপনি ঠিক করুন।",
    dn_t1: "QR স্ক্যান", dn_t2: "বিকাশ / নগদ",
    dn_cap: "১. বিকাশ বা যেকোনো ব্যাংক অ্যাপ খুলুন  ·  ২. এই QR স্ক্যান করুন  ·  ৩. সেন্ড মানি। ব্যস!", dn_copy: "কপি",
    dn_note: "১. নম্বর কপি করুন  ·  ২. বিকাশ বা নগদ খুলুন  ·  ৩. “Send Money” দিন। ব্যস!",
    dn_thx: "ধন্যবাদ! ডোনেট করতে না পারলে বন্ধুকে Cinedor শেয়ার করলেও অনেক সাহায্য হয়।",
    legal: "Cinedor শুধু এই ওয়েবসাইট থেকেই ডাউনলোড করুন। এটাই অফিসিয়াল আর নিরাপদ কপি।",
    nav_guide: "গাইড", tag_dl: "অফলাইন ডাউনলোড", tag_remote: "রিমোট", tag_mouse: "মাউস", tag_box: "TV বক্স", ft_how: "ইনস্টল গাইড", ft_tag: "মুভি, সিরিজ, অ্যানিমে আর লাইভ খেলা। ফ্রি, ফোনে আর টিভিতে।", ft_get: "অ্যাপ নিন", ft_more: "এই পেজে", ft_top: "উপরে যান",
    g_k: "ধাপে ধাপে",
    g_h: "Cinedor কিভাবে চালাবেন",
    g_p: "একটা বিষয় বেছে নিন, তারপর একটা একটা করে ধাপ মেনে চলুন।",
    g_dl1: "Android এর জন্য ডাউনলোড",
    g_dl2: "Android TV এর জন্য ডাউনলোড",
    gt1: "ফোনে ইনস্টল",
    gt2: "টিভিতে ইনস্টল",
    gt3: "দেখা",
    gt4: "ডাউনলোড ও My List",
    gt5: "টিভির রিমোট ও মাউস",
    gt6: "Premium",
    gt7: "সাহায্য",
    g1_1: "এই পেজে <b>Download for Android</b> চাপুন। <b>Cinedor.apk</b> ফাইলটা ফোনে নেমে যাবে।",
    g1_2: "নোটিফিকেশন থেকে বা <b>Downloads</b> ফোল্ডার থেকে ফাইলটা খুলুন।",
    g1_3: "যদি লেখে ইনস্টল বন্ধ আছে, <b>Settings</b> চাপুন, <b>Allow from this source</b> চালু করুন, তারপর ফিরে আসুন।",
    g1_4: "<b>Install</b> চাপুন, তারপর <b>Open</b>। হয়ে গেল!",
    g1_5: "পরে নতুন ভার্সন অ্যাপের ভিতরেই আসবে: <b>Update now</b> চাপুন। ডাউনলোড আর My List থেকে যাবে।",
    g2_1: "টিভিতে <b>Play Store</b> খুলে ফ্রি অ্যাপ <b>Downloader</b> ইনস্টল করুন।",
    g2_2: "Downloader খুলে <b>cinedor.vercel.app</b> লিখে <b>Go</b> চাপুন।",
    g2_3: "এই ওয়েবসাইট খুলবে। <b>Download for Android TV</b> চাপুন।",
    g2_4: "<b>Install</b> চাপুন। টিভি অনুমতি চাইলে Downloader-কে অ্যাপ ইনস্টলের অনুমতি দিন, তারপর আবার <b>Install</b> চাপুন।",
    g2_5: "Downloader নেই? কম্পিউটার থেকে <b>CinedorTV.apk</b> USB স্টিকে নিন, টিভিতে লাগান, ফাইল ম্যানেজার দিয়ে খুলে ইনস্টল করুন।",
    g3_1: "<b>Home</b> ঘুরে দেখুন, অথবা <b>Search</b> চেপে নাম লিখুন। নামের অর্ধেক লিখলেও হবে।",
    g3_2: "টাইটেল খুলে <b>Play</b> চাপুন। সিরিজ হলে সিজন আর এপিসোড বেছে নিন।",
    g3_3: "প্রতিটা মুভি একবারই দেখায়। বাংলা, হিন্দি, ইংলিশ বা অন্য ভাষায় দেখতে টাইটেল পেজের গোল <b>Dub</b> বাটন চেপে ভাষা বেছে নিন।",
    g3_4: "প্লেয়ারে আছে <b>Subtitles</b>, <b>Audio</b> আর <b>Quality</b>, সাথে <b>Next Episode</b>। বামে বা ডানে দুইবার ট্যাপ করলে ১০ সেকেন্ড পিছে বা আগে যাবে, আর ছোট উইন্ডোর জন্য <b>PiP</b>।",
    g3_5: "ভিডিও চালু হচ্ছে না? কয়েক সেকেন্ড অপেক্ষা করুন। Cinedor নিজে থেকেই অন্য সার্ভারে চেষ্টা করে।",
    g4_1: "টাইটেল পেজে <b>Download</b> চাপুন, তারপর কোয়ালিটি আর ভাষা বেছে নিন।",
    g4_2: "সিরিজ হলে <b>Download Episodes</b> দিয়ে একসাথে অনেক এপিসোড নামাতে পারবেন।",
    g4_3: "নেট ছাড়া দেখুন <b>Me → Downloads</b> এ।",
    g4_4: "পরে দেখার জন্য টাইটেলে <b>My list</b> (+) চাপুন। আগের দেখা আবার চালু করুন <b>Me → Watch history</b> থেকে।",
    g4_5: "মোবাইল ডেটা বাঁচাতে <b>Me → Settings</b> এ <b>Download on Wi-Fi only</b> চালু করুন।",
    g5_1: "তীর চিহ্ন দিয়ে সরান, <b>OK</b> চেপে খুলুন। বাম পাশের মেনুতে Home, Search, Movies, Series, Anime, Live TV, My List আর Settings আছে।",
    g5_2: "টাইটেল পেজে <b>Audio</b> সারিতে সব ভাষা থাকে। একটা বেছে নিয়ে <b>Play</b> চাপুন।",
    g5_3: "<b>Back</b> চাপলে আগে যে পোস্টারে ছিলেন ঠিক সেখানেই ফিরে যাবেন।",
    g5_4: "মাউস দিয়ে: ক্লিক করে খুলুন, সারির উপর মাউস নিলে দুই পাশে তীর আসবে, আর স্ক্রিনের <b>Back</b> বাটনে ক্লিক করুন। কিবোর্ডের <b>Esc</b> দিয়েও ফিরে যাওয়া যায়।",
    g5_5: "ভিডিও চলার সময় <b>OK</b> চাপলে বা মাউস নাড়ালে কন্ট্রোল দেখা যাবে।",
    g6_1: "<b>Me</b> খুলে সোনালি <b>Go Premium</b> কার্ড চাপুন। একটা প্ল্যান বাছুন। একবারই টাকা দিবেন, নিজে থেকে আবার কাটবে না।",
    g6_2: "বিকাশ বা নগদে <b>Send Money</b> করে টাকা পাঠান।",
    g6_3: "<b>Send proof · get my code</b> চেপে স্ক্রিনশট বা ট্রানজেকশন আইডি পাঠান।",
    g6_4: "আপনি একটা কোড পাবেন। কোডের ঘরে লিখে <b>Activate</b> চাপুন। Premium ওই ফোনেই থাকবে।",
    g7_1: "কোনো সমস্যা, বা কোনো মুভি চান? <b>Me → Feedback &amp; help</b> এ লিখুন। আমরা সেখানেই উত্তর দিই।",
    g7_2: "কী দেখবেন বুঝতে পারছেন না? Me থেকে <b>Cinedor Ai</b> কে জিজ্ঞেস করুন।",
    pm_k: "পারমিশন", pm_h: "অ্যাপ কী ব্যবহার করে আর কী করে না", pm_p: "চালানো আর ডাউনলোডের জন্য যা দরকার, Cinedor শুধু সেটুকুই ব্যবহার করে। পুরো তালিকা সহজ কথায়।",
    pm_use: "Cinedor যা ব্যবহার করে", pm_never: "Cinedor যা কখনো চায় না",
    pu1: "ইন্টারনেট", pu1s: "ভিডিও চালাতে, পোস্টার দেখাতে আর খুঁজতে। Wi-Fi না মোবাইল ডাটা, সেটাও দেখে যাতে ভিডিও না থামে।",
    pu2: "নোটিফিকেশন", pu2s: "ডাউনলোড কতদূর হলো, নতুন পর্ব আর Cinedor এর খবর। Android আগে আপনাকে জিজ্ঞেস করে, চাইলে না বলতে পারেন।",
    pu3: "আপডেট ইনস্টল", pu3s: "শুধু অ্যাপে Update চাপলে। Android নিজের Install পেজ দেখায়; নিজে নিজে কিছু ইনস্টল হয় না।",
    pu4: "পেছনে চলা", pu4s: "স্ক্রিন বন্ধ থাকলে বা অন্য অ্যাপ খুললেও যেন ডাউনলোড চলতে থাকে আর শব্দ বাজতে থাকে।",
    pu5: "Wi-Fi তে আপনার টিভি খোঁজা", pu5s: "শুধু Cast চাপলে, একই Wi-Fi তে থাকা টিভি খুঁজতে।",
    pu6: "স্টোরেজ (শুধু পুরোনো ফোনে)", pu6s: "Android 9 বা তার আগের ফোনে ডাউনলোড সেভ করতে লাগে। নতুন ফোনে এটা চায়ই না।",
    pn1: "ক্যামেরা", pn2: "মাইক্রোফোন", pn3: "লোকেশন", pn4: "কন্টাক্ট", pn5: "SMS", pn6: "ফোন কল আর কল লিস্ট",
    pn7: "ছবি, ভিডিও আর আপনার ফাইল", pn8: "ক্যালেন্ডার", pn9: "ফোনের অ্যাকাউন্ট", pn10: "স্ক্রিন পড়া (অ্যাক্সেসিবিলিটি)",
    pm_note: "প্লেয়ারে ব্রাইটনেস আর ভলিউম সোয়াইপে কোনো পারমিশন লাগে না। Cinedor নামে কোনো অ্যাপ এই তালিকার কিছু চাইলে সেটা আমাদের না: শুধু এই ওয়েবসাইট থেকে ডাউনলোড করুন।",
    cd_t: "চালু হচ্ছে আগামীকাল দুপুর ২টায়", cd_h: "ঘণ্টা", cd_m: "মিনিট", cd_s: "সেকেন্ড",
    cd_done: "cinedor.fun এখন চালু!",
    cd_date: "২২ ডিসেম্বর · দুপুর ২:০০ (বাংলাদেশ সময়)",
    of_badge: "অফিসিয়াল ডোমেইন", of_h1: "মুভি আর সিরিজ দেখার", of_h2: "নতুন ঠিকানা", of_ok: "অফিসিয়াল",
    of_text: "এটাই Cinedor এর অফিসিয়াল ওয়েবসাইট, মুভি আর সিরিজ দেখার জন্য। আমাদের নাম দিয়ে অন্য কোনো ঠিকানা থাকলে সেটা আমাদের না।",
    of_go: "এখনই দেখুন cinedor.fun এ",
    rc1: "ওয়েবসাইট ভিজিটর", rc2: "অ্যাপ ডাউনলোড",
    lg_k: "Google Login", lg_h: "লগইন কিভাবে করবেন", lg_p: "লগইন করা আপনার ইচ্ছা। Guest হয়েও দেখা যায়।",
    ls1: "Continue with Google চাপুন", ls1s: "অ্যাপ খুললে প্রথম পেজেই আছে। পরে করতে চাইলে: Me, তারপর Sign in।",
    ls2: "আপনার Gmail বেছে নিন", ls2s: "Google এর নিজের উইন্ডো খুলবে। Cinedor এ কখনো Google এর পাসওয়ার্ড লিখতে হয় না।",
    ls3: "হয়ে গেছে", ls3s: "My List আর কোথায় থেমেছিলেন সেটা সেভ থাকবে। নতুন ফোনে লগইন করলে আবার ফিরে আসবে।",
    lg_use: "অ্যাকাউন্টে যা রাখা হয়", lg_never: "Google থেকে যা কখনো নিই না",
    lu1: "নাম, Gmail ঠিকানা আর ছবি", lu1s: "Google শুধু এই তিনটাই দেয়, অ্যাকাউন্টটা কার সেটা দেখাতে।",
    lu2: "My List আর দেখার হিস্টোরি", lu2s: "যেন আগের জায়গা থেকেই দেখতে পারেন। 18+ টাইটেল কখনো অ্যাকাউন্টে রাখা হয় না।",
    lu3: "ফোনের নাম আর অ্যাপের সেটিংস", lu3s: "কোন কোন ফোনে লগইন আছে দেখাতে। চাইলে যেকোনো ফোন থেকে লগআউট করতে পারবেন।",
    ln1: "Google পাসওয়ার্ড", ln2: "আপনার ইমেইল পড়া", ln3: "Google কন্টাক্ট", ln4: "Google Drive এর ফাইল", ln5: "Google Photos", ln6: "ব্যাংক বা কার্ডের তথ্য",
    lg_note: "অ্যাকাউন্ট চান না? Continue as Guest চাপুন, তখন লিস্ট শুধু ওই ফোনেই থাকবে। অ্যাকাউন্ট যেকোনো সময় মুছতে পারবেন: Me, আপনার অ্যাকাউন্ট, Delete account।",
    pu7: "ফিঙ্গারপ্রিন্ট বা ফেস লক", pu7s: "শুধু আপনি অ্যাপ বা কোনো অংশ লক করলে লাগে। চেক করে আপনার ফোন, Cinedor আপনার ফিঙ্গারপ্রিন্ট দেখতে পায় না।",
    g7_3: "সাবটাইটেলের সাইজ, ডাবল-ট্যাপ স্কিপ আর আরও অনেক কিছু বদলান <b>Me → Settings</b> এ।",
  };

  const EN = {};
  $$("[data-i18n]").forEach((el) => { if (!(el.dataset.i18n in EN)) EN[el.dataset.i18n] = el.innerHTML; });
  function setLang(lang) {
    const dict = lang === "bn" ? BN : EN;
    document.documentElement.lang = lang;
    $$("[data-i18n]").forEach((el) => { const v = dict[el.dataset.i18n]; if (v != null) el.innerHTML = v; });
    store.set("cinedor-lang", lang);
  }
  const saved = store.get("cinedor-lang");
  const start = saved || ((navigator.language || "").toLowerCase().startsWith("bn") ? "bn" : "en");
  if (start === "bn") setLang("bn"); else document.documentElement.lang = "en";
  $("#lang").addEventListener("click", () => setLang(document.documentElement.lang === "bn" ? "en" : "bn"));

  /* ---------------- Release countdown ---------------- */
  (function () {
    const box = $("#countdown");
    if (!box) return;
    const at = Date.parse(box.dataset.release || "");
    if (!at) return;
    const two = (n) => String(n).padStart(2, "0");
    const parts = { h: $('[data-cd="h"]', box), m: $('[data-cd="m"]', box), s: $('[data-cd="s"]', box) };
    const head = $(".cd-head span:last-child", box);
    EN.cd_done = "cinedor.fun is live!";
    let timer = 0;
    function tick() {
      const left = at - Date.now();
      if (left <= 0) {
        clearInterval(timer);
        // Open: the timer gives way to the button; the official address stays on the page.
        head.dataset.i18n = "cd_done";
        head.innerHTML = document.documentElement.lang === "bn" ? BN.cd_done : EN.cd_done;
        $(".cd-row", box).hidden = true;
        const d = $(".cd-date", box); if (d) d.hidden = true;
        const go = $(".of-go", box); if (go) go.hidden = false;
        box.classList.add("done");
        return;
      }
      const sec = Math.floor(left / 1000);
      parts.h.textContent = two(Math.floor(sec / 3600));
      parts.m.textContent = two(Math.floor(sec / 60) % 60);
      parts.s.textContent = two(sec % 60);
    }
    tick();
    timer = setInterval(tick, 1000);
  })();

  /* ---------------- Numbers count up when they come into view ---------------- */
  (function () {
    const nums = $$("[data-count]");
    if (!nums.length) return;
    const fmt = (n) => n.toLocaleString("en-US");
    const run = (el) => {
      const end = Number(el.dataset.count) || 0;
      if (matchMedia("(prefers-reduced-motion: reduce)").matches) { el.textContent = fmt(end); return; }
      const t0 = performance.now(), dur = 1600;
      const step = (t) => {
        const k = Math.min(1, (t - t0) / dur), e = 1 - Math.pow(1 - k, 3);
        el.textContent = fmt(Math.round(end * e));
        if (k < 1) requestAnimationFrame(step);
      };
      el.textContent = "0";
      requestAnimationFrame(step);
    };
    if (!("IntersectionObserver" in window)) return;
    const ob = new IntersectionObserver((list) => list.forEach((x) => { if (x.isIntersecting) { ob.unobserve(x.target); run(x.target); } }), { threshold: 0.4 });
    nums.forEach((el) => ob.observe(el));
  })();

  /* ---------------- Donate ---------------- */
  $$("[data-don]").forEach((b) => b.addEventListener("click", () => {
    $$("[data-don]").forEach((x) => x.classList.toggle("on", x === b));
    $$("[data-pane]").forEach((p) => { p.hidden = p.dataset.pane !== b.dataset.don; });
  }));
  $$("[data-amt]").forEach((b) => b.addEventListener("click", () => {
    $$("[data-amt]").forEach((x) => x.classList.toggle("on", x === b));
    const p = $(".don-pick"); if (p) p.textContent = "৳" + b.dataset.amt;
  }));
  $$("[data-copy]").forEach((b) => b.addEventListener("click", () => {
    const done = () => { b.classList.add("done"); const t = b.innerHTML; b.textContent = "✓"; setTimeout(() => { b.classList.remove("done"); b.innerHTML = t; }, 1400); };
    if (navigator.clipboard) navigator.clipboard.writeText(b.dataset.copy).then(done, () => {}); else done();
  }));

  /* ---------------- Guide tabs ---------------- */
  const gTabs = $$("[data-g]");
  function openGuide(key, focus) {
    gTabs.forEach((t) => { const on = t.dataset.g === key; t.classList.toggle("on", on); t.setAttribute("aria-selected", on ? "true" : "false"); t.tabIndex = on ? 0 : -1; if (on && focus) t.focus(); });
    $$("[data-gp]").forEach((p) => { p.hidden = p.dataset.gp !== key; });
  }
  gTabs.forEach((t, i) => {
    t.addEventListener("click", () => openGuide(t.dataset.g));
    // arrow keys move between topics (keyboard, TV remote)
    t.addEventListener("keydown", (e) => {
      const d = { ArrowDown: 1, ArrowRight: 1, ArrowUp: -1, ArrowLeft: -1 }[e.key];
      if (!d) return;
      e.preventDefault();
      openGuide(gTabs[(i + d + gTabs.length) % gTabs.length].dataset.g, true);
    });
  });
  // "How to install" links open the right topic before scrolling to the guide
  $$("[data-open-guide]").forEach((a) => a.addEventListener("click", () => openGuide(a.dataset.openGuide)));

  $$("[data-year]").forEach((el) => (el.textContent = new Date().getFullYear()));

  /* ---------------- Download links ---------------- */
  function setDownload(url) {
    $$("a[data-download]").forEach((a) => {
      a.href = url;
      if (/\.apk$/i.test(url)) a.setAttribute("download", "Cinedor.apk");
    });
  }
  setDownload(FALLBACK);
  fetch(RELEASES, { headers: { Accept: "application/vnd.github+json" } })
    .then((r) => (r.ok ? r.json() : Promise.reject(r.status)))
    .then((rel) => {
      const apk = (rel.assets || []).find((a) => /\.apk$/i.test(a.name));
      if (apk) setDownload(apk.browser_download_url);
      const v = (rel.name || rel.tag_name || "").replace(/^Cinedor\s*/i, "").trim();
      if (v) {
        $$("[data-version]").forEach((el) => (el.textContent = v.startsWith("v") ? v : "v" + v));
        $$("[data-version-long]").forEach((el) => (el.textContent = "Version " + v.replace(/^v/, "")));
      }
      if (apk && apk.size) {
        const mb = Math.round(apk.size / 1048576);
        $$("[data-size]").forEach((el) => (el.textContent = mb + " MB · Android 7.0+"));
      }
    })
    .catch(() => {});

  // The TV app has its own release. Its title carries the version ("Cinedor TV 1.0.77");
  // until that is so, the number written in the page stays.
  fetch("https://api.github.com/repos/" + REPO + "/releases/tags/tv-latest", { headers: { Accept: "application/vnd.github+json" } })
    .then((r) => (r.ok ? r.json() : Promise.reject(r.status)))
    .then((rel) => {
      const apk = (rel.assets || []).find((a) => /\.apk$/i.test(a.name));
      const v = (/\d+\.\d+\.\d+/.exec(rel.name || "") || [])[0];
      if (v) $$("[data-tv-version]").forEach((el) => (el.textContent = "v" + v));
      if (!apk) return;
      if (apk.size) $$("[data-tv-size]").forEach((el) => (el.textContent = Math.round(apk.size / 1048576) + " MB"));
      // "New" for 30 days after a TV release
      const old = Date.now() - Date.parse(apk.updated_at) > 30 * 864e5;
      $$("[data-tv-new]").forEach((el) => (el.hidden = old));
    })
    .catch(() => {});

  /* ---------------- QR (computers) ---------------- */
  window.addEventListener("load", () => {
    const box = $("#qr");
    if (!box || !window.QRCode || getComputedStyle(box.parentElement).display === "none") return;
    new window.QRCode(box, { text: location.origin + "/", width: 96, height: 96, colorDark: "#12060c", colorLight: "#ffffff", correctLevel: window.QRCode.CorrectLevel.M });
  });

  /* ---------------- Posters ---------------- */
  const PAL = [["#ff8a5b", "#7a1a2a"], ["#6dd5ed", "#1f3c88"], ["#f6d365", "#c0392b"], ["#a18cd1", "#3b1f5f"], ["#43e97b", "#136a3a"], ["#fa709a", "#7b1e3a"], ["#30cfd0", "#330867"], ["#f093fb", "#a3215b"]];
  const grad = (i) => "linear-gradient(160deg," + PAL[i % 8][0] + "," + PAL[i % 8][1] + ")";
  const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));

  // The background is painted ONCE into a tiny canvas and stretched to the screen.
  // Stretching a small picture gives a free, natural blur, so the phone never has to
  // re-blur anything while scrolling.
  function paintBg(items) {
    const c = $("#bgCanvas");
    // match the screen's shape so the picture is never stretched into streaks
    const W = 200, H = Math.round(200 * Math.min(2.4, Math.max(0.45, window.innerHeight / window.innerWidth)));
    c.width = W; c.height = H;
    const ctx = c.getContext("2d");
    const list = items.slice(0, 24);
    if (!list.length) return;
    const imgs = list.map((it) => { const im = new Image(); im.decoding = "async"; im.src = IMG + "w92" + it.poster_path; return im; });
    let done = 0;
    const draw = () => {
      const src = document.createElement("canvas");
      src.width = W; src.height = H;
      const s = src.getContext("2d");
      s.fillStyle = "#2a0812"; s.fillRect(0, 0, W, H);
      s.save(); s.translate(W / 2, H / 2); s.rotate(-0.17);
      const cw = 30, ch = 45, gap = 5;
      const cols = Math.ceil((W * 1.4) / (cw + gap)) + 1, rows = Math.ceil((H * 1.4) / (ch + gap)) + 1;
      for (let r = 0; r < rows; r++) for (let k = 0; k < cols; k++) {
        const im = imgs[(r * cols + k) % imgs.length];
        if (im.complete && im.naturalWidth) s.drawImage(im, (k - cols / 2) * (cw + gap), (r - rows / 2) * (ch + gap), cw, ch);
      }
      s.restore();
      ctx.clearRect(0, 0, W, H);
      if ("filter" in ctx) { ctx.filter = "blur(6px) saturate(2.1) brightness(0.95) contrast(1.1)"; ctx.drawImage(src, -10, -10, W + 20, H + 20); ctx.filter = "none"; }
      else {
        // no canvas filter (older Safari): shrink further, then stretch = blur
        const t = document.createElement("canvas"); t.width = 34; t.height = Math.round(34 * H / W);
        t.getContext("2d").drawImage(src, 0, 0, t.width, t.height);
        ctx.globalAlpha = 0.95; ctx.drawImage(t, 0, 0, W, H); ctx.globalAlpha = 1;
      }
      c.classList.add("ready");
    };
    let timer = setTimeout(draw, 3500);
    imgs.forEach((im) => {
      const fin = () => { if (++done === imgs.length) { clearTimeout(timer); draw(); } };
      im.onload = fin; im.onerror = fin;
    });
  }

  const bgUrl = (it, size) => (it && it.poster_path ? "url(" + IMG + size + it.poster_path + ")" : "");
  const tiles = (list, size, offset) => list.map((it, i) => {
    const b = bgUrl(it, size) || grad(i + (offset || 0));
    return '<i style="background-image:' + b + '"></i>';
  }).join("");

  // the glass phone and TV in the hero show real posters
  function fillStage(items) {
    const pick = (from, n) => { const out = []; for (let i = 0; i < n; i++) out.push(items.length ? items[(from + i) % items.length] : null); return out; };
    const tvRail = $("[data-tv-rail]"); if (tvRail) tvRail.innerHTML = tiles(pick(2, 8), "w154", 2);
    const r1 = $("[data-ph-row]"); if (r1) r1.innerHTML = tiles(pick(10, 4), "w154", 10);
    const r2 = $("[data-ph-row2]"); if (r2) r2.innerHTML = tiles(pick(14, 4), "w154", 14);
    const wide = items.find((x) => x.backdrop_path);
    const tvHero = $("[data-tv-hero]"); if (tvHero && wide) tvHero.style.backgroundImage = "url(" + IMG + "w780" + wide.backdrop_path + ")";
    const phHero = $("[data-ph-hero]"); if (phHero && items[1]) phHero.style.backgroundImage = bgUrl(items[1], "w342");
  }

  // endless poster band (the list is drawn twice so the loop has no seam)
  function fillBand(items) {
    const box = $("#mq"); if (!box) return;
    const list = items.length ? items.slice(0, 20) : new Array(12).fill(null);
    const one = tiles(list, "w185", 0);
    box.innerHTML = one + one;
  }

  function fillFinal(items) {
    const box = $("[data-final]"); if (!box) return;
    const list = []; for (let i = 0; i < 24; i++) list.push(items.length ? items[(i * 3) % items.length] : null);
    box.innerHTML = tiles(list, "w154", 3);
  }

  function fillRail(items) {
    const top = items.slice(0, 10);
    if (!top.length) { $("#trending").style.display = "none"; return; }
    $("#rail").innerHTML = top.map((it, i) => {
      const title = esc(it.title || it.name || "");
      const year = (it.release_date || it.first_air_date || "").slice(0, 4);
      const type = it.media_type === "tv" ? "Series" : "Movie";
      const rate = it.vote_average ? it.vote_average.toFixed(1) : "";
      return '<a class="card" href="#get" aria-label="' + title + '"><div class="poster" style="background-image:' + grad(i) + '"><img src="' + IMG + (window.innerWidth < 640 ? "w185" : "w342") + String(it.poster_path || "").replace(/[^\w./-]/g, "") + '" alt="" loading="lazy" decoding="async">' +
        '<span class="num glass-chip">' + (i + 1) + "</span>" +
        (rate ? '<span class="rate glass-chip"><svg class="ic"><use href="#i-star"/></svg>' + rate + "</span>" : "") +
        "</div><h4>" + title + "</h4><small>" + type + (year ? " · " + year : "") + "</small></a>";
    }).join("");
  }

  let posters = [];
  fillStage([]); fillBand([]); fillFinal([]);
  Promise.all([1, 2].map((p) => fetch(TMDB + p).then((r) => (r.ok ? r.json() : { results: [] })).catch(() => ({ results: [] }))))
    .then((pages) => {
      posters = pages.flatMap((p) => p.results || []).filter((x) => x.poster_path && (x.media_type === "movie" || x.media_type === "tv"));
      if (!posters.length) { fillRail([]); return; }
      paintBg(posters.slice(10).concat(posters.slice(0, 10)));
      fillStage(posters);
      fillBand(posters.slice(0, 10).concat(posters.slice(20, 30)));
      fillFinal(posters);
      fillRail(posters);
      const bd = posters.find((x) => x.backdrop_path);
      if (bd) $("[data-backdrop]").style.backgroundImage = "url(" + IMG + "w780" + bd.backdrop_path + ")";
    });

  $$("[data-scroll]").forEach((b) => b.addEventListener("click", () => {
    const rail = $("#rail");
    rail.scrollBy({ left: Number(b.dataset.scroll) * rail.clientWidth * 0.8, behavior: "smooth" });
  }));

  /* ---------------- Glass tilts toward the pointer ---------------- */
  if (window.matchMedia("(hover: hover)").matches && !document.documentElement.classList.contains("lite")) {
    $$(".feat, .dev").forEach((el) => {
      el.addEventListener("pointermove", (e) => {
        const r = el.getBoundingClientRect();
        const x = (e.clientX - r.left) / r.width - 0.5, y = (e.clientY - r.top) / r.height - 0.5;
        el.style.transform = "perspective(900px) rotateX(" + (-y * 5) + "deg) rotateY(" + (x * 6) + "deg) translateY(-4px)";
      });
      el.addEventListener("pointerleave", () => { el.style.transform = ""; });
    });
  }

  /* ---------------- Reveal + tab bar highlight ---------------- */
  if ("IntersectionObserver" in window) {
    const els = $$(".sec-head, .feat, .faq details, .final, .shelf, .stats, .dev, .why-card, .donate, .guide");
    els.forEach((el) => el.classList.add("reveal"));
    const io = new IntersectionObserver((entries) => {
      entries.forEach((en) => { if (en.isIntersecting) { en.target.classList.add("in"); io.unobserve(en.target); } });
    }, { rootMargin: "0px 0px -8% 0px" });
    els.forEach((el) => io.observe(el));

    const tabs = $$(".tabbar a[href^='#']");
    const spy = new IntersectionObserver((entries) => {
      entries.forEach((en) => {
        if (!en.isIntersecting) return;
        const id = en.target.id === "get" ? "top" : en.target.id;
        tabs.forEach((t) => t.classList.toggle("on", t.getAttribute("href") === "#" + id));
      });
    }, { rootMargin: "-45% 0px -50% 0px" });
    ["get", "trending", "features", "devices", "guide", "faq"].forEach((id) => { const el = document.getElementById(id); if (el) spy.observe(el); });
  }

  /* ---------------- Telegram / Facebook from the Admin app ---------------- */
  fetch(CONFIG)
    .then((r) => (r.ok ? r.json() : Promise.reject()))
    .then((doc) => {
      const json = doc.fields && doc.fields.json && doc.fields.json.stringValue;
      if (!json) return;
      const c = JSON.parse(json).community || {};
      const box = $("[data-social]");
      const add = (url, label, icon) => {
        if (!url || !/^https?:\/\//.test(url)) return;
        const a = document.createElement("a");
        a.href = url; a.target = "_blank"; a.rel = "noopener";
        a.className = "s-" + icon;
        a.innerHTML = '<svg class="ic"><use href="#i-' + icon + '"/></svg>' + label;
        box.appendChild(a);
      };
      add(c.buttonUrl, "Telegram", "telegram");
      add(c.secondaryUrl, "Facebook", "facebook");
    })
    .catch(() => {});
})();
