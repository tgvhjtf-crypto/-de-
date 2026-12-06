package com.yunduo.stretchbox.util

import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** 直接用 su 执行命令：只需要 root 授权，不依赖 Binder 服务 */
object RootShell {
 /** 返回 (退出码, 输出)；超时返回 -1，启动失败返回 -2 */
 fun run(cmd: String, timeoutMs: Long = 8000): Pair<Int, String> {
  return try {
   val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
   val out = StringBuilder()
   val reader = thread(isDaemon = true) {
    try {
     p.inputStream.bufferedReader().forEachLine { out.append(it).append('\n') }
    } catch (_: Throwable) {}
   }
   if (!p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
    p.destroy()
    reader.join(300)
    return -1 to ("命令超时\n" + out.toString().trim())
   }
   reader.join(800)
   p.exitValue() to out.toString().trim()
  } catch (t: Throwable) {
   -2 to t.toString()
  }
 }
}
