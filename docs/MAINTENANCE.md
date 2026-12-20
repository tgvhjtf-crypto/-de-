# 维护与发布

[返回项目首页](../README.md) · [构建说明](../CONTRIBUTING.md)

以下流程对应 main 分支。发布预览版时，请以对应版本的工作流为准。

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

## 历史安全加固记录

1. **移除明文签名密钥**：`release.keystore` 与密码不再入库，全部改由 GitHub Secrets 注入（构建后自动清理）。
2. **更换正式包名**：`com.example.stretchbox` → `com.yunduo.stretchbox`。
3. **Root 服务不再暴露到全局 `ServiceManager`**：`RootMain` 改用 `BinderSender` 经 `BinderProvider` 定向回传，第三方 App 拿不到特权 Binder，同时绕开 SELinux 拦截。
4. **调用方 UID 鉴权**：`BinderProvider` 只接受 uid 0/2000 的回传；`SERVICE_VERSION` 9、`ADB_SERVER_VERSION` 3，旧服务进程会被强制淘汰。
5. **模块脚本防篡改**：刷入时在应用内部私有目录记录 SHA-256，运行前校验，被第三方改过的脚本直接拒绝执行。

## 独立分发版本的签名配置

仅在自行分发独立版本时才需要新的签名。已有版本更新需要使用原签名。开发和测试无需任何官方密钥。

1. 在仓库外的安全目录生成签名密钥，使用独立的强密码。

   ```bash
   keytool -genkeypair -v -keystore release.keystore -storetype PKCS12 \
     -alias yunduo -keyalg RSA -keysize 2048 -validity 10000
   ```

2. 在仓库外将密钥转为单行 Base64。导出的文件也属于密钥材料。

   ```bash
   # Linux
   base64 -w 0 release.keystore > keystore.b64
   # macOS
   base64 -i release.keystore | tr -d '\n' > keystore.b64
   ```

3. 打开 GitHub 仓库 → **Settings → Secrets and variables → Actions**，新建 4 个 Secrets。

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
