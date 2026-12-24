"""Offline checks only. These tests never send a QQ message."""

import importlib.util
import os
import unittest
from unittest.mock import AsyncMock, patch


@unittest.skipUnless(importlib.util.find_spec("nonebot"), "install requirements.txt for QQ tests")
class QQTests(unittest.IsolatedAsyncioTestCase):
    @classmethod
    def setUpClass(cls):
        from qq_bot import setup

        with patch.dict(
            os.environ, CLOUD_QQ_APP_ID="local_test", CLOUD_QQ_SECRET="dummy_for_offline_tests"
        ):
            cls.handler = staticmethod(setup().handlers[0].call)

    def test_unauthenticated_webhook(self):
        import nonebot
        from fastapi.testclient import TestClient

        with TestClient(nonebot.get_app()) as client:
            reply = client.post("/qq/webhook", json={})
            self.assertEqual(reply.status_code, 403)
            reply = client.post(
                "/qq/webhook",
                headers={"X-Bot-Appid": "local_test"},
                json={"op": 0, "s": 1, "t": "GROUP_AT_MESSAGE_CREATE", "d": {}},
            )
            self.assertEqual(reply.status_code, 403)

    async def test_group_mention_and_replay(self):
        from qq_bot import GroupAtMessageCreateEvent

        def mention(uid, text, group="test_group", bot=False):
            return GroupAtMessageCreateEvent(
                id=uid,
                content="  " + text,
                timestamp="2025-01-01T00:00:00Z",
                author=dict(member_openid="member", id="user", bot=bot, member_role="member"),
                group_id=group,
                group_openid=group,
            )

        fake = AsyncMock()
        event = mention("one", "反馈 进入游戏黑屏")
        await self.handler(fake, event)
        await self.handler(fake, event)
        await self.handler(fake, mention("two", "帮助", bot=True))
        await self.handler(fake, mention("three", ""))
        self.assertEqual(fake.send.await_count, 1)
        await self.handler(fake, mention("four", "汇总"))
        self.assertIn("黑屏与比例 × 1", fake.send.call_args.args[1])
        await self.handler(fake, mention("five", "汇总", group="another"))
        self.assertIn("没有", fake.send.call_args.args[1])


if __name__ == "__main__":
    unittest.main()
