package com.yunduo.stretchbox.ui.appearance

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.Segmenter
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.nio.ByteOrder

/**
 * ML Kit 人物前景分割。仅承诺人物/自拍类图片，不是任意物体抠图。
 * 宠物、动漫、Logo、物品需要换用通用分割模型或在线服务。
 */
class PersonForegroundCutout : AutoCloseable {
    private val segmenter: Segmenter = Segmentation.getClient(
        SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .enableRawSizeMask()
            .build()
    )

    suspend fun process(source: Bitmap): Bitmap =
        suspendCancellableCoroutine { continuation ->
            segmenter.process(InputImage.fromBitmap(source, 0))
                .addOnSuccessListener { mask ->
                    try {
                        val buffer = mask.buffer.asReadOnlyBuffer()
                            .order(ByteOrder.nativeOrder())
                            .asFloatBuffer()
                        buffer.rewind()
                        val maskWidth = mask.width
                        val maskHeight = mask.height
                        val alphaPixels = IntArray(maskWidth * maskHeight)
                        for (i in alphaPixels.indices) {
                            val alpha = (buffer.get().coerceIn(0f, 1f) * 255f).toInt()
                            alphaPixels[i] = (alpha shl 24) or 0x00FFFFFF
                        }
                        val alphaBitmap = Bitmap.createBitmap(
                            alphaPixels, maskWidth, maskHeight, Bitmap.Config.ARGB_8888
                        )
                        val output = Bitmap.createBitmap(
                            source.width, source.height, Bitmap.Config.ARGB_8888
                        )
                        val canvas = Canvas(output)
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                        canvas.drawBitmap(source, 0f, 0f, paint)
                        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                        canvas.drawBitmap(
                            alphaBitmap,
                            null,
                            RectF(0f, 0f, source.width.toFloat(), source.height.toFloat()),
                            paint
                        )
                        paint.xfermode = null
                        alphaBitmap.recycle()
                        if (continuation.isActive) continuation.resume(output)
                        else output.recycle()
                    } catch (error: Throwable) {
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
        }

    override fun close() {
        segmenter.close()
    }
}
