#!/usr/bin/env bash
# Angel One blocks some cloud IPs (e.g. DigitalOcean). Run this on a machine that can reach Angel:
# it downloads the public stock list and copies it to the server, then restarts the backend to load it.
# Usage: deploy/upload-stock-list.sh root@<server-ip>
set -euo pipefail
SERVER=${1:?usage: $0 root@<server-ip>}
URL=https://margincalculator.angelbroking.com/OpenAPI_File/files/OpenAPIScripMaster.json
TMP=$(mktemp)
trap 'rm -f "$TMP"' EXIT

curl -fsS --max-time 180 -o "$TMP" "$URL"
# a truncated or error download must not replace a good list
python3 -c 'import json,sys; d=json.load(open(sys.argv[1])); assert isinstance(d,list) and len(d)>10000, len(d)' "$TMP"

ssh "$SERVER" 'mkdir -p /opt/tradedesk/data'
scp -q "$TMP" "$SERVER:/opt/tradedesk/data/scrip-master.json.new"
ssh "$SERVER" 'cd /opt/tradedesk && chmod 644 data/scrip-master.json.new && mv data/scrip-master.json.new data/scrip-master.json \
  && docker compose -f docker-compose.prod.yml restart backend'
echo "Stock list uploaded; the backend loads it as it starts."
