"""Publish new public SKT releases to one opted-in Discord channel."""
import asyncio
from datetime import datetime
import re
import sqlite3
import time
from urllib.parse import quote

import aiohttp
import discord

REPO = "JPLuker/SpaghettiKartTour"
POLL_SECONDS = 120


def public_releases(rows):
    releases = []
    for row in rows:
        if not isinstance(row, dict) or row.get("draft") is not False:
            continue
        key, tag = row.get("id"), row.get("tag_name")
        if type(key) is not int or key <= 0 or not isinstance(tag, str) or not 0 < len(tag) <= 128:
            continue
        try:
            date = datetime.fromisoformat(row.get("published_at"))
            if date.tzinfo is None:
                continue
        except (TypeError, ValueError):
            continue
        releases.append((date.timestamp(), key, f"https://github.com/{REPO}/releases/tag/{quote(tag, safe='')}"))
    return sorted(releases)



def announcement_text(row, url):
    """Render a short, plain-text excerpt of the public release notes."""
    def clean(value):
        if not isinstance(value, str):
            return ""
        value = re.sub(r"!?\[([^\]\n]+)\]\([^\n)]*\)", r"\1", value[:8000])
        value = re.sub(r"https?://[^\s<>]+", "", value, flags=re.I)
        value = re.sub(r"[\x00-\x08\x0b-\x1f\x7f]", "", value)
        lines = []
        for line in value.splitlines():
            line = re.sub(r"^\s*#{1,6}\s+", "", line).strip()
            line = line.replace("<", "‹").replace(">", "›").replace("@", "@\u200b")
            line = re.sub(r"([\\*_~|`])", r"\\\1", line)
            if line or lines and lines[-1]:
                lines.append(line)
        return "\n".join(lines).strip()

    def clip(value, limit):
        if len(value) <= limit:
            return value
        short = value[:limit - 1].rsplit(" ", 1)[0]
        return (short or value[:limit - 1]).rstrip("\\") + "…"

    title = clip(" ".join(clean(row.get("name")).split()), 115) or "Spaghetti Kart Tour release"
    notes = clip(clean(row.get("body")), 700)
    parts = [f"🏁 **{title}**"]
    if notes:
        parts.append(notes)
    parts.append(f"Download and full release notes: <{url}>")
    return "\n\n".join(parts)

class ReleaseLedger:
    def __init__(self, db):
        self.db = db
        self.db.executescript("""
            CREATE TABLE IF NOT EXISTS release_baseline (id INTEGER PRIMARY KEY CHECK (id = 1), since INTEGER);
            CREATE TABLE IF NOT EXISTS release_seen (id INTEGER PRIMARY KEY);
            CREATE TABLE IF NOT EXISTS release_attempted (id INTEGER PRIMARY KEY);
        """)

    def pending(self, rows, now=None):
        releases = public_releases(rows)
        baseline = self.db.execute("SELECT since FROM release_baseline WHERE id=1").fetchone()
        if baseline is None:
            with self.db:
                self.db.execute("INSERT INTO release_baseline VALUES (1, ?)", ((int(time.time()) if now is None else now) - 1,))
                self.db.executemany("INSERT OR IGNORE INTO release_seen VALUES (?)", [(r[1],) for r in releases])
            return []
        return [(key, url) for date, key, url in releases if date >= baseline[0]
                and not self.db.execute("SELECT 1 FROM release_seen WHERE id=?", (key,)).fetchone()]

    def claim(self, key, backfill=False):
        with self.db:
            # Old baselines mark historical releases as seen without posting.
            # An explicit backfill can override that, but not a recorded send attempt.
            claimed = self.db.execute("""
                INSERT OR IGNORE INTO release_attempted
                SELECT ? WHERE ? OR NOT EXISTS (SELECT 1 FROM release_seen WHERE id=?)
            """, (key, backfill, key)).rowcount == 1
            if claimed:
                self.db.execute("INSERT OR IGNORE INTO release_seen VALUES (?)", (key,))
            return claimed

    def release(self, key):
        with self.db:
            self.db.execute("DELETE FROM release_seen WHERE id=?", (key,))
            self.db.execute("DELETE FROM release_attempted WHERE id=?", (key,))


async def check_releases(bot, channel_id, ledger):
    try:
        channel = await bot.fetch_channel(channel_id)
    except (discord.Forbidden, discord.NotFound):
        return "Check the channel ID and grant the bot View Channel and Send Messages in #announcements."
    if not isinstance(channel, discord.TextChannel) or channel.guild.id != bot.guild.id or channel.name != "announcements":
        return "Announcement channel must be #announcements in the SKT server."
    async with bot.http_session.get(
        f"https://api.github.com/repos/{REPO}/releases?per_page=100",
        headers={"Accept": "application/vnd.github+json", "User-Agent": "SKT-Discord-Releases"},
        allow_redirects=False,
    ) as response:
        if response.status != 200:
            return f"Public GitHub release check returned HTTP {response.status}."
        rows = await response.json()
    if not isinstance(rows, list):
        return "Unexpected GitHub release response; no announcement sent."
    backlog = [(key, url, False) for key, url in ledger.pending(rows)]
    tag = bot.config.get("DISCORD_ANNOUNCEMENTS_BACKFILL_TAG", "")
    if tag:
        wanted = f"https://github.com/{REPO}/releases/tag/{quote(tag, safe='')}"
        backlog.extend((key, url, True) for _, key, url in public_releases(rows) if url == wanted)
    public_ids = {key for _, key, _ in public_releases(rows)}
    by_id = {row["id"]: row for row in rows if isinstance(row, dict)
             and type(row.get("id")) is int and row["id"] in public_ids and row.get("draft") is False}
    for key, url, backfill in backlog:
        if not ledger.claim(key, backfill=backfill):
            continue
        try:
            await channel.send(announcement_text(by_id.get(key, {}), url),
                               allowed_mentions=discord.AllowedMentions.none())
            print(f"Discord confirmed announcement: {url}", flush=True)
        except (discord.Forbidden, discord.NotFound):
            ledger.release(key)
            return "Grant the bot View Channel and Send Messages in #announcements."
        except (discord.HTTPException, aiohttp.ClientError, asyncio.TimeoutError, OSError):
            # The message may have arrived; do not retry and risk a duplicate.
            return "Discord did not confirm an announcement; not retrying that post."
    return "Watching public SKT releases for #announcements."


async def announce_releases(bot, channel_id, db):
    await bot.wait_until_ready()
    ledger = ReleaseLedger(db)
    last_status = None
    while True:
        try:
            status = await check_releases(bot, channel_id, ledger)
        except (aiohttp.ClientError, asyncio.TimeoutError, discord.HTTPException, ValueError, OSError, sqlite3.Error):
            status = "Announcement check failed; retrying later."
        if status != last_status:
            print(status, flush=True)
            last_status = status
        await asyncio.sleep(POLL_SECONDS)
