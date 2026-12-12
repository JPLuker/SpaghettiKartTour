import asyncio
import unittest
from types import SimpleNamespace

from unittest.mock import AsyncMock

from gateway import Gate, KartBot, ReportModal, issue_payload


class GatewayTests(unittest.TestCase):
    def test_public_consent_and_no_mentions(self):
        self.assertIsNone(issue_payload("Kart clipped the wall", "Steps: drive at the wall by the turn.", "no"))
        p = issue_payload("@here Kart clipped the wall", "Steps: drive at the wall by the turn.` @test", "PUBLIC")
        self.assertNotIn("@", p["title"] + p["body"])
        self.assertEqual(p["body"].count("```"), 2)

    def test_optional_diagnostics(self):
        details = "Grand Prix: map disappears when rotating."
        p = issue_payload("Landscape map missing", details, "PUBLIC", "Pixel 9 Pro, Android 16", "Alpha 1115")
        self.assertIn("Pixel 9 Pro, Android 16", p["body"])
        self.assertIn("Alpha 1115", p["body"])
        self.assertIn(details, p["body"])
        self.assertEqual(issue_payload("Landscape map missing", details, "PUBLIC")["body"].count("Not provided"), 2)
        self.assertIsNone(issue_payload("Landscape map missing", details, "PUBLIC", "a" * 101, ""))
        self.assertIsNone(issue_payload("Landscape map missing", details, "PUBLIC", "", "a" * 61))

    def test_enabled_report_opens_five_field_modal(self):
        cfg = dict(DISCORD_APPLICATION_ID="100000000000000001", DISCORD_GUILD_ID="100000000000000002",
                   DISCORD_ISSUES_CHANNEL_ID="100000000000000003", REPORTS_ENABLED="true",
                   GITHUB_ISSUES_TOKEN="offline-test")
        async def exercise():
            bot = KartBot(cfg, Gate(":memory:"))
            response = SimpleNamespace(send_modal=AsyncMock())
            interaction = SimpleNamespace(guild_id=bot.guild.id, channel_id=bot.channel, response=response)
            await bot.report(interaction)
            response.send_modal.assert_awaited_once()
            modal = response.send_modal.await_args.args[0]
            self.assertIsInstance(modal, ReportModal)
            self.assertEqual(len(modal.to_components()), 5)
            self.assertFalse(modal.device.required)
            self.assertFalse(modal.version.required)
            self.assertTrue(modal.consent.required)
            await bot.close()
        asyncio.run(exercise())

    def test_sqlite_blocks_duplicates_and_limits_reports(self):
        g = Gate(":memory:")
        for i in range(6):
            self.assertEqual(g.reserve(i, 42), "ok")
        self.assertEqual(g.reserve(0, 43), "duplicate")
        self.assertEqual(g.reserve(9, 43), "limited")
        self.assertEqual(g.reserve(9, 3642), "ok")

    def test_command_and_channel_scope(self):
        cfg = dict(DISCORD_APPLICATION_ID="100000000000000001", DISCORD_GUILD_ID="100000000000000002",
                   DISCORD_ISSUES_CHANNEL_ID="100000000000000003", REPORTS_ENABLED="false")
        g = Gate(":memory:")
        async def exercise():
            bot = KartBot(cfg, g)
            self.assertEqual(bot.tree.get_command("report", guild=bot.guild).name, "report")
            self.assertIn("#issues", bot.denial(SimpleNamespace(guild_id=bot.guild.id, channel_id=2)))
            self.assertIn("enabled", bot.denial(SimpleNamespace(guild_id=bot.guild.id, channel_id=bot.channel)))
            await bot.close()
        asyncio.run(exercise())


if __name__ == "__main__":
    unittest.main()
