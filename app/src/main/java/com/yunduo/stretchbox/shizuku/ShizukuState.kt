package com.yunduo.stretchbox.shizuku

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yunduo.stretchbox.util.AppLog
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** 给界面用的 Shizuku 状态快照（Compose 可观察） */
class ShizukuState {
 var status by mutableStateOf(ServiceClient.Status.SHIZUKU_NOT_RUNNING)
  private set
 var version by mutableIntStateOf(-1)
  private set
 var mode by mutableStateOf<String?>(null)
  private set
 var serviceBound by mutableStateOf(false)
  private set

 var phase by mutableStateOf(ServiceClient.Phase.IDLE)
  private set

 private val refreshing = AtomicBoolean(false)
 private var pendingRefresh: (() -> Unit)? = null
 private val main = Handler(Looper.getMainLooper())

 /**
 * 重新检测；就绪时顺便绑定服务。
 * 检测里可能要执行 su（会等 Root 授权），所以放到后台线程，不会卡住界面。
 */
 fun refresh(ctx: Context, startRoot: Boolean = false) {
  val app = ctx.applicationContext
  if (!refreshing.compareAndSet(false, true)) {
   pendingRefresh = { refresh(app, startRoot) }
   return
  }
  val modeId = ServiceClient.selectedMode
  thread(name = "shizuku-refresh") {
   val st = ServiceClient.status()
   val useShizuku = modeId == 1 && st != ServiceClient.Status.SHIZUKU_NOT_RUNNING
   val ver = if (useShizuku) ServiceClient.serverVersion() else -1
   val md = if (useShizuku) ServiceClient.runMode() else null
   main.post {
    refreshing.set(false)
    pendingRefresh?.let { pendingRefresh = null; it(); return@post }
    if (ServiceClient.selectedMode != modeId) return@post
    status = st
    version = ver
    mode = md
    try {
     if (modeId == 1) {
      if (st == ServiceClient.Status.READY) ServiceClient.bind(app) else ShellReminder.clear()
     }
     if (modeId == 2 && startRoot && st == ServiceClient.Status.ROOT_READY &&
         !ServiceClient.readyFor(2)) ServiceClient.startRootService(app)
    } catch (e: Exception) {
     AppLog.e("Svc", "绑定服务时出错", e)
    }
    syncBound()
   }
  }
 }

 /** 内置无线 ADB 连着时，状态固定显示为工作中 */
 private fun applyAdb() {
  if (ServiceClient.readyFor(2)) {
   status = ServiceClient.Status.ROOT_READY
   mode = "Root"
   version = -1
  } else if (ServiceClient.adbAlive()) {
   status = ServiceClient.Status.READY
   mode = null
   version = -1
  }
 }

 /** 只同步“服务是否已绑定”，不触发重新绑定 */
 fun syncBound() {
  phase = ServiceClient.phase
  serviceBound = ServiceClient.readyFor(ServiceClient.selectedMode)
  if (!serviceBound && ServiceClient.selectedMode == 0) status = ServiceClient.Status.SHIZUKU_NOT_RUNNING
  applyAdb()
 }
}
