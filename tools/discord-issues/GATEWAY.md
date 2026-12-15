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

Open the form to check it. The bot asks for a title, what happened and how
to reproduce it, and an optional phone model and Android version. Submitting
that form does not post anything: choose a game version from recent public
releases (or select **Private tester build** or **Not sure / not listed**),
then click **Post to public GitHub** or **Cancel**. Include an older or private
build number in the description if helpful. Only typed details and the chosen
version are posted; no device or account data is collected automatically.
Do not run the HTTP/Docker setup at the same time.

## Have this bot announce releases too

In Discord, give this bot **View Channel** and **Send Messages** in
`#announcements` only. No Administrator or read-history permissions needed.
Disable the old GitHub Actions announcement webhook if you configured it
(remove the `DISCORD_RELEASE_WEBHOOK` repository secret), so only one sender
posts.

From the bot checkout:

```sh
git pull --ff-only
```

```sh
sudo bash enable-announcements.sh 1581365344268976299
```

```sh
sudo journalctl -u skt-issues-gateway.service -n 20 --no-pager
```

“Watching public SKT releases for #announcements” means the bot found the
channel and read the public release list. No test message is sent. The first
check records existing releases without posting them. It checks every two
minutes thereafter, announces published public releases (including alphas),
and skips drafts, commits, and private tester builds. To turn announcements
off without affecting issue reporting, remove the
`DISCORD_ANNOUNCEMENTS_CHANNEL_ID` setting from
`/etc/skt-issues-gateway.env` and restart the service.
