#!/usr/bin/env bash
# Ships the committed code (git HEAD) to the VPS and rebuilds the stack.
# Server-only files (.env, database volume) are left untouched.
set -euo pipefail
HOST="${DEPLOY_HOST:-root@189.72.181.68}"
DIR=/opt/trading-platform

cd "$(git rev-parse --show-toplevel)"
if [[ -n "$(git status --porcelain)" ]]; then
  echo "Commit your changes first: deploy ships git HEAD." >&2
  exit 1
fi

echo "Deploying $(git rev-parse --short HEAD) to $HOST:$DIR"
git archive --format=tar HEAD | ssh "$HOST" "mkdir -p $DIR && tar -x -C $DIR"
ssh "$HOST" "cd $DIR && test -f .env || { echo 'Missing $DIR/.env (run scripts/server-init.sh once)'; exit 1; } \
  && docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d --build --remove-orphans \
  && docker image prune -f >/dev/null"
echo "Done: https://trade.tekworld.tech"
