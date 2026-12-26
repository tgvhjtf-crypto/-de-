package com.yunduo.stretchbox.i18n

import android.content.Context
import com.yunduo.stretchbox.R
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLanguageTest {
    private val app get() = RuntimeEnvironment.getApplication()
    @Before fun setup() {
        app.getSharedPreferences("cfg", Context.MODE_PRIVATE).edit().clear().commit()
        AppLanguage.initialize(app)
    }
    @Test fun astraEditionIsLocalizedAndShipsWithTheFontLicense() {
        for ((tag, label) in listOf("zh-CN" to "社区", "zh-TW" to "社群", "zh-HK" to "社群", "en" to "community")) {
            val config = android.content.res.Configuration(app.resources.configuration)
            config.setLocale(Locale.forLanguageTag(tag))
            val ctx = app.createConfigurationContext(config)
            assertEquals("6.3 Astra", ctx.getString(R.string.astra_edition))
            assertTrue(ctx.getString(R.string.astra_credit).contains(label))
        }
        val license = app.assets.open("licenses/Inter-OFL.txt").bufferedReader().use { it.readText() }
        assertTrue(license.contains("SIL OPEN FONT LICENSE Version 1.1"))
        app.resources.openRawResource(R.font.astra_ui).use {
            assertEquals(0x00010000, java.io.DataInputStream(it).readInt())
        }
    }

    @Test fun introIsOptInAndDoesNotCarryAcrossGames() {
        fun read() = com.yunduo.stretchbox.data.Settings(app)
        val original = read()
        assertTrue(original.introGames.isEmpty())
        original.enableIntroSpeed("com.example.first", true)
        val restored = read()
        restored.selectGame("com.example.second")
        assertEquals(setOf("com.example.first"), restored.introGames)
        restored.enableIntroSpeed("com.example.first", false)
        assertTrue(read().introGames.isEmpty())
        AppLanguage.select(app, "en")
        assertEquals("Reconnect display", AppLanguage.text("重新连接画面"))
    }

    @Test fun forcedUpdatesAndReticleProfiles() {
        val settings = com.yunduo.stretchbox.data.Settings(app)
        settings.autoCheckUpdate = false
        settings.updateSkips = 2
        assertFalse(settings.shouldCheckOnLaunch())
        settings.updateSkips++
        assertTrue(settings.shouldCheckOnLaunch())
        assertEquals(3, com.yunduo.stretchbox.data.Announcement.FORCE_AFTER_SKIPS)
        fun store(pkg: String?) = com.yunduo.stretchbox.ui.appearance.AppearanceStore(app, pkg)
        val global = store(null)
        val first = store("first")
        first.saveAppearance(first.current.copy(crosshair = first.current.crosshair.copy(sizeDp = 17f)))
        assertEquals(17f, store("first").current.crosshair.sizeDp)
        assertEquals(global.current.crosshair, store("second").current.crosshair)
        assertEquals(global.current.crosshair, store(null).current.crosshair)
    }
    @Test fun followsTraditionalRegionsAndExplicitChoice() {
        assertTrue(AppLanguage.isTraditional(Locale.forLanguageTag("zh-HK")))
        assertTrue(AppLanguage.isTraditional(Locale.forLanguageTag("zh-Hant")))
        assertFalse(AppLanguage.isTraditional(Locale.SIMPLIFIED_CHINESE))
        AppLanguage.select(app, "zh-Hans")
        assertFalse(AppLanguage.isTraditional(Locale.TAIWAN))
        AppLanguage.select(app, "zh-Hant")
        assertEquals("軟體、螢幕、解析度、影格率、連接埠", AppLanguage.text("软件、屏幕、分辨率、帧率、端口"))
        AppLanguage.initialize(app)
        assertEquals("zh-Hant", AppLanguage.mode)
    }
    @Test fun traditionalResourcesIncludeTheOfficialFreeNotice() {
        val config = android.content.res.Configuration(app.resources.configuration)
        config.setLocale(Locale.forLanguageTag("zh-Hant-TW"))
        val context = app.createConfigurationContext(config)
        assertTrue(context.getString(R.string.free_notice).startsWith("本軟體永久免費"))
        assertEquals("語言", context.getString(R.string.language_title))
    }
    @Test fun newDefaultsDoNotOverwriteExistingGlassPreference() {
        val prefs = app.getSharedPreferences("cfg", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        assertTrue(com.yunduo.stretchbox.data.Settings(app).liquidGlass)
        prefs.edit().putBoolean("glass", false).commit()
        assertFalse(com.yunduo.stretchbox.data.Settings(app).liquidGlass)
        assertFalse(com.yunduo.stretchbox.data.Settings(app).panelTilt)
        app.getSharedPreferences("cfg", Context.MODE_PRIVATE).edit().putBoolean("liquidGlass", true).commit()
        assertTrue(com.yunduo.stretchbox.data.Settings(app).liquidGlass)
        prefs.edit().putBoolean("liquidGlass", false).putBoolean("glass", true).commit()
        assertFalse(com.yunduo.stretchbox.data.Settings(app).liquidGlass)
    }

    @Test fun englishFollowsSystemAndPersistsManualOverrides() {
        assertEquals("en", AppLanguage.languageTag(Locale.UK))
        assertEquals("Home", AppLanguage.text("首页", Locale.US))
        assertEquals("首页", AppLanguage.text("首页", Locale.CHINA))
        AppLanguage.select(app, "en")
        AppLanguage.initialize(app)
        assertFalse(AppLanguage.isTraditional(Locale.TAIWAN))
        assertEquals("Crosshair", AppLanguage.text("准星", Locale.TAIWAN))
        assertEquals("Direct · Screen 120 Hz", messageForUi("直通 · 屏幕 %sHz", 120))
        assertEquals("Virtual display 2816×1760 · 352 dpi · 121% of base pixels",
            messageForUi("虚拟屏 %d×%d · %d dpi · 基准像素的 %d%%", 2816, 1760, 352, 121))
        assertEquals("我的游戏 / 画面", AppLanguage.text("我的游戏 / 画面"))
        val cfg = android.content.res.Configuration(app.resources.configuration)
        cfg.setLocale(Locale.US)
        assertTrue(app.createConfigurationContext(cfg).getString(R.string.free_notice).contains("free forever"))
        AppLanguage.select(app, "zh-Hans")
        assertEquals("画面", AppLanguage.text("画面", Locale.US))
    }

    @Test fun originalRatioKeepsItsOwnDirectPreferenceAndRespectsGyro() {
        val s = com.yunduo.stretchbox.data.Settings(app)
        s.directMode = true
        s.ratioIdx = -1
        assertFalse(s.effectiveDirect)
        s.requestedDirect = true
        assertTrue(s.effectiveDirect)
        s.gyroFix = true
        assertFalse(s.effectiveDirect)
        s.gyroFix = false
        s.refreshHz = 90
        s.applyPerfMode(com.yunduo.stretchbox.data.RenderPreset.DETAIL)
        assertEquals(90, s.refreshHz)
        s.saveProfile("example.game")
        s.requestedDirect = false
        s.loadProfile("example.game")
        assertTrue(s.effectiveDirect)
        s.requestedDirect = false
        s.ratioIdx = 0
        assertTrue(s.effectiveDirect)
    }
    @Test fun highlightControlPersistsPerGameAndPresetMatchingIncludesIt() {
        val s = com.yunduo.stretchbox.data.Settings(app)
        s.perGame = true
        s.selectGame("test.first")
        val presets = com.yunduo.stretchbox.data.COLOR_FILTERS
        val preset = presets.first { it.name == "通透均衡" }
        s.applyFilter(preset)
        s.save()
        assertEquals(presets.indexOf(preset), s.matchedFilterIndex())
        s.highlights = 0.71f
        assertEquals(-1, s.matchedFilterIndex())
        s.saveVisual(true)
        val restored = com.yunduo.stretchbox.data.Settings(app)
        assertEquals(0.71f, restored.highlights, 0.001f)
        restored.resetAdjust()
        assertEquals(0f, restored.highlights, 0f)
        restored.loadProfile("test.first")
        assertEquals(0.71f, restored.highlights, 0.001f)
    }

    @Test fun savingGamePanelDoesNotOverrideNavigationGlass() {
        val inactivePanel = com.yunduo.stretchbox.data.Settings(app)
        val home = com.yunduo.stretchbox.data.Settings(app)
        home.setBarGlass(true)
        inactivePanel.savePanel()
        assertTrue(com.yunduo.stretchbox.data.Settings(app).liquidGlass)
        home.setBarGlass(false)
        val prefs = app.getSharedPreferences("cfg", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        assertTrue(com.yunduo.stretchbox.data.Settings(app).liquidGlass)
        prefs.edit().putBoolean("glass", false).commit()
        assertFalse(com.yunduo.stretchbox.data.Settings(app).liquidGlass)
    }
}
