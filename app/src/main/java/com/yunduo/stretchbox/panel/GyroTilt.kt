package com.yunduo.stretchbox.panel

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 陀螺仪倾斜：让控制面板「看起来固定在空间里」，手机一歪，面板就反向转一点，
 * 像悬浮在屏幕前方的一块玻璃，视线始终大致正对它。
 *
 * 用旋转向量（陀螺仪+加速度融合）而不是纯陀螺仪积分，避免漂移；
 * 记录参考姿态、相对它取小角度，避免欧拉角在竖屏时的万向锁问题。
 */
class GyroTilt(
    context: Context,
    private val displayRotation: () -> Int,
) : SensorEventListener {

    var rotX by mutableFloatStateOf(0f)
        private set
    var rotY by mutableFloatStateOf(0f)
        private set

    @Volatile var strength = 0.6f
    @Volatile var invertX = false
    @Volatile var invertY = false
    @Volatile var autoCenter = true

    private val sm = context.applicationContext.getSystemService(SensorManager::class.java)
    private var registered = false

    private val rm = FloatArray(9)
    private val cur = FloatArray(9)
    private val ref = FloatArray(9)
    private val rel = FloatArray(9)
    private val tmp = FloatArray(9)
    private val small = FloatArray(9)
    private var hasRef = false

    private var sx = 0f
    private var sy = 0f

    val available: Boolean
        get() = sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null ||
            sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null

    fun start() {
        if (registered) return
        val s = sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: return
        hasRef = false
        registered = sm.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        if (!registered) return
        sm?.unregisterListener(this)
        registered = false
        sx = 0f; sy = 0f; rotX = 0f; rotY = 0f
    }

    fun calibrate() { hasRef = false }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onSensorChanged(e: SensorEvent) {
        val v = if (e.values.size > 4) e.values.copyOf(4) else e.values
        SensorManager.getRotationMatrixFromVector(rm, v)

        val (ax, ay) = when (displayRotation()) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        SensorManager.remapCoordinateSystem(rm, ax, ay, cur)

        if (!hasRef) {
            System.arraycopy(cur, 0, ref, 0, 9)
            hasRef = true
        }

        for (i in 0..2) for (j in 0..2) {
            var sum = 0f
            for (k in 0..2) sum += ref[k * 3 + i] * cur[k * 3 + j]
            rel[i * 3 + j] = sum
        }
        val wx = (rel[7] - rel[5]) / 2f
        val wy = (rel[2] - rel[6]) / 2f
        val wz = (rel[3] - rel[1]) / 2f

        if (autoCenter) rotateRef(wx * RECENTER, wy * RECENTER, wz * RECENTER)

        val k = 0.4f + 1.2f * strength.coerceIn(0f, 1f)
        var tx = Math.toDegrees(wx.toDouble()).toFloat() * k
        var ty = Math.toDegrees(wy.toDouble()).toFloat() * k
        if (invertX) tx = -tx
        if (invertY) ty = -ty
        tx = tx.coerceIn(-MAX_DEG, MAX_DEG)
        ty = ty.coerceIn(-MAX_DEG, MAX_DEG)

        sx += (tx - sx) * SMOOTH
        sy += (ty - sy) * SMOOTH
        rotX = sx
        rotY = sy
    }

    private fun rotateRef(wx: Float, wy: Float, wz: Float) {
        val th = sqrt(wx * wx + wy * wy + wz * wz)
        if (th < 1e-6f) return
        val x = wx / th; val y = wy / th; val z = wz / th
        val c = cos(th); val s = sin(th); val t = 1f - c
        val r = small
        r[0] = t * x * x + c; r[1] = t * x * y - s * z; r[2] = t * x * z + s * y
        r[3] = t * x * y + s * z; r[4] = t * y * y + c; r[5] = t * y * z - s * x
        r[6] = t * x * z - s * y; r[7] = t * y * z + s * x; r[8] = t * z * z + c
        val out = tmp
        for (i in 0..2) for (j in 0..2) {
            var sum = 0f
            for (k in 0..2) sum += ref[i * 3 + k] * r[k * 3 + j]
            out[i * 3 + j] = sum
        }
        System.arraycopy(out, 0, ref, 0, 9)
    }

    private companion object {
        const val RECENTER = 0.004f
        const val SMOOTH = 0.18f
        const val MAX_DEG = 18f
    }
}
