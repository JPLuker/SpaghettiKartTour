#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "$0")"
if [[ -e .env.droplet ]]; then
  printf '%s\n' '.env.droplet already exists. Edit it in place; nothing was changed.' >&2
  exit 1
fi

IFS= read -r -p 'Discord Application ID: ' app
IFS= read -r -p 'Discord Public Key: ' key
IFS= read -rs -p 'GitHub fine-grained Issues token (Enter to set it later): ' token
printf '\n'
[[ "$app" =~ ^[0-9]{16,22}$ ]] || { echo 'Invalid Discord Application ID'; exit 1; }
[[ "$key" =~ ^[0-9a-fA-F]{64}$ ]] || { echo 'Invalid Discord Public Key'; exit 1; }
[[ -z "$token" || "$token" =~ ^github_pat_[A-Za-z0-9_]+$ ]] ||
  { echo 'Use a fine-grained GitHub token for only this repo, with Issues read/write.'; exit 1; }

umask 077
(
  set -C
  printf 'DISCORD_APPLICATION_ID=%s\nDISCORD_PUBLIC_KEY=%s\nGITHUB_ISSUES_TOKEN=%s\nDISCORD_GUILD_ID=1581364801115004957\nDISCORD_ISSUES_CHANNEL_ID=1581365039925960775\nREPORTS_ENABLED=false\n' \
    "$app" "$key" "$token" > .env.droplet
)
printf '%s\n' 'Saved .env.droplet with public issue reporting disabled.'
