package com.yunduo.stretchbox.i18n

import android.content.Context
import android.content.res.Resources
import android.icu.text.Transliterator
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** 新文案使用 Android 字符串资源；旧版动态文案通过 ICU 和术语表兼容繁体显示。 */
object AppLanguage {
    val choices = listOf("system", "zh-Hans", "zh-Hant", "en")
    var mode by mutableStateOf("system")
        private set
    private val cache = LruCache<String, String>(512)
    private val converter by lazy { Transliterator.getInstance("Simplified-Traditional") }
    private val terms = linkedMapOf(
        "云朵工具箱" to "雲朵工具箱", "本软件" to "本軟體", "软件" to "軟體",
        "屏幕" to "螢幕", "分辨率" to "解析度", "帧率" to "影格率",
        "内存" to "記憶體", "默认" to "預設", "预设" to "預設",
        "设置" to "設定", "实时" to "即時", "信息" to "資訊", "消息" to "訊息",
        "网络" to "網路", "文件夹" to "資料夾", "文件" to "檔案",
        "日志" to "記錄", "通知栏" to "通知列", "透明度" to "透明度",
        "缓冲区" to "緩衝區", "滤镜" to "濾鏡", "准星" to "準星",
        "陀螺仪" to "陀螺儀", "传感器" to "感測器", "配对" to "配對",
        "启用" to "啟用", "启动" to "啟動", "连接" to "連線", "链接" to "連結",
        "线程" to "執行緒", "进程" to "處理程序", "端口" to "連接埠",
        "用户" to "使用者", "视频" to "影片", "图库" to "圖庫", "相册" to "相簿",
        "缓存" to "快取", "性能" to "效能", "质量" to "品質", "保存" to "儲存",
        "取消" to "取消", "退出" to "離開", "反馈" to "回報", "导入" to "匯入",
        "导出" to "匯出", "版本" to "版本", "开启" to "開啟", "关闭" to "關閉",
    )

    fun initialize(context: Context) {
        mode = context.applicationContext.getSharedPreferences("cfg", Context.MODE_PRIVATE)
            .getString("language", "system").takeIf { it in choices } ?: "system"
    }

    fun select(context: Context, choice: String) {
        require(choice in choices)
        mode = choice
        context.applicationContext.getSharedPreferences("cfg", Context.MODE_PRIVATE)
            .edit().putString("language", choice).apply()
    }

    fun isTraditional(locale: Locale = Resources.getSystem().configuration.locales[0]): Boolean = when (mode) {
        "zh-Hant" -> true
        "zh-Hans", "en" -> false
        else -> locale.language == "zh" && when (locale.script) {
            "Hant" -> true
            "Hans" -> false
            else -> locale.country in listOf("TW", "HK", "MO")
        }
    }

    fun languageTag(locale: Locale = Resources.getSystem().configuration.locales[0]): String = when {
        mode == "en" || (mode == "system" && locale.language == "en") -> "en"
        isTraditional(locale) -> "zh-Hant-TW"
        else -> "zh-Hans-CN"
    }

    fun text(source: String, locale: Locale = Resources.getSystem().configuration.locales[0]): String =
        when (languageTag(locale)) {
            "en" -> EnglishText.lookup(source)
            "zh-Hant-TW" -> traditional(source)
            else -> source
        }

    @Synchronized
    private fun traditional(source: String): String {
        if (source.none { it in '\u3400'..'\u9fff' }) return source
        cache.get(source)?.let { return it }
        var value = source
        for ((from, to) in terms) value = value.replace(from, to)
        val result = converter.transliterate(value)
        cache.put(source, result)
        return result
    }
}

/** 先翻译模板，再填入变量。变量、包名、路径和异常信息均原样保留。 */
internal fun messageForUi(template: String, vararg values: Any?): String {
    val text = AppLanguage.text(template)
    return if (values.isEmpty()) text else text.format(Locale.forLanguageTag(AppLanguage.languageTag()), *values)
}
