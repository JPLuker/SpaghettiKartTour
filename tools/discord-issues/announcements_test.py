import asyncio
from datetime import datetime, timezone
import sqlite3
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch

from announcements import ReleaseLedger, check_releases, public_releases


def sample(key, tag, date=1000, **kwargs):
    return dict(id=key, tag_name=tag, draft=False,
                published_at=datetime.fromtimestamp(date, timezone.utc).isoformat(), **kwargs)


class AnnouncementsTest(unittest.TestCase):
    def test_baseline_drops_history_and_draft_then_restarts_without_duplicates(self):
        with tempfile.TemporaryDirectory() as d:
            path = d + "/ledger.sqlite"
            db = sqlite3.connect(path)
            initial = [sample(1, "v1", 999)]
            self.assertEqual(ReleaseLedger(db).pending(initial, now=1000), [])
            db.close()
            db = sqlite3.connect(path)
            ledger = ReleaseLedger(db)
            future = [sample(2, "alpha/1", 1100, prerelease=True), dict(sample(3, "draft", 1200), draft=True)]
            self.assertEqual(ledger.pending(initial + future + [sample(4, "old", 800)]),
                             [(2, "https://github.com/JPLuker/SpaghettiKartTour/releases/tag/alpha%2F1")])
            self.assertTrue(ledger.claim(2))
            self.assertFalse(ledger.claim(2))
            self.assertEqual(ledger.pending(future), [])
            db.close()

    def test_channel_scope_and_public_message(self):
        calls = []
        guild = SimpleNamespace(id=9)
        class Channel:
            def __init__(self):
                self.guild = guild
                self.name = "wrong"
            async def send(self, text, **kwargs):
                calls.append((text, kwargs))
        class Result:
            status = 200
            async def __aenter__(self): return self
            async def __aexit__(self, *args): return False
            async def json(self): return [sample(5, "v5", 1200)]
        class Bot:
            def __init__(self, chan):
                self.guild = guild
                self.channel = chan
                self.http_session = SimpleNamespace(get=lambda *a, **kw: Result())
            async def fetch_channel(self, id):
                self.asserted_channel = id
                return self.channel
        async def run():
            db = sqlite3.connect(":memory:")
            ledger = ReleaseLedger(db)
            ledger.pending([], now=1000)
            ch = Channel()
            b = Bot(ch)
            with patch("announcements.discord.TextChannel", Channel):
                self.assertIn("must be", await check_releases(b, 7, ledger))
                self.assertFalse(calls)
                ch.name = "announcements"
                await check_releases(b, 7, ledger)
                await check_releases(b, 7, ledger)
            self.assertEqual(b.asserted_channel, 7)
            self.assertEqual(len(calls), 1)
            self.assertIn("/releases/tag/v5", calls[0][0])
            self.assertEqual(calls[0][1]["allowed_mentions"].to_dict()["parse"], [])
            db.close()
        asyncio.run(run())

    def test_missing_publication_and_external_urls_are_not_trusted(self):
        self.assertEqual(public_releases([{"draft": True, "tag_name": "alpha", "id": 1}]), [])
        r = public_releases([dict(sample(1, "v1"), html_url="https://example.org/not-skt")])
        self.assertTrue(r[0][2].startswith("https://github.com/JPLuker/SpaghettiKartTour/"))
