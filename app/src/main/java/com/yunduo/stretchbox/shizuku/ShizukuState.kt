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

 private val refreshing = AtomicBoolean(false)
 private val main = Handler(Looper.getMainLooper())

 /**
 * 重新检测；就绪时顺便绑定服务。
 * 检测里可能要执行 su（会等 Root 授权），所以放到后台线程，不会卡住界面。
 */
 fun refresh(ctx: Context, startRoot: Boolean = false) {
  val app = ctx.applicationContext
  if (!refreshing.compareAndSet(false, true)) return
  thread(name = "shizuku-refresh") {
   try {
    val st = ServiceClient.status()
    val ver = if (st == ServiceClient.Status.SHIZUKU_NOT_RUNNING) -1 else ServiceClient.serverVersion()
    val md = if (st == ServiceClient.Status.SHIZUKU_NOT_RUNNING) null else ServiceClient.runMode()
    main.post {
     status = st
     version = ver
     mode = md
     applyAdb()
     serviceBound = ServiceClient.service != null
    }
    // 绑定放回主线程执行，和以前的行为一致
    main.post {
     try {
      when (st) {
       ServiceClient.Status.READY -> ServiceClient.bind(app)
       ServiceClient.Status.ROOT_READY ->
        if (startRoot && ServiceClient.service == null) ServiceClient.startRootService(app)
       else -> {}
      }
     } catch (t: Throwable) {
      AppLog.e("Svc", "绑定服务时出错", t)
     }
     serviceBound = ServiceClient.service != null
    }
   } catch (t: Throwable) {
    AppLog.e("Svc", "刷新状态出错", t)
   } finally {
    refreshing.set(false)
   }
  }
 }

 /** 内置无线 ADB 连着时，状态固定显示为工作中 */
 private fun applyAdb() {
  if (ServiceClient.rootMode && ServiceClient.service != null) {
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
  serviceBound = ServiceClient.service != null
  applyAdb()
 }
}
