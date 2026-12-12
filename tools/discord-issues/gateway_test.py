import asyncio
import unittest
from types import SimpleNamespace

from gateway import Gate, KartBot, issue_payload


class GatewayTests(unittest.TestCase):
    def test_public_consent_and_no_mentions(self):
        self.assertIsNone(issue_payload("Kart clipped the wall", "Steps: drive at the wall by the turn.", "no"))
        p = issue_payload("@here Kart clipped the wall", "Steps: drive at the wall by the turn.` @test", "PUBLIC")
        self.assertNotIn("@", p["title"] + p["body"])
        self.assertEqual(p["body"].count("```"), 2)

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
