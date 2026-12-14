# Cinedor Telegram Bot

A Cloudflare Worker that answers questions about the Cinedor app and finds movies and series.
It sends the poster of a title, and the button under it opens that title in the Cinedor app.

## চালু করার নিয়ম

1. **Bot বানান:** Telegram-এ `@BotFather` খুলুন। `/newbot` দিন, নাম দিন, তারপর যে **token** পাবেন সেটা কপি করুন।
   token কাউকে দেবেন না, চ্যাটেও পেস্ট করবেন না।
2. **Worker বানান:** Cloudflare Dashboard › Workers & Pages › Create › Worker খুলুন।
   নাম দিন `cinedor-bot`, তারপর `cinedor-telegram-bot.js` ফাইলের পুরো লেখা পেস্ট করে Deploy করুন।
3. **AI যোগ করুন (দরকারি):** Worker › Settings › Bindings › Add › **Workers AI**, নাম দিন `AI`।
4. **Secret দিন:** Worker › Settings › Variables and Secrets-এ দুটো Secret যোগ করুন:
   - `TELEGRAM_TOKEN`: BotFather-এর token
   - `WEBHOOK_SECRET`: নিজে বানানো লম্বা একটা লেখা (শুধু অক্ষর, সংখ্যা, `_` আর `-`)
   - Cinedor 1-এর জন্য (দরকারি): Variable `SERVER1_URL` = তোমার PHP Cinedor API-এর লিংক (Admin-এ Server 1 ঘরে যেটা বসাও)।
     ওই API-তে key চালু থাকলে Secret `SERVER1_KEY` = নিজের একটা key। না দিলে Bot-এ Cinedor 1 থাকবে না।
5. **জোড়া লাগান:** ব্রাউজারে একবার এই লিংকটা খুলুন:
   `https://cinedor-bot.<আপনার-account>.workers.dev/setup?key=<WEBHOOK_SECRET>`
   `"ok": true` দেখালে Bot চালু হয়ে গেছে।

Wrangler দিয়েও করা যায়: এই ফোল্ডারে `wrangler deploy` চালান, তারপর `wrangler secret put TELEGRAM_TOKEN` আর
`wrangler secret put WEBHOOK_SECRET` দিন, শেষে ধাপ ৫।

## যা করে

- Cinedor 1 থেকে 5, সব Server-এ খোঁজে।
- মুভি বা সিরিজের নাম লিখলে পোস্টার পাঠায়। সাথে থাকে কোন কোন Quality (সাইজসহ), ডাব/ভাষা, সাবটাইটেল,
  সিরিজ হলে কোন Season-এ কয়টা পর্ব, আর কোন Server-এ আছে। "1080p ase?", "koyta episode?" জিজ্ঞেস করলে সরাসরি উত্তর দেয়।
- পোস্টারের বাটনে চাপ দিলে Cinedor অ্যাপে সেই মুভি বা সিরিজের পেজ খোলে।
  অ্যাপ না থাকলে ডাউনলোডের পেজ খোলে।
- গল্প বললে মুভিটা খুঁজে দেয়, সাজেশন চাইলে সাজেশন দেয়।
- অ্যাপের প্রশ্নের উত্তর দেয়: ডাউনলোড, TV-তে দেখা, সাবটাইটেল, Server ইত্যাদি।
- গ্রুপে শুধু তখনই উত্তর দেয় যখন কমান্ড দেওয়া হয়, `@bot` লিখে ডাকা হয়, অথবা Bot-এর মেসেজে রিপ্লাই দেওয়া হয়।
- 18+ কিছুতে সাহায্য করে না।

পোস্টারের বাটন অ্যাপে খোলে শুধু Cinedor অ্যাপের নতুন ভার্সনে, যেটা `cinedor://` লিংক চেনে।
