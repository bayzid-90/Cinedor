# Cinedor Telegram Bot

Cloudflare Worker. ফোন থেকেই চালু করা যায়, কোনো PC লাগবে না। Cloudflare-এর ফ্রি প্ল্যানেই চলে, আর AI-এর জন্য আলাদা কোনো key লাগে না।

## বট কী করে
- যেকোনো ভাষায় প্রশ্ন বোঝে: মুভি বা সিরিজ আছে কিনা, কোন কোয়ালিটিতে আছে, কয়টা সিজন বা এপিসোড আছে।
- উত্তর দেয় Cinedor-এর আসল ক্যাটালগ দেখে, ইউজারকে Mention করে, ইউজার যে ভাষায় লিখেছে সেই ভাষায়।
- কোনো টাইটেল না থাকলে "📩 Request" বাটন দেখায়। ইউজার Request করলে সেটা এডমিন আর মডারেটরদের গ্রুপে চলে যায়।
- এডমিন গ্রুপে Request মেসেজে Reply দিলে বট সেই উত্তর ইউজারের কাছে পৌঁছে দেয়।
- এডমিন বা মডারেটর কিছু লিখলে বট কোনো উত্তর দেয় না।
- গ্রুপের সাধারণ গল্পগুজবে চুপ থাকে। শুধু মুভি বা অ্যাপ নিয়ে প্রশ্ন হলে, অথবা বটকে Mention করলে উত্তর দেয়।

## চালু করার ধাপ
1. **বট বানানো:** Telegram-এ @BotFather → `/newbot` → নাম আর username দিন → যে **Token** দেবে সেটা কপি করে রাখুন।
   - এরপর `/setprivacy` → আপনার বট → **Disable** দিন, যাতে গ্রুপের মেসেজ বট দেখতে পায়।
2. **Worker বানানো:** dash.cloudflare.com → Workers & Pages → Create → Create Worker → নাম `cinedor-bot` → Deploy।
3. **কোড বসানো:** Edit code → আগের সব মুছে দিন → `worker.js`-এর পুরোটা পেস্ট করুন → Deploy।
4. **AI যোগ করা:** Worker → Settings → Bindings → Add → **Workers AI** → Variable name: `AI` → Save।
5. **Settings দেওয়া:** Worker → Settings → Variables and Secrets:
   - `BOT_TOKEN` (Secret) = BotFather-এর Token
   - `WEBHOOK_SECRET` (Secret) = লম্বা যেকোনো লেখা, যেমন `cinedor2026xyzabc`
   - `ADMIN_CHAT_ID` (Text) = এডমিন/মডারেটর গ্রুপের id (নিচে দেখুন)
   - `STAFF_IDS` (Text) = এডমিন আর মডারেটরদের Telegram user id, কমা দিয়ে আলাদা করে
   - `CINEDOR_API_KEY` (Secret) = অ্যাপ যে API key ব্যবহার করে
6. **Webhook সেট করা:** ব্রাউজারে খুলুন `https://cinedor-bot.<আপনার-subdomain>.workers.dev/setup?secret=<WEBHOOK_SECRET>`।
   স্ক্রিনে `"ok": true` দেখালে বট চালু।
7. **গ্রুপে যোগ করা:** বটকে আপনার Telegram গ্রুপে আর এডমিন গ্রুপে যোগ করুন।

**id কীভাবে পাবেন:** @userinfobot-কে মেসেজ দিলে আপনার user id দেখাবে। গ্রুপের id পেতে সেই বটটা গ্রুপে যোগ করুন, অথবা গ্রুপের যেকোনো মেসেজ ওই বটে Forward করুন। গ্রুপের id সাধারণত `-100` দিয়ে শুরু হয়।

Token বা Key কখনো GitHub-এ বা এই ফাইলে রাখবেন না। শুধু Cloudflare-এর Secrets-এ রাখবেন।
