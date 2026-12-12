// Runs the API on this computer (no Vercel needed) and checks every part once.
//   node tools/selftest.mjs
import { GET as main } from "../api/main.js";
import { GET as status } from "../api/status.js";

const call = async (fn, path, headers = {}) => {
  const r = await fn(new Request("https://local" + path, { headers }));
  const t = await r.text();
  let b = null;
  try { b = JSON.parse(t); } catch {}
  return { s: r.status, b, t };
};
let bad = 0;
const ok = (name, cond, more = "") => { console.log((cond ? "OK  " : "FAIL") + "  " + name + (more ? "  " + more : "")); if (!cond) bad++; };

let t = Date.now();
let r = await call(main, "/api/main?__r=s1&__p=search&q=avatar");
const items = (r.b && r.b.data && r.b.data.items) || [];
ok("Server 1 search", r.s === 200 && items.length > 0, `${items.length} results, ${Date.now() - t} ms`);

const it = items.find((x) => x.subjectId);
if (it) {
  t = Date.now();
  r = await call(main, `/api/main?__r=s1&__p=stream&subjectId=${it.subjectId}&detailPath=${encodeURIComponent(it.detailPath || "")}`);
  const n = (r.b && r.b.data && r.b.data.streams || []).length;
  ok("Server 1 video links", r.s === 200 && n > 0, `${n} links for "${it.title}", ${Date.now() - t} ms`);
}
t = Date.now();
r = await call(main, "/api/main?__r=s1&__p=trending");
ok("Server 1 trending", r.s === 200, `${Date.now() - t} ms`);

t = Date.now();
r = await call(main, "/api/main?__r=s2&__p=search&q=pushpa");
{
  // MovieLinkBD lets some networks in and not others, so a miss here is only a warning.
  const n = (r.b && r.b.items || []).length;
  console.log((r.s === 200 && n > 0 ? "OK  " : "WARN") + "  Server 2 search  " + (n ? `${n} results, ${Date.now() - t} ms` : (r.b && r.b.error || r.s)));
}

r = await call(status, "/api/status?check=s1-search");
ok("Status page check", r.s === 200 && r.b && r.b.ok, r.b && (r.b.info || r.b.problem));

// Keys: only when keys are set, so try with a test key list.
process.env.API_KEYS_JSON = JSON.stringify([
  { key: "k_live", plan: "monthly", expires: "2999-01-01" },
  { key: "k_paused", plan: "lifetime", paused: true },
  { key: "k_old", plan: "trial", expires: "2000-01-01" },
]);
ok("Key missing -> 401", (await call(main, "/api/main?__r=key")).s === 401);
ok("Wrong key -> 403", (await call(main, "/api/main?__r=key", { "x-api-key": "nope" })).s === 403);
ok("Paused key -> 403", (await call(main, "/api/main?__r=key", { "x-api-key": "k_paused" })).b.error.includes("paused"));
ok("Expired key -> 403", (await call(main, "/api/main?__r=key", { "x-api-key": "k_old" })).b.error.includes("expired"));
r = await call(main, "/api/main?__r=key&apiKey=k_live");
ok("Good key -> plan", r.s === 200 && r.b.plan === "monthly", JSON.stringify(r.b));
delete process.env.API_KEYS_JSON;

console.log(bad ? `\n${bad} problem(s)` : "\nAll good");
process.exit(bad ? 1 : 0);
