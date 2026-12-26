# 第三方开源声明（THIRD PARTY NOTICES）

云朵工具箱使用或参考了下面这些开源项目，感谢它们的作者。
应用内的“设置 → 关于 → 开源许可”显示的是同样的内容。

## 1. Shizuku API / Provider (dev.rikka.shizuku:api, provider)

- 许可：MIT
- 地址：https://github.com/RikkaApps/Shizuku-API

```text
MIT License

Copyright (c) 2021 RikkaW

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## 2. scrcpy（虚拟屏与 FakeContext 的实现思路参考了它）

- 许可：Apache License 2.0
- 地址：https://github.com/Genymobile/scrcpy

```text
Copyright (C) 2018 Genymobile
Copyright (C) 2018-2024 Romain Vimont

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```

## 3. AndroidX / Jetpack Compose / Material 3

- 许可：Apache License 2.0
- 地址：https://developer.android.com/jetpack

```text
Copyright (C) The Android Open Source Project

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```

## 4. Kotlin / kotlinx.coroutines

- 许可：Apache License 2.0
- 地址：https://kotlinlang.org

```text
Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```

## 5. AndroidLiquidGlass（io.github.kyant0:backdrop:1.0.6）

- 许可 Apache License 2.0
- 项目 https://github.com/Kyant0/AndroidLiquidGlass
- 许可全文 https://www.apache.org/licenses/LICENSE-2.0

本版底栏适配自 Kyant 的 [AndroidLiquidGlass 1.0.6 示例](https://github.com/Kyant0/AndroidLiquidGlass/tree/1.0.6/catalog/src/main/java/com/kyant/backdrop/catalog)。Copyright 2025 Kyant。涉及 LiquidBottomTab、LiquidBottomTabs、DampedDragAnimation、DragGestureInspector、InteractiveHighlight。修改了包名、可见性、Material 主题、形状、导航状态、手势和无障碍语义。Apache-2.0 全文随安装包提供，见 [随附许可证](app/src/main/assets/licenses/Kyant-Apache-2.0.txt)。

布局参考 [KernelSU 管理器 FloatingBottomBar](https://github.com/tiann/KernelSU/blob/aa2bf79f14b2ccb416f6e9cf5cc7ff3d76210e15/manager/app/src/main/java/me/weishu/kernelsu/ui/component/FloatingBottomBar.kt) 的悬浮底栏、宽屏导航方式与页面背景采样。项目继续使用 Material 3 和现有 Backdrop 依赖。
