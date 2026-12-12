#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"

config=/etc/skt-issues-gateway.env
app=/opt/skt-issues-gateway
channel=${1:-}
[[ "$EUID" == 0 && "$channel" =~ ^[0-9]{16,22}$ ]] || { echo 'Usage: sudo bash enable-announcements.sh CHANNEL_ID' >&2; exit 1; }
[[ -s "$config" && -x "$app/venv/bin/python" ]] || { echo 'Set up the gateway bot first.' >&2; exit 1; }

"$app/venv/bin/python" -c 'import ast,pathlib; [ast.parse(pathlib.Path(n).read_text()) for n in ("gateway.py","announcements.py")]'
install -m 0644 gateway.py announcements.py "$app/"
umask 077
tmp="$(mktemp /etc/.skt-issues-gateway.XXXXXXXX)"
trap 'rm -f -- "$tmp"' EXIT
sed '/^DISCORD_ANNOUNCEMENTS_CHANNEL_ID=/d' "$config" > "$tmp"
printf '\nDISCORD_ANNOUNCEMENTS_CHANNEL_ID=%s\n' "$channel" >> "$tmp"
mv -f -- "$tmp" "$config"
systemctl restart skt-issues-gateway.service
echo 'Restarted the SKT bot. No past releases will be posted.'
