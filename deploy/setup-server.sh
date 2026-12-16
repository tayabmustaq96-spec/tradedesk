#!/usr/bin/env bash
# One-time setup of a fresh Ubuntu 24.04 server: Docker, firewall, swap, app checkout.
# Usage (as root): bash setup-server.sh <site-address> <server-public-ip>
set -euo pipefail
SITE=${1:?site address, e.g. 1-2-3-4.sslip.io}
PUBLIC_IP=${2:?server public IP}
APP=/opt/tradedesk

if ! command -v docker >/dev/null; then
  curl -fsSL https://get.docker.com | sh
fi

# 2 GB swap: building the Java and Node images needs more than the RAM of a small droplet
if ! swapon --show | grep -q /swapfile; then
  fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile
  echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

ufw allow OpenSSH && ufw allow 80/tcp && ufw allow 443/tcp && ufw allow 443/udp
ufw --force enable

[ -d $APP/.git ] || git clone https://github.com/tayabmustaq96-spec/tradedesk.git $APP
cd $APP

# Compose settings: a random database password generated here, never in git
if [ ! -f .env ]; then
  printf 'SITE_ADDRESS=%s\nDB_PASSWORD=%s\n' "$SITE" "$(openssl rand -hex 24)" > .env
  chmod 600 .env
fi

# App settings: live login stays closed until the owner fills in ALLOWED_CLIENT_CODES and the key
if [ ! -f backend/.env ]; then
  sed -e "s/^ANGEL_CLIENT_PUBLIC_IP=.*/ANGEL_CLIENT_PUBLIC_IP=$PUBLIC_IP/" \
      -e "s/^ALLOWED_CLIENT_CODES=.*/ALLOWED_CLIENT_CODES=CHANGE_ME/" backend/.env.example > backend/.env
  chmod 600 backend/.env
fi
echo "Server ready. Next: bash $APP/deploy/deploy.sh"
