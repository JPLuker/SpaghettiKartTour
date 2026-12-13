#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"

config=/etc/skt-issues-gateway.env
app=/opt/skt-issues-gateway
channel=${1:-}
backfill=${2:-}
[[ "$EUID" == 0 && "$channel" =~ ^[0-9]{16,22}$ && "$#" -le 2 ]] || { echo 'Usage: sudo bash enable-announcements.sh CHANNEL_ID [MISSED_PUBLIC_TAG]' >&2; exit 1; }
[[ -z "$backfill" || "$backfill" =~ ^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$ ]] || { echo 'Invalid release tag.' >&2; exit 1; }
[[ -s "$config" && -x "$app/venv/bin/python" ]] || { echo 'Set up the gateway bot first.' >&2; exit 1; }

"$app/venv/bin/python" -c 'import ast,pathlib; [ast.parse(pathlib.Path(n).read_text()) for n in ("gateway.py","announcements.py")]'
install -m 0644 gateway.py announcements.py "$app/"
umask 077
tmp="$(mktemp /etc/.skt-issues-gateway.XXXXXXXX)"
trap 'rm -f -- "$tmp"' EXIT
sed -e '/^DISCORD_ANNOUNCEMENTS_CHANNEL_ID=/d' -e '/^DISCORD_ANNOUNCEMENTS_BACKFILL_TAG=/d' "$config" > "$tmp"
printf '\nDISCORD_ANNOUNCEMENTS_CHANNEL_ID=%s\n' "$channel" >> "$tmp"
if [[ -n "$backfill" ]]; then
    printf 'DISCORD_ANNOUNCEMENTS_BACKFILL_TAG=%s\n' "$backfill" >> "$tmp"
fi
mv -f -- "$tmp" "$config"
systemctl restart skt-issues-gateway.service
if [[ -n "$backfill" ]]; then
    printf 'Restarted the SKT bot. Only the requested tag can be backfilled: %s\n' "$backfill"
else
    echo 'Restarted the SKT bot. Backfill is off.'
fi
