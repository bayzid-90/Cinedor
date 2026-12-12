# Cinedor API (PHP)

তোমার নিজের API, CinePulse এর মতো। যেকোনো cPanel PHP Hosting এ চলে।
Cloudflare এর মতো MovieBox এটাকে আটকায় না।

- `/` : Status পেজ। কোন server চলছে, কোনটায় সমস্যা, আর কেন।
- `/api/v1/...` : Server 1 (MovieBox): home, trending, search, details, stream, captions … অ্যাপ যা চায় সব।
- `/key` : যে key পাঠাবে তার plan আর কত দিন বাকি দেখায়।
- `/key/new` : ব্রাউজার থেকে নতুন key বানায় (পাসওয়ার্ড লাগে)।

Server 2 (MovieLinkBD) এখন যেমন Cloudflare এ ভালো চলতেছে, তেমনই থাকবে।

## কী লাগবে

- টাকা দিয়ে কেনা PHP Hosting (cPanel / Hostinger / Namecheap / দেশি যেকোনো)।
- PHP 8.0 বা নতুন, আর curl চালু (প্রায় সব Hosting এ থাকে)।
- **ফ্রি Hosting (InfinityFree, 000webhost টাইপ) এ চলবে না।** ওরা অ্যাপের অনুরোধ আটকায়।

## Online করার নিয়ম

1. এই `cinedor-api-php` ফোল্ডারের **ভেতরের সব ফাইল** একটা zip করো (`.htaccess` সহ, এটা লুকানো ফাইল)।
2. Hosting এর **File Manager** খুলো। `public_html` এ যাও।
   - পুরা ডোমেইন API এর জন্য হলে `public_html` এর ভেতরেই রাখো।
   - নাহলে একটা ফোল্ডার বানাও, যেমন `public_html/api`।
3. zip টা Upload করে **Extract** করো।
4. ব্রাউজারে সাইট খুলো (যেমন `https://তোমারডোমেইন.com/api`)। Status পেজ আসবে।
   "Server 1 · Cinedor API" এর ৩টা সবুজ হলে ঠিক আছে।
5. Admin অ্যাপ খুলো: **Settings → Content → Server 1 (Cinedor API)** এ ওই লিংক বসাও।
   অ্যাপ নিজে থেকেই নতুন API আগে ব্যবহার করবে। এটা বন্ধ থাকলে আগের মতো চলবে।

সাব-ডোমেইন চাইলে (যেমন `api.তোমারডোমেইন.com`): cPanel → Domains → Subdomain বানাও, তারপর ওটার ফোল্ডারে ফাইল গুলা রাখো।

## API key (ইচ্ছা হলে)

`config.php` তে কিছু না বসালে API খোলা থাকে, key লাগে না।

অন্য কাউকে দিতে চাইলে:

1. File Manager এ `config.php` খুলে **Edit** করো। `admin_password` এ একটা কঠিন পাসওয়ার্ড দাও।
2. ব্রাউজারে খুলো:
   `https://তোমারসাইট/key/new?plan=monthly&name=Rahim&admin=তোমার-পাসওয়ার্ড`
   - plan: `trial` (৩ দিন), `monthly` (৩০ দিন), `lifetime` (সবসময়)।
3. যে লাইন দিবে (`copy_this_line_into_config_php`) সেটা `config.php` এর `'keys' => [ ... ]` এর ভেতরে বসাও। Save করো।
4. key বন্ধ করতে ওই লাইনে `'paused' => true` করো। মেয়াদ শেষ হলে নিজে থেকেই বন্ধ হয়।
5. key চালু করলে নিজের অ্যাপের জন্যও একটা `lifetime` key বানাও। সেটা Admin এর Server 1 কার্ডের key ঘরে বসাও।

key পাঠানোর নিয়ম: header `x-api-key: <key>`, অথবা লিংকের শেষে `?apiKey=<key>`।

ভুল key দিলে এই উত্তর আসে: key নাই (401), key ভুল / Pause / মেয়াদ শেষ (403)।

## জেনে রাখো

- একই অনুরোধ ১ মিনিটের মধ্যে আবার আসলে `cache` ফোল্ডার থেকে সাথে সাথে উত্তর দেয়। এতে MovieBox কে বার বার জিজ্ঞেস করতে হয় না। সময় বদলাতে `config.php` এর `cache_seconds` বদলাও।
- ভিডিওর লিংক (stream) কখনো cache হয় না, সবসময় নতুন আসে।
- `cache` ফোল্ডারে লেখার অনুমতি থাকতে হবে (সাধারণত থাকে)।
- Hosting `.htaccess` না মানলে (nginx), লিংক এমন করে কাজ করবে: `index.php?route=api/v1/search&q=avatar`।
