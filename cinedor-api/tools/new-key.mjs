// Makes a new API key line for API_KEYS_JSON.
//   node tools/new-key.mjs trial  "Name"     -> 3 days
//   node tools/new-key.mjs monthly "Name"    -> 30 days
//   node tools/new-key.mjs lifetime "Name"   -> never ends
import { randomBytes } from "node:crypto";

const plan = (process.argv[2] || "monthly").toLowerCase();
const name = process.argv[3] || "";
const days = { trial: 3, monthly: 30 }[plan];
if (!["trial", "monthly", "lifetime"].includes(plan)) {
  console.error("plan must be trial, monthly or lifetime");
  process.exit(1);
}
const key = "cd_live_" + randomBytes(18).toString("base64url");
const expires = days ? new Date(Date.now() + days * 86400000).toISOString().slice(0, 10) : "";
console.log(JSON.stringify({ key, name, plan, expires, paused: false }));
