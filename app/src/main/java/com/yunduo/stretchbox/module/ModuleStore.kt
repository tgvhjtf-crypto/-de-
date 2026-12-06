package com.yunduo.stretchbox.module

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.yunduo.stretchbox.IStretchService
import com.yunduo.stretchbox.MainActivity
import com.yunduo.stretchbox.shizuku.ServiceClient
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/** 一个已刷入的模块（目录名就是 id） */
class ModuleInfo(
 val id: String,
 val name: String,
 val version: String,
 val author: String,
 val description: String,
 val dir: File,
 /** 点击“运行”时执行的脚本（相对模块目录），没有则为 null */
 val script: String?,
 /** params.txt 里声明的可调参数（有则模块页出现“调节”按钮，弹出滑块面板） */
 val params: List<ModuleParam> = emptyList(),
 /** presets.txt 里的预设（面板顶部的一排按钮） */
 val presets: List<ModulePreset> = emptyList(),
)

/** 可调参数：滑块范围 [min, max]，取整数；脚本里用变量 P_<key> 读取 */
class ModuleParam(val key: String, val label: String, val min: Int, val max: Int, val def: Int)

/** 预设：一组参数值，没写的参数用默认值 */
class ModulePreset(val name: String, val values: Map<String, Int>)

class InstallResult(val ok: Boolean, val id: String?, val log: String)

/**
* 模块仓库：仿 KernelSU 的“刷入文件 → 运行 → 卸载”。
* 模块放在应用的外部私有目录 Android/data/<包名>/files/modules/<id>/ ——
* 这样 shell / root 身份的服务进程也能读到脚本（应用内部目录它们读不了）。
*
* 模块包 = .zip，根目录要有 module.prop（id / name / version / author / description），
* 以及 run.sh（点击运行）；可选 install.sh（刷入后运行一次）、uninstall.sh（卸载前运行一次）。
* 也可以直接刷入单个 .sh 文件，会自动包装成一个模块。
*/
object ModuleStore {
 const val ACTION_RUN = "com.yunduo.stretchbox.RUN_MODULE"
 const val EXTRA_ID = "module_id"

 private val ID_RE = Regex("^[A-Za-z0-9._-]{1,64}$")
 private val SCRIPT_RE = Regex("^[A-Za-z0-9._/-]{1,100}\\.sh$")
 private val KEY_RE = Regex("^[A-Za-z][A-Za-z0-9_]{0,30}$")
 private const val MAX_BYTES = 64L * 1024 * 1024
 private const val MAX_UNZIPPED = 128L * 1024 * 1024
 private const val MAX_ENTRIES = 3000
         /** ===== 脚本防篡改：在应用内部私有目录记录刷入时的 SHA-256 ===== */
         private var appCtx: Context? = null

         private fun attach(ctx: Context) {
          if (appCtx == null) appCtx = ctx.applicationContext
         }

         fun hashFile(f: File): String = try {
          val d = MessageDigest.getInstance("SHA-256")
          f.inputStream().use { ins ->
           val buf = ByteArray(65536)
           while (true) {
            val n = ins.read(buf)
            if (n < 0) break
            d.update(buf, 0, n)
           }
          }
          d.digest().joinToString("") { "%02x".format(it) }
         } catch (_: Throwable) { "" }

         private fun hashStore(): File? = appCtx?.let { File(it.filesDir, "module_hashes.txt") }

         private fun loadHashes(): HashMap<String, String> {
          val m = HashMap<String, String>()
          val f = hashStore() ?: return m
          try {
           if (f.isFile) for (raw in f.readLines()) {
            val i = raw.indexOf('=')
            if (i > 0) m[raw.substring(0, i)] = raw.substring(i + 1)
           }
          } catch (_: Throwable) {}
          return m
         }

         private fun saveHashes(all: Map<String, String>) {
          val f = hashStore() ?: return
          try { f.writeText(all.entries.joinToString("\n") { it.key + "=" + it.value }) } catch (_: Throwable) {}
         }

         /** 记录模块目录下所有 .sh 的哈希（刷入或重新生成配置后调用） */
         fun recordHashes(id: String, dir: File) {
          val all = loadHashes()
          dir.walkTopDown().filter { it.isFile && it.name.endsWith(".sh") }
           .forEach { f ->
            val rel = f.relativeTo(dir).path.replace(File.separatorChar, '/')
            all["$id/$rel"] = hashFile(f)
           }
          saveHashes(all)
         }

         /** 校验脚本与刷入时是否一致：true=一致 false=被改过 null=没有记录（旧版刷入的模块） */
         fun checkHash(m: ModuleInfo, name: String): Boolean? {
          val expect = loadHashes()["${m.id}/$name"] ?: return null
          return expect == hashFile(File(m.dir, name))
         }

         fun clearHashes(m: ModuleInfo) {
          val all = loadHashes()
          val keys = all.keys.filter { it.startsWith(m.id + "/") }
          if (keys.isNotEmpty()) {
           keys.forEach { all.remove(it) }
           saveHashes(all)
          }
         }


 fun root(ctx: Context): File {
  attach(ctx)
  val base = ctx.getExternalFilesDir(null) ?: ctx.filesDir
  return File(base, "modules").also { it.mkdirs() }
 }

 private fun shortcutId(id: String) = "module_$id"

 private fun parseProp(text: String): Map<String, String> {
  val m = HashMap<String, String>()
  for (raw in text.lineSequence()) {
   val line = raw.trim().removePrefix("\uFEFF")
   if (line.isEmpty() || line.startsWith("#")) continue
   val i = line.indexOf('=')
   if (i <= 0) continue
   m[line.substring(0, i).trim()] = line.substring(i + 1).trim()
  }
  return m
 }

 private fun findScript(dir: File, custom: String?): String? {
  val names = ArrayList<String>()
  if (!custom.isNullOrBlank() && SCRIPT_RE.matches(custom) && !custom.contains("..")) names.add(custom)
  names.addAll(listOf("run.sh", "main.sh", "service.sh"))
  return names.firstOrNull { File(dir, it).isFile }
 }

 private fun readModule(dir: File): ModuleInfo? {
  val propFile = File(dir, "module.prop")
  if (!propFile.isFile) return null
  val p = try { parseProp(propFile.readText()) } catch (_: Throwable) { return null }
  val id = dir.name
  return ModuleInfo(
   id = id,
   name = p["name"].orEmpty().ifBlank { id },
   version = p["version"].orEmpty(),
   author = p["author"].orEmpty(),
   description = p["description"].orEmpty(),
   dir = dir,
   script = findScript(dir, p["run"]),
   params = parseParams(File(dir, "params.txt")),
   presets = parsePresets(File(dir, "presets.txt")),
  )
 }

 /** params.txt：每行 key|名称|最小|最大|默认，# 开头是注释 */
 private fun parseParams(f: File): List<ModuleParam> {
  val out = ArrayList<ModuleParam>()
  if (!f.isFile) return out
  try {
   for (raw in f.readText().lineSequence()) {
    val line = raw.trim()
    if (line.isEmpty() || line.startsWith("#")) continue
    val p = line.split("|")
    if (p.size < 5) continue
    val key = p[0].trim()
    val min = p[2].trim().toIntOrNull() ?: continue
    val max = p[3].trim().toIntOrNull() ?: continue
    val def = p[4].trim().toIntOrNull() ?: continue
    if (!KEY_RE.matches(key) || min >= max) continue
    out.add(ModuleParam(key, p[1].trim().ifBlank { key }, min, max, def.coerceIn(min, max)))
   }
  } catch (_: Throwable) {
  }
  return out
 }

 /** presets.txt：每行 名称|key=值,key=值 */
 private fun parsePresets(f: File): List<ModulePreset> {
  val out = ArrayList<ModulePreset>()
  if (!f.isFile) return out
  try {
   for (raw in f.readText().lineSequence()) {
    val line = raw.trim()
    if (line.isEmpty() || line.startsWith("#")) continue
    val p = line.split("|", limit = 2)
    if (p.size < 2 || p[0].isBlank()) continue
    val m = HashMap<String, Int>()
    for (kv in p[1].split(",")) {
     val i = kv.indexOf('=')
     if (i <= 0) continue
     val k = kv.substring(0, i).trim()
     val v = kv.substring(i + 1).trim().toIntOrNull() ?: continue
     if (KEY_RE.matches(k)) m[k] = v
    }
    out.add(ModulePreset(p[0].trim(), m))
   }
  } catch (_: Throwable) {
  }
  return out
 }

 /** 读取“调节”面板上次保存的值（模块目录里的 config.sh，每行 P_key=值） */
 fun readConfig(m: ModuleInfo): Map<String, Int> {
  val out = HashMap<String, Int>()
  try {
   for (raw in File(m.dir, "config.sh").readLines()) {
    val line = raw.trim()
    if (!line.startsWith("P_")) continue
    val i = line.indexOf('=')
    if (i < 0) continue
    val v = line.substring(i + 1).trim().toIntOrNull() ?: continue
    out[line.substring(2, i).trim()] = v
   }
  } catch (_: Throwable) {
  }
  return out
 }

 /** 保存面板上的值；脚本里 `. "$MODDIR/config.sh"` 就能读到 P_key 变量。必须在后台线程调用 */
 fun writeConfig(m: ModuleInfo, values: Map<String, Int>) {
  val sb = StringBuilder("# 由 App 的“调节”面板自动生成，手动改了也会被覆盖\n")
  for ((k, v) in values) {
   if (KEY_RE.matches(k)) sb.append("P_").append(k).append('=').append(v).append('\n')
  }
  File(m.dir, "config.sh").writeText(sb.toString())
          recordHashes(m.id, m.dir)
 }

 fun list(ctx: Context): List<ModuleInfo> =
  (root(ctx).listFiles() ?: emptyArray<File>())
   .filter { it.isDirectory && !it.name.startsWith(".") }
   .mapNotNull { readModule(it) }
   .sortedBy { it.name.lowercase() }

 fun get(ctx: Context, id: String): ModuleInfo? {
  if (!ID_RE.matches(id)) return null
  val d = File(root(ctx), id)
  return if (d.isDirectory) readModule(d) else null
 }

 private fun normalizeText(f: File) {
  try {
   val t = f.readText()
   if (t.contains('\r')) f.writeText(t.replace("\r\n", "\n").replace('\r', '\n'))
  } catch (_: Throwable) {
  }
 }

 private fun displayName(ctx: Context, uri: Uri): String? = try {
  ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
   if (c.moveToFirst()) c.getString(0) else null
  }
 } catch (_: Throwable) {
  null
 }

 /** 刷入：会读文件，必须在后台线程调用 */
 fun install(ctx: Context, uri: Uri): InstallResult {
  val log = StringBuilder()
  val tmp = File(ctx.cacheDir, "module_import.bin")
  try {
   log.append("正在读取文件…\n")
   var total = 0L
   ctx.contentResolver.openInputStream(uri).use { ins ->
    if (ins == null) return InstallResult(false, null, "无法打开所选文件")
    tmp.outputStream().use { out ->
     val buf = ByteArray(64 * 1024)
     while (true) {
      val n = ins.read(buf)
      if (n < 0) break
      total += n
      if (total > MAX_BYTES) return InstallResult(false, null, "文件太大（超过 64MB）")
      out.write(buf, 0, n)
     }
    }
   }
   val isZip = tmp.inputStream().use { s ->
    val h = ByteArray(4)
    val n = s.read(h)
    n == 4 && h[0] == 0x50.toByte() && h[1] == 0x4B.toByte() && h[2].toInt() == 3 && h[3].toInt() == 4
   }
   return if (isZip) installZip(ctx, tmp, log) else installScript(ctx, uri, tmp, log)
  } catch (t: Throwable) {
   log.append("失败：").append(t.message ?: t.javaClass.simpleName).append('\n')
   return InstallResult(false, null, log.toString())
  } finally {
   tmp.delete()
  }
 }

 private fun installZip(ctx: Context, zipFile: File, log: StringBuilder): InstallResult {
  return ZipFile(zipFile).use { zip ->
   // module.prop 可以在根目录，也可以在压缩包里唯一的一层文件夹里
   val propEntry = zip.entries().asSequence()
    .filter { e ->
     !e.isDirectory && (e.name == "module.prop" ||
      (e.name.endsWith("/module.prop") && e.name.count { it == '/' } == 1))
    }
    .minByOrNull { it.name.length }
    ?: return InstallResult(false, null, "压缩包里没有 module.prop（应放在根目录）")
   val prefix = propEntry.name.removeSuffix("module.prop")
   val prop = parseProp(zip.getInputStream(propEntry).bufferedReader().use { it.readText() })
   val id = prop["id"].orEmpty()
   if (!ID_RE.matches(id) || id.startsWith(".")) {
    return InstallResult(false, null, "module.prop 里的 id 不合法（只能用字母、数字、点、下划线、短横线）")
   }
   log.append("模块：").append(prop["name"] ?: id).append(' ').append(prop["version"].orEmpty()).append('\n')

   val rootDir = root(ctx)
   val stage = File(rootDir, ".stage_$id")
   stage.deleteRecursively()
   stage.mkdirs()
   val stagePath = stage.canonicalPath
   var count = 0
   var bytes = 0L
   for (e in zip.entries().asSequence()) {
    if (!e.name.startsWith(prefix)) continue
    val rel = e.name.removePrefix(prefix)
    if (rel.isEmpty()) continue
    count += 1
    if (count > MAX_ENTRIES) {
     stage.deleteRecursively()
     return InstallResult(false, null, "压缩包里文件太多")
    }
    val out = File(stage, rel)
    if (!out.canonicalPath.startsWith(stagePath + File.separator)) {
     stage.deleteRecursively()
     return InstallResult(false, null, "压缩包含有非法路径，已拒绝")
    }
    if (e.isDirectory) {
     out.mkdirs()
     continue
    }
    out.parentFile?.mkdirs()
    zip.getInputStream(e).use { ins ->
     out.outputStream().use { o ->
      val buf = ByteArray(64 * 1024)
      while (true) {
       val n = ins.read(buf)
       if (n < 0) break
       bytes += n
       if (bytes > MAX_UNZIPPED) throw IllegalStateException("解压后太大（超过 128MB）")
       o.write(buf, 0, n)
      }
     }
    }
    if (rel.endsWith(".sh") || rel == "module.prop") normalizeText(out)
   }
   val target = File(rootDir, id)
   if (target.exists()) {
    log.append("已存在同名模块，将覆盖更新\n")
    target.deleteRecursively()
   }
   if (!stage.renameTo(target)) {
    stage.deleteRecursively()
    return InstallResult(false, null, "移动模块目录失败")
   }
   log.append("已刷入：").append(target.path).append('\n')
           recordHashes(id, target)
   InstallResult(true, id, log.toString())
  }
 }

 private fun installScript(ctx: Context, uri: Uri, tmp: File, log: StringBuilder): InstallResult {
  val head = tmp.inputStream().use { s ->
   val b = ByteArray(4096)
   val n = s.read(b)
   if (n <= 0) ByteArray(0) else b.copyOf(n)
  }
  if (head.isEmpty() || head.any { it.toInt() == 0 }) {
   return InstallResult(false, null, "不是有效的模块：请选择 .zip 模块包或 .sh 脚本")
  }
  val shown = (displayName(ctx, uri) ?: "script").let { it.substringBeforeLast('.', it) }.ifBlank { "script" }
  val id = shown.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('.', '_').take(48)
   .ifBlank { "script_" + (System.currentTimeMillis() / 1000) }
  val dir = File(root(ctx), id)
  if (dir.exists()) {
   log.append("已存在同名模块，将覆盖更新\n")
   dir.deleteRecursively()
  }
  dir.mkdirs()
  val run = File(dir, "run.sh")
  tmp.copyTo(run, overwrite = true)
  normalizeText(run)
  File(dir, "module.prop").writeText("id=$id\nname=$shown\nversion=1.0\nauthor=\ndescription=单文件脚本\n")
  log.append("已把脚本刷入为模块：").append(shown).append('\n')
          recordHashes(id, dir)
  return InstallResult(true, id, log.toString())
 }

 /** 卸载：先尽力运行 uninstall.sh（服务没连上就跳过），再直接删除目录和桌面快捷方式 */
 fun uninstall(ctx: Context, m: ModuleInfo) {
  if (File(m.dir, "uninstall.sh").isFile) {
   ModuleRunner.runScript(m, "uninstall.sh", 20, 0)
  }
  try {
   ShortcutManagerCompat.disableShortcuts(ctx, listOf(shortcutId(m.id)), "模块已卸载")
  } catch (_: Throwable) {
  }
  try {
   ShortcutManagerCompat.removeDynamicShortcuts(ctx, listOf(shortcutId(m.id)))
  } catch (_: Throwable) {
  }
  clearHashes(m)
          m.dir.deleteRecursively()
 }

 /**
 * 长按：给模块创建快捷方式，点它直接运行该模块。
 * 同时做两件事：① 加进“长按应用图标”的快捷菜单（不需要额外权限）；② 请求固定到桌面
 * （小米等系统要先在应用权限里允许“桌面快捷方式”，否则没有任何反应）。返回给用户看的说明。
 */
 fun pinShortcut(ctx: Context, m: ModuleInfo): String {
  val intent = Intent(ctx, MainActivity::class.java)
   .setAction(ACTION_RUN)
   .putExtra(EXTRA_ID, m.id)
  val info = try {
   ShortcutInfoCompat.Builder(ctx, shortcutId(m.id))
    .setShortLabel(m.name.take(24))
    .setLongLabel(m.name)
    .setIcon(IconCompat.createWithResource(ctx, ctx.applicationInfo.icon))
    .setIntent(intent)
    .build()
  } catch (t: Throwable) {
   return "创建快捷方式失败：" + (t.message ?: t.javaClass.simpleName)
  }
  val sb = StringBuilder()
  try {
   ShortcutManagerCompat.pushDynamicShortcut(ctx, info)
   sb.append("已加入应用图标的长按菜单：回到桌面，长按“云朵工具箱”的图标就能看到这个模块。\n\n")
  } catch (_: Throwable) {
  }
  val asked = try {
   ShortcutManagerCompat.isRequestPinShortcutSupported(ctx) &&
    ShortcutManagerCompat.requestPinShortcut(ctx, info, null)
  } catch (_: Throwable) {
   false
  }
  if (asked) {
   sb.append("同时已请求添加到桌面。如果没有弹出确认窗口，说明系统没有允许本应用创建桌面快捷方式：")
   sb.append("点下面的“去设置”，把“桌面快捷方式”改成允许，再长按一次。")
  } else {
   sb.append("当前桌面不支持直接添加桌面快捷方式，请使用长按应用图标的菜单。")
  }
  return sb.toString()
 }

 /** 打开本应用的权限页（小米优先打开权限管理，其它系统打开应用详情） */
 fun openAppPermissionPage(ctx: Context) {
  try {
   val i = Intent("miui.intent.action.APP_PERM_EDITOR")
    .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
    .putExtra("extra_pkgname", ctx.packageName)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
   ctx.startActivity(i)
   return
  } catch (_: Throwable) {
  }
  try {
   ctx.startActivity(
    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
     .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
   )
  } catch (_: Throwable) {
  }
 }
}

/** 通过已连接的服务（Shizuku / Root / 内置 ADB）以对应权限运行模块脚本 */
object ModuleRunner {
 private fun awaitService(waitSec: Int): IStretchService? {
  val end = SystemClock.elapsedRealtime() + waitSec * 1000L
  while (true) {
   val s = ServiceClient.service
   if (s != null && s.asBinder().pingBinder()) return s
   if (SystemClock.elapsedRealtime() >= end) return null
   Thread.sleep(300)
  }
 }

 /** 阻塞，必须在后台线程调用；waitSec = 服务没连上时最多等几秒（桌面快捷方式冷启动要等） */
 fun runScript(m: ModuleInfo, script: String, timeoutSec: Int, waitSec: Int): String {
  val svc = awaitService(waitSec)
   ?: return "服务未连接。\n请回到“首页”，选好启动方式并连接（Shizuku / Root / 内置 ADB）后再运行模块。"
  val f = File(m.dir, script)
           if (!f.isFile) return "找不到脚本：$script"
           // 防篡改：脚本必须与刷入时记录的 SHA-256 一致（外部存储可能被第三方改写）
           when (ModuleStore.checkHash(m, script)) {
            false -> return "安全拦截：$script 在刷入后被修改过（可能被第三方篡改），已拒绝执行。\n请删除该模块并重新刷入。"
            null -> ModuleStore.recordHashes(m.id, m.dir)   // 旧版刷入的模块：以当前内容补录基线
            true -> {}   // 哈希一致，正常放行
           }
           if (File(m.dir, "config.sh").isFile && ModuleStore.checkHash(m, "config.sh") == false) {
            return "安全拦截：config.sh 在生成后被修改过，已拒绝执行。\n请在“调节”面板重新保存一次参数。"
           }
           val sha = ModuleStore.hashFile(f)
           return try {
            svc.runScript(f.absolutePath, timeoutSec, sha).trim().ifEmpty { "（脚本没有输出）" }
           } catch (t: Throwable) {
            "运行失败：" + (t.message ?: t.javaClass.simpleName)
           }
  }

 fun run(ctx: Context, id: String, waitSec: Int): String {
  val m = ModuleStore.get(ctx, id) ?: return "找不到模块：$id（可能已被卸载）"
  val script = m.script ?: return "这个模块没有可运行的脚本（需要根目录有 run.sh）"
  return runScript(m, script, 300, waitSec)
 }
}
