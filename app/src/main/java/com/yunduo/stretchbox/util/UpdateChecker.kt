package com.yunduo.stretchbox.util

import com.yunduo.stretchbox.i18n.messageForUi
import android.content.Context
import com.yunduo.stretchbox.data.Announcement
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/**
* 检查更新：读一个很小的 update.json（你发布到网盘后手动改它），不依赖网盘页面。
* 格式：{"version":"3.1.20","notes":"这次更新了什么"}
* 依次尝试：Announcement.UPDATE_URLS → Gitee → jsDelivr（国内一般能访问）→ GitHub raw，谁先成功用谁。
*/
object UpdateChecker {
 class Result(
  val ok: Boolean,
  val hasNew: Boolean = false,
  val latest: String = "",
  val notes: String = "",
  val error: String = "",
 )

 private fun asset(ctx: Context, name: String): String? = try {
  ctx.assets.open(name).bufferedReader().use { it.readText() }.trim().takeIf { it.isNotEmpty() }
 } catch (_: Throwable) {
  null
 }

 private fun sources(ctx: Context): List<String> {
  val list = ArrayList<String>(Announcement.UPDATE_URLS)
val gitee = Announcement.GITEE_REPO.ifBlank { asset(ctx, "update_gitee.txt") ?: "" }
if (gitee.contains("/")) {
 list.add("https://gitee.com/$gitee/raw/${Announcement.GITEE_BRANCH}/update.json")
 list.add("https://gitee.com/$gitee/raw/main/update.json")
}
  val repo = asset(ctx, "update_repo.txt")?.takeIf { it.contains("/") }
  val branch = asset(ctx, "update_branch.txt") ?: "main"
  if (repo != null) {
   list.add("https://cdn.jsdelivr.net/gh/$repo@$branch/update.json")
   list.add("https://raw.githubusercontent.com/$repo/$branch/update.json")
  }
  return list
 }

 private fun parts(v: String): List<Int> = Regex("""\d+""").findAll(v).map { it.value.toInt() }.toList()

 private fun isNewer(latest: String, current: String): Boolean {
  val a = parts(latest)
  val b = parts(current)
  for (i in 0 until maxOf(a.size, b.size)) {
   val x = a.getOrElse(i) { 0 }
   val y = b.getOrElse(i) { 0 }
   if (x != y) return x > y
  }
  return false
 }

 private fun hostOf(u: String): String = try { URL(u).host } catch (_: Throwable) { u }

 /** 会联网，必须在后台线程调用 */
 fun check(ctx: Context, currentVersion: String): Result {
  val urls = sources(ctx)
  if (urls.isEmpty()) return Result(false, error = "没有可用的更新地址，请从官方渠道下载最新版")
  var lastErr = ""
  for (u in urls) {
   try {
    val conn = URL(u).openConnection() as HttpURLConnection
    conn.connectTimeout = 6000
    conn.readTimeout = 6000
    conn.setRequestProperty("User-Agent", "StretchBox-Updater")
    val code = conn.responseCode
    if (code != 200) {
     lastErr = hostOf(u) + messageForUi(" 返回 ") + code + messageForUi("（仓库需公开，且根目录要有 update.json）")
     conn.disconnect()
     continue
    }
    val text = conn.inputStream.bufferedReader().use { it.readText() }
    conn.disconnect()
    val j = JSONObject(text)
    val latest = j.optString("version").trim()
    if (latest.isEmpty()) {
     lastErr = "update.json 里没有 version"
     continue
    }
    return Result(true, isNewer(latest, currentVersion), latest, j.optString("notes").trim())
   } catch (t: Throwable) {
    lastErr = messageForUi("连不上 ") + hostOf(u) + "（" + (t.message ?: t.javaClass.simpleName) + "）"
   }
  }
  return Result(false, error = lastErr)
 }
}
