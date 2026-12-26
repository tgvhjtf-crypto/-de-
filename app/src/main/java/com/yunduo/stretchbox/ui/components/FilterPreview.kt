package com.yunduo.stretchbox.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yunduo.stretchbox.data.Settings
import com.yunduo.stretchbox.i18n.LocalizedText as Text
import com.yunduo.stretchbox.render.ColorGrade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** 在固定的小图上预览全部调色项。取消旧计算，游戏渲染路径不回读像素。 */
@Composable
internal fun FilterPreviewCard(settings: Settings, modifier: Modifier = Modifier,
                               picture: Bitmap? = null, cube: com.yunduo.stretchbox.render.CubeLut? = null) {
    val scene = remember(picture) { picture ?: buildScene() }
    val original = remember(scene) { scene.asImageBitmap() }
    val pixels = remember(scene) {
        IntArray(scene.width * scene.height).also {
            scene.getPixels(it, 0, scene.width, 0, 0, scene.width, scene.height)
        }
    }
    val grade = if (settings.colorAdjust) ColorGrade(
        settings.adjust[0], settings.adjust[1], settings.adjust[2], settings.adjust[3],
        settings.vibrance, settings.shadows, settings.sharpness, settings.highlights
    ) else ColorGrade(sharp = settings.sharpness)
    val table = cube.takeIf { settings.colorAdjust }
    val unchanged = grade.neutral && table == null
    var preview by remember(scene) { mutableStateOf(original) }
    var compare by remember { mutableStateOf(false) }
    LaunchedEffect(grade, table, scene) {
        preview = if (unchanged) original else withContext(Dispatchers.Default) {
            val result = IntArray(pixels.size)
            for (i in pixels.indices) {
                if (i % 4096 == 0) ensureActive()
                val value = grade.previewPixel(pixels, scene.width, i)
                result[i] = table?.map(value) ?: value
            }
            Bitmap.createBitmap(result, scene.width, scene.height, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }
    Box(modifier.aspectRatio((scene.width.toFloat()/scene.height).coerceIn(.7f, 3f)).clip(CardShape)
        .pointerInput(Unit) {
            detectTapGestures(onPress = {
                compare = true
                try { tryAwaitRelease() } finally { compare = false }
            })
        }) {
        Image(if (compare || unchanged) original else preview,
            com.yunduo.stretchbox.i18n.AppLanguage.text("滤镜预览"), Modifier.fillMaxSize())
        Text(if (compare || unchanged) "原色" else "按住看原图",
            Modifier.align(Alignment.BottomStart).padding(12.dp)
                .background(Color.Black.copy(alpha = .58f), androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            color = Color.White, fontSize = 12.sp)
    }
}

/** 日落湖面。用天空渐变、雪峰、雾中树林和逆光小屋比较亮暗层次及边缘。 */
private fun buildScene(): Bitmap {
    val image = Bitmap.createBitmap(512, 288, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun band(y: Float, bottom: Float, vararg colors: Int) {
        paint.shader = LinearGradient(0f, y, 0f, bottom, colors, null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, y, 512f, bottom, paint)
        paint.shader = null
    }
    fun shape(ink: Int, vararg points: Float) {
        val path = Path()
        path.moveTo(points[0], points[1])
        for (i in 2 until points.size step 2) path.lineTo(points[i], points[i + 1])
        path.close()
        paint.color = ink
        canvas.drawPath(path, paint)
    }
    fun box(ink: Int, x: Float, y: Float, w: Float, h: Float) {
        paint.color = ink
        canvas.drawRect(x, y, x + w, y + h, paint)
    }
    band(0f, 172f, 0xff28577c.toInt(), 0xff86b8c9.toInt(), 0xffffca94.toInt(), 0xffffe2a9.toInt())
    paint.shader = android.graphics.RadialGradient(359f, 101f, 100f, 0xffffedba.toInt(), 0x00ffbc80, Shader.TileMode.CLAMP)
    canvas.drawCircle(359f, 101f, 100f, paint)
    paint.shader = null
    paint.color = 0xfffffce6.toInt()
    canvas.drawCircle(359f, 101f, 22f, paint)
    val random = kotlin.random.Random(56)
    repeat(16) {
        box(0x44fff6db, random.nextInt(500).toFloat(), random.nextInt(38, 118).toFloat(),
            random.nextInt(10, 80).toFloat(), random.nextFloat() * 2)
    }
    for ((x, y) in listOf(67f to 87f, 219f to 71f, 150f to 39f, 469f to 83f)) {
        val base = 179f
        shape(0xff476385.toInt(), x-165, base, x-18, y+14, x, y, x+30, y+35, x+140, base)
        shape(0xff997e87.toInt(), x, y, x+30, y+35, x+140, base, x+37, base, x+8, y+40)
        shape(0xffc4dce3.toInt(), x-50, y+41, x, y, x+30, y+35, x+6, y+19,
            x-12, y+40, x-13, y+25, x-23, y+32, x-22, y+24)
        shape(0xffffe2c3.toInt(), x, y, x+30, y+35, x+8, y+23, x+9, y+43)
    }
    shape(0xff456074.toInt(), 0f, 95f, 124f, 130f, 199f, 121f, 306f, 165f, 512f, 112f, 512f, 190f, 0f, 190f)
    band(169f, 288f, 0xfff6ca97.toInt(), 0xff78a6b3.toInt(), 0xff18465d.toInt())
    repeat(200) {
        val y = random.nextInt(170, 287)
        val sun = it % 3 == 0
        val x = if (sun) 359 + random.nextInt(-27, 27) else random.nextInt(495)
        box(if (sun) 0x92ffdd97.toInt() else 0x5063bcd9, x.toFloat(), y.toFloat(), random.nextInt(3, 26).toFloat(), 1f)
    }
    fun pine(x: Float, y: Float, h: Float, ink: Int) {
        box(ink, x - h/55, y-h, h/28, h)
        for (j in 0..3) {
            val r = h * (.08f + .026f * j)
            val tip = y - h + h * j * .16f
            shape(ink, x, tip, x-r, tip+h*.4f, x, tip+h*.36f, x+r, tip+h*.4f)
        }
    }
    for (i in 0..76) {
        val x = i * 7f
        if (x !in 252f..391f) pine(x, 172f, 5f + random.nextFloat()*19f, 0xff294654.toInt())
    }
    shape(0xff17333b.toInt(), 0f, 177f, 142f, 184f, 239f, 209f, 117f, 225f, 0f, 250f)
    box(0xff873e2e.toInt(), 102f, 166f, 72f, 31f)
    box(0xff331e24.toInt(), 145f, 166f, 30f, 33f)
    shape(0xffca5533.toInt(), 93f, 168f, 117f, 144f, 159f, 144f, 140f, 168f)
    shape(0xff241f2b.toInt(), 139f, 168f, 159f, 144f, 180f, 168f)
    for (i in 0..2) box(0xffffb74f.toInt(), 106f + 12*i, 172f, 7f, 11f)
    box(0xffffde84.toInt(), 155f, 170f, 6f, 9f)
    for (i in 0..8) pine(i*10f, 211f, random.nextInt(53, 136).toFloat(), 0xff11252e.toInt())
    shape(0xff0d1a22.toInt(), 252f, 288f, 512f, 217f, 512f, 288f)
    for (i in 0..5) pine(430f + i*17f, 270f, random.nextInt(60, 169).toFloat(), 0xff0c1c23.toInt())
    return image
}
