package com.yunduo.stretchbox.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.yunduo.stretchbox.i18n.LocalizedToast as Toast

/** 打开 / 复制链接的小工具；打不开时自动复制，不会崩 */
object Links {
 fun open(ctx: Context, url: String): Boolean = try {
  ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  true
 } catch (_: Throwable) {
  copy(ctx, url)
  Toast.makeText(ctx, "无法打开链接，已复制到剪贴板", Toast.LENGTH_LONG).show()
  false
 }

 fun copy(ctx: Context, text: String) {
  try {
   ctx.getSystemService(ClipboardManager::class.java)
    .setPrimaryClip(ClipData.newPlainText("link", text))
  } catch (_: Throwable) {
  }
 }
}
