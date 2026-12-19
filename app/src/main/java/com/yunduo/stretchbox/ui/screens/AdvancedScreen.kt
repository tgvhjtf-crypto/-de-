package com.yunduo.stretchbox.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.data.DeviceInfo
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.ui.components.AdaptiveColumn
import com.yunduo.stretchbox.ui.components.AppCard
import com.yunduo.stretchbox.ui.components.ChipRow
import com.yunduo.stretchbox.ui.components.ClickRow
import com.yunduo.stretchbox.ui.components.HintText
import com.yunduo.stretchbox.ui.components.HueSwatches
import com.yunduo.stretchbox.ui.components.SectionTitle
import com.yunduo.stretchbox.ui.components.SliderRow
import com.yunduo.stretchbox.ui.components.SwitchRow
import kotlin.math.roundToInt

const val FEEDBACK_GROUP = "119723570"

/**
 * 「设置」页。一卡一主题：
 *  更新 / 游戏启动 / 游戏中显示 / 工具与监控 / 帮助与下载 / 外观 / 关于 / 日志。
 *
 * 已经合并掉的内容：
 *  - 帧率悬浮窗的开关与锁定 → 移到「画面」页的悬浮帧率窗卡片（同页还能直接拖位置）
 *  - 帮助、下载渠道、开源许可 → 从原来的「工具箱 → 帮助」搬到这里，和“关于”放一起
 */
@Composable
fun AdvancedScreen(
    settings: Settings,
    device: DeviceInfo,
    onCopy: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenTools: () -> Unit = {},
    onOpenAppearance: () -> Unit = {},
) {
    var showAdb by remember { mutableStateOf(false) }
    if (showAdb) com.yunduo.stretchbox.ui.AdbConnectionDialog(onDismiss = { showAdb = false })
    var expanded by rememberSaveable { mutableStateOf(false) }
    val monetOk = android.os.Build.VERSION.SDK_INT >= 31
    val ctx = LocalContext.current
    val fingerprint = remember { certSha256(ctx) }

    AdaptiveColumn(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        AppCard {
            SectionTitle(com.yunduo.stretchbox.i18n.appString(com.yunduo.stretchbox.R.string.language_title))
            ChipRow(
                items = com.yunduo.stretchbox.i18n.AppLanguage.choices,
                isSelected = { com.yunduo.stretchbox.i18n.AppLanguage.mode == it },
                label = { when (it) { "zh-Hans" -> "简体中文"; "zh-Hant" -> "繁體中文"; else -> "跟随系统" } },
                onClick = { com.yunduo.stretchbox.i18n.AppLanguage.select(ctx, it) },
            )
            HintText(com.yunduo.stretchbox.i18n.appString(com.yunduo.stretchbox.R.string.language_hint))
        }
        // ---------- 1. 更新 ----------
        AppCard {
            SectionTitle("更新")
            SwitchRow(
                title = "检查更新",
                summary = "在应用启动后自动检查是否有最新版",
                checked = settings.autoCheckUpdate,
                onCheckedChange = { settings.autoCheckUpdate = it },
                supporting = true,
            )
            ClickRow(
                title = "立即检查更新",
                summary = if (settings.updateAvailable.isNotEmpty()) "发现新版本：" + settings.updateAvailable
                else if (settings.updateSkips > 0) "已跳过 ${settings.updateSkips} 个版本"
                else "联网查看是否有新版本",
                onClick = { settings.showUpdate = true },
                badge = settings.updateAvailable.isNotEmpty() || settings.updateSkips > 0,
            )
            Spacer(Modifier.height(8.dp))
        }

        AppCard {
            ClickRow("内置 ADB 配对与连接", "自动发现、手动地址及分阶段状态",
                onClick = { showAdb = true })
        }
        // ---------- 2. 游戏启动 ----------
        AppCard {
            SectionTitle("游戏启动")
            SwitchRow(
                title = "启动前强制停止游戏",
                summary = "推荐开启，避免游戏进程留在主屏",
                checked = settings.forceStop,
                onCheckedChange = { settings.forceStop = it },
            )
            SwitchRow(
                title = "按游戏单独保存配置",
                summary = "每款游戏记住自己的分辨率、比例、帧率、滤镜、陀螺仪等设置，切换游戏自动载入",
                checked = settings.perGame,
                onCheckedChange = { settings.perGame = it },
            )
            Spacer(Modifier.height(8.dp))
        }

        // ---------- 3. 游戏中显示 ----------
        AppCard {
            SectionTitle("游戏中的显示")
            SwitchRow(
                title = "游戏内控制面板",
                summary = "虚拟屏游戏中连按三次音量键打开或收起。",
                checked = settings.panelEnabled,
                onCheckedChange = { settings.panelEnabled = it; settings.savePanel() },
                supporting = true,
            )
            if (settings.panelEnabled) {
                ClickRow(
                    title = if (expanded) "收起面板选项" else "面板选项",
                    summary = "空间悬浮、监控与唤出方式",
                    onClick = { expanded = !expanded },
                )
            }
            if (settings.panelEnabled && expanded) {
                SwitchRow(
                    title = "空间悬浮",
                    checked = settings.panelTilt,
                    onCheckedChange = { settings.panelTilt = it; settings.savePanel() },
                )
                SwitchRow(
                    title = "硬件监控",
                    summary = "面板打开时采集 CPU、GPU、内存和功耗",
                    supporting = true,
                    checked = settings.panelDetails,
                    onCheckedChange = { settings.panelDetails = it; settings.savePanel() },
                )
                if (settings.liquidGlass && settings.panelBackgroundUri == null) {
                    SwitchRow(
                        title = "定时刷新游戏背景",
                        summary = "关闭时只在打开面板时取一帧",
                        supporting = true,
                        checked = settings.panelSnapMs > 0,
                        onCheckedChange = { settings.panelSnapMs = if (it) 2000 else 0; settings.savePanel() },
                    )
                }
                SwitchRow(
                    title = "显示侧边把手",
                    summary = "关闭后仍可三击音量键打开面板",
                    checked = settings.panelHandle,
                    onCheckedChange = { settings.panelHandle = it; settings.savePanel() },
                    enabled = settings.panelEnabled,
                )
                SwitchRow(
                    title = "使用系统悬浮窗",
                    summary = "需要悬浮窗权限，默认在游戏容器内显示。",
                    checked = settings.panelSysOverlay,
                    onCheckedChange = {
                        settings.panelSysOverlay = it
                        settings.savePanel()
                        if (it && !android.provider.Settings.canDrawOverlays(ctx)) {
                            try {
                                ctx.startActivity(
                                    android.content.Intent(
                                        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        android.net.Uri.parse("package:${ctx.packageName}"),
                                    )
                                )
                            } catch (_: Throwable) {}
                        }
                    },
                    enabled = settings.panelEnabled,
                    supporting = true,
                )
            }
            SwitchRow(
                title = "通知栏显示性能",
                summary = "帧率、功率、CPU、GPU 占用、电池温度；GPU 因机型而异",
                checked = settings.showStats,
                onCheckedChange = { settings.showStats = it },
            )
            SwitchRow(
                title = "运行日志窗口（含陀螺仪诊断）",
                summary = "进入游戏后在容器内显示详细的实时日志，可滚动、复制，点 ✕ 手动关闭",
                checked = settings.showLog,
                onCheckedChange = { settings.showLog = it },
            )
            SwitchRow(
                title = "过热提醒",
                summary = "游戏中电池温度达到设定值时弹通知提醒，建议降低倍率或让手机休息",
                checked = settings.tempAlert,
                onCheckedChange = { settings.tempAlert = it },
            )
            if (settings.tempAlert) {
                SliderRow(
                    title = "提醒温度",
                    valueText = "${settings.tempLimit.roundToInt()} ℃",
                    value = settings.tempLimit,
                    onValueChange = { settings.tempLimit = it },
                    valueRange = 38f..50f,
                )
            }
            Spacer(Modifier.height(8.dp))
        }

        // ---------- 4. 工具与监控（原底部「工具箱」入口） ----------
        AppCard {
            SectionTitle("个性化与工具")
            ClickRow(
                title = "外观与全局背景",
                summary = "自定义准星图片、应用背景、沉浸透明化",
                onClick = onOpenAppearance,
            )
            ClickRow(
                title = "工具箱与监控",
                summary = "监控概览、屏幕测试、诊断包、恢复比例、备忘",
                onClick = onOpenTools,
            )
            Spacer(Modifier.height(8.dp))
        }

        // ---------- 5. 帮助与下载 ----------
        AppCard {
            SectionTitle("帮助与下载")
            ClickRow(
                title = "使用说明",
                summary = "快速上手、三种启动方式、画面与帧率怎么用",
                onClick = { settings.helpIndex = 0; settings.showHelp = true },
            )
            ClickRow(
                title = "常见问题",
                summary = "服务连不上、比例没恢复、刷新率没变化、发热严重",
                onClick = { settings.helpIndex = 3; settings.showHelp = true },
            )
            ClickRow(
                title = "公告与安全提示",
                summary = "只从官方渠道下载，使用前请阅读免责声明",
                onClick = { settings.helpIndex = 4; settings.showHelp = true },
            )
            ClickRow(
                title = "下载渠道",
                summary = "UC 网盘或迅雷网盘，自己选一个",
                onClick = { settings.showDownload = true },
            )
            ClickRow(
                title = "开源许可",
                summary = "Shizuku、scrcpy、libadb-android、AndroidX 等开源项目的许可声明",
                onClick = { settings.showLicenses = true },
            )
            Spacer(Modifier.height(8.dp))
        }

        // ---------- 6. 外观 ----------
        AppCard {
            SectionTitle("外观")
            ChipRow(
                items = listOf(0 to "跟随系统", 1 to "浅色", 2 to "深色"),
                isSelected = { it.first == settings.themeMode },
                label = { it.second },
                onClick = { settings.themeMode = it.first },
            )
            SwitchRow(
                title = "莫奈取色",
                summary = if (monetOk) "辅色跟随系统壁纸" else "需要 Android 12 及以上",
                checked = settings.monet && monetOk,
                onCheckedChange = { if (monetOk) settings.monet = it },
                enabled = monetOk,
            )
            if (!(monetOk && settings.monet)) {
                HueSwatches(
                    hues = listOf(0f, 25f, 45f, 150f, 180f, 215f, 270f, 330f),
                    selected = settings.accentHue,
                    onPick = {
                        settings.monet = false
                        settings.accentHue = it
                    },
                )
                SliderRow(
                    title = "色相",
                    valueText = "${settings.accentHue.roundToInt()}°",
                    value = settings.accentHue,
                    onValueChange = { settings.accentHue = it },
                    valueRange = 0f..360f,
                )
                SliderRow(
                    title = "饱和度",
                    valueText = "${(settings.accentSat * 100).roundToInt()}%",
                    value = settings.accentSat,
                    onValueChange = { settings.accentSat = it },
                    valueRange = 0.1f..1f,
                )
            }
            SwitchRow(
                title = "纯黑深色（AMOLED）",
                summary = "深色模式下背景用纯黑，OLED 屏更省电",
                checked = settings.amoled,
                onCheckedChange = { settings.amoled = it },
            )
            SwitchRow(
                title = "液态玻璃",
                summary = "导航、卡片、弹窗和游戏面板共用。关闭后面板切换为纯色玻璃。",
                checked = settings.liquidGlass,
                onCheckedChange = { settings.liquidGlass = it; settings.savePanel() },
                supporting = true,
            )
            Spacer(Modifier.height(8.dp))
        }

        // ---------- 7. 关于 ----------
        AppCard {
            SectionTitle("关于")
            ClickRow(
                title = "版本",
                summary = device.appVersion,
            )
            ClickRow(
                title = "特别鸣谢（赞助）",
                summary = "LuxJ_，光汐，Solana",
            )
            ClickRow(
                title = "开源地址",
                summary = "github.com/tgvhjtf-crypto/-de-（点一下用浏览器打开）",
                onClick = { openUrl(ctx, "https://github.com/tgvhjtf-crypto/-de-") },
            )
            ClickRow(
                title = "签名指纹（核对官方版本）",
                summary = fingerprint + "（点一下复制，和作者公布的一致才是官方包）",
                onClick = { onCopy(fingerprint) },
            )
            ClickRow(
                title = "更新日志",
                summary = null,
                onClick = { settings.showChangelog = true },
            )
            ClickRow(
                title = "反馈 bug，获取最新版",
                summary = "QQ 新群：$FEEDBACK_GROUP（点击复制群号）",
                onClick = { onCopy(FEEDBACK_GROUP) },
            )
            ClickRow(
                title = "赞助一下",
                summary = "支持开发，感谢你的鼓励",
                onClick = { settings.showSponsor = true },
            )
            HintText("本项目以 GPL-3.0 开源：可以自由使用、修改，但分发时必须同样开源并保留版权声明。名称和图标不在授权范围内，二次分发请改名换图标。非官方渠道的付费版本与本项目无关，也不是上面的官方签名。")
            Spacer(Modifier.height(8.dp))
        }

        // ---------- 8. 日志 ----------
        AppCard {
            SectionTitle("日志")
            ClickRow(
                title = "查看历史日志",
                summary = "日志保存在本机，退出或结束进程都不会删除，只有点“清空”才会清除",
                onClick = { settings.showLogDialog = true },
            )
            Spacer(Modifier.height(8.dp))
        }

        Spacer(Modifier.height(16.dp))
    }
}

/** 用浏览器打开链接；打不开就把链接显示出来，方便手动复制 */
private fun openUrl(ctx: android.content.Context, url: String) {
    try {
        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
    } catch (_: Throwable) {
        com.yunduo.stretchbox.i18n.LocalizedToast.makeText(ctx, url, android.widget.Toast.LENGTH_LONG).show()
    }
}

/** 本机安装包的签名证书 SHA-256 指纹：盗版/重签包这里会不一样，用户可据此辨认官方版本 */
private fun certSha256(ctx: android.content.Context): String = try {
    val info = ctx.packageManager.getPackageInfo(
        ctx.packageName,
        android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES,
    )
    val cert = info.signingInfo?.apkContentsSigners?.firstOrNull()
    if (cert == null) {
        "读取失败"
    } else {
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(cert.toByteArray())
            .joinToString(":") { "%02X".format(it) }
    }
} catch (_: Throwable) {
    "读取失败"
}
