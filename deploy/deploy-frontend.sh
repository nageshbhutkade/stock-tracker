#!/usr/bin/env bash
# Build the Angular app against the deployed backend and publish it to Cloudflare Pages.
#
#   ./deploy/deploy-frontend.sh <cloudflare-pages-project-name>
#   e.g. ./deploy/deploy-frontend.sh stock-tracker
#
# First time only: run `npx wrangler login` (opens your browser to sign in to Cloudflare).
# The backend address comes from deploy/.env (written by configure.sh).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
root="$(dirname "$here")"

project="${1:?usage: deploy-frontend.sh <pages-project-name>}"
[[ -f "$here/.env" ]] || { echo "deploy/.env is missing: run deploy/configure.sh first." >&2; exit 1; }
site_host="$(grep '^SITE_HOST=' "$here/.env" | cut -d= -f2)"

cd "$root/frontend"
cat > src/environments/environment.ts <<EOF
// Production settings, written by deploy/deploy-frontend.sh.
export const environment = {
  apiUrl: 'https://${site_host}',
  wsUrl: 'wss://${site_host}/ws',
};
EOF

echo "1/2 Building the frontend for https://${site_host}…"
npx ng build

echo "2/2 Publishing to Cloudflare Pages project '${project}'…"
npx --yes wrangler pages project create "$project" --production-branch main >/dev/null 2>&1 || true
npx --yes wrangler pages deploy dist/frontend/browser --project-name "$project" --branch main --commit-dirty=true

echo "Frontend is live: https://${project}.pages.dev"
