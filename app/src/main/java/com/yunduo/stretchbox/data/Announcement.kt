package com.yunduo.stretchbox.data

/** 官方下载链接：公告、顶栏“下载更新”都用这一处，换链接只改这里 */
object Announcement {
 /** 应用源码与正式版本下载。 */
 const val SOURCE_URL = "https://github.com/tgvhjtf-crypto/-de-/tree/codex/game-panel-fps"

 // Separate package. Never use this APK to satisfy a Toolbox update.
 const val YUNDUO_APK = "https://gh-proxy.com/https://github.com/tgvhjtf-crypto/Axis/releases/download/v1.0.0/Axis-1.0.0-universal.apk"

 const val RELEASE_URL = "https://github.com/tgvhjtf-crypto/-de-/releases/latest/download/StretchBox.apk"

 /** 公告版本：改了公告内容就把它 +1，所有人会重新读 10 秒并再次同意 */
 const val VERSION = 2

 /** 有新版本时连续跳过这么多次后，变成强制更新 */
 const val FORCE_AFTER_SKIPS = 4

 internal fun checkOnLaunch(automatic: Boolean, skippedVersions: Int) =
  automatic || skippedVersions >= FORCE_AFTER_SKIPS

 /** 检查更新额外地址（可选）：填国内能直接访问的 update.json，如 Gitee 的 raw 链接；会优先尝试 */
 val UPDATE_URLS: List<String> = emptyList()

/** Gitee 版本仓库（填“用户名/仓库名”，如 abc/app-update）；根目录放 update.json，留空则不用 Gitee */
const val GITEE_REPO = ""
const val GITEE_BRANCH = "master"

 const val URL = "https://drive.uc.cn/s/b98ca6a4cab14?public=1"

 /** 备用下载：迅雷网盘（提取码 a8qu） */
 const val URL_XUNLEI = "https://pan.xunlei.com/s/VP5BPGBxksRvEQIURhDRq_QvA1?pwd=a8qu"
 const val XUNLEI_CODE = "a8qu"
}
