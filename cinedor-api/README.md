# Cinedor API

তোমার নিজের API, CinePulse এর মতো। Vercel এ চলে, তাই Cloudflare এর মতো MovieBox আটকায় না।

- `/` : Status পেজ। কোন server চলছে, কোনটায় সমস্যা, আর কেন।
- `/api/v1/...` : Server 1 (MovieBox): home, trending, search, details, stream, captions …
- `/s2/...` : Server 2 (MovieLinkBD): `/s2/search?q=pushpa`, `/s2/detail?path=...`
- `/key` : একটা key এর plan আর কত দিন বাকি সেটা দেখায়।

## Online করার নিয়ম (একবারই করতে হবে)

1. https://vercel.com এ GitHub দিয়ে Login করো।
2. **Add New → Project** চাপো। তারপর `Cinedor` repo টা **Import** করো।
3. **Root Directory** এ `Edit` চাপো, তারপর `cinedor-api` ফোল্ডার বেছে নাও।
4. বাকি সব যেমন আছে থাকুক। **Deploy** চাপো।
5. শেষ হলে যে লিংক দিবে (যেমন `https://cinedor-api.vercel.app`) সেটা খুলো। Status পেজে সব সবুজ হলে ঠিক আছে।
6. Admin অ্যাপ খুলো: **Settings → Content → Server 1 (Cinedor API)** এ লিংক টা বসাও। অ্যাপ নিজে থেকেই নতুন API ব্যবহার করবে। নতুন APK লাগবে না (এই আপডেটের পরের APK থেকে)।

এরপর GitHub এ যখনই এই ফোল্ডারে কিছু বদলাবে, Vercel নিজে থেকেই আবার Deploy করবে।

## API key (ইচ্ছা হলে)

কিছু না বসালে API খোলা থাকে, key লাগে না। অন্য কাউকে দিতে চাইলে key বসাও:

1. নতুন key বানাও: `node tools/new-key.mjs trial "নাম"` (৩ দিন), `monthly` (৩০ দিন), বা `lifetime` (সবসময়)।
2. Vercel → Project → **Settings → Environment Variables** এ `API_KEYS_JSON` নামে বসাও। যেমন:
   ```
   [{"key":"cd_live_…","name":"Rahim","plan":"monthly","expires":"2027-01-12","paused":false}]
   ```
3. কোনো key বন্ধ করতে `"paused": true` করো। মেয়াদ শেষ হলে নিজে থেকেই বন্ধ হয়।
4. বদলানোর পর **Deployments → Redeploy** চাপো।
5. key বসাইলে নিজের অ্যাপের জন্যও একটা key বানাও, আর সেটা Admin এর Server 1 কার্ডে বসাও।

key পাঠানোর নিয়ম: header `x-api-key: <key>`, অথবা লিংকের শেষে `?apiKey=<key>`।

ভুল key দিলে এই উত্তর আসে: key নাই (401), key ভুল / Pause / মেয়াদ শেষ (403)।

## নিজের কম্পিউটারে টেস্ট

```
cd cinedor-api
node tools/selftest.mjs
```

## জেনে রাখো

- Server 1 এর কোড `lib/server1.js`, Server 2 এর কোড `lib/server2.js`।
- Vercel Singapore এ চলে (`sin1`), বাংলাদেশ থেকে কাছে, তাই দ্রুত।
- একই অনুরোধ ১ মিনিটের মধ্যে আবার আসলে Vercel নিজের cache থেকে উত্তর দেয়, MovieBox কে আবার জিজ্ঞেস করে না।
- Vercel এর ফ্রি প্ল্যানে মাসে অনেক অনুরোধ চলে। অ্যাপের ব্যবহারকারী অনেক বাড়লে Vercel এর Usage পেজ দেখে নিও।
- MovieLinkBD (Server 2) কিছু সার্ভার থেকে bot check দেয়। Vercel থেকে না চললে Server 2 এখনকার মতো Cloudflare এই থাকবে, অ্যাপে কোনো সমস্যা হবে না।
