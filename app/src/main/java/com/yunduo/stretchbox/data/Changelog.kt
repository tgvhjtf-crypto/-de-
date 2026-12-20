package com.yunduo.stretchbox.data

import android.content.Context

/** 更新日志：内容来自 assets/changelog.txt（workflow 用仓库根目录的 CHANGELOG.md 生成，没有则用最近的提交信息） */
object Changelog {
 fun read(ctx: Context): String = try {
  val english = com.yunduo.stretchbox.i18n.AppLanguage.languageTag() == "en"
  ctx.assets.open(if (english) "changelog-en.txt" else "changelog.txt").bufferedReader().use { it.readText() }.trim()
 } catch (_: Throwable) {
  ""
 }
}
