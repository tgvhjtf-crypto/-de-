package com.yunduo.stretchbox.render

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class StretchRenderer(
 private val bufW: Int,
 private val bufH: Int,
 private val onSurfaceReady: (Surface) -> Unit
) : GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {

 @Volatile private var surfaceTexture: SurfaceTexture? = null
 private var surface: Surface? = null
 @Volatile private var view: GLSurfaceView? = null
 private var texId = 0
 private val frameThread = android.os.HandlerThread("game-frames", android.os.Process.THREAD_PRIORITY_DISPLAY).apply { start() }
 private val frameHandler = android.os.Handler(frameThread.looper)
 private val pendingFrame = java.util.concurrent.atomic.AtomicBoolean()
 private var hasImage = false

 private inner class Pipeline(val id: Int) {
  var applied: ColorState? = null
  val matrix = GLES20.glGetUniformLocation(id, "uTexMatrix")
  val grade = GLES20.glGetUniformLocation(id, "uGrade")
  val detail = GLES20.glGetUniformLocation(id, "uDetail")
  val uploadedMatrix = FloatArray(16)

  init {
   GLES20.glUseProgram(id)
   GLES20.glUniform1i(GLES20.glGetUniformLocation(id, "sTex"), 0)
   val texel = GLES20.glGetUniformLocation(id, "uTexel")
   if (texel >= 0) GLES20.glUniform2f(texel, 1f / bufW, 1f / bufH)
  }
 }

 private lateinit var light: Pipeline
 private lateinit var full: Pipeline
 private lateinit var passthrough: Pipeline

 /**
 * 画面参数快照（不可变）：明度/对比/饱和/色温/Vibrance/暗部/锐化 七项一次替换。
 * 以前七个 @Volatile 字段各自更新，渲染线程可能读到「新明度+旧饱和度」的半新半旧组合，
 * 表现就是画面闪一下、滤镜跳变；现在一帧只读一个完整快照，参数永远自洽。
 */
private class ColorState(
 val b: Float, val c: Float, val s: Float, val w: Float,
 val v: Float, val sh: Float, val sharp: Float,
) {
 val neutral = b == 0f && c == 0f && s == 0f && w == 0f && v == 0f && sh == 0f && sharp <= 0.01f
 val gain = (1f + c) * (1f + s)
 val gray = -(1f + c) * s
 val offset = b * (1f + c) - 0.5f * c
 val warm = w * 0.12f
 fun same(o: ColorState): Boolean =
  b == o.b && c == o.c && s == o.s && w == o.w && v == o.v && sh == o.sh && sharp == o.sharp
}

@Volatile private var colors = ColorState(0f, 0f, 0f, 0f, 0f, 0f, 0f)
 private var lastTimestamp = Long.MIN_VALUE
 // UI 线程一次发布完整方向。GL 线程只在方向或上下文改变后更新顶点。
 private data class Geometry(val rotation: Int, val flipH: Boolean, val flipV: Boolean)
 @Volatile private var geometry = Geometry(0, false, false)
 private var appliedGeometry: Geometry? = null
 private var activePipeline: Pipeline? = null

 private val texMatrix = FloatArray(16)
 private val quadData = FloatArray(8)
 private val quad: FloatBuffer = newFloatBuffer(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
 private val texCoords: FloatBuffer = newFloatBuffer(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)

 private fun newFloatBuffer(vararg v: Float): FloatBuffer =
ByteBuffer.allocateDirect(v.size * 4).order(ByteOrder.nativeOrder())
 .asFloatBuffer().apply { put(v); position(0) }

 fun setView(v: GLSurfaceView) { view = v }

 /** 一次给全七个值：只产生一次快照替换，比逐项 set 更不容易出现半新半旧 */
 fun setAll(b: Float, c: Float, s: Float, w: Float, v: Float, sh: Float, sharp: Float) {
  val n = ColorState(b, c, s, w, v, sh, sharp)
  if (!n.same(colors)) colors = n
 }

 fun setRotation(r: Int): Boolean {
  val before = geometry
  val nr = r and 3
  if (before.rotation == nr) return false
  geometry = before.copy(rotation = nr)
  return true
 }

 fun setFlip(h: Boolean, v: Boolean) {
  val before = geometry
  if (before.flipH != h || before.flipV != v) geometry = before.copy(flipH = h, flipV = v)
 }

 override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
surfaceTexture?.setOnFrameAvailableListener(null)
surfaceTexture?.release()
lastTimestamp = Long.MIN_VALUE
pendingFrame.set(false)
hasImage = false
surface?.release()
surfaceTexture = null
surface = null

// 常用滤镜固定只采样一次，避免移动 GPU 在关闭锐化时仍预取四邻域。
full = Pipeline(buildProgram(VERT, "#define SHARPEN\n" + FRAG))
light = runCatching { Pipeline(buildProgram(VERT, FRAG)) }.getOrElse {
 Log.w(TAG, "单采样程序不可用，使用完整滤镜", it)
 full
}
// 无滤镜或只需旋转时直接采样。旧设备编译失败仍使用原先的单采样程序。
passthrough = runCatching { Pipeline(buildProgram(VERT, "#define COPY_ONLY\n" + FRAG)) }
 .getOrElse { light }
// 该 GLSurfaceView 独占 EGL 上下文。各滤镜程序在链接前绑定相同的两个顶点槽位。
activePipeline = null
appliedGeometry = null
GLES20.glEnableVertexAttribArray(POS)
GLES20.glEnableVertexAttribArray(UV)
GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
GLES20.glDisable(GLES20.GL_BLEND)
GLES20.glDisable(GLES20.GL_DITHER)
GLES20.glClearColor(0f, 0f, 0f, 1f)
val ids = IntArray(1)
GLES20.glGenTextures(1, ids, 0)
texId = ids[0]
GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

val st = SurfaceTexture(texId)
st.setDefaultBufferSize(bufW, bufH)
surfaceTexture = st
st.setOnFrameAvailableListener(this, frameHandler)
val s = Surface(st)
surface = s
onSurfaceReady(s)
 }

 override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
GLES20.glViewport(0, 0, width, height)
 }

 override fun onDrawFrame(gl: GL10?) {
val st = surfaceTexture ?: return
var timestamp = 0L
if (pendingFrame.getAndSet(false)) {
 try {
  st.updateTexImage()
  st.getTransformMatrix(texMatrix)
  timestamp = st.timestamp
  hasImage = true
 } catch (e: RuntimeException) {
  Log.w(TAG, "更新纹理失败，保留上一帧", e)
 }
}
// GLSurfaceView 即便提前 return 也可能交换缓冲，禁止提交未绘制的缓冲。
if (!hasImage) {
 GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
 return
}
GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)

val layout = geometry
if (appliedGeometry !== layout) {
 val x0 = if (layout.flipH) 1f else -1f
 val y0 = if (layout.flipV) 1f else -1f
 quadData[0] = x0;  quadData[1] = y0
 quadData[2] = -x0; quadData[3] = y0
 quadData[4] = x0;  quadData[5] = -y0
 quadData[6] = -x0; quadData[7] = -y0
 quad.position(0); quad.put(quadData); quad.position(0)
 texCoords.position(0); texCoords.put(TEX[layout.rotation]); texCoords.position(0)
 GLES20.glVertexAttribPointer(POS, 2, GLES20.GL_FLOAT, false, 0, quad)
 GLES20.glVertexAttribPointer(UV, 2, GLES20.GL_FLOAT, false, 0, texCoords)
 appliedGeometry = layout
}

val cs = colors
val pipe = when {
 cs.neutral -> passthrough
 cs.sharp > 0.01f -> full
 else -> light
}
if (activePipeline !== pipe) {
 GLES20.glUseProgram(pipe.id)
 activePipeline = pipe
}
// 每次获取新帧都读纹理矩阵，裁切、旋转、切换滤镜时按程序各自的缓存判断。
if (pipe.applied == null || !pipe.uploadedMatrix.contentEquals(texMatrix)) {
 GLES20.glUniformMatrix4fv(pipe.matrix, 1, false, texMatrix, 0)
 texMatrix.copyInto(pipe.uploadedMatrix)
}
if (pipe.applied !== cs) {
 if (pipe.grade >= 0) GLES20.glUniform4f(pipe.grade, cs.gain, cs.gray, cs.offset, cs.warm)
 if (pipe.detail >= 0) GLES20.glUniform3f(pipe.detail, cs.v, cs.sh, cs.sharp)
 pipe.applied = cs
}
GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
// 多个通知可能合并成一帧，调色重绘也可能再次使用同一帧。
if (timestamp != lastTimestamp && timestamp != 0L) {
 lastTimestamp = timestamp
 recordFrame()
}
 }

 @Volatile private var meanFrameMs = 0f
 @Volatile private var fpsValue = 0
 @Volatile private var low1FpsValue = 0
 @Volatile private var lastFrameAt = 0L
 @Volatile private var firstFrameLogged = false
 // 记录新纹理之间的最长间隔，不把它称为传感器延迟。
 private val maxGap = java.util.concurrent.atomic.AtomicInteger()
 fun takeLongestFrameGapMs() = maxGap.getAndSet(0)

 private var fpsCount = 0
 private var fpsT0 = 0L
 private var prevFrameNs = 0L
 private val frameIntervalsMs = FloatArray(120)
 private val sortedIntervals = FloatArray(frameIntervalsMs.size)
 private var intervalIdx = 0
 private var intervalFilled = 0

 fun frameTimeMs(): Float = if (currentFps() > 0) meanFrameMs else 0f

 fun currentFps(): Int =
if (SystemClock.elapsedRealtime() - lastFrameAt > 1500) 0 else fpsValue

 fun low1Fps(): Int =
if (SystemClock.elapsedRealtime() - lastFrameAt > 1500) 0 else low1FpsValue

 override fun onFrameAvailable(st: SurfaceTexture) {
  if (st === surfaceTexture && !pendingFrame.getAndSet(true)) view?.requestRender()
 }

 fun release() {
  view = null
  surfaceTexture?.setOnFrameAvailableListener(null)
  frameThread.quitSafely()
  surface?.release()
  surfaceTexture?.release()
  surfaceTexture = null
  surface = null
 }

 private fun recordFrame() {
val nowNs = SystemClock.elapsedRealtimeNanos()
val now = nowNs / 1_000_000L
if (prevFrameNs == 0L || nowNs - prevFrameNs > 1_500_000_000L) {
 fpsCount = 0
 fpsT0 = now
 fpsValue = 0
 low1FpsValue = 0
 intervalFilled = 0
 intervalIdx = 0
} else {
 fpsCount++
 val dtMs = ((nowNs - prevFrameNs) / 1_000_000f).coerceIn(1f, 500f)
 val gap = Math.round((nowNs - prevFrameNs) / 1_000_000f)
 if (gap > maxGap.get()) maxGap.set(gap)
 frameIntervalsMs[intervalIdx] = dtMs
 intervalIdx = (intervalIdx + 1) % frameIntervalsMs.size
 if (intervalFilled < frameIntervalsMs.size) intervalFilled++
}
prevFrameNs = nowNs
lastFrameAt = now

if (!firstFrameLogged) {
 firstFrameLogged = true
 com.yunduo.stretchbox.util.AppLog.i("Render", "收到游戏第一帧")
}
if (now - fpsT0 >= 1000) {
 meanFrameMs = (now - fpsT0).toFloat() / fpsCount.coerceAtLeast(1)
 fpsValue = Math.round(fpsCount * 1000f / (now - fpsT0))
 if (intervalFilled > 5) {
  frameIntervalsMs.copyInto(sortedIntervals, endIndex = intervalFilled)
  sortedIntervals.sort(0, intervalFilled)
  val worstIdx = (intervalFilled * 0.99f).toInt().coerceIn(0, intervalFilled - 1)
  low1FpsValue = Math.round(1000f / sortedIntervals[worstIdx])
 } else {
  low1FpsValue = fpsValue
 }
 fpsCount = 0
 fpsT0 = now
}
 }

 private fun buildProgram(vs: String, fs: String): Int {
fun compile(type: Int, src: String): Int {
 val id = GLES20.glCreateShader(type)
 GLES20.glShaderSource(id, src)
 GLES20.glCompileShader(id)
 val ok = IntArray(1)
 GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, ok, 0)
 if (ok[0] == 0) {
  val message = GLES20.glGetShaderInfoLog(id)
  GLES20.glDeleteShader(id)
  error("着色器编译失败: $message")
 }
 return id
}
val v = compile(GLES20.GL_VERTEX_SHADER, vs)
val f = compile(GLES20.GL_FRAGMENT_SHADER, fs)
val p = GLES20.glCreateProgram()
GLES20.glAttachShader(p, v)
GLES20.glAttachShader(p, f)
GLES20.glBindAttribLocation(p, POS, "aPos")
GLES20.glBindAttribLocation(p, UV, "aUV")
GLES20.glLinkProgram(p)
GLES20.glDeleteShader(v)
GLES20.glDeleteShader(f)
val ok = IntArray(1)
GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
if (ok[0] == 0) {
 val message = GLES20.glGetProgramInfoLog(p)
 GLES20.glDeleteProgram(p)
 error("着色器链接失败: $message")
}
return p
 }

 companion object {
private const val TAG = "StretchRenderer"
private const val POS = 0
private const val UV = 1

private val TEX = arrayOf(
 floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f),
 floatArrayOf(0f, 1f, 0f, 0f, 1f, 1f, 1f, 0f),
 floatArrayOf(1f, 1f, 0f, 1f, 1f, 0f, 0f, 0f),
 floatArrayOf(1f, 0f, 1f, 1f, 0f, 0f, 0f, 1f)
)

private const val VERT = """
attribute vec4 aPos;
attribute vec2 aUV;
uniform mat4 uTexMatrix;
#ifdef GL_FRAGMENT_PRECISION_HIGH
varying highp vec2 vUV;
#else
varying mediump vec2 vUV;
#endif
void main() { gl_Position = aPos; vUV = (uTexMatrix * vec4(aUV, 0.0, 1.0)).xy; }
"""

private const val FRAG = """
#extension GL_OES_EGL_image_external : require
precision mediump float;
uniform samplerExternalOES sTex;
uniform vec4 uGrade;
uniform vec3 uDetail;
#ifdef SHARPEN
uniform vec2 uTexel;
#endif
#ifdef GL_FRAGMENT_PRECISION_HIGH
varying highp vec2 vUV;
#else
varying mediump vec2 vUV;
#endif
void main() {
#ifdef COPY_ONLY
    gl_FragColor = vec4(texture2D(sTex, vUV).rgb, 1.0);
#else
    vec3 rgb = texture2D(sTex, vUV).rgb;
#ifdef SHARPEN
    if (uDetail.z > 0.01) {
        vec3 n = texture2D(sTex, vUV + vec2(uTexel.x, 0.0)).rgb
               + texture2D(sTex, vUV - vec2(uTexel.x, 0.0)).rgb
               + texture2D(sTex, vUV + vec2(0.0, uTexel.y)).rgb
               + texture2D(sTex, vUV - vec2(0.0, uTexel.y)).rgb;
        vec3 detail = rgb * 4.0 - n;
        // 自适应：平坦区域不放大噪点，高对比边缘不加白边（限幅 0.12）
        vec3 mag = abs(detail);
        float amt = uDetail.z * 0.55 * smoothstep(0.02, 0.10, max(mag.r, max(mag.g, mag.b)));
        rgb = rgb + clamp(detail * amt, -0.12, 0.12);
    }
#endif
    float gray = dot(rgb, vec3(0.299, 0.587, 0.114));
    rgb = rgb * uGrade.x + (gray * uGrade.y + uGrade.z);
    rgb.rb += vec2(uGrade.w, -uGrade.w);
    if (uDetail.y > 0.001) {
        float luma2 = dot(rgb, vec3(0.299, 0.587, 0.114));
        float w = 1.0 - smoothstep(0.0, 0.55, luma2);   // 只作用于暗部
        rgb = rgb + rgb * uDetail.y * w * 1.4 + uDetail.y * w * 0.06;
    }
    if (abs(uDetail.x) > 0.001) {
        float maxC = max(rgb.r, max(rgb.g, rgb.b));
        float minC = min(rgb.r, min(rgb.g, rgb.b));
        float sat = maxC - minC;
        float luma = dot(rgb, vec3(0.299, 0.587, 0.114));
        rgb = mix(vec3(luma), rgb, 1.0 + uDetail.x * (1.0 - sat * 0.9));
    }
    gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), 1.0);
#endif
}
"""
 }
}
