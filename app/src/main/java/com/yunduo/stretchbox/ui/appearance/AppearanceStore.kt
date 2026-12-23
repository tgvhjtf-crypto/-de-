package com.yunduo.stretchbox.ui.appearance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import java.io.File
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 简单 SharedPreferences 持久化，避免强迫主项目引入 DataStore。
 * 后续如项目已有 Settings 字段，建议把这里的读写合并进现有 Settings。
 */
class AppearanceStore(context: Context) {
    private val prefs = context.getSharedPreferences("stretchbox_appearance_v1", Context.MODE_PRIVATE)
    private val imageDir = File(context.filesDir, "appearance").apply { mkdirs() }

    var current by mutableStateOf(loadAppearance())
        private set

    fun saveBitmap(bitmap: Bitmap, fileName: String): String {
        val safeName = fileName.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
            .ifBlank { "image" }
        val file = File(imageDir, "$safeName.png")
        file.outputStream().use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                "无法保存 PNG 图片"
            }
        }
        return file.absolutePath
    }

    /** 仅缩小内存中的展示副本，原 PNG 和设置保持不变。 */
    fun decode(path: String, limit: Int = 768): Bitmap? {
        if (path.isBlank()) return null
        return try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(path))) { decoder, info, _ ->
                val longSide = maxOf(info.size.width, info.size.height)
                if (longSide > limit) {
                    val scale = limit.toFloat() / longSide
                    decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1))
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (_: Exception) { null }
    }

    fun previewCrosshair(mark: CrosshairConfig) {
        current = current.copy(crosshair = mark)
    }

    fun saveAppearance(config: AppearanceConfig) {
        current = config
        prefs.edit()
            .putString("background_path", config.backgroundPath)
            .putFloat("background_alpha", config.backgroundAlpha)
            .putFloat("background_blur", config.backgroundBlur)
            .putBoolean("fluid_animation", config.fluidAnimationEnabled)
            .putBoolean("crosshair_enabled", config.crosshair.enabled)
            .putString("crosshair_path", config.crosshair.imagePath)
            .putFloat("crosshair_size", config.crosshair.sizeDp)
            .putFloat("crosshair_alpha", config.crosshair.alpha)
            .putFloat("crosshair_rotation", config.crosshair.rotation)
            .putFloat("crosshair_x", config.crosshair.offsetXDp)
            .putFloat("crosshair_y", config.crosshair.offsetYDp)
            .putString("crosshair_style", config.crosshair.style.name)
            .putInt("crosshair_tint", config.crosshair.tint ?: 0)
            .apply()
    }

    fun loadAppearance(): AppearanceConfig {
        val path = prefs.getString("crosshair_path", "").orEmpty()
        val savedStyle = prefs.getString("crosshair_style", null)
        val style = Reticle.entries.firstOrNull { it.name == savedStyle }
            ?: if (path.isBlank()) Reticle.DOT else Reticle.IMAGE
        val crosshair = CrosshairConfig(
            enabled = prefs.getBoolean("crosshair_enabled", false),
            imagePath = path,
            style = style,
            tint = prefs.getInt("crosshair_tint", 0).takeUnless { it == 0 },
            sizeDp = prefs.getFloat("crosshair_size", 54f),
            alpha = prefs.getFloat("crosshair_alpha", 1f),
            rotation = prefs.getFloat("crosshair_rotation", 0f),
            offsetXDp = prefs.getFloat("crosshair_x", 0f),
            offsetYDp = prefs.getFloat("crosshair_y", 0f)
        )
        return AppearanceConfig(
            backgroundPath = prefs.getString("background_path", "").orEmpty(),
            backgroundAlpha = prefs.getFloat("background_alpha", 0.28f),
            backgroundBlur = prefs.getFloat("background_blur", 0f),
            fluidAnimationEnabled = prefs.getBoolean("fluid_animation", true),
            crosshair = crosshair
        )
    }
}
