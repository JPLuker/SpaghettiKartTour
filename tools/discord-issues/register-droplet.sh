#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "$0")"
[[ -r .env.droplet ]] || { echo 'Run configure-droplet.sh first.'; exit 1; }
IFS= read -rs -p 'Discord bot token: ' DISCORD_BOT_TOKEN
printf '\n'
[[ -n "$DISCORD_BOT_TOKEN" ]] || { echo 'No token entered.'; exit 1; }
export DISCORD_BOT_TOKEN
docker compose -f compose.droplet.yml run --rm -e DISCORD_BOT_TOKEN bot node /app/register.mjs
