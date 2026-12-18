#!/usr/bin/env bash
set -euo pipefail
cd /opt/litetalk/deploy

echo '== Preflight: Docker and port =='
docker --version
docker compose version
if ss -ltn '( sport = :3187 )' | grep -q LISTEN; then
  echo 'ERROR: port 3187 is already in use. Stop and inspect; do not continue.'
  exit 1
fi

if [ ! -f .env ]; then
  echo 'ERROR: .env missing. Copy .env.example and set strong secrets first.'
  exit 1
fi

echo '== Starting only LiteTalk Compose project =='
docker compose -p litetalk up -d --build

echo '== Health check =='
for i in $(seq 1 30); do
  if curl -fsS http://127.0.0.1:3187/health; then
    echo
    exit 0
  fi
  sleep 2
done
docker compose -p litetalk logs --tail=100 app
exit 1
