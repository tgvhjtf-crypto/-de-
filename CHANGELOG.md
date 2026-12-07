## 3.2.2
- 新增 N 卡风格「滤镜」页（替换原底部模块入口）：10 套色彩预设 + 7 项自定义滑块（明度/对比度/饱和度/色温/Vibrance/暗部提亮/自适应锐化），按游戏独立保存
- 游戏容器内新增实时滤镜悬浮按钮：边玩边调、GPU 单通道零延迟、不牺牲画质
- 修复陀螺仪旋转延迟：新增游戏级传感器提前感知方向，切横屏响应更快
- UI 优化：扁平圆角卡片布局，风格更清爽贴近 KernelSU
- 📥 请走内置 UC 网盘 / 迅雷网盘（提取码 a8qu）下载新版（国内无法直连 GitHub）；3.1 及更早旧包名用户请先卸载旧版再安装

## 3.2.1
> ⚠️ 老用户必读：本次更换了包名与签名密钥（com.example.stretchbox → com.yunduo.stretchbox），安卓会视为两个不同应用。**请先卸载旧版再安装新版**，否则会装成两个应用、旧版无法覆盖升级。
- 修复双开/分身游戏（如拯救者平板爱奇艺版）点“进入游戏”就重启的问题：自动检测游戏运行的 Android 用户（999 等），am force-stop / am start 全部加 --user 精确操作同一个分身，不再误杀误启
- 强制更新策略：累计跳过 10 个版本才强制 → 累计跳过 3 个版本即强制更新
- 服务版本号提升（SERVICE_VERSION 10 / ADB_SERVER_VERSION 4），旧服务进程会被自动淘汰

# 更新日志

## 3.2（阶段一 + 阶段二 + 换包名/换密钥）
- 迁移为标准 Android 仓库结构，源码不再内嵌在 Workflow YAML 中
- 签名密钥改为 GitHub Secrets 注入，移除仓库内明文 keystore 与密码
- 正式包名更换为 com.yunduo.stretchbox（旧签名/旧包名用户需卸载重装）
- Root 服务改为 BinderProvider 定向回传，不再注册全局 ServiceManager，修复第三方 App 可劫持特权 Binder 的漏洞
- 模块脚本增加 SHA-256 防篡改校验，被改过的脚本拒绝执行
- CI：普通 push 只构建 Artifact；v* 标签或手动 publish 才发 Release、更新 Gitee update.json
