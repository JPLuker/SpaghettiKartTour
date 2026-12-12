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
from announcements import announce_releases, public_releases

REPO = "JPLuker/SpaghettiKartTour"
HOUR = 3600
RATE = 6
NO_MENTIONS = discord.AllowedMentions.none()


def clean(value):
    return re.sub(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]", "", value.replace("@", "＠").replace("`", "＇"))


def issue_payload(title, details, device="", version=""):
    title, details = title.strip(), details.strip()
    if not 8 <= len(title) <= 100 or not 20 <= len(details) <= 1500:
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


def version_choices(rows):
    tags = []
    for _, key, _ in reversed(public_releases(rows)):
        tag = next((r["tag_name"] for r in rows if isinstance(r, dict) and r.get("id") == key), "")
        if 0 < len(tag) <= 60 and tag not in tags and not tag.lower().startswith("tester-"):
            tags.append(tag)
        if len(tags) == 20:
            break
    return tags


class ConfirmReport(discord.ui.View):
    def __init__(self, bot, interaction, title, details, device, tags):
        super().__init__(timeout=300)
        self.bot = bot
        self.author_id = interaction.user.id
        self.report_id = interaction.id
        self.report = (title, details, device)
        self.version = "Not sure / not listed"
        self.done = False
        descriptions = ["Not sure / not listed", "Private tester build", *tags]
        self.choices = {str(i): label for i, label in enumerate(descriptions)}
        select = discord.ui.Select(placeholder="Select your game version (optional)", row=0,
                                   options=[discord.SelectOption(label=label, value=i)
                                            for i, label in self.choices.items()])
        async def choose(_interaction):
            await self.choose_version(_interaction, select.values[0])
        select.callback = choose
        self.add_item(select)

    async def interaction_check(self, interaction):
        return interaction.user.id == self.author_id

    async def choose_version(self, interaction, value):
        if not self.done and value in self.choices:
            self.version = self.choices[value]
        await interaction.response.defer()

    @discord.ui.button(label="Post to public GitHub", style=discord.ButtonStyle.primary, row=1)
    async def post(self, interaction, _button):
        note = self.bot.denial(interaction)
        if note or self.done:
            await interaction.response.send_message(note or "This report was already handled.", ephemeral=True)
            return
        self.done = True
        self.stop()
        payload = issue_payload(*self.report, version=self.version)
        await interaction.response.edit_message(content="Submitting your report…", view=None)
        message = await self.bot.publish(self.report_id, payload)
        await interaction.edit_original_response(content=message, view=None, allowed_mentions=NO_MENTIONS)

    @discord.ui.button(label="Cancel", style=discord.ButtonStyle.secondary, row=1)
    async def cancel(self, interaction, _button):
        if self.done:
            await interaction.response.defer()
            return
        self.done = True
        self.stop()
        await interaction.response.edit_message(content="Cancelled. Nothing was posted.", view=None)


class ReportModal(discord.ui.Modal, title="File a PUBLIC GitHub issue"):
    short_title = discord.ui.TextInput(label="Short title", min_length=8, max_length=100)
    details = discord.ui.TextInput(label="What happened?", placeholder="Mode/course, steps, expected vs actual. No private info, tokens or logs.",
                                   style=discord.TextStyle.paragraph, min_length=20, max_length=1500)
    device = discord.ui.TextInput(label="Phone model and Android version", placeholder="Example: Pixel 9 Pro, Android 16",
                                  required=False, max_length=100)
    def __init__(self, bot):
        super().__init__(timeout=300)
        self.bot = bot

    async def on_submit(self, interaction):
        note = self.bot.denial(interaction)
        fields = (self.short_title.value, self.details.value, self.device.value)
        if note or not issue_payload(*fields):
            await interaction.response.send_message(note or "Nothing was posted. Check your title and description.",
                                                    ephemeral=True, allowed_mentions=NO_MENTIONS)
            return
        await interaction.response.defer(ephemeral=True, thinking=True)
        choices = await self.bot.report_versions()
        await interaction.edit_original_response(
            content="Choose your game version if you know it. Nothing is posted until you click **Post to public GitHub**. "
                    "Your report text and any device details you entered will be public.",
            view=ConfirmReport(self.bot, interaction, *fields, choices), allowed_mentions=NO_MENTIONS)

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

    async def report_versions(self):
        try:
            async with self.http_session.get(
                f"https://api.github.com/repos/{REPO}/releases?per_page=30",
                headers={"Accept": "application/vnd.github+json", "User-Agent": "SKT-Discord-Reports"},
                timeout=aiohttp.ClientTimeout(total=4), allow_redirects=False,
            ) as response:
                if response.status == 200:
                    rows = await response.json()
                    return version_choices(rows) if isinstance(rows, list) else []
        except (aiohttp.ClientError, asyncio.TimeoutError, ValueError):
            pass
        return []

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
