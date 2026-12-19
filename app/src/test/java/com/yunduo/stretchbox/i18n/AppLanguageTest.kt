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
        assertFalse(com.yunduo.stretchbox.data.Settings(app).liquidGlass)
        assertFalse(com.yunduo.stretchbox.data.Settings(app).panelTilt)
        app.getSharedPreferences("cfg", Context.MODE_PRIVATE).edit().putBoolean("liquidGlass", true).commit()
        assertTrue(com.yunduo.stretchbox.data.Settings(app).liquidGlass)
    }

}
