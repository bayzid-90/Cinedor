// Cinedor API keys.
//
// Set in Vercel → Project → Settings → Environment Variables (then Redeploy):
//   API_KEYS       plain keys, comma separated: never expire, never paused.
//   API_KEYS_JSON  keys with a plan, one object each, for example
//                  [{"key":"cd_live_ab12…","name":"Rahim","plan":"monthly","expires":"2027-01-12","paused":false}]
//                  plan: trial | monthly | lifetime. "expires" is a date (YYYY-MM-DD); lifetime needs none.
//                  "paused": true stops a key at once without deleting it.
// With neither set, the API is open (no key needed).

function list(env) {
  const out = [];
  for (const k of String(env.API_KEYS || "").split(",").map((s) => s.trim()).filter(Boolean)) {
    out.push({ key: k, name: "", plan: "lifetime", expires: "", paused: false });
  }
  const raw = String(env.API_KEYS_JSON || "").trim();
  if (raw) {
    let arr = [];
    try { arr = JSON.parse(raw); } catch { arr = []; }
    for (const o of Array.isArray(arr) ? arr : []) {
      if (o && typeof o.key === "string" && o.key.trim()) {
        out.push({
          key: o.key.trim(),
          name: String(o.name || ""),
          plan: String(o.plan || "monthly").toLowerCase(),
          expires: String(o.expires || ""),
          paused: o.paused === true,
        });
      }
    }
  }
  return out;
}

export function keysEnabled(env) {
  return list(env).length > 0;
}

export function sentKey(request, url) {
  return (
    request.headers.get("x-api-key") ||
    url.searchParams.get("apiKey") ||
    url.searchParams.get("api_key") ||
    ""
  ).trim();
}

function daysLeft(expires, now) {
  if (!expires) return null;
  const end = Date.parse(expires.length === 10 ? expires + "T23:59:59Z" : expires);
  if (Number.isNaN(end)) return null;
  return Math.ceil((end - now) / 86400000);
}

/** { ok, status, error?, info? } for the key sent with this request. */
export function check(request, url, env, now = Date.now()) {
  if (!keysEnabled(env)) return { ok: true, status: 200, info: { plan: "open" } };
  const key = sentKey(request, url);
  if (!key) return { ok: false, status: 401, error: "API key missing. Send it in the x-api-key header or ?apiKey=." };
  const found = list(env).find((k) => k.key === key);
  if (!found) return { ok: false, status: 403, error: "This API key is not valid." };
  if (found.paused) return { ok: false, status: 403, error: "This API key is paused." };
  const left = found.plan === "lifetime" ? null : daysLeft(found.expires, now);
  if (left !== null && left < 0) return { ok: false, status: 403, error: "This API key has expired." };
  return {
    ok: true,
    status: 200,
    info: { name: found.name, plan: found.plan, expires: found.plan === "lifetime" ? "" : found.expires, daysLeft: left },
  };
}
