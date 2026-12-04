# Cinedor Server 1

Cloudflare Worker that serves the app's `/api/v1/*` endpoints from the MovieBox H5 API.

## Deploy from a phone (no PC needed)
1. dash.cloudflare.com → sign in (Chrome ⋮ → Desktop site).
2. Workers & Pages → Create → Create Worker → name `cinedor-server1` → Deploy.
3. Edit code → delete everything → paste all of `worker.js` → Deploy.
4. Open `https://cinedor-server1.<your-subdomain>.workers.dev/` — it should show `"status":"online"`.

## API key (optional)
Settings → Variables and Secrets → Add → Type **Secret**, name `API_KEYS`, value = one or more
keys separated by commas. While `API_KEYS` is not set, every request is allowed.
Never put keys in this file or in GitHub.

## Deploy from a PC
`npx wrangler deploy` inside this folder.
