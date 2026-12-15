import asyncio
import unittest
from types import SimpleNamespace

from unittest.mock import AsyncMock

from gateway import ConfirmReport, Gate, KartBot, ReportModal, issue_payload, version_choices


class GatewayTests(unittest.TestCase):
    def test_payload_no_mentions(self):
        p = issue_payload("@here Kart clipped the wall", "Steps: drive at the wall by the turn.` @test")
        self.assertNotIn("@", p["title"] + p["body"])
        self.assertEqual(p["body"].count("```"), 2)

    def test_optional_diagnostics(self):
        details = "Grand Prix: map disappears when rotating."
        p = issue_payload("Landscape map missing", details, "Pixel 9 Pro, Android 16", "Alpha 1115")
        self.assertIn("Pixel 9 Pro, Android 16", p["body"])
        self.assertIn("Alpha 1115", p["body"])
        self.assertIn(details, p["body"])
        self.assertEqual(issue_payload("Landscape map missing", details)["body"].count("Not provided"), 2)
        self.assertIsNone(issue_payload("Landscape map missing", details, "a" * 101, ""))
        self.assertIsNone(issue_payload("Landscape map missing", details, "", "a" * 61))

    def test_enabled_report_opens_three_field_modal(self):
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
            self.assertEqual(len(modal.to_components()), 3)
            self.assertFalse(modal.device.required)

            await bot.close()
        asyncio.run(exercise())

    def test_version_list_skips_private_and_drafts(self):
        common = dict(draft=False, published_at="2026-12-12T14:00:00Z")
        rows = [dict(common, id=1, tag_name="v0.1-alpha"),
                dict(common, id=2, tag_name="tester-1115"),
                dict(common, id=3, tag_name="v0.2-alpha"),
                dict(common, id=4, tag_name="v0.3", draft=True)]
        self.assertEqual(version_choices(rows), ["v0.2-alpha", "v0.1-alpha"])

    def test_confirm_flow_never_posts_until_owner_confirms(self):
        async def exercise():
            user = SimpleNamespace(id=42)
            report = SimpleNamespace(user=user, id=100,
                response=SimpleNamespace(defer=AsyncMock()),
                edit_original_response=AsyncMock())
            bot = SimpleNamespace(denial=lambda _: None, report_versions=AsyncMock(return_value=["v0.1-alpha"]),
                                  publish=AsyncMock(return_value="Created"))
            modal = ReportModal(bot)
            modal.short_title._value = "Landscape map missing"
            modal.details._value = "Grand Prix: map disappears when rotating."
            modal.device._value = "Pixel 9 Pro, Android 16"
            await modal.on_submit(report)
            bot.publish.assert_not_awaited()
            view = report.edit_original_response.await_args.kwargs["view"]
            self.assertIsInstance(view, ConfirmReport)
            self.assertFalse(await view.interaction_check(SimpleNamespace(user=SimpleNamespace(id=99))))
            self.assertTrue(await view.interaction_check(report))
            interaction = SimpleNamespace(user=user, response=SimpleNamespace(defer=AsyncMock(),
                edit_message=AsyncMock(), send_message=AsyncMock()), edit_original_response=AsyncMock())
            await view.choose_version(interaction, "2")
            bot.publish.assert_not_awaited()
            await view.post.callback(interaction)
            self.assertIn("v0.1-alpha", bot.publish.await_args.args[1]["body"])
            self.assertEqual(bot.publish.await_args.args[0], 100)
            await view.post.callback(interaction)
            bot.publish.assert_awaited_once()
            cancelled = ConfirmReport(bot, report, "Landscape map missing", "Example description here.", "", [])
            await cancelled.cancel.callback(interaction)
            await cancelled.post.callback(interaction)
            bot.publish.assert_awaited_once()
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
