package com.yunduo.stretchbox.ui.screens

import com.yunduo.stretchbox.i18n.messageForUi
import com.yunduo.stretchbox.i18n.appString
import com.yunduo.stretchbox.R
import com.yunduo.stretchbox.ui.components.AstraMark
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.yunduo.stretchbox.ui.glass.barInset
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
import com.yunduo.stretchbox.ui.components.ChoiceRow
import com.yunduo.stretchbox.ui.components.ChoiceIcon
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
    onOpenHelp: () -> Unit = {},
    onAdbConnected: () -> Unit = {},
    onOpenAppearance: () -> Unit = {},
) {
    var showAdb by remember { mutableStateOf(false) }
    if (showAdb) com.yunduo.stretchbox.ui.AdbConnectionDialog(
        onDismiss = { showAdb = false },
        onEnter = { showAdb = false; onAdbConnected() },
    )
    var expanded by rememberSaveable { mutableStateOf(false) }
    val monetOk = android.os.Build.VERSION.SDK_INT >= 31
    val ctx = LocalContext.current

    AdaptiveColumn(
        modifier = modifier
            .verticalScroll(rememberScrollState()).barInset()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        // ---------- 1. 更新 ----------
        AppCard {
            SwitchRow(
                title = "检查更新",
                summary = "启动时自动检查，已触发的强制更新仍会检查",
                checked = settings.autoCheckUpdate,
                onCheckedChange = { settings.autoCheckUpdate = it; settings.save() },
                supporting = true,
            )
            ClickRow(
                title = "立即检查更新",
                summary = if (settings.updateAvailable.isNotEmpty()) messageForUi("发现新版本：") + settings.updateAvailable
                else if (settings.updateSkips > 0) messageForUi("已跳过 %s 个版本", settings.updateSkips)
                else device.appVersion,
                onClick = { settings.showUpdate = true },
                badge = settings.updateAvailable.isNotEmpty() || settings.updateSkips > 0,
            )
            Spacer(Modifier.height(8.dp))
        }

        AppCard {
            ChoiceRow(com.yunduo.stretchbox.i18n.appString(com.yunduo.stretchbox.R.string.language_title),
                "", ChoiceIcon.Language,
                items = com.yunduo.stretchbox.i18n.AppLanguage.choices,
                isSelected = { com.yunduo.stretchbox.i18n.AppLanguage.mode == it },
                label = { when (it) { "en" -> "English"; "zh-Hans" -> "简体中文"; "zh-Hant" -> "繁體中文"; else -> "跟随系统" } },
                onClick = { com.yunduo.stretchbox.i18n.AppLanguage.select(ctx, it) },
            )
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
                summary = null,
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
                summary = null,
                checked = settings.showStats,
                onCheckedChange = { settings.showStats = it },
            )
            SwitchRow(
                title = "运行日志窗口（含陀螺仪诊断）",
                summary = null,
                checked = settings.showLog,
                onCheckedChange = { settings.showLog = it },
            )
            SwitchRow(
                title = "过热提醒",
                summary = null,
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
                summary = null,
                onClick = onOpenAppearance,
            )
            ClickRow(
                title = "工具箱与监控",
                summary = null,
                onClick = onOpenTools,
            )
            Spacer(Modifier.height(8.dp))
        }

        // ---------- 6. 外观 ----------
        AppCard {
            ChoiceRow("外观", "", ChoiceIcon.Theme,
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
                title = "底栏液态玻璃",
                summary = if (android.os.Build.VERSION.SDK_INT >= 33) null
                    else "液态玻璃需要 Android 13 或更高版本，本机使用普通底栏。",
                checked = settings.liquidGlass && android.os.Build.VERSION.SDK_INT >= 33,
                enabled = android.os.Build.VERSION.SDK_INT >= 33,
                onCheckedChange = settings::setBarGlass,
                supporting = true,
            )
            Spacer(Modifier.height(8.dp))
        }

        // ---------- 8. 日志 ----------
        AppCard {
            ClickRow("帮助与关于", null, onClick = onOpenHelp)
            ClickRow(
                title = "查看历史日志",
                summary = null,
                onClick = { settings.showLogDialog = true },
            )
            Spacer(Modifier.height(8.dp))
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun HelpAndAboutScreen(
    settings: Settings, device: DeviceInfo, onCopy: (String) -> Unit, modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val fingerprint = remember { certSha256(ctx) }
    AdaptiveColumn(modifier = modifier.verticalScroll(rememberScrollState()).barInset()
        .padding(horizontal = 16.dp, vertical = 8.dp)) {
        // ---------- 5. 帮助与下载 ----------
        AppCard {
            SectionTitle("帮助与下载")
            ClickRow(
                title = "使用说明",
                summary = null,
                onClick = { settings.helpIndex = 0; settings.showHelp = true },
            )
            ClickRow(
                title = "常见问题",
                summary = null,
                onClick = { settings.helpIndex = 3; settings.showHelp = true },
            )
            ClickRow(
                title = "公告与安全提示",
                summary = null,
                onClick = { settings.helpIndex = 4; settings.showHelp = true },
            )
            ClickRow(
                title = "下载渠道",
                summary = null,
                onClick = { settings.showDownload = true },
            )
            ClickRow(
                title = "开源许可",
                summary = null,
                onClick = { settings.showLicenses = true },
            )
            Spacer(Modifier.height(8.dp))
        }

        // ---------- 7. 关于 ----------
        AppCard {
            SectionTitle("关于")
            AstraMark(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), compact = true)
            HintText(appString(R.string.astra_credit))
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
                summary = com.yunduo.stretchbox.data.Announcement.SOURCE_URL,
                onClick = { openUrl(ctx, com.yunduo.stretchbox.data.Announcement.SOURCE_URL) },
            )
            ClickRow(
                title = "签名指纹（核对官方版本）",
                summary = fingerprint + messageForUi("（点一下复制，和作者公布的一致才是官方包）"),
                onClick = { onCopy(fingerprint) },
            )
            ClickRow(
                title = "更新日志",
                summary = null,
                onClick = { settings.showChangelog = true },
            )
            ClickRow(
                title = "反馈 bug，获取最新版",
                summary = messageForUi("QQ 新群：%s（点击复制群号）", FEEDBACK_GROUP),
                onClick = { onCopy(FEEDBACK_GROUP) },
            )
            ClickRow(
                title = "赞助一下",
                summary = null,
                onClick = { settings.showSponsor = true },
            )
            HintText("本项目按 GPL-3.0 开源，分发时请保留版权声明并按许可证提供对应源码。请勿冒充官方。官方软件永久免费，签名一致也不代表卖家获得官方授权。")
            Spacer(Modifier.height(8.dp))
        }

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
