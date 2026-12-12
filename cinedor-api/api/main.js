// Cinedor API on Vercel: Server 1 (/api/v1/*), Server 2 (/s2/*) and /key (shows a key's plan).
// vercel.json sends those paths here with __r (which server) and __p (the rest of the path).
globalThis.caches ??= { default: { match: async () => undefined, put: async () => {} } };
import server1 from "../lib/server1.js";
import server2 from "../lib/server2.js";
import { check } from "../lib/keys.js";

const CORS = {
  "access-control-allow-origin": "*",
  "access-control-allow-headers": "x-api-key, content-type",
  "access-control-allow-methods": "GET, OPTIONS",
};

const json = (body, status = 200, extra = {}) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", ...CORS, ...extra },
  });

export async function OPTIONS() {
  return new Response(null, { status: 204, headers: CORS });
}

export async function GET(request) {
  const url = new URL(request.url);
  const which = url.searchParams.get("__r") || "";
  const rest = (url.searchParams.get("__p") || "").replace(/^\/+/, "");
  url.searchParams.delete("__r");
  url.searchParams.delete("__p");

  const key = check(request, url, process.env);
  if (!key.ok) return json({ ok: false, error: key.error }, key.status);
  if (which === "key") return json({ ok: true, ...key.info });

  // The key never goes further than here.
  url.searchParams.delete("apiKey");
  url.searchParams.delete("api_key");
  const query = url.searchParams.toString();
  const ctx = { waitUntil() {} };

  let res;
  if (which === "s1") {
    const inner = new Request(`https://local/api/v1/${rest}${query ? "?" + query : ""}`);
    res = await server1.fetch(inner, { API_KEYS: "" }, ctx);
  } else if (which === "s2") {
    const inner = new Request(`https://local/${rest}${query ? "?" + query : ""}`);
    res = await server2.fetch(inner);
  } else {
    return json({ ok: false, error: "Not found" }, 404);
  }

  // Same answers for one minute come from Vercel's cache instead of MovieBox.
  const headers = new Headers(res.headers);
  for (const [k, v] of Object.entries(CORS)) headers.set(k, v);
  const cacheable = res.status === 200 && !/(^|\/)(stream|status|health|diag)$/.test(rest);
  headers.set("cache-control", cacheable ? "public, max-age=0, s-maxage=60, stale-while-revalidate=120" : "no-store");
  return new Response(res.body, { status: res.status, headers });
}
