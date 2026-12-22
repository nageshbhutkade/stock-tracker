#!/usr/bin/env bash
# Build the backend here, copy it to the Oracle VM, and (re)start it there with HTTPS.
#
#   ./deploy/deploy-backend.sh <ssh-key-file> [user@vm-ip]
#   e.g. ./deploy/deploy-backend.sh ~/.ssh/oracle.key ubuntu@152.67.10.20
#
# The VM address defaults to the one in deploy/.env. Run configure.sh first.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
root="$(dirname "$here")"

key="${1:?usage: deploy-backend.sh <ssh-key-file> [user@vm-ip]}"
[[ -f "$here/.env" ]] || { echo "deploy/.env is missing: run deploy/configure.sh first." >&2; exit 1; }
site_host="$(grep '^SITE_HOST=' "$here/.env" | cut -d= -f2)"
target="${2:-ubuntu@$(echo "${site_host%.sslip.io}" | tr - .)}"
ssh_opts=(-i "$key" -o StrictHostKeyChecking=accept-new -o ConnectTimeout=15)

echo "1/4 Building the backend JAR (tests included)…"
(cd "$root/backend" && mvn -q -B package)
jar="$(ls "$root"/backend/target/*.jar | grep -v plain | head -1)"
cp "$jar" "$here/app.jar"

echo "2/4 Preparing the server (first time installs Docker; later runs are quick)…"
ssh "${ssh_opts[@]}" "$target" 'bash -s' < "$here/server-setup.sh"

echo "3/4 Copying files…"
scp "${ssh_opts[@]}" -q "$here/app.jar" "$here/Dockerfile" "$here/docker-compose.yml" "$here/Caddyfile" \
  "$here/.env" "$target:stock-tracker/"
rm -f "$here/app.jar"

echo "4/4 Starting the containers…"
ssh "${ssh_opts[@]}" "$target" 'cd ~/stock-tracker && chmod 600 .env && sudo docker compose up -d --build --remove-orphans && sudo docker image prune -f >/dev/null'

echo "Waiting for https://${site_host} (the first start also fetches the HTTPS certificate)…"
for _ in $(seq 1 40); do
  if curl -fsS -m 5 "https://${site_host}/actuator/health" 2>/dev/null | grep -q UP; then
    echo "Backend is live: https://${site_host}"
    exit 0
  fi
  sleep 5
done
echo "Not answering yet. Check the logs with:" >&2
echo "  ssh -i $key $target 'cd ~/stock-tracker && sudo docker compose logs --tail 80'" >&2
exit 1
