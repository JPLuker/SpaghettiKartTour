"""Offline regression tests. No credentials or network calls."""
import asyncio
import importlib.util
from pathlib import Path
import sqlite3
from types import ModuleType, SimpleNamespace
import unittest
from unittest.mock import patch
import sys

discord = ModuleType("discord")
class TextChannel:
    name = "announcements"
    guild = SimpleNamespace(id=10)

    def __init__(self):
        self.sent = []

    async def send(self, text, *, allowed_mentions):
        self.sent.append((text, allowed_mentions))

discord.TextChannel = TextChannel
discord.AllowedMentions = SimpleNamespace(none=lambda: False)
discord.Forbidden = type("Forbidden", (Exception,), {})
discord.NotFound = type("NotFound", (Exception,), {})
discord.HTTPException = type("HTTPException", (Exception,), {})
aiohttp = ModuleType("aiohttp")
aiohttp.ClientError = type("ClientError", (Exception,), {})
spec = importlib.util.spec_from_file_location("announcements_under_test", Path(__file__).with_name("announcements.py"))
with patch.dict(sys.modules, {"discord": discord, "aiohttp": aiohttp}):
    announcements = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(announcements)

class Response:
    status = 200
    async def __aenter__(self):
        return self
    async def __aexit__(self, *args):
        pass
    async def json(self):
        return self.rows

def row(key, tag, draft=False, published_at="2026-12-13T17:00:00Z"):
    return {"id": key, "tag_name": tag, "published_at": published_at, "draft": draft}

class ReleaseTests(unittest.TestCase):
    def test_backfill_is_exact_and_survives_restart(self):
        connection = sqlite3.connect(":memory:")
        ledger = announcements.ReleaseLedger(connection)
        response = Response()
        response.rows = [row(1, "alpha.1"), row(2, "alpha.2"), row(3, "draft", draft=True)]
        response.rows[0].update(name="Public Alpha 1", body="Touch controls and Quick Race.\n\n@everyone [Website](https://example.com)")
        ledger.pending(response.rows, now=1800000000)
        channel = TextChannel()
        async def fetch(channel_id):
            self.assertEqual(channel_id, 20)
            return channel

        bot = SimpleNamespace(
            config={}, guild=channel.guild, fetch_channel=fetch,
            http_session=SimpleNamespace(get=lambda *args, **kwargs: response),
        )
        def check(ledger):
            return asyncio.run(announcements.check_releases(bot, 20, ledger))
        check(ledger)
        self.assertEqual(channel.sent, [])
        bot.config["DISCORD_ANNOUNCEMENTS_BACKFILL_TAG"] = "draft"
        check(ledger)
        self.assertEqual(channel.sent, [])
        bot.config["DISCORD_ANNOUNCEMENTS_BACKFILL_TAG"] = "alpha.1"
        self.assertIn("Watching", check(ledger))
        check(announcements.ReleaseLedger(connection))
        self.assertEqual(len(channel.sent), 1)
        self.assertIn("/alpha.1>", channel.sent[0][0])
        self.assertFalse(channel.sent[0][1])
        self.assertIn("Public Alpha 1", channel.sent[0][0])
        self.assertIn("Touch controls and Quick Race", channel.sent[0][0])
        self.assertNotIn("@everyone", channel.sent[0][0])
        self.assertNotIn("example.com", channel.sent[0][0])

    def test_long_notes_never_overflow_discord(self):
        url = "https://github.com/JPLuker/SpaghettiKartTour/releases/tag/alpha.1"
        text = announcements.announcement_text({"name": "Release " * 200, "body": "Update " * 400}, url)
        self.assertLess(len(text), 2000)
        self.assertIn(url, text)
        self.assertIn("…", text)

    def test_confirmed_send_or_ambiguous_result_is_not_replayed(self):
        ledger = announcements.ReleaseLedger(sqlite3.connect(":memory:"))
        self.assertTrue(ledger.claim(42))
        self.assertFalse(ledger.claim(42, backfill=True))
        ledger.release(42)  # definite Discord access denial, no message sent
        self.assertTrue(ledger.claim(42, backfill=True))

if __name__ == "__main__":
    unittest.main()
