"""Outbound-only Spaghetti Kart Tour Discord issue reports."""
import asyncio
import os
from pathlib import Path
import re
import sqlite3
import time

import aiohttp
import discord
from discord import app_commands
from announcements import announce_releases

REPO = "JPLuker/SpaghettiKartTour"
HOUR = 3600
RATE = 6
NO_MENTIONS = discord.AllowedMentions.none()


def clean(value):
    return re.sub(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]", "", value.replace("@", "＠").replace("`", "＇"))


def issue_payload(title, details, consent, device="", version=""):
    title, details = title.strip(), details.strip()
    if consent.strip() != "PUBLIC" or not 8 <= len(title) <= 100 or not 20 <= len(details) <= 1500:
        return None
    title = " ".join(clean(title).split())
    if len(title) < 8:
        return None
    device, version = device.strip(), version.strip()
    if len(device) > 100 or len(version) > 60:
        return None
    device = " ".join(clean(device).split()) or "Not provided"
    version = " ".join(clean(version).split()) or "Not provided"
    body = (
        "Submitted with consent through the Discord issue form.\n\n"
        f"**Phone / Android:** `{device}`\n"
        f"**Game version / build:** `{version}`\n\n"
        "### What happened / steps to reproduce\n"
        "```text\n" + clean(details) + "\n```"
    )
    return {"title": title, "body": body}


class Gate:
    def __init__(self, path):
        self.db = sqlite3.connect(path, timeout=1)
        self.db.execute("CREATE TABLE IF NOT EXISTS reservations (id TEXT PRIMARY KEY, at INTEGER NOT NULL)")

    def expire(self, now=None):
        self.db.execute("DELETE FROM reservations WHERE at <= ?", ((now if now is not None else int(time.time())) - HOUR,))
        self.db.commit()

    def reserve(self, interaction_id, now=None):
        now = int(time.time()) if now is None else now
        with self.db:
            self.db.execute("BEGIN IMMEDIATE")
            self.db.execute("DELETE FROM reservations WHERE at <= ?", (now - HOUR,))
            if self.db.execute("SELECT 1 FROM reservations WHERE id=?", (str(interaction_id),)).fetchone():
                return "duplicate"
            if self.db.execute("SELECT COUNT(*) FROM reservations").fetchone()[0] >= RATE:
                return "limited"
            self.db.execute("INSERT INTO reservations VALUES (?, ?)", (str(interaction_id), now))
            return "ok"


class ReportModal(discord.ui.Modal, title="File a PUBLIC GitHub issue"):
    short_title = discord.ui.TextInput(label="Short title", min_length=8, max_length=100)
    details = discord.ui.TextInput(label="What happened?", placeholder="Mode/course, steps, expected vs actual. No private info, tokens or logs.",
                                   style=discord.TextStyle.paragraph, min_length=20, max_length=1500)
    device = discord.ui.TextInput(label="Phone model and Android version", placeholder="Example: Pixel 9 Pro, Android 16",
                                  required=False, max_length=100)
    version = discord.ui.TextInput(label="Game version or build number", placeholder="See the bottom-right of the start screen",
                                   required=False, max_length=60)
    consent = discord.ui.TextInput(label="Type PUBLIC to post on GitHub", min_length=6, max_length=6)

    def __init__(self, bot):
        super().__init__(timeout=300)
        self.bot = bot

    async def on_submit(self, interaction):
        note = self.bot.denial(interaction)
        payload = issue_payload(self.short_title.value, self.details.value, self.consent.value,
                                self.device.value, self.version.value)
        if note or not payload:
            await interaction.response.send_message(note or "Nothing was posted. Run /report and type PUBLIC to continue.",
                                                    ephemeral=True, allowed_mentions=NO_MENTIONS)
            return
        await interaction.response.defer(ephemeral=True, thinking=True)
        message = await self.bot.publish(interaction.id, payload)
        await interaction.edit_original_response(content=message, allowed_mentions=NO_MENTIONS)

    async def on_error(self, interaction, error):
        # Never copy raw exceptions, tokens, command details or user data to logs.
        print("An issue interaction could not complete.", flush=True)


class KartBot(discord.Client):
    def __init__(self, config, gate):
        super().__init__(intents=discord.Intents.none(), allowed_mentions=NO_MENTIONS,
                         application_id=int(config["DISCORD_APPLICATION_ID"]))
        self.config = config
        self.gate = gate
        self.guild = discord.Object(id=int(config["DISCORD_GUILD_ID"]))
        self.channel = int(config["DISCORD_ISSUES_CHANNEL_ID"])
        self.enabled = config.get("REPORTS_ENABLED") == "true" and bool(config.get("GITHUB_ISSUES_TOKEN"))
        self.tree = app_commands.CommandTree(self)
        self.tree.add_command(app_commands.Command(name="report", description="Report a bug to the public Kart GitHub tracker.",
                                                    callback=self.report), guild=self.guild)
        self.http_session = None
        self.cleanup_task = None
        self.announcements_task = None

    def denial(self, interaction):
        if interaction.guild_id != self.guild.id or interaction.channel_id != self.channel:
            return "Use /report in the project's #issues channel."
        if not self.enabled:
            return "Public issue reporting isn't enabled yet."
        return None

    async def report(self, interaction: discord.Interaction):
        note = self.denial(interaction)
        if note:
            await interaction.response.send_message(note, ephemeral=True, allowed_mentions=NO_MENTIONS)
        else:
            await interaction.response.send_modal(ReportModal(self))

    async def setup_hook(self):
        self.http_session = aiohttp.ClientSession(timeout=aiohttp.ClientTimeout(total=12))
        # Upsert one guild command. Do not bulk-replace other commands.
        endpoint = f"https://discord.com/api/v10/applications/{self.application_id}/guilds/{self.guild.id}/commands"
        async with self.http_session.post(endpoint, headers={"Authorization": "Bot " + self.config["DISCORD_BOT_TOKEN"]},
            json={"name": "report", "type": 1, "description": "Report a bug to the public Kart GitHub tracker."},
            allow_redirects=False) as response:
            if response.status not in (200, 201):
                raise RuntimeError(f"Discord command setup returned HTTP {response.status}.")
        self.cleanup_task = asyncio.create_task(self.cleanup())
        channel = self.config.get("DISCORD_ANNOUNCEMENTS_CHANNEL_ID", "")
        if re.fullmatch(r"\d{16,22}", channel):
            self.announcements_task = asyncio.create_task(announce_releases(self, int(channel), self.gate.db))

    async def cleanup(self):
        while True:
            self.gate.expire()
            await asyncio.sleep(60)

    async def on_ready(self):
        print("Connected to Discord. /report is registered for the Kart server.", flush=True)

    async def close(self):
        if self.announcements_task:
            self.announcements_task.cancel()
        if self.cleanup_task:
            self.cleanup_task.cancel()
        if self.http_session:
            await self.http_session.close()
        await super().close()

    async def publish(self, interaction_id, payload):
        try:
            reservation = self.gate.reserve(interaction_id)
            if reservation == "duplicate":
                return "That report was already received. Check GitHub before trying again."
            if reservation == "limited":
                return "Too many reports were submitted recently. Try again later."
            async with self.http_session.post(f"https://api.github.com/repos/{REPO}/issues",
                headers={"Authorization": "Bearer " + self.config["GITHUB_ISSUES_TOKEN"],
                         "Accept": "application/vnd.github+json", "User-Agent": "SKT-Discord-Reports"},
                json=payload, allow_redirects=False) as response:
                if response.status == 201:
                    number = (await response.json()).get("number")
                    if type(number) is int and number > 0:
                        return f"Public GitHub issue created: https://github.com/{REPO}/issues/{number}"
        except (sqlite3.Error, aiohttp.ClientError, asyncio.TimeoutError, ValueError):
            pass
        return "Could not confirm the report. Check the public issue list before submitting again."


if __name__ == "__main__":
    ids = ("DISCORD_APPLICATION_ID", "DISCORD_GUILD_ID", "DISCORD_ISSUES_CHANNEL_ID")
    if any(not re.fullmatch(r"\d{16,22}", os.environ.get(key, "")) for key in ids):
        raise SystemExit("Set the three Discord IDs in the settings file.")
    if not os.environ.get("DISCORD_BOT_TOKEN"):
        raise SystemExit("Add the dedicated Discord bot token to the settings file.")
    gate = Gate(Path(os.environ.get("STATE_DIRECTORY", ".")) / "reservations.sqlite")
    KartBot(os.environ, gate).run(os.environ["DISCORD_BOT_TOKEN"])
