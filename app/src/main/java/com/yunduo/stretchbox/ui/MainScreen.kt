package com.yunduo.stretchbox.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.yunduo.stretchbox.ui.glass.LiquidBottomTabs
import com.yunduo.stretchbox.ui.glass.LiquidBottomTab
import com.yunduo.stretchbox.ui.glass.LocalBarInset
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yunduo.stretchbox.R
import com.yunduo.stretchbox.data.AppInfo
import com.yunduo.stretchbox.data.DeviceInfo
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.shizuku.ShizukuState
import com.yunduo.stretchbox.ui.appearance.AppearanceConfig
import com.yunduo.stretchbox.ui.appearance.AppearanceSettingsScreen
import com.yunduo.stretchbox.ui.appearance.AppearanceStoreHolder
import com.yunduo.stretchbox.ui.appearance.CrosshairStudioScreen
import com.yunduo.stretchbox.ui.appearance.GlobalAppearanceBackground
import com.yunduo.stretchbox.ui.screens.AdvancedScreen
import com.yunduo.stretchbox.ui.screens.DisplayScreen
import com.yunduo.stretchbox.ui.screens.HomeScreen
import com.yunduo.stretchbox.ui.screens.FiltersScreen
import com.yunduo.stretchbox.ui.screens.ToolsScreen

/**
 * 底部四类：首页 / 画面 / 准星 / 设置。
 * 图标各不相同（原来「画面」和「设置」共用齿轮，容易点错）。
 */
private class TabItem(
    val label: String,
    val icon: ImageVector? = null,
    val iconRes: Int = 0,
)

private val TABS = listOf(
    TabItem("首页", Icons.Filled.Home),
    TabItem("画面", iconRes = R.drawable.ic_tune),
    TabItem("准星", iconRes = R.drawable.ic_crosshair),
    TabItem("设置", Icons.Filled.Settings),
)

/** 工具与监控是二级页，从「设置 → 工具」进入；编号比 Tab 大，用来决定切换动画方向 */
private const val PAGE_TOOLS = 20
private const val PAGE_APPEARANCE = 21
private const val PAGE_FILTERS = 23
private const val PAGE_HELP = 24

/** 有新版本时，设置入口右上角显示红点（仿 KernelSU） */
@Composable
private fun TabIcon(item: TabItem, showDot: Boolean) {
    val draw: @Composable () -> Unit = {
        if (item.iconRes != 0) {
            Icon(painterResource(item.iconRes), contentDescription = null)
        } else {
            Icon(item.icon!!, contentDescription = null)
        }
    }
    if (showDot) {
        BadgedBox(badge = { Badge() }) { draw() }
    } else {
        draw()
    }
}

/**
 * 界面参考 KernelSU 管理器：扁平的页面底色、标准小标题栏、
 * 手机底部导航栏（4 个入口）、平板左侧导航轨，页面内是圆角悬浮卡片；页面切换带滑动 + 淡入淡出动画。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    settings: Settings,
    shizuku: ShizukuState,
    device: DeviceInfo,
    apps: List<AppInfo>,
    onStatusClick: () -> Unit,
    onRefresh: () -> Unit,
    onStart: () -> Unit,
    onCopy: (String) -> Unit,
    onSwitchMode: () -> Unit = {},
    onAdbConnected: () -> Unit = {},
) {
    var page by rememberSaveable { mutableStateOf(0) }
    val floating = settings.liquidGlass && android.os.Build.VERSION.SDK_INT >= 33
    val wide = !floating && LocalConfiguration.current.screenWidthDp >= 600
    val inSub = page >= PAGE_TOOLS
    val tabIndex = when {
        page == PAGE_FILTERS -> 1
        inSub -> TABS.lastIndex
        else -> page.coerceIn(0, TABS.lastIndex)
    }
    val hasUpdate = settings.updateAvailable.isNotEmpty() || settings.updateSkips > 0
    val title = when (page) {
        PAGE_APPEARANCE -> "外观与全局背景"
        PAGE_FILTERS -> "画面滤镜"
        PAGE_HELP -> "帮助与关于"
        else -> if (inSub) "工具与监控" else TABS[tabIndex].label
    }
    // 返回键：二级页回上级，其它 Tab 回首页
    BackHandler(enabled = page != 0) {
        page = when (page) {
            PAGE_FILTERS -> 1
            PAGE_APPEARANCE -> TABS.lastIndex
            else -> if (inSub) TABS.lastIndex else 0
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val profile = settings.pkg.takeIf { settings.perGame }
    val appearance = androidx.compose.runtime.remember(context, profile) {
        AppearanceStoreHolder.store?.takeIf { it.profile == profile }
            ?: com.yunduo.stretchbox.ui.appearance.AppearanceStore(context, profile)
    }
    androidx.compose.runtime.SideEffect { AppearanceStoreHolder.store = appearance }
    val appearanceConfig = appearance.current
    val backdrop = if (floating && android.os.Build.VERSION.SDK_INT >= 33) rememberLayerBackdrop() else null

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    if (inSub) {
                        IconButton(onClick = {
                            page = if (page == PAGE_FILTERS) 1 else TABS.lastIndex
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = com.yunduo.stretchbox.i18n.AppLanguage.text("返回"))
                        }
                    }
                },
                actions = {
                    if (page == 0) {
                        TextButton(onClick = onSwitchMode) { Text("切换方式") }
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Filled.Refresh, contentDescription = com.yunduo.stretchbox.i18n.AppLanguage.text("重新检测"))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
        bottomBar = {
            if (backdrop != null && android.os.Build.VERSION.SDK_INT >= 33) {
                Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center) {
                    LiquidBottomTabs(
                        selectedTabIndex = tabIndex,
                        onTabSelected = { page = it },
                        backdrop = backdrop,
                        tabsCount = TABS.size,
                        modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
                    ) {
                        TABS.forEachIndexed { index, item ->
                            LiquidBottomTab(selected = tabIndex == index, onClick = { page = index }) {
                                TabIcon(item, showDot = index == TABS.lastIndex && hasUpdate)
                                Text(item.label, style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            } else if (!wide) {
                NavigationBar {
                    TABS.forEachIndexed { index, item ->
                        NavigationBarItem(
                            selected = tabIndex == index,
                            onClick = { page = index },
                            icon = { TabIcon(item, showDot = index == TABS.lastIndex && hasUpdate) },
                            label = { Text(item.label) },
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (page == 0) {
                ExtendedFloatingActionButton(
                    onClick = onStart,
                    icon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                    text = { Text("进入游戏") },
                )
            }
        },
    ) { inner ->
        val direction = LocalLayoutDirection.current
        val padding = if (backdrop == null) inner else PaddingValues(
            start = inner.calculateStartPadding(direction),
            top = inner.calculateTopPadding(),
            end = inner.calculateEndPadding(direction),
        )
        // 只采集底栏后面的实际页面。底栏本身是同级节点，避免递归采集。
        CompositionLocalProvider(LocalBarInset provides if (backdrop == null) 0.dp else inner.calculateBottomPadding()) {
        GlobalAppearanceBackground(
            config = appearanceConfig,
            modifier = Modifier.then(if (backdrop == null) Modifier else Modifier.layerBackdrop(backdrop))
        ) {
        Row(Modifier.fillMaxSize().padding(padding)) {
            if (wide) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    TABS.forEachIndexed { index, item ->
                        NavigationRailItem(
                            selected = tabIndex == index,
                            onClick = { page = index },
                            icon = { TabIcon(item, showDot = index == TABS.lastIndex && hasUpdate) },
                            label = { Text(item.label) },
                        )
                    }
                }
            }
            Box(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentAlignment = Alignment.TopCenter,
            ) {
                val content = Modifier.widthIn(max = 1280.dp).fillMaxSize()
                AnimatedContent(
                    targetState = page,
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        (fadeIn(tween(260)) + slideInHorizontally(tween(260)) { full -> dir * full / 5 }) togetherWith
                            (fadeOut(tween(160)) + slideOutHorizontally(tween(260)) { full -> -dir * full / 5 })
                    },
                    label = "page",
                ) { p ->
                    when (p) {
                        1 -> DisplayScreen(settings, device, content, onOpenFilters = { page = PAGE_FILTERS })
                        PAGE_FILTERS -> FiltersScreen(settings, apps, content)
                        3 -> AdvancedScreen(
                            settings = settings,
                            device = device,
                            onCopy = onCopy,
                            modifier = content,
                            onOpenTools = { page = PAGE_TOOLS },
                            onOpenHelp = { page = PAGE_HELP },
                            onAdbConnected = onAdbConnected,
                            onOpenAppearance = { page = PAGE_APPEARANCE },
                        )
                        PAGE_HELP -> com.yunduo.stretchbox.ui.screens.HelpAndAboutScreen(settings, device, onCopy, content)
                        PAGE_APPEARANCE -> AppearanceSettingsScreen(
                            initial = appearanceConfig,
                            onSave = { saved ->
                                appearance.saveAppearance(saved)
                            },

                            modifier = content
                        )
                        2 -> androidx.compose.runtime.key(profile) { CrosshairStudioScreen(
                            initial = appearanceConfig.crosshair,
                            onSave = { crosshair ->
                                val updated = appearance.current.copy(crosshair = crosshair)
                                appearance.saveAppearance(updated)
                            },
                            modifier = content
                        ) }
                        PAGE_TOOLS -> ToolsScreen(settings, onCopy, content)
                        else -> HomeScreen(
                            settings, shizuku, device, apps, onStatusClick, content,
                        )
                    }
                }
            }
        }
    }
    }
    }
}
