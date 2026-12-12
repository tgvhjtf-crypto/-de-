# 云朵工具箱（StretchBox）

> 本仓库已完成 **阶段一（标准目录拆分 + CI/CD 与 Secrets 签名迁移）**、**阶段二（特权服务安全加固）**，并已更换正式包名与签名密钥。

## 授权与版权

本项目以 **GPL-3.0** 发布（全文见 [LICENSE](LICENSE)）。

- **可以**：个人或商业环境下自由使用、修改、自行编译、二次分发。
- **必须**：分发时（不管免费还是收费）保留版权声明，并以 GPL-3.0 公开完整源码；改过的版本要标注改动。
- **名称与图标不在 GPL 授权范围内**：「云朵工具箱」「StretchBox」的名称、图标、截图仅限本项目官方版本使用。二次分发请改名换图标，否则视为侵权。
- **官方版本只有两个来源**：本仓库的 GitHub Release，以及作者公布的两个网盘（UC 网盘 / 迅雷网盘）。任何其他渠道的付费版本都与本项目无关，也不是官方签名 —— 可以在 App「设置 → 关于 → 签名指纹」里核对。
- **遇到有人拿本项目代码做闭源付费软件**：在 Issues 里附上证据（对方仓库地址 / 应用商店链接和截图），作者会按 GPL-3.0 与商标规定处理（要求开源、或向平台投诉下架）。

> 为什么选 GPL-3.0：它允许别人用和改，但**不允许闭源分发**。想拿这套代码做付费软件，就必须把源码一起公开，绝大多数人不愿意，这层「传染性」正好挡住白嫖。
>
> 长期建议：到商标局注册「云朵工具箱」文字商标（第 9 类，计算机软件），注册后可要求应用商店直接下架冒名 App。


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
