# 云朵工具箱迁移版

**旧工具箱已停止维护。** 当前版本覆盖安装后，仅提供下载或打开 [云朵](https://github.com/tgvhjtf-crypto/Axis/releases/tag/v1.0.0) 和退出两个操作。更新前请先结束游戏、恢复系统设置、停用旧 LSPosed 模块并记录所需配置。旧偏好保留在本机，无法在迁移页查看或自动导入云朵。

- 工具箱沿用 `com.yunduo.stretchbox`，云朵使用 `io.axis.play`。迁移页只会打开签名匹配且版本号至少为 11 的云朵。
- 迁移版从 `app/migration.gradle.kts` 和 `app/src/migration` 构建。运行 `gradle testDebugUnitTest assembleRelease` 可测试并打包。正式覆盖安装需使用原工具箱签名。
- 旧版仍按自身规则检查真实版本。新版云朵的更新通道独立，累计跳过四个不同版本后要求更新。
- 下方内容仅记录历史版本功能。上一个完整工具箱版本为 [3.1.62788494](https://github.com/tgvhjtf-crypto/-de-/releases/tag/v3.1.62788494)。

---

# 云朵工具箱（StretchBox）

> 本仓库已完成 **阶段一（标准目录拆分 + CI/CD 与 Secrets 签名迁移）**、**阶段二（特权服务安全加固）**，并已更换正式包名与签名密钥。

## 开发版使用入口

- Shizuku 已授权但服务未连接时，可在首页查看重试状态。两次绑定均失败后，可手动切换到已授权的内置无线 ADB。使用无线调试启动的 Shizuku 和内置 ADB 均可用 Shell 身份创建虚拟屏。
- 「设置 → 工具箱与监控 → 监控概览」可查看上一局 GL 帧率、长帧和工具箱侧的触摸耗时。「画面 → 滤镜 → 截图与滤镜工具」可用自己的截图预览滤镜、导入 3D LUT 和分享调色参数。
- [云朵助手](tools/cloudbot/README.md) 是独立的本地聊天与群答疑工具。支持在 Android 终端训练常见问题分类、添加自定义问答，以及通过 QQ 官方机器人接收群内 @。工具箱 APK 不加载模型，也不向助手转发游戏数据。

## 本次界面与输入更新

- 四个主分类为首页、画面、准星、设置，滤镜从画面进入。准星支持内置样式、图片、拖动预览、位置微调、颜色及自动保存，预览与游戏容器共用绘制组件。
- Android 13 及以上默认开启四标签底栏液态玻璃，保留之前手动关闭的选择。可在「设置 → 外观 → 底栏液态玻璃」切换，面板晃动仍默认关闭。游戏面板只使用纯色或用户图片，不截取游戏帧。
- 设置可选跟随系统、简体中文、繁體中文和 English。英文覆盖主要界面、帮助和控制面板。公告和语言入口使用翻译资源，旧版动态界面通过系统 ICU 与人工术语表兼容繁体。用户内容和诊断原文保留原样。
- 在「画面 → 滤镜」选择预设，调整暗部、高光、自然饱和度与自适应锐化。长按预览对比原图。游戏中需要 GL 虚拟屏，可选原比例。
- ADB 支持自动发现与手动地址。配对与连接使用系统不同页面的端口，配对码不写入设置或日志。
- LSP 保留触摸事件的多指、历史采样与局部坐标，配置读取移出输入分发线程。
- 回归测试运行 gradle testDebugUnitTest，真机检查项目见 [验证说明](docs/INPUT_AND_LOCALIZATION_QA.md)。

## 画质与响应

先用「画面 → 原比例 → 均衡」建立基准。选择游戏能持续跑到的刷新率。需要比较响应时在厂商系统设置里关闭插帧，在轴向正常的设备关闭陀螺仪修复，开启「直通模式」并重新启动容器。直通暂停滤镜、锐化、翻转和轴向校正，显示器 Hz 不能代表游戏 FPS。原比例单独保存直通偏好。

「轻超采样」将虚拟屏宽高和 DPI 同步乘以 1.10，关闭锐化。基准 2560×1600 会请求 2816×1760，每帧增加 21% 像素。原有画质档请求 1.25×，每帧像素约增加 56%。受单边 4096 像素和 830 万总像素限制，实际值以预览为准。分辨率请求只作用于虚拟屏，游戏可能自行降分辨率。更高的像素量可能提高功耗和延迟。

## 授权与官方来源

官方永久免费提供本软件，不出售激活码或解锁资格。官方下载与版本信息见本仓库 Releases 和作者公布的渠道，请警惕冒充官方的收费销售。

代码以 **GPL-3.0** 发布，全文见 [LICENSE](LICENSE)。许可证允许使用、修改及收费分发。分发者应遵守版权声明、许可证和对应源码的提供义务。收费分发本身不等同于违反 GPL。

请勿用名称、图标或宣传内容冒充官方。修改版应说明来源、改动和维护者。独立品牌规则不会改变代码许可证授予的权利。

应用「设置 → 关于 → 签名指纹」可核对安装包是否与官方签名一致。未经修改的官方包也可能被别人收费转发，因此签名不能单独证明购买渠道的真实性。

发现冒充官方、删除版权声明或不履行源码义务的分发，可保存链接、宣传截图和安装包证据，再向平台投诉。

## 目录结构

```text
.
├── .github/workflows/build.yml     # GitHub Actions 构建与发布工作流
├── .gitignore                      # 排除签名密钥与构建产物
├── build.gradle.kts                # 根项目 Gradle 配置
├── settings.gradle.kts             # 仓库源与模块声明
├── gradle.properties
├── xposedstub/                     # 编译期 Xposed API 桩源码
└── app/
    ├── build.gradle.kts            # 包名 com.yunduo.stretchbox
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── aidl/com/yunduo/stretchbox/IStretchService.aidl
        ├── assets/sponsor.png
        ├── res/                    # 含占位图标 res/drawable/icon.png，可随时替换
        └── java/com/yunduo/stretchbox/
            ├── adb/       # 内置无线 ADB、BinderProvider、BinderSender
            ├── data/      # 配置、预设、比例换算
            ├── lsp/       # LSPosed 模块
            ├── module/    # 脚本模块仓库（SHA-256 防篡改）
            ├── render/    # OpenGL 拉伸渲染器
            ├── service/   # StretchService / RootMain / AdbMain
            ├── shizuku/   # ServiceClient / ShizukuState
            ├── ui/        # Compose 界面
            └── util/      # 日志 / 更新检查 / 刷新率控制
```

## 本次安全加固要点

1. **移除明文签名密钥**：`release.keystore` 与密码不再入库，全部改由 GitHub Secrets 注入（构建后自动清理）。
2. **更换正式包名**：`com.example.stretchbox` → `com.yunduo.stretchbox`。
3. **Root 服务不再暴露到全局 `ServiceManager`**：`RootMain` 改用 `BinderSender` 经 `BinderProvider` 定向回传，第三方 App 拿不到特权 Binder，同时绕开 SELinux 拦截。
4. **调用方 UID 鉴权**：`BinderProvider` 只接受 uid 0/2000 的回传；`SERVICE_VERSION` 9、`ADB_SERVER_VERSION` 3，旧服务进程会被强制淘汰。
5. **模块脚本防篡改**：刷入时在应用内部私有目录记录 SHA-256，运行前校验，被第三方改过的脚本直接拒绝执行。

## 上线前必做：生成新密钥并配置 GitHub Secrets

1. 本地生成全新正式签名密钥（把密码换成你自己的强密码）：

   ```bash
   keytool -genkeypair -v -keystore release.keystore -storetype PKCS12 \
     -alias yunduo -keyalg RSA -keysize 2048 -validity 10000
   ```

2. 密钥转单行 Base64：

   ```bash
   # Linux
   base64 -w 0 release.keystore > keystore.b64
   # macOS
   base64 -i release.keystore | tr -d '\n' > keystore.b64
   ```

3. 打开 GitHub 仓库 → **Settings → Secrets and variables → Actions**，新建 4 个 Secrets：

   | Secret | 内容 |
   |---|---|
   | `KEYSTORE_BASE64` | `keystore.b64` 的完整内容（一整行） |
   | `KEYSTORE_PASSWORD` | keystore 密码 |
   | `KEY_ALIAS` | `yunduo` |
   | `KEY_PASSWORD` | key 密码 |

   （可选：保留原有 `GITEE_REPO` / `GITEE_TOKEN` 即可继续同步 Gitee `update.json`）

4. **离线备份 `release.keystore`，绝不要提交到 Git！**

## 构建与发布方式

- **日常提交（普通 `git push`）**：只编译 APK 并上传 Actions Artifacts 供自测，不发 Release。
- **正式发布（二选一）**：
  1. 推送标签：`git tag v3.2.0 && git push origin v3.2.0`
  2. GitHub Actions 页面 → **Run workflow** → 勾选 `publish`（或默认分支提交信息带 `[release]`）。
