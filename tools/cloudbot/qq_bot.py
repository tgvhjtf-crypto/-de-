"""QQ Open Platform webhook. Receives GROUP_AT_MESSAGE_CREATE only."""

import asyncio
import os
import time
from collections import OrderedDict

import nonebot
from nonebot import on_type
from nonebot.adapters.qq import Adapter, Bot
from nonebot.adapters.qq.event import GroupAtMessageCreateEvent
from assistant import Cloud


def setup():
    appid = os.getenv("CLOUD_QQ_APP_ID", "").strip()
    secret = os.getenv("CLOUD_QQ_SECRET", "").strip()
    if not appid or not secret:
        raise SystemExit(
            "需在本机设置 QQ 开放平台机器人的 CLOUD_QQ_APP_ID 与 CLOUD_QQ_SECRET，勿使用个人账号密码。"
        )
    nonebot.init(
        driver="~fastapi+~httpx",
        host="127.0.0.1",
        port=8091,
        log_level="WARNING",
        qq_verify_webhook=True,
        qq_bots=[dict(id=appid, secret=secret, use_websocket=False)],
    )
    nonebot.get_driver().register_adapter(Adapter)
    matcher = on_type(GroupAtMessageCreateEvent, priority=10, block=True)
    cloud = Cloud()
    pending = asyncio.Lock()
    seen = OrderedDict()

    @matcher.handle()
    async def respond(bot: Bot, event: GroupAtMessageCreateEvent):
        if event.author.bot or not event.get_plaintext().strip():
            return
        now = time.monotonic()
        while seen and (len(seen) >= 1024 or next(iter(seen.values())) < now - 300):
            seen.popitem(last=False)
        key = (event.group_openid, event.id)
        if key in seen:
            return
        seen[key] = now
        if pending.locked():
            result = "正在生成上一条回复，请稍后再问。"
        else:
            async with pending:
                result = await asyncio.to_thread(
                    cloud.reply, event.get_plaintext(), event.group_openid, event.get_user_id()
                )
        await bot.send(event, result)

    return matcher


if __name__ == "__main__":
    setup()
    nonebot.run()
