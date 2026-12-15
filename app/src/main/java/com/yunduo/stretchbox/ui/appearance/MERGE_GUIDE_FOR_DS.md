# StretchBox 外观与图片准星模块 —— 给 DS 的合并说明

目标仓库：`tgvhjtf-crypto/-de-`
真实包名：`com.yunduo.stretchbox`
当前 Compose BOM：`2024.06.00`
当前 Activity Compose：`1.9.0`
Kotlin 编译器扩展：`1.5.14`
不要擅自升级 AGP、Kotlin、Compose BOM 或 targetSdk。

## 本包文件
将 `app/src/main/java/com/yunduo/stretchbox/ui/appearance/` 下所有 Kotlin 文件添加到同名目录。

## 依赖
在 app/build.gradle.kts dependencies 中新增：
```kotlin
implementation("com.google.mlkit:segmentation-selfie:16.0.0-beta6")
```
Photo Picker 已由项目现有 `androidx.activity:activity-compose:1.9.0` 提供，不需要重复添加。
本模块不要求新增 Manifest 权限；系统 Photo Picker 不需要 READ_MEDIA_IMAGES 权限。

## 必须检查的整合点
1. 将 `AppearanceStoreHolder.store = AppearanceStore(applicationContext)` 放到 MainActivity 初始化后（例如 settings/device 初始化附近）。
2. 在 MainScreen 的设置页增加“外观与准星”入口。建议先以二级页方式接入，不要改动现有四个底部 Tab。
3. 将 `AppearanceSettingsScreen` 接入主导航，读取 `store.loadAppearance()`，保存时调用 `store.saveAppearance(config)`。
4. 将 `CrosshairStudioScreen` 作为外观页的子页面，`onSave` 中更新 AppearanceConfig.crosshair 并持久化。
5. 在 `MainScreen` Scaffold 外包 `GlobalAppearanceBackground(config)`，同时把 Scaffold `containerColor` 和 TopAppBar 背景改透明；不要覆盖 NavigationBar/NavigationRail 的交互与原有布局。
6. `CrosshairOverlay` 只能放在 StretchBox 自己的游戏 Compose 容器里。不要直接放在 MainScreen 首页上冒充游戏准星。若游戏内容通过独立 SurfaceView / VirtualDisplay 显示，必须实机确认 Compose overlay 的层级是否高于游戏 Surface。
7. 当前 `CrosshairOverlay` 通过 `AppearanceStoreHolder` 读取私有图片。请在 Application/MainActivity 初始化 store。更稳妥的做法是由上层 decode 并把 Bitmap/ImageBitmap 传入 overlay。
8. 对大图做采样缩放，限制最长边（建议 2048 px），避免平板内存峰值过高。
9. ML Kit Selfie Segmentation 是人物分割，不是任意物体抠图。不要在 UI 宣称支持宠物、动漫、Logo、物品自动抠图。
10. 检查 bitmap 生命周期：不要在仍被 Compose Image 使用时 recycle。当前工作包适合原型接入，正式合并前建议用 ImageBitmap/State 管理生命周期。

## 代码边界
- 不修改 StretchRenderer / StretchActivity / ServiceClient / Shizuku / Root / ADB / LSPosed 代码。
- 不替换现有 Settings 类；先通过 AppearanceStore 独立持久化，之后再决定是否合并。
- 不重写 MainScreen 的页面切换、四个 Tab、更新红点或启动按钮。
- 不宣称已完成编译。请合并后触发 GitHub Actions，并将编译日志交回检查。

## 当前交付状态
这是独立功能模块包，尚未在仓库中编译验证。需要 DS 合并、处理其发现的 API/Compose 冲突并跑构建。
