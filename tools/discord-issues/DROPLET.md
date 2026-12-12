# Run the Kart issue bot on a DigitalOcean Droplet

This route uses Docker Compose on your existing Linux droplet, with an HTTPS reverse proxy in front. It does not need Cloudflare Workers. It doesn't run the separate release-announcements webhook. The container's port is bound to 127.0.0.1 only; do not open 8765 on the droplet or in its cloud firewall. Use your existing HTTPS reverse proxy if there is one.

## On the droplet

Open SSH. Install Docker Engine and the Compose plugin if they are not already present, using the [official Docker installation instructions for your distro](https://docs.docker.com/engine/install/). Use an account with Docker access. The snippets below work with the standard rootful Docker installation.

```sh
git clone --depth 1 --filter=blob:none --sparse https://github.com/JPLuker/SpaghettiKartTour.git skt-issues
```

```sh
cd skt-issues
```

```sh
git sparse-checkout set tools/discord-issues
```

```sh
cd tools/discord-issues
```

In the [Discord Developer Portal](https://discord.com/developers/applications), create or open a dedicated app. From General Information copy its Application ID and Public Key. In Installation, use Guild Install and invite the app to your Spaghetti Kart Tour server with the `applications.commands` and `bot` scopes, granting zero bot permissions. No privileged intents are needed. Create a [fine-grained GitHub token](https://github.com/settings/personal-access-tokens/new) for just `JPLuker/SpaghettiKartTour`, with Issues read/write and an expiration date. Paste credentials only into the prompts on your machine; never paste tokens into Discord or ChatGPT.

```sh
bash configure-droplet.sh
```

The setup script fills the verified server and #issues channel IDs and leaves public reporting disabled. If targeting another server, edit them in `.env.droplet`. Create the data directory once:

```sh
sudo install -d -o 1000 -g 1000 -m 0700 droplet-data
```

```sh
docker compose -f compose.droplet.yml up -d --wait
```

```sh
curl -fsS http://127.0.0.1:8765/healthz
```

## Connect Discord

Point a domain or subdomain you control at the droplet. In your HTTPS reverse proxy, route only `/discord/interactions` to `127.0.0.1:8765`, preserving the path and Discord signature headers. For a host-based [Caddy](https://caddyserver.com/docs/quick-starts/reverse-proxy), add a separate site block to the existing Caddyfile, replacing `issues.example.com`; do not overwrite your existing sites:

```caddyfile
issues.example.com {
    reverse_proxy /discord/interactions 127.0.0.1:8765
}
```

Validate before reloading your existing Caddy service:

```sh
sudo caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile
```

```sh
sudo systemctl reload caddy
```

Set the Discord app's **Interactions Endpoint URL** to `https://issues.example.com/discord/interactions`. Discord's signed PING can verify that endpoint while public posting is disabled. Grab the bot token from the app's **Bot** tab and use the no-echo prompt below to register the guild command (do not reset a token used by another service).

```sh
bash register-droplet.sh
```

Try **/report** in #issues; you should get a private disabled notice. It should never send a report from another channel. When ready, enable reporting:

```sh
sed -i 's/^REPORTS_ENABLED=false$/REPORTS_ENABLED=true/' .env.droplet
```

```sh
docker compose -f compose.droplet.yml up -d --force-recreate --wait
```

Open the modal and close it without submitting to verify the public-consent warning. Only send a real test report if you want a real public GitHub issue created. The bot never reads channel chat or attaches logs.

To stop it without removing the database, and keep GitHub Issues available directly:

```sh
docker compose -f compose.droplet.yml down
```

The same signed-request validation and issue policy as the Worker route apply. The droplet tests exercise local HTTP, actual signing and SQLite without external Discord or GitHub requests.

```sh
node --test worker.test.mjs droplet.test.mjs
```
