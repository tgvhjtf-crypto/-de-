"""Local text model, tool FAQ and optional on-device OpenAI-compatible inference."""

import argparse
import json
import math
import os
import re
import time
import urllib.request
from collections import Counter, OrderedDict, deque
from pathlib import Path

HERE = Path(__file__).resolve().parent
SYSTEM = (
    "你是云朵助手，一个中文聊天机器人。自然简短地回复，遇到不确定的版本和设备问题说明不确定。"
    "不要冒充真人，不索要账号、密钥、验证码、地址，也不要声称已在用户设备执行动作。"
    "不要生成下载链接或要求用户提供完整日志。"
)
PRIVATE = re.compile(
    r"(?i)密码|验证码|配对码[是为:：\s]*\d|[a-z0-9._%+-]+@[a-z0-9.-]+\.[a-z]{2,}|"
    r"\b(?:\d{1,3}\.){3}\d{1,3}\b|\d{6,}|sk-[A-Za-z0-9_-]+|(?:secret|token|cookie)\s*[:=]|https?://"
)


def style_prompt():
    custom = HERE / "private" / "personality.json"
    data = json.loads(
        (custom if custom.is_file() else HERE / "personality.json").read_text(encoding="utf-8")
    )
    lines = [SYSTEM, data["style"][:180]]
    for q, a in data["examples"][:4]:
        lines.append(f"表达方式示例，用户问「{q[:60]}」，助手答「{a[:100]}」。")
    return "\n".join(lines)


def features(text):
    text = re.sub(r"[^a-z0-9\u3400-\u9fff]", "", text.lower())
    return Counter(text[i : i + n] for n in (1, 2, 3) for i in range(len(text) - n + 1))


def norm(v):
    length = math.sqrt(sum(x * x for x in v.values())) or 1
    return {k: x / length for k, x in v.items()}


def train(source):
    # A TF-IDF nearest-centroid classifier. Only curated examples enter the model.
    docs = [(tag, features(q)) for tag, entry in source.items() for q in entry["examples"]]
    df = Counter(k for _, words in docs for k in words)
    idf = {
        k: (1 + math.log((1 + len(docs)) / (1 + f))) * (1 if len(k) > 1 else 0.56)
        for k, f in df.items()
    }
    centers = {k: Counter() for k in source}
    for tag, word in docs:
        centers[tag].update(norm({k: idf[k] * v for k, v in word.items()}))
    return dict(
        idf=idf,
        centers={k: norm(v) for k, v in centers.items()},
        answers={k: v["reply"] for k, v in source.items()},
        examples=len(docs),
    )


def classify(model, text, threshold=0.145):
    words = features(text)
    x = norm({k: model["idf"].get(k, 2.0) * v for k, v in words.items()})
    scores = sorted(
        ((sum(w * x.get(k, 0) for k, w in v.items()), tag) for tag, v in model["centers"].items()),
        reverse=True,
    )
    score, tag = scores[0]
    return (
        tag if score >= threshold and (len(scores) == 1 or score - scores[1][0] >= 0.026) else None
    )


def teach(folder, question, answer):
    """Train locally from one manually authored, public-safe reply at a time."""
    question, answer = question.strip(), answer.strip()
    if not features(question) or not answer or len(question) > 120 or len(answer) > 300:
        raise ValueError("请填写有效问答，问题最多 120 字，回答最多 300 字。")
    if PRIVATE.search(question) or PRIVATE.search(answer):
        raise ValueError("请先去掉敏感信息和链接。")
    folder.mkdir(parents=True, exist_ok=True)
    path = folder / "replies.json"
    pairs = json.loads(path.read_text(encoding="utf-8")) if path.exists() else {}
    pairs[question] = answer
    if len(pairs) > 500:
        raise ValueError("自定义问答已满 500 条，请先整理。")
    tmp = path.with_suffix(".part")
    tmp.write_text(json.dumps(pairs, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    tmp.replace(path)
    return personal_model(folder)


def personal_model(folder):
    path = folder / "replies.json"
    if not path.exists():
        return None
    pairs = json.loads(path.read_text(encoding="utf-8"))
    groups = {}
    for q, a in pairs.items():
        groups.setdefault(a, {"reply": a, "examples": []})["examples"].append(q)
    return train(groups) if groups else None


def generate(messages):
    key = os.getenv("CLOUD_LOCAL_KEY")
    if not key:
        raise OSError("chat disabled")

    # Only localhost. Disable proxy discovery and redirects so group content stays local.
    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self, *args):
            return None

    client = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())
    body = json.dumps(
        dict(
            model=os.getenv("CLOUD_MODEL", "cloud"),
            messages=messages,
            temperature=0.7,
            max_tokens=220,
            stream=False,
            chat_template_kwargs={"enable_thinking": False},
        )
    ).encode()
    req = urllib.request.Request(
        "http://127.0.0.1:8080/v1/chat/completions",
        data=body,
        headers={"Content-Type": "application/json", "Authorization": "Bearer " + key},
    )
    with client.open(req, timeout=18) as r:
        result = json.loads(r.read(65536))["choices"][0]["message"]["content"]
    if not isinstance(result, str):
        raise ValueError("invalid response")
    clean = re.sub(r"<think>.*?(?:</think>|$)", "", result, flags=re.S).strip()
    if not clean or PRIVATE.search(clean):
        raise ValueError("unsafe or empty response")
    return clean[:500]


class Cloud:
    def __init__(self, model=None, chat=generate, clock=time.monotonic):
        local = HERE / "private" / "model.json"
        self.model = model or json.loads(
            (local if local.exists() else HERE / "model.json").read_text(encoding="utf-8")
        )
        self.chat, self.clock = chat, clock
        self.prompt = style_prompt()
        self.custom = personal_model(HERE / "private")
        self.memory = OrderedDict()
        self.feedback = deque(maxlen=2000)

    def expire(self):
        now = self.clock()
        while self.feedback and self.feedback[0][0] <= now - 86400:
            self.feedback.popleft()
        while self.memory and next(iter(self.memory.values()))[0] <= now - 900:
            self.memory.popitem(last=False)

    def reply(self, text, group="local", user="local"):
        self.expire()
        text = text.strip()
        key = (group, user)
        if text == "清空":
            self.memory.pop(key, None)
            return "已清空你在这里的对话上下文。"
        if text in ("汇总", "归纳", "反馈汇总"):
            counts = Counter(k for _, g, k in self.feedback if g == group)
            return (
                (
                    "本群近24小时主动反馈（本次启动以来）\n"
                    + "\n".join(f"{k} × {v}" for k, v in counts.most_common())
                )
                if counts
                else "本群暂时没有主动反馈。"
            )
        if not text or len(text) > 800:
            return "请发一段不超过 800 字的文字。"
        if PRIVATE.search(text):
            return "请先去掉链接、账号、验证码、地址等敏感信息，再描述问题。"
        if text == "帮助":
            return "直接聊天或提问。反馈 + 问题 只记分类，汇总 查看本群统计，归纳 + 多行问题 临时整理，清空 删除你的临时上下文。"
        if text.startswith(("归纳 ", "归纳\n", "归纳：")):
            rows = [line.strip() for line in text[3:].splitlines() if line.strip()]
            if not rows:
                return "每行发一个问题即可。"
            counts = Counter()
            for row in rows:
                key = classify(self.model, row)
                counts[key if key and key != "闲聊" else "待分类"] += 1
            items = [f"{k} × {v}" for k, v in counts.most_common()]
            first = next((k for k, _ in counts.most_common() if k != "待分类"), None)
            if first:
                items.append("优先排查 · " + self.model["answers"][first])
            return "本次整理（不存入反馈）\n" + "\n".join(items)
        report = text.startswith("反馈")
        query = text[2:].strip(" ：:") if report else text
        if not query:
            return "例如：反馈 切后台再进游戏时黑屏"
        tag = classify(self.model, query)
        if report:
            topic = tag if tag and tag != "闲聊" else "待分类"
            self.feedback.append((self.clock(), group, topic))
            return f"已记入本群反馈「{topic}」，只统计类别。" + (
                self.model["answers"][tag] if topic != "待分类" else ""
            )
        if self.custom:
            personal = classify(self.custom, query, threshold=0.68)
            if personal:
                return personal
        if tag and tag != "闲聊":
            return self.model["answers"][tag]
        previous = self.memory.get(key, (0, []))[1]
        while previous and sum(len(m["content"]) for m in previous) + len(query) > 1800:
            previous = previous[2:]
        turn = {"role": "user", "content": query}
        try:
            answer = self.chat([{"role": "system", "content": self.prompt}, *previous, turn])
        except (OSError, ValueError, KeyError, IndexError, TypeError):
            if tag == "闲聊":
                return self.model["answers"][tag]
            return "本地聊天暂不可用。现在可以问工具箱的用法，或发送“帮助”。"
        self.memory.pop(key, None)
        self.memory[key] = (
            self.clock(),
            [*previous, turn, {"role": "assistant", "content": answer}][-6:],
        )
        if len(self.memory) > 128:
            self.memory.popitem(last=False)
        return answer


if __name__ == "__main__":
    cli = argparse.ArgumentParser()
    cli.add_argument("--train", action="store_true")
    cli.add_argument("--teach", action="store_true")
    cli.add_argument("--ask")
    args = cli.parse_args()
    if args.teach:
        print("只教自己编写、可以公开的问答。重启后，群成员也能获得这些回答。")
        try:
            custom = teach(HERE / "private", input("常见问法 > "), input("你希望它怎么回 > "))
            print("已训练", custom["examples"], "条自定义问答。再次输入同一问题可替换回答。")
        except (EOFError, KeyboardInterrupt, ValueError) as error:
            raise SystemExit(str(error) or "已取消")
    elif args.train:
        source = HERE / "private" / "knowledge.json"
        if not source.exists():
            source = HERE / "knowledge.json"
        model = train(json.loads(source.read_text(encoding="utf-8")))
        output = source.with_name("model.json")
        temp = output.with_suffix(".part")
        temp.write_text(
            json.dumps(model, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8"
        )
        temp.replace(output)
        print("训练完成", len(model["centers"]), "类", model["examples"], "条人工示例")
    elif args.ask:
        print(Cloud().reply(args.ask))
    else:
        bot = Cloud()
        while True:
            try:
                text = input("你 > ")
            except (KeyboardInterrupt, EOFError):
                break
            if text == "/exit":
                break
            print("云朵 >", bot.reply(text))
