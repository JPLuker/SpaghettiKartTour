#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"

[[ "$EUID" == 0 ]] || { echo 'Run with sudo.' >&2; exit 1; }
for dest in /etc/skt-issues-gateway.env /etc/systemd/system/skt-issues-gateway.service /opt/skt-issues-gateway; do
    if [[ -e "$dest" ]]; then
        echo "Already exists: $dest. Stopping without overwriting the existing setup." >&2
        exit 1
    fi
done

config=.env.droplet
[[ -r "$config" ]] || { echo 'Run configure-droplet.sh first.' >&2; exit 1; }
value() { sed -n "s/^$1=//p" "$config"; }
app="$(value DISCORD_APPLICATION_ID)"
guild="$(value DISCORD_GUILD_ID)"
channel="$(value DISCORD_ISSUES_CHANNEL_ID)"
token="$(value GITHUB_ISSUES_TOKEN)"
for id in "$app" "$guild" "$channel"; do
    [[ "$id" =~ ^[0-9]{16,22}$ ]] || { echo 'Invalid or missing Discord ID.' >&2; exit 1; }
done
if [[ -z "$token" ]]; then
    IFS= read -rs -p 'GitHub fine-grained Issues token: ' token
    printf '\n'
fi
[[ "$token" =~ ^github_pat_[A-Za-z0-9_]+$ ]] || { echo 'A GitHub fine-grained token is required.' >&2; exit 1; }
IFS= read -rs -p 'Discord bot token (your dedicated SKT app): ' bot
printf '\n'
[[ "$bot" =~ ^[A-Za-z0-9_.-]{20,200}$ ]] || { echo 'Invalid Discord bot token format.' >&2; exit 1; }

stage="$(mktemp -d /opt/.skt-issues.XXXXXXXX)"
trap 'rm -rf -- "$stage"' EXIT
chmod 0755 "$stage"
python3 -m venv "$stage/venv"
"$stage/venv/bin/python" -m pip install --disable-pip-version-check -r gateway-requirements.txt
install -m 0644 gateway.py announcements.py "$stage/"
mv -T -- "$stage" /opt/skt-issues-gateway
umask 077
(set -C; printf 'DISCORD_APPLICATION_ID=%s\nDISCORD_GUILD_ID=%s\nDISCORD_ISSUES_CHANNEL_ID=%s\nGITHUB_ISSUES_TOKEN=%s\nDISCORD_BOT_TOKEN=%s\nREPORTS_ENABLED=false\n' \
    "$app" "$guild" "$channel" "$token" "$bot" > /etc/skt-issues-gateway.env)
unset token bot
install -m 0644 skt-issues-gateway.service /etc/systemd/system/skt-issues-gateway.service
systemctl daemon-reload
systemctl enable --now skt-issues-gateway.service
printf '%s\n' 'Service started with public reporting disabled. Run /report in #issues to check it.'
