# Discord issue reporting

This optional, disabled-by-default integration adds the guild command `/report` to the configured Discord server. Only the configured `#issues` channel can use it. The modal makes clear that it creates a public issue in [JPLuker/SpaghettiKartTour](https://github.com/JPLuker/SpaghettiKartTour/issues) and requires the submitter to type `PUBLIC`. The response and issue link are visible only to the submitter in Discord; the issue itself is public.

The Worker does not read messages, attachments or history, require Discord message-content access, or send Discord profile information to GitHub. It posts only the title and details entered in the form, sanitised to avoid @mention pings, plus a short attribution to the form. Do not enter names, passwords, tokens, paths containing personal details, or logs. No application logs, analytics code or automatic diagnostics are included. The processing providers may have their own infrastructure logs. The Durable Object temporarily keeps only accepted interaction IDs and timestamps, not issue text, usernames or tokens. Keys expire after an hour and are cleaned up automatically. The Worker accepts at most six submissions across the server in a rolling hour. It never retries an ambiguous GitHub POST.

## Owner setup

No release-announcements webhook, public posting or deployment is required to inspect or run the offline tests. The announcements webhook and the following Discord app are separate.

1. Create your own application in the [Discord Developer Portal](https://discord.com/developers/applications). Record the Application ID and Public Key (General Information). Enable Guild Install and install it only to the intended server with the `applications.commands` scope (include `bot` only if the app's chosen install flow is bot-backed; grant no bot permissions). Do not grant Administrator or message-content access. Copy the server and `#issues` channel IDs using Discord Developer Mode.
2. In your **local** copy of `wrangler.toml`, set the three public IDs. Leave `REPORTS_ENABLED` as `false` initially. Sign in to your own Cloudflare account via Wrangler. From this directory, deploy the disabled Worker to obtain its HTTPS URL. Ensure the account has SQLite-backed Durable Objects available.
   
   ```sh
   npx wrangler deploy
   ```
3. In the deployed Worker's Cloudflare settings (Variables and Secrets), add `DISCORD_PUBLIC_KEY` and `GITHUB_ISSUES_TOKEN`; alternatively use Wrangler's interactive `secret put` for each one below. For GitHub, create a fine-grained token restricted to **only** `JPLuker/SpaghettiKartTour` with **Issues: Read and write**, an expiration date, and no other granted repository permissions. The automatically required Metadata read permission is fine. Use your account's token or a dedicated service account permitted to open issues. Never put either token in a file, command argument, GitHub issue, or chat. Discord bot credentials are not needed in the Worker.

   ```sh
   npx wrangler secret put DISCORD_PUBLIC_KEY
   ```

   ```sh
   npx wrangler secret put GITHUB_ISSUES_TOKEN
   ```
4. In Discord Developer Portal → General Information, set **Interactions Endpoint URL** to your Worker's URL plus `/discord/interactions`. Discord's signed PING can succeed while public posting is disabled. In a local terminal, export the public `DISCORD_APPLICATION_ID` and `DISCORD_GUILD_ID`. Supply the bot token from the portal through a no-echo prompt in Bash and register only the guild-scoped `/report` command. This doesn't delete or replace any unrelated commands.

   ```bash
   read -rsp 'Discord bot token: ' DISCORD_BOT_TOKEN
   ```

   ```bash
   DISCORD_BOT_TOKEN="$DISCORD_BOT_TOKEN" node register.mjs
   ```

   ```bash
   unset DISCORD_BOT_TOKEN
   ```
5. Optionally set the application's command integration permissions so `/report` is only visible in `#issues`; the Worker enforces the IDs regardless. While disabled, issuing the command in the correct channel returns a private disabled notice and nothing is sent to GitHub. When the server owner is ready to accept public submissions, set `REPORTS_ENABLED = "true"` in your local Wrangler configuration and redeploy. Verify the modal's warning and close it, or test by submitting a public issue only if approved. To pause intake, redeploy with `REPORTS_ENABLED = "false"`; remember that already accepted submissions may be in flight. To remove it entirely, uninstall the Discord app, remove the Worker and revoke its GitHub token.

## Offline verification

Node.js 22.13+ (or Node.js 24 LTS) runs the tests with built-in Web Crypto and SQLite. No Discord or GitHub requests are sent.

```sh
node --test worker.test.mjs
```

References: [Discord interaction security](https://docs.discord.com/developers/interactions/overview), [Discord interaction replies](https://docs.discord.com/developers/interactions/receiving-and-responding), [guild command registration](https://docs.discord.com/developers/interactions/application-commands#create-guild-application-command), [GitHub issue creation](https://docs.github.com/en/rest/issues/issues#create-an-issue), [Cloudflare secrets](https://developers.cloudflare.com/workers/configuration/secrets/), and [SQLite-backed Durable Object storage](https://developers.cloudflare.com/durable-objects/api/sqlite-storage-api/).
