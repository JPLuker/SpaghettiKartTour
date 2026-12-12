# Run /report on the droplet with no public web port

Use this when the droplet doesn't already have a web server or domain. It is a
separate systemd service that connects out to Discord. No Docker, Caddy, Node,
DNS, certificate, tunnel, or incoming firewall rules are needed. This service
does not touch an existing bot, if you use a separate Discord application.

1. Use a dedicated Discord app for SKT reports. Install it to the SKT server
   with Guild Install, `bot` and `applications.commands`; select no bot
   permissions and enable no privileged intents. Leave **Interactions Endpoint
   URL** blank for the Gateway route (remove it only from this dedicated app,
   if you previously configured the webhook).
2. Clone the repo and enter `tools/discord-issues`. If you ran the previous
   setup, keep the existing `.env.droplet`; the installer reuses its application,
   guild and channel IDs. If not, run `bash configure-droplet.sh` first.
3. On Ubuntu/Debian install the system Python virtual environment package.

```sh
sudo apt-get update
```

```sh
sudo apt-get install -y python3-venv
```

```sh
sudo bash install-gateway.sh
```

Enter the dedicated Discord bot token in the hidden prompt. If not already
provided during the earlier setup, enter a fine-grained GitHub token with Issues
read/write on only `JPLuker/SpaghettiKartTour`. Never paste either into chat or
commit them. The service writes its secrets to the root-only systemd environment
file and starts with public issue creation disabled.

```sh
sudo journalctl -u skt-issues-gateway.service -n 30 --no-pager
```

Look for `Connected to Discord.` Run `/report` in #issues. You should get the
private disabled notice. When you're ready to enable public posting:

```sh
sudo sed -i 's/^REPORTS_ENABLED=false$/REPORTS_ENABLED=true/' /etc/skt-issues-gateway.env
```

```sh
sudo systemctl restart skt-issues-gateway.service
```

Open the modal and close it without submitting to verify the notice. The
reporter must type PUBLIC to file an issue. Do not run the HTTP/Docker setup at
the same time. This doesn't enable the separate release-announcements webhook.
