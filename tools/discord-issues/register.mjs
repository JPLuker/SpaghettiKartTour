const { DISCORD_APPLICATION_ID: app, DISCORD_GUILD_ID: guild, DISCORD_BOT_TOKEN: bot } = process.env;
if (!/^\d{16,22}$/.test(app ?? "") || !/^\d{16,22}$/.test(guild ?? "") ||
    !/^[\w.-]+$/.test(bot ?? "")) {
  throw new Error("Set the application and guild IDs, and supply the bot token through DISCORD_BOT_TOKEN.");
}

try {
  const result = await fetch(`https://discord.com/api/v10/applications/${app}/guilds/${guild}/commands`, {
    method: "POST", redirect: "error", signal: AbortSignal.timeout(8000),
    headers: { "Authorization": `Bot ${bot}`, "Content-Type": "application/json" },
    body: JSON.stringify({ name: "report", type: 1, description: "Submit an issue to the public Spaghetti Kart Tour repository." }),
  });
  if (!result.ok) throw new Error(`Discord returned HTTP ${result.status}.`);
  const registered = await result.json();
  if (registered.name !== "report" || registered.type !== 1) throw new Error("Unexpected command response.");
  console.log("Registered the guild-scoped /report command.");
} catch (error) {
  process.exitCode = 1;
  console.error(error instanceof Error && /^Discord returned HTTP \d+\.$/.test(error.message)
    ? error.message : "Could not confirm command registration.");
}
