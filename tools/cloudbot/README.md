# 云朵助手

可以直接在小米 Pad 7S Pro 上试。小米 15 留给游戏和 QQ 测试。两个设备不需要同时运行模型。助手和云朵工具箱分开运行，无需 Root、Shizuku、个人 QQ 密码或云端模型密钥。

| 目的 | 运行方式 | 需要什么 |
| --- | --- | --- |
| 先体验工具箱答疑和整理反馈 | `python3 assistant.py` | Python 3.10+，无需下载大模型 |
| 日常聊天及多轮上下文 | `bash start.sh` | llama.cpp，首次下载约 640 MB |
| 教它一句常用回复 | `python3 assistant.py --teach` | 手写一组可以公开的问答 |
| 群里 @ 答疑 | `python3 qq_bot.py` 或 `bash start.sh qq` | QQ 官方机器人和公网 HTTPS 回调 |

## 在小米平板上运行

通过 [Termux 官方项目](https://github.com/termux/termux-app#installation) 查看安装方式。把 CloudBot-starter.zip 放在 Android 的 Download 文件夹，打开 Termux 并运行下列命令。首次授权文件访问后，等授权对话框关闭再继续。升级前请备份旧目录里的 private。

```bash
pkg update
pkg install python curl unzip
termux-setup-storage
unzip ~/storage/downloads/CloudBot-starter.zip -d ~
cd ~/cloudbot
python3 assistant.py --ask 'Shizuku 服务绑定失败怎么办'
```

如果从仓库取得源代码，直接进入 tools/cloudbot 目录即可。日常聊天再安装 llama.cpp。

```bash
pkg install llama-cpp
bash start.sh
```

输入两条消息试试记忆，例如「我给猫取名叫小橘」和「刚才那只猫叫什么」。输入「清空」清除这次会话的上下文，输入 `/exit` 退出。下次只需 `cd ~/cloudbot` 和 `bash start.sh`。建议使用 Wi-Fi，先预留 1 GB 以上存储空间。聊天会增加耗电、发热和后台内存压力，测游戏时请在游戏设备上退出助手。

启动脚本使用 [Qwen3-0.6B-GGUF](https://huggingface.co/Qwen/Qwen3-0.6B-GGUF) 的 Q8_0 权重，并校验 SHA-256。下载中断时重跑即可。若网络无法访问，可从[官方固定版本](https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/resolve/23749fefcc72300e3a2ad315e1317431b06b590a/Qwen3-0.6B-Q8_0.gguf) 离线取得同一文件，放到 `private/Qwen3-0.6B-Q8_0.gguf`。也可通过环境变量 CLOUD_QWEN_PATH 指定已下载文件。权重不在此包中。

```text
9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031
```

本地模型只监听 127.0.0.1 的 8080 端口，启动时生成临时认证密钥。首次启动失败先检查 `llama-server --version`、端口占用和 `private/llama.log`。脚本在 Linux 下用 llama.cpp b13689 测过，Termux 的包版本和小米后台限制可能影响运行。请勿公开原始日志。

## 让它更像你

1. 用 `python3 assistant.py --teach` 输入自己编写的常见问法和理想回复。再次输入同一个问题可改写。重启助手后，高相似度问题会优先采用自定义回答。最多 500 条，保存到 private/replies.json。此文件中的回答可能直接发到群内。
2. 修改日常聊天语气时，执行 `mkdir -p private` 和 `cp -n personality.json private/`，编辑 private/personality.json 的 style 和 examples。最多使用 4 个示例。这会改变聊天提示词。
3. 训练工具箱分类器时，把下面的知识库复制到 private，增补每一类的 examples，核查 reply 后重新训练。默认提供 96 条手写示例、10 类主题。算法用 1 至 3 字的词片段做 TF-IDF 加权，计算每一类的中心向量。评估时要另外准备没放进训练集的问法。

```bash
mkdir -p private
cp -n knowledge.json private/
# 用文本编辑器补充 private/knowledge.json
python3 assistant.py --train
python3 assistant.py --ask '平板玩久了陀螺仪不跟手怎么办'
```

这两种小型匹配模型都能在手机上训练。通用聊天使用现成的 Qwen 权重，本项目没有对其做微调。它可能误解问题或编造答案，涉及版本、授权和安装操作请以官方文档为准。群聊原文不会自动进入训练集。不要使用未获同意的聊天记录，也不要将密钥、地址或私人信息写入样例。

## 群内使用

仅处理群内 @ 机器人的文字消息。以下示例在本地聊天模式下也能试，省略 @ 即可。

- `@云朵助手 Shizuku 已授权但虚拟屏服务连不上` 查询排查建议。
- `@云朵助手 反馈 切后台再回来黑屏` 记录一条问题分类。
- `@云朵助手 汇总` 查看本群近 24 小时主动反馈的各类数量。只看本次启动以来的记录，所有群合计最多保留 2,000 条，重启清空。
- `@云朵助手 归纳` 后换行，每行写一条已脱敏的问题，返回分类、数量和优先排查建议。此次整理不计入统计，也不会自动读取群历史。
- `@云朵助手 清空` 删除当前群内属于自己的临时上下文。

每条消息最多 800 字。每个群、每位用户的聊天上下文分开存放，最多 3 轮。闲置 15 分钟后会在下次请求时清理，总计最多 128 组。反馈只在内存记录分类、群标识和时间。QQ 平台、服务器和反向代理各有日志策略，部署时请关闭请求正文记录，提醒群成员不要发敏感信息。内容过滤只做基础检查，不能保证识别所有隐私。

## 接入官方 QQ 机器人

使用 [QQ 开放平台](https://q.qq.com/) 核准的机器人应用，配置群 @ 消息权限和测试群。请遵循平台的注册、测试和上线要求。普通个人 QQ 账号不能直接填进此程序。先做本地试验，再在能长期在线并提供 HTTPS 的主机上部署。安卓后台进程可能会被系统回收。

在同一台部署主机的 cloudbot 目录使用 Python 3.11 或 3.12，执行以下命令。AppID 和密钥仅在自己设备终端输入，勿粘贴到聊天、代码或仓库。

```bash
python3 -m venv .venv
source .venv/bin/activate
python3 -m pip install -r requirements.txt
read -r -p '机器人 AppID ' CLOUD_QQ_APP_ID
read -rs -p '机器人 AppSecret ' CLOUD_QQ_SECRET
echo
export CLOUD_QQ_APP_ID CLOUD_QQ_SECRET
python3 qq_bot.py
```

上述命令开启轻量答疑模式。如需群内闲聊，在同一主机上安装 [llama.cpp](https://github.com/ggml-org/llama.cpp)，最后一行改用 `bash start.sh qq`。结束后执行 `unset CLOUD_QQ_APP_ID CLOUD_QQ_SECRET`。不要将个人 QQ 密码、短信验证码或登录令牌交给机器人。

将你控制的 HTTPS 域名下的 `/qq/webhook` 路径反向代理到本机 `http://127.0.0.1:8091/qq/webhook`，保留原始请求体和签名头。在开放平台填入此 HTTPS 回调并按平台提示完成验证，只订阅群 @ 事件 GROUP_AT_MESSAGE_CREATE。不要把模型端口 8080、服务端口 8091 或其他本机路径直接暴露到公网。先在测试群发送“帮助”，确认普通消息没有回复、@ 消息只回复一次。平台审核、可用域名、真实回调和群收发需要在你的环境完成。

## 验证与开源组件

`python3 -m unittest test_assistant test_qq` 运行离线测试。未安装 QQ 依赖时会跳过适配器测试。测试使用模拟事件和本地请求，不发送真实群消息。问答程序遵循仓库 GPL-3.0 许可。独立安装的 [NoneBot2](https://github.com/nonebot/nonebot2)、[QQ 适配器](https://github.com/nonebot/adapter-qq)、llama.cpp 与 Qwen 权重遵循各自许可。
