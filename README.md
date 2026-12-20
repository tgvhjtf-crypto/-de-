# StretchBox · 云朵工具箱

StretchBox is a GPL-3.0 Android app that lets players adjust a game's aspect ratio and rendering resolution on phones and tablets. Its main engineering challenge is keeping touches aligned with the image as it scales. The latest preview maps input to the active game surface and tests whether a tap reaches the same point through Android's native and view input paths.

[Stable APK](https://github.com/tgvhjtf-crypto/-de-/releases/latest) · [Touch fix preview](https://github.com/tgvhjtf-crypto/-de-/releases/tag/preview-62081022) · [Build and contribute](CONTRIBUTING.md) · [中文说明](#中文说明)

| Project evidence | Where to verify |
| --- | --- |
| **Reach** | GitHub recorded **530 APK downloads across 14 stable releases** as of 20 December 2026. The count includes repeat downloads. [Breakdown and method](docs/RELEASES.md) |
| **Maintenance** | [@tgvhjtf-crypto](https://github.com/tgvhjtf-crypto) maintains the project. See [commit history](https://github.com/tgvhjtf-crypto/-de-/commits/main/) and [signed releases](https://github.com/tgvhjtf-crypto/-de-/releases). |
| **Regression testing** | [Preview 3.1.62081022](https://github.com/tgvhjtf-crypto/-de-/actions/runs/50626707156) passed 26 automated tests, including 10 for touch input. [Test source](https://github.com/tgvhjtf-crypto/-de-/tree/preview-62081022/app/src/test/java/com/yunduo/stretchbox/lsp) |

### One bug, two coordinate systems

A game can draw into a 150 × 120 buffer while Android displays it in a 200 × 100 view. If the view begins at (30, 20), a window tap at (130, 70) and a local tap at (100, 50) should both reach **(75, 60)** in the buffer. The preview checks that mapping near all four corners and at the center. Physical devices and individual game engines still need testing.

[View the fix](https://github.com/tgvhjtf-crypto/-de-/commit/c988fdfe2363507c09df4a7ddd936561f776088a) · [Device test checklist](https://github.com/tgvhjtf-crypto/-de-/blob/preview-62081022/docs/INPUT_AND_LOCALIZATION_QA.md) · [Report a problem](https://github.com/tgvhjtf-crypto/-de-/issues/new/choose)

## 中文说明

云朵工具箱适用于 **Android 11 及以上**的手机和平板。你可以按游戏调整画面比例和渲染分辨率，使用虚拟屏和 OpenGL 滤镜，或在兼容设备上选用其他启动方式。更高的分辨率会增加渲染负担，实际效果取决于设备和游戏。

- **日常使用**请下载[最新正式版](https://github.com/tgvhjtf-crypto/-de-/releases/latest)里的 `StretchBox.apk`。官方永久免费，无需激活码。
- **测试触摸修正**请使用 [LSP 测试版 3.1.62081022](https://github.com/tgvhjtf-crypto/-de-/releases/tag/preview-62081022)。安装后打开「画面 → LSP 模式 → 触摸坐标修正」，重置微调后强行停止游戏再启动。按钮灰色表示已是默认值。
- **源码对应关系**请以各 Release 的标签为准。测试版的修复和测试保留在[对应标签](https://github.com/tgvhjtf-crypto/-de-/tree/preview-62081022)，与 `main` 分开。进入游戏前请确认游戏规则允许使用所选功能。只向可信软件授予必要权限。

## 开发与维护

| 入口 | 内容 |
| --- | --- |
| [构建和贡献](CONTRIBUTING.md) | 本地构建、复现测试和提交修改 |
| [渲染器](app/src/main/java/com/yunduo/stretchbox/render/StretchRenderer.kt) · [输入模块](app/src/main/java/com/yunduo/stretchbox/lsp/) | 画面缩放、图像处理和触摸换算 |
| [模块开发](MODULE_DEV.md) · [维护手册](docs/MAINTENANCE.md) | 目录结构、签名和发布流程 |
| [更新记录](CHANGELOG.md) · [问题反馈](https://github.com/tgvhjtf-crypto/-de-/issues/new/choose) | 版本变化、设备兼容性和复现步骤 |

## 许可与来源

代码采用 [GNU GPL v3](LICENSE)。分发时请保留版权声明，标明修改，遵守对应源码的提供义务。第三方组件见[开源声明](THIRD_PARTY_NOTICES.md)。

GPL 允许收费分发。项目名称和图标不能用于冒充官方，修改版请使用自己的名称与图标。官方版本通过本仓库 Releases 和作者公布的网盘免费提供。可在「设置 → 关于 → 签名指纹」核对安装包。请勿在公开反馈中上传密钥、个人信息或未脱敏的日志。
