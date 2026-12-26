import json
import unittest
from assistant import HERE, Cloud, classify, train, teach, personal_model
from pathlib import Path
from tempfile import TemporaryDirectory


class AssistantTests(unittest.TestCase):
    def setUp(self):
        self.turns = []
        self.time = 0
        self.bot = Cloud(chat=lambda msgs: self.turns.append(msgs) or "嗯", clock=lambda: self.time)

    def test_reproducible(self):
        self.assertEqual(self.bot.model, train(json.loads((HERE / "knowledge.json").read_text())))

    def test_routing(self):
        for q, expected in [
            ("小米15切出去再进去游戏就黑屏了", "黑屏与比例"),
            ("shizuku一直连接不上虚拟屏怎么办", "Shizuku"),
            ("无线调试的端口选哪个", "无线调试"),
            ("平板玩半小时陀螺仪不跟手了", "触摸与陀螺仪"),
            ("如何获取最新安装包", "更新与下载"),
            ("我们聊聊周末去哪里玩", None),
        ]:
            with self.subTest(q=q):
                self.assertEqual(classify(self.bot.model, q), expected)

    def test_explicit_aggregate(self):
        self.bot.reply("黑屏怎么办", "x")
        self.assertIn("没有", self.bot.reply("汇总", "x"))
        self.bot.reply("反馈 手搓感觉不跟手", "x")
        self.assertIn("触摸与陀螺仪 × 1", self.bot.reply("汇总", "x"))
        self.assertIn("没有", self.bot.reply("汇总", "y"))
        self.time = 86500
        self.assertIn("没有", self.bot.reply("汇总", "x"))

    def test_scoped_chat_context(self):
        self.bot.reply("给我起一个温暖的名字", "one", "A")
        self.bot.reply("再起一个", "one", "A")
        self.bot.reply("再起一个", "one", "B")
        self.bot.reply("再起一个", "two", "A")
        self.bot.reply("清空", "one", "A")
        self.bot.reply("再起一个", "one", "A")
        self.time = 901
        self.bot.reply("再起一个", "two", "A")
        self.assertEqual([len(x) for x in self.turns], [2, 4, 2, 2, 2, 2])

    def test_teach_personal_replies(self):
        with TemporaryDirectory() as folder:
            data = Path(folder)
            teach(data, "你们周末在哪集合", "在广场")
            teach(data, "你们周末在哪集合", "先到校门口集合")
            self.bot.custom = personal_model(data)
            self.assertEqual("先到校门口集合", self.bot.reply("你们周末在哪集合呀？"))
            self.assertEqual("嗯", self.bot.reply("周末你们要做什么"))
            with self.assertRaises(ValueError):
                teach(data, "密码是多少", "123456")
            self.assertEqual(1, personal_model(data)["examples"])

    def test_transient_summary(self):
        reply = self.bot.reply("归纳 进入游戏黑屏\nShizuku 虚拟屏服务未连接\n黑屏怎么办")
        self.assertIn("Shizuku × 1", reply)
        self.assertIn("黑屏与比例 × 2", reply)
        self.assertFalse(self.bot.feedback)
        self.assertFalse(self.turns)

    def test_game_chat_is_not_an_fps_ticket(self):
        for q in ["我喜欢打游戏", "最近天好热", "我今天学会打游戏了"]:
            self.assertEqual("嗯", self.bot.reply(q))
        self.assertFalse(self.bot.feedback)

    def test_private_not_forwarded(self):
        for msg in ["反馈 我的配对码是 123456", "192.168.1.3:4444", "token=foo"]:
            self.assertIn("敏感", self.bot.reply(msg))
        self.assertFalse(self.turns)
        self.assertFalse(self.bot.feedback)


if __name__ == "__main__":
    unittest.main()
