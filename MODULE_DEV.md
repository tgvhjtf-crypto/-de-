# 模块开发说明

云朵工具箱的“模块”仿照 KernelSU：把脚本打成一个文件刷入，点击运行、长按建桌面快捷方式、点卸载直接删除。
有了它，新增功能不需要重新编译 App，写个脚本就行。

## 1. 模块是什么

一个 **.zip 模块包**（或单个 **.sh 文件**）。刷入后解压到：

```
/sdcard/Android/data/com.example.stretchbox/files/modules/<id>/
```

脚本由 App 连接的服务进程运行，权限取决于用户选的启动方式：

| 启动方式 | 脚本运行身份 |
| --- | --- |
| Root | root（uid 0） |
| Shizuku（Root 授权） | root（uid 0） |
| Shizuku（ADB 授权）/ 内置 ADB | shell（uid 2000） |

脚本里用 `id -u` 判断当前身份，需要 root 的命令要自己先检查并给出提示。

## 2. 包结构

```
my-module.zip
├── module.prop      必须，放在压缩包根目录
├── run.sh           点击“运行”时执行
├── install.sh       可选，刷入后自动运行一次
├── uninstall.sh     可选，卸载前自动运行一次
└── 其他任意文件      脚本自己用到的资源
```

压缩包里多套一层文件夹也可以（只认唯一一层），但推荐直接放根目录。

### module.prop

UTF-8 文本，每行 `key=value`，`#` 开头是注释。

| 字段 | 必须 | 说明 |
| --- | --- | --- |
| `id` | 是 | 模块唯一标识，只能用字母、数字、`.`、`_`、`-`，最长 64 位。同 id 再次刷入会**整体覆盖**旧模块 |
| `name` | 否 | 显示名，缺省用 id |
| `version` | 否 | 版本号，显示在卡片右上角 |
| `author` | 否 | 作者 |
| `description` | 否 | 一句话说明 |
| `run` | 否 | 自定义“点击运行”的脚本路径（相对模块目录，如 `scripts/go.sh`） |

### 运行哪个脚本

“运行”按钮按顺序找：`module.prop` 里的 `run` → `run.sh` → `main.sh` → `service.sh`，用第一个存在的。都没有则按钮不可用，卡片显示“无 run.sh”。

### 单个 .sh 文件

直接刷入 `.sh` 也行：App 用文件名生成 id（文件名里不是字母数字的字符会变成 `_`），把内容保存为 `run.sh` 并生成 `module.prop`。适合快速试脚本。

## 3. 脚本运行环境

| 项目 | 说明 |
| --- | --- |
| 解释器 | `/system/bin/sh`（mksh）。**不是 bash**，不要用数组、`[[ ]]`、`<<<` 等 bash 专有语法；`#!` 行不起作用，写不写都行 |
| 工作目录 | 模块根目录 |
| 环境变量 | `MODDIR`（模块根目录）、`MODID`（模块 id）、`PATH`（已补上 `/system/bin`、`/system/xbin`、`/vendor/bin`、`/product/bin`） |
| 标准输入 | 已关闭，脚本不能等用户输入 |
| 输出 | stdout 和 stderr 合并，运行结束后一次性显示在弹窗里；超过 64KB 的部分丢弃 |
| 超时 | run.sh 300 秒、install.sh 120 秒、uninstall.sh 20 秒，超时会终止脚本进程并在输出末尾注明 |
| 退出码 | 输出最后会附上 `[退出码 N]` |
| 换行 | 刷入时会把 CRLF 自动转成 LF |

### 路径和命名限制（很重要）

为了安全，服务只会运行**文件名由字母、数字、`.`、`_`、`-`、`/` 组成、并以 `.sh` 结尾**的脚本。
所以脚本文件名、子目录名不能有中文、空格或其他符号，否则会提示“脚本必须位于本应用的模块目录内”。

### 存储位置的限制

模块目录在 `/sdcard` 下，这个分区**不允许直接执行二进制**。脚本本身通过 `sh` 运行没问题，
但如果带了可执行文件，要先复制到可执行的位置再运行，例如：

```sh
BIN=/data/local/tmp/$MODID
mkdir -p "$BIN"
cp "$MODDIR/bin/tool" "$BIN/tool"
chmod 755 "$BIN/tool"
"$BIN/tool"
```

### 数据要放哪

同 id 刷入新版本会删除旧目录，所以**不要把用户数据存在模块目录里**。持久化数据建议放 `/data/local/tmp/<id>/`（shell 和 root 都能写）。

## 4. 生命周期

| 操作 | 发生什么 |
| --- | --- |
| 刷入 | 校验并解压 → 如果有 `install.sh` 就运行一次（服务没连上则跳过）→ 出现在模块列表 |
| 点击卡片 / 运行 | 弹窗显示运行输出，跑完才能关闭，可复制输出、重新运行 |
| 长按卡片 | 请求把模块固定为桌面快捷方式，点它会打开 App 并直接运行该模块，关闭弹窗后自动退出 App |
| 卸载 | 有 `uninstall.sh` 就先运行（服务没连上则跳过），然后直接删除目录并停用快捷方式，不再确认 |

通过桌面快捷方式冷启动时，App 会等服务连接，最多等 25 秒；超时会提示“服务未连接”。

## 5. 刷入限制

- 文件不超过 64MB，解压后不超过 128MB，文件数不超过 3000。
- 压缩包里含 `../` 之类的路径会被整体拒绝（防 zip-slip）。
- `.sh` 单文件不能包含二进制内容。

## 6. 示例

仓库里附了 `example-hello.zip`，刷入后点运行就能看到设备信息和当前显示大小。

`run.sh`：

```sh
#!/system/bin/sh
echo "Hello from $MODID"
echo "运行身份 uid: $(id -u)   (0=Root, 2000=shell)"
echo "机型: $(getprop ro.product.model)  Android $(getprop ro.build.version.release)"
wm size
wm density
```

### 一个会改系统设置的模块（要记得写 uninstall.sh 恢复）

`run.sh`：

```sh
#!/system/bin/sh
wm density 360 && echo "已把 density 改成 360"
```

`uninstall.sh`：

```sh
#!/system/bin/sh
wm density reset && echo "已恢复默认 density"
```

### 打包

在模块目录里执行（注意 zip 的是目录**里面**的文件，不是外面套一层文件夹）：

```sh
cd my-module
zip -r ../my-module.zip module.prop run.sh uninstall.sh
```

### 调试技巧

1. 先在电脑上用 adb 试脚本：`adb push run.sh /data/local/tmp/ && adb shell sh /data/local/tmp/run.sh`。
2. 要测 root 行为：`adb shell su -c "sh /data/local/tmp/run.sh"`。
3. 脚本里多用 `echo` 打印中间状态，输出会完整显示在运行弹窗里。
4. 失败时先看输出末尾的 `[退出码 N]` 和 `ERR:` 开头的提示。

## 7. 安全须知

- 脚本以 root 或 shell 权限运行，能改系统设置、读写其他应用能碰到的文件。**只刷入你信任的模块**，发布模块时请开源或说明做了什么。
- 不要写“下载一段内容再直接执行”的脚本。
- 会修改系统设置的模块，请提供 `uninstall.sh` 或再点一次运行就能恢复的逻辑。
- 如果你的脚本要写入或删除文件，请只操作自己的目录。

## 8. 目前不支持的功能

欢迎一起补：

- 运行输出实时滚动（现在是跑完一次性显示）。
- 模块启用 / 停用开关、开机自动运行。
- 模块自带图标、模块更新检测、在线模块仓库。
- 脚本交互输入、模块自带 WebUI。
- LSP 启动模式下的模块运行（模块依赖 Shizuku / Root / 内置 ADB 服务）。

## 9. 参与开发

模块相关代码：

| 文件 | 作用 |
| --- | --- |
| `module/ModuleStore.kt` | 刷入、解压、卸载、桌面快捷方式、运行入口 |
| `ui/screens/ModulesScreen.kt` | 模块页界面 |
| `ui/ModuleRunDialog.kt` | 运行输出弹窗 |
| `service/StretchService.kt` 的 `runScript` | 服务进程里真正运行脚本，并做路径校验 |

提交模块或改进建议时，请附上 `module.prop`、脚本说明和已测试的启动方式（Root / Shizuku / 内置 ADB）。
