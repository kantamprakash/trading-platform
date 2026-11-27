#!/usr/bin/env bash
# Run on the VPS to store the Kite Connect API key/secret without them appearing
# in shell history or chat:  ssh -t root@189.72.181.68 /opt/trading-platform/scripts/set-kite-keys.sh
set -euo pipefail
DIR=/opt/trading-platform
ENV="$DIR/.env"

read -rp  "Kite API key: " KEY
read -rsp "Kite API secret (hidden): " SECRET; echo
[[ "$KEY" =~ ^[A-Za-z0-9]+$ && "$SECRET" =~ ^[A-Za-z0-9]+$ ]] || { echo "Unexpected characters; aborting." >&2; exit 1; }

sed -i "s/^KITE_API_KEY=.*/KITE_API_KEY=$KEY/; s/^KITE_API_SECRET=.*/KITE_API_SECRET=$SECRET/" "$ENV"
cd "$DIR" && docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d backend
echo "Saved. Open https://trade.tekworld.tech and click Connect Zerodha."
