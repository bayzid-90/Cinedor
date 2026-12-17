// /dl when the browser does not use sw.js (some phones hand downloads to their own download
// manager): send the visitor straight to the film host's file. A redirect only; no file passes here.
const HOSTS = /(^|\.)movielinkbdcdn\d*\.workers\.dev$|(^|\.)xdl\./i;

export default async (request) => {
  const u = new URL(request.url).searchParams.get("u") || "";
  let host = "";
  try { const x = new URL(u); if (x.protocol === "https:") host = x.hostname; } catch (e) {}
  if (!host || !HOSTS.test(host)) return new Response("Not allowed", { status: 403 });
  return new Response(null, { status: 302, headers: { Location: u, "Cache-Control": "no-store" } });
};

export const config = { path: "/dl" };
