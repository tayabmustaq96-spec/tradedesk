#!/usr/bin/env bash
# Pull the latest code and rebuild/restart what changed. Run on the server.
set -euo pipefail
cd /opt/tradedesk
git pull --ff-only
docker compose -f docker-compose.prod.yml up -d --build
docker image prune -f >/dev/null
docker compose -f docker-compose.prod.yml ps
