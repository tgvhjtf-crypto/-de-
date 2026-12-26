package com.yunduo.stretchbox.data

/** 一条开源许可声明 */
class LicenseEntry(val name: String, val license: String, val url: String, val text: String)

/** 本应用用到或参考的开源项目及其许可声明（“设置 → 关于 → 开源许可”里显示） */
object Licenses {
 private const val APACHE = """Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License."""

 private const val MIT_BODY = """Permission is hereby granted, free of charge, to any person obtaining a copy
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
SOFTWARE."""

 val ALL = listOf(
  LicenseEntry(
   name = "Shizuku API / Provider（dev.rikka.shizuku:api、provider）",
   license = "MIT",
   url = "https://github.com/RikkaApps/Shizuku-API",
   text = "MIT License\n\nCopyright (c) 2021 RikkaW\n\n" + MIT_BODY,
  ),
  LicenseEntry(
   name = "AndroidLiquidGlass · Backdrop & LiquidBottomTabs 1.0.6",
   license = "Apache License 2.0",
   url = "https://github.com/Kyant0/AndroidLiquidGlass",
   text = "Copyright 2025 Kyant\n\n" + APACHE,
  ),
  LicenseEntry(
   name = "scrcpy（虚拟屏与 FakeContext 的实现思路参考了它）",
   license = "Apache License 2.0",
   url = "https://github.com/Genymobile/scrcpy",
   text = "Copyright (C) 2018 Genymobile\nCopyright (C) 2018-2024 Romain Vimont\n\n" + APACHE,
  ),
  LicenseEntry(
   name = "AndroidX / Jetpack Compose / Material 3",
   license = "Apache License 2.0",
   url = "https://developer.android.com/jetpack",
   text = "Copyright (C) The Android Open Source Project\n\n" + APACHE,
  ),
  LicenseEntry(
   name = "Kotlin / kotlinx.coroutines",
   license = "Apache License 2.0",
   url = "https://kotlinlang.org",
   text = "Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors\n\n" + APACHE,
  ),
 LicenseEntry(
  name = "libadb-android（内置无线 ADB）",
  license = "Apache License 2.0（可选 GPL-3.0）",
  url = "https://github.com/MuntashirAkon/libadb-android",
  text = "Copyright 2021 Muntashir Al-Islam\n\n" + APACHE,
 ),
 LicenseEntry(
  name = "Conscrypt",
  license = "Apache License 2.0",
  url = "https://github.com/google/conscrypt",
  text = "Copyright 2016 The Android Open Source Project\n\n" + APACHE,
 ),
 LicenseEntry(
  name = "Bouncy Castle",
  license = "Bouncy Castle License（MIT 风格）",
  url = "https://www.bouncycastle.org/licence.html",
  text = "Copyright (c) 2000 - 2024 The Legion of the Bouncy Castle Inc.\n\n" + MIT_BODY,
 ),
 )
}
