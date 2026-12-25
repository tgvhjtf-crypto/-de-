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
 @Volatile private var bufW: Int,
 @Volatile private var bufH: Int,
 private val onSurfaceReady: (Surface) -> Unit
) : GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {

 @Volatile private var surfaceTexture: SurfaceTexture? = null
 private var surface: Surface? = null
 @Volatile private var view: GLSurfaceView? = null
 private var texId = 0
 private val frameThread = android.os.HandlerThread("game-frames", android.os.Process.THREAD_PRIORITY_DISPLAY).apply { start() }
 private val frameHandler = android.os.Handler(frameThread.looper)
 private val pendingFrame = java.util.concurrent.atomic.AtomicBoolean()
 @Volatile private var hasImage = false

 private inner class Pipeline(val id: Int) {
  var applied: ColorGrade? = null
  val texel = GLES20.glGetUniformLocation(id, "uTexel")
  val matrix = GLES20.glGetUniformLocation(id, "uTexMatrix")
  val grade = GLES20.glGetUniformLocation(id, "uGrade")
  val detail = GLES20.glGetUniformLocation(id, "uDetail")
  val uploadedMatrix = FloatArray(16)

  init {
   GLES20.glUseProgram(id)
   GLES20.glUniform1i(GLES20.glGetUniformLocation(id, "sTex"), 0)
  }
 }

 @Volatile private var lut: CubeLut? = null
 @Volatile private var applyLut = false
 internal fun loadLut(value: CubeLut?) { lut = value; view?.requestRender() }
 internal fun enableLut(enabled: Boolean) { applyLut = enabled }
 private var uploadedLut: CubeLut? = null
 private var lutProgram: Pipeline? = null
 private var lutTexture = 0

 // GL-thread only, lazily allocated. All default shaders keep their original sample count.
 private fun lutPipeline(cube: CubeLut): Pipeline? {
  if (uploadedLut === cube) return lutProgram
  uploadedLut = cube
  activePipeline = null
  try {
   val program = lutProgram ?: Pipeline(buildProgram(VERT, "#define COLOR_LUT\n#define SHARPEN\n" + FRAG))
   GLES20.glUseProgram(program.id)
   GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
   if (lutTexture == 0) {
    val ids = IntArray(1)
    GLES20.glGenTextures(1, ids, 0)
    lutTexture = ids[0]
   }
   GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTexture)
   for (p in intArrayOf(GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER))
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, p, GLES20.GL_LINEAR)
   for (p in intArrayOf(GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T))
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, p, GLES20.GL_CLAMP_TO_EDGE)
   val data = ByteBuffer.allocateDirect(cube.rgba.size).apply { put(cube.rgba); rewind() }
   GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, cube.size, cube.size*cube.size,
    0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, data)
   GLES20.glUniform1i(GLES20.glGetUniformLocation(program.id, "uTable"), 1)
   GLES20.glUniform1f(GLES20.glGetUniformLocation(program.id, "uSide"), cube.size.toFloat())
   check(GLES20.glGetError() == GLES20.GL_NO_ERROR)
   lutProgram = program
  } catch (e: Exception) {
   lutProgram = null
   com.yunduo.stretchbox.util.AppLog.w("Render", "LUT 不可用，保留基础滤镜")
  } finally {
   GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
  }
  return lutProgram
 }

 private lateinit var light: Pipeline
 private lateinit var full: Pipeline
 private lateinit var passthrough: Pipeline

 // 视觉设置以不可变快照发布，面板拖动时不会混用两次调节的参数。
 @Volatile private var colors = ColorGrade()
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


 fun setAll(b: Float, c: Float, s: Float, w: Float, v: Float, sh: Float, sharp: Float, highlights: Float = 0f) {
  val n = ColorGrade(b, c, s, w, v, sh, sharp, highlights)
  if (n != colors) colors = n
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
lutProgram = null
uploadedLut = null
lutTexture = 0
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
val custom = if (applyLut) lut?.let { lutPipeline(it) } else null
val pipe = custom ?: when {
 cs.neutral -> passthrough
 cs.sharp > 0.01f -> full
 else -> light
}
if (activePipeline !== pipe) {
 GLES20.glUseProgram(pipe.id)
 if (pipe.texel >= 0) GLES20.glUniform2f(pipe.texel, 1f / bufW, 1f / bufH)
 activePipeline = pipe
}
// 每次获取新帧都读纹理矩阵，裁切、旋转、切换滤镜时按程序各自的缓存判断。
if (pipe.applied == null || !pipe.uploadedMatrix.contentEquals(texMatrix)) {
 GLES20.glUniformMatrix4fv(pipe.matrix, 1, false, texMatrix, 0)
 texMatrix.copyInto(pipe.uploadedMatrix)
}
if (pipe.applied !== cs) {
 if (pipe.grade >= 0) GLES20.glUniform4f(pipe.grade, cs.exposure, cs.contrast, cs.saturation, cs.warm)
 if (pipe.detail >= 0) GLES20.glUniform4f(pipe.detail, cs.vibrance, cs.shadows, cs.sharp, cs.highlights)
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
 fun hasReceivedFrame() = hasImage
 fun lastFrameTime() = lastFrameAt

 // Only called during setup after releasing a portrait virtual display that failed to rotate.
 fun landscapeBuffer(width: Int, height: Int) {
  bufW = width
  bufH = height
  setRotation(0)
  surfaceTexture?.setDefaultBufferSize(width, height)
  view?.queueEvent { activePipeline = null }
 }
 private val maxGap = java.util.concurrent.atomic.AtomicInteger()
 fun takeLongestFrameGapMs() = maxGap.getAndSet(0)

 private var fpsCount = 0
 private var fpsT0 = 0L
 internal val health = FrameHealth()
 @Volatile private var resetInterval = false
 fun resetFrameClock() { resetInterval = true }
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
  releasePausedSurface()
  frameThread.quitSafely()
 }

 /** 在 GLSurfaceView.onPause() 返回后调用；保留通知线程以便恢复。 */
 fun releasePausedSurface() {
  val previous = surfaceTexture
  surfaceTexture = null
  previous?.setOnFrameAvailableListener(null)
  surface?.release()
  previous?.release()
  surface = null
  pendingFrame.set(false)
  hasImage = false
 }

 private fun recordFrame() {
val nowNs = SystemClock.elapsedRealtimeNanos()
val now = nowNs / 1_000_000L
if (resetInterval) {
 resetInterval = false
 prevFrameNs = 0L
}
if (prevFrameNs != 0L) health.interval(nowNs - prevFrameNs)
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
uniform vec4 uDetail;
#ifdef COLOR_LUT
uniform sampler2D uTable;
uniform highp float uSide;
highp vec3 applyTable(highp vec3 value) {
    highp vec3 p = clamp(value, 0.0, 1.0) * (uSide - 1.0);
    highp float k = floor(p.b);
    highp vec2 uv = vec2((p.r + 0.5)/uSide, ((p.g + 0.5)/uSide + k)/uSide);
    highp vec2 next = vec2(uv.x, uv.y + 1.0/uSide);
    return mix(texture2D(uTable, uv).rgb, texture2D(uTable, next).rgb, fract(p.b));
}
#endif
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
        vec3 n = texture2D(sTex, vUV - vec2(0.0, uTexel.y)).rgb;
        vec3 s = texture2D(sTex, vUV + vec2(0.0, uTexel.y)).rgb;
        vec3 e = texture2D(sTex, vUV + vec2(uTexel.x, 0.0)).rgb;
        vec3 w = texture2D(sTex, vUV - vec2(uTexel.x, 0.0)).rgb;
        // 只增强亮度细节。限制到邻域范围，避免明暗交界产生白边和彩边。
        vec3 low = min(min(n, s), min(e, w));
        vec3 high = max(max(n, s), max(e, w));
        float detail = dot(rgb - 0.25 * (n+s+e+w), vec3(0.2126, 0.7152, 0.0722));
        float edge = smoothstep(0.008, 0.055, abs(detail));
        float delta = clamp(detail * uDetail.z * edge, -0.085, 0.085);
        rgb = clamp(rgb + delta, min(low, rgb), max(high, rgb));
    }
#endif
    // 与 ColorGrade 预览一致。曲线在黑白两端固定，保留暗部与强光层次。
    float y = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
    float t = y + uGrade.y * y * (1.0-y) * (2.0*y-1.0);
    t += uGrade.x * t * (1.0-t);
    float inv = 1.0-t;
    t += 1.85 * t * inv * (uDetail.y * inv * inv - uDetail.w * t * t);
    float span = max(rgb.r, max(rgb.g, rgb.b)) - min(rgb.r, min(rgb.g, rgb.b));
    float muted = 1.0 - span;
    float sat = uGrade.z * (1.0 + uDetail.x * muted * muted);
    vec3 chroma = (rgb - y) * sat + vec3(1.0, -0.1963, -1.0) * (uGrade.w * t * (1.0-t));
    float hi = max(0.001, max(chroma.r, max(chroma.g, chroma.b)));
    float lo = max(0.001, -min(chroma.r, min(chroma.g, chroma.b)));
    float room = min(1.0, min((1.0-t)/hi, t/lo));
    rgb = t + chroma * room;
#ifdef COLOR_LUT
    rgb = applyTable(rgb);
#endif
    gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), 1.0);
#endif
}
"""
 }
}
