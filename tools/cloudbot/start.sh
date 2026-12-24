#!/usr/bin/env bash
# Run from a private, writable Termux or Linux directory.
set -eu
umask 077
cd "$(dirname "$0")"
mode="${1:-chat}"
case "$mode" in
    chat|qq) ;;
    *) echo '用法  bash start.sh [qq]' >&2; exit 2 ;;
esac
for tool in python3 curl sha256sum llama-server; do
    command -v "$tool" >/dev/null || { echo "缺少 $tool，请先按 README.md 安装依赖。" >&2; exit 1; }
done
if [[ "$mode" = qq ]]; then
    : "${CLOUD_QQ_APP_ID:?请先设置机器人 AppID}" "${CLOUD_QQ_SECRET:?请先设置机器人密钥}"
    python3 -c 'import nonebot.adapters.qq'
fi
name=Qwen3-0.6B-Q8_0.gguf
model="${CLOUD_QWEN_PATH:-private/$name}"
sha=9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031
url="https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/resolve/23749fefcc72300e3a2ad315e1317431b06b590a/$name"
verify() {
    printf '%s  %s\n' "$sha" "$1" | sha256sum -c -
}
mkdir -p private
if [[ ! -f "$model" ]]; then
    [[ -z "${CLOUD_QWEN_PATH:-}" ]] || { echo "找不到指定的模型文件。" >&2; exit 1; }
    echo '首次下载 Qwen3-0.6B（约 640 MB）。中断后可重新运行，也可以先按 README 离线放入权重。'
    env -u CLOUD_QQ_APP_ID -u CLOUD_QQ_SECRET curl -fL --retry 2 --proto '=https' --proto-redir '=https' --continue-at - -o "$model.part" "$url"
    verify "$model.part" || { echo '下载校验失败，请移走损坏的 .part 文件后重试。' >&2; exit 1; }
    mv "$model.part" "$model"
else
    verify "$model" || { echo '模型校验失败，已停止。' >&2; exit 1; }
fi
export CLOUD_LOCAL_KEY="$(python3 -c 'import secrets;print(secrets.token_hex(24))')"
env -u CLOUD_QQ_APP_ID -u CLOUD_QQ_SECRET LLAMA_API_KEY="$CLOUD_LOCAL_KEY" llama-server -m "$model" \
    --host 127.0.0.1 --port 8080 --alias cloud -t 2 -c 4096 -np 1 --no-webui --reasoning off \
    >private/llama.log 2>&1 &
pid=$!
stop_server() {
    kill "$pid" 2>/dev/null || true
    wait "$pid" 2>/dev/null || true
}
trap stop_server EXIT
trap 'exit 130' INT TERM HUP
for ((i=0; i<120; i++)); do
    kill -0 "$pid" 2>/dev/null || break
    if curl --noproxy '*' --max-time 2 -fs http://127.0.0.1:8080/health >/dev/null; then
        kill -0 "$pid" 2>/dev/null || break
        if [[ "$mode" = qq ]]; then python3 qq_bot.py; else python3 assistant.py; fi
        exit 0
    fi
    sleep 1
done
echo '本地模型未能启动，请检查 8080 端口及 private/llama.log。' >&2
exit 1
