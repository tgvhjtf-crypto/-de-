package com.yunduo.stretchbox.lsp

import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodHook.MethodHookParam
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/** LSPosed 入口（见 assets/xposed_init）。任何异常都只记日志，绝不让游戏崩溃。 */
class XposedEntry : IXposedHookLoadPackage {

 override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
  try {
   val pkg: String = lpparam.packageName ?: return
   if (pkg == "android") return
   if (pkg == LspKeys.MODULE_PKG) {
    markActive(lpparam)
    return
   }
   // 只处理主进程：推送、WebView 等子进程不需要
   val proc: String? = lpparam.processName
   if (proc != null && proc != pkg) return

   val cfg = ModuleConfig.load()
   if (!cfg.enabled) {
    XposedBridge.log("StretchBox: disabled or preferences unavailable, skip $pkg")
    return
   }
   XposedBridge.log("StretchBox: loading $pkg engine=" + detectEngine(lpparam.classLoader))
   StretchHooker.install(lpparam.classLoader, cfg)
  } catch (t: Throwable) {
   XposedBridge.log("StretchBox: init failed for " + lpparam.packageName)
   XposedBridge.log(t)
  }
 }

 /** 只用于日志：看一眼是哪种引擎 */
 private fun detectEngine(cl: ClassLoader): String {
  val ue = arrayOf(
   "com.epicgames.ue4.GameActivity", "com.epicgames.unreal.GameActivity",
   "com.epicgames.ue4.SplashActivity", "com.epicgames.ue4.GameActivityBase",
  )
  for (n in ue) {
   try { Class.forName(n, false, cl); return "unreal" } catch (_: Throwable) {}
  }
  try { Class.forName("com.unity3d.player.UnityPlayer", false, cl); return "unity" } catch (_: Throwable) {}
  return "unknown"
 }

 /** 本应用在作用域里时，让 LspStatus.isActive() 返回 true，界面据此显示“已激活” */
 private fun markActive(lpparam: XC_LoadPackage.LoadPackageParam) {
  XposedHelpers.findAndHookMethod(
   LspStatus::class.java.name, lpparam.classLoader, "isActive",
   object : XC_MethodHook() {
    override fun beforeHookedMethod(param: MethodHookParam) {
     param.result = true
    }
   }
  )
 }
}
