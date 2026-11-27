#!/usr/bin/env bash
# Run ONCE on the VPS (as root) to create /opt/trading-platform/.env with fresh secrets.
# The generated dashboard password is written to /root/trading-admin-password.txt (mode 600)
# so it never appears in a terminal transcript. Read it, sign in, then delete the file.
set -euo pipefail
DIR=/opt/trading-platform
ENV="$DIR/.env"
USERNAME="${1:-admin}"

if [[ -f "$ENV" ]]; then
  echo "$ENV already exists; not overwriting." >&2
  exit 1
fi

umask 077
PASSWORD="$(openssl rand -base64 18 | tr -d '/+=' | cut -c1-20)"
cat > "$ENV" <<CONF
DB_USER=trading
DB_PASSWORD=$(openssl rand -hex 24)
TRADING_MODE=PAPER

KITE_API_KEY=
KITE_API_SECRET=

APP_ENCRYPTION_KEY=$(openssl rand -base64 32)

ADMIN_USERNAME=$USERNAME
ADMIN_PASSWORD=$PASSWORD

COOKIE_SECURE=true
CONF
printf 'username: %s\npassword: %s\n' "$USERNAME" "$PASSWORD" > /root/trading-admin-password.txt
echo "Created $ENV and /root/trading-admin-password.txt"
