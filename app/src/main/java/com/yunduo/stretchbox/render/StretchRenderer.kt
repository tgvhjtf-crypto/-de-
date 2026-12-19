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
 private var program = 0
 private var texId = 0

 private var uTexMatrix = 0
 private var uBrightness = 0
 private var uContrast = 0
 private var uSaturation = 0
 private var uWarmth = 0
 private var uVibrance = 0
 private var uShadows = 0
 private var uSharp = 0
 private var uTexel = 0
 private var aPos = 0
 private var aUV = 0

 /**
 * 画面参数快照（不可变）：明度/对比/饱和/色温/Vibrance/暗部/锐化 七项一次替换。
 * 以前七个 @Volatile 字段各自更新，渲染线程可能读到「新明度+旧饱和度」的半新半旧组合，
 * 表现就是画面闪一下、滤镜跳变；现在一帧只读一个完整快照，参数永远自洽。
 */
private class ColorState(
 val b: Float, val c: Float, val s: Float, val w: Float,
 val v: Float, val sh: Float, val sharp: Float,
) {
 fun same(o: ColorState): Boolean =
  b == o.b && c == o.c && s == o.s && w == o.w && v == o.v && sh == o.sh && sharp == o.sharp
}

@Volatile private var colors = ColorState(0f, 0f, 0f, 0f, 0f, 0f, 0f)
private var uploadedColors: ColorState? = null
 private var lastTimestamp = Long.MIN_VALUE
 @Volatile private var rotation = 0
 @Volatile private var flipV = false
 @Volatile private var flipH = false
 @Volatile private var geometryDirty = true

 private val texMatrix = FloatArray(16)
 private val quadData = FloatArray(8)
 private val quad: FloatBuffer = newFloatBuffer(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
 private val texCoords: FloatBuffer = newFloatBuffer(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)

 private fun newFloatBuffer(vararg v: Float): FloatBuffer =
ByteBuffer.allocateDirect(v.size * 4).order(ByteOrder.nativeOrder())
 .asFloatBuffer().apply { put(v); position(0) }

 fun setView(v: GLSurfaceView) { view = v }

 fun setColors(b: Float, c: Float, s: Float, w: Float) {
updateColors(b = b, c = c, s = s, w = w)
 }

 /** 一次给全七个值：只产生一次快照替换，比逐项 set 更不容易出现半新半旧 */
 fun setAll(b: Float, c: Float, s: Float, w: Float, v: Float, sh: Float, sharp: Float) {
  val n = ColorState(b, c, s, w, v, sh, sharp)
  if (!n.same(colors)) colors = n
 }

 fun setVibrance(v: Float) = updateColors(v = v)
 fun setShadows(v: Float) = updateColors(sh = v)
 fun setSharpness(v: Float) = updateColors(sharp = v)

 /** 换一个完整快照：只有某个字段真变了才换对象，避免无谓的引用替换 */
 private fun updateColors(
  b: Float = colors.b,
  c: Float = colors.c,
  s: Float = colors.s,
  w: Float = colors.w,
  v: Float = colors.v,
  sh: Float = colors.sh,
  sharp: Float = colors.sharp,
 ) {
  val n = ColorState(b, c, s, w, v, sh, sharp)
  if (!n.same(colors)) colors = n
 }

 fun setRotation(r: Int) {
val nr = r and 3
if (rotation != nr) {
 rotation = nr
 geometryDirty = true
}
 }

 fun setFlip(h: Boolean, v: Boolean) {
if (flipH != h || flipV != v) {
 flipH = h
 flipV = v
 geometryDirty = true
}
 }

 override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
surfaceTexture?.setOnFrameAvailableListener(null)
surfaceTexture?.release()
lastTimestamp = Long.MIN_VALUE
uploadedColors = null
surface?.release()
surfaceTexture = null
surface = null

program = buildProgram(VERT, FRAG)
uTexMatrix = GLES20.glGetUniformLocation(program, "uTexMatrix")
uBrightness = GLES20.glGetUniformLocation(program, "uBrightness")
uContrast = GLES20.glGetUniformLocation(program, "uContrast")
uSaturation = GLES20.glGetUniformLocation(program, "uSaturation")
uWarmth = GLES20.glGetUniformLocation(program, "uWarmth")
uVibrance = GLES20.glGetUniformLocation(program, "uVibrance")
uShadows = GLES20.glGetUniformLocation(program, "uShadows")
uSharp = GLES20.glGetUniformLocation(program, "uSharp")
uTexel = GLES20.glGetUniformLocation(program, "uTexel")
aPos = GLES20.glGetAttribLocation(program, "aPos")
aUV = GLES20.glGetAttribLocation(program, "aUV")

GLES20.glUseProgram(program)
GLES20.glUniform2f(uTexel, 1f / bufW, 1f / bufH)
val ids = IntArray(1)
GLES20.glGenTextures(1, ids, 0)
texId = ids[0]
GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

geometryDirty = true
val st = SurfaceTexture(texId)
st.setDefaultBufferSize(bufW, bufH)
st.setOnFrameAvailableListener(this)
surfaceTexture = st
val s = Surface(st)
surface = s
onSurfaceReady(s)
 }

 override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
GLES20.glViewport(0, 0, width, height)
 }

 override fun onDrawFrame(gl: GL10?) {
val st = surfaceTexture ?: return
try { st.updateTexImage() } catch (_: Throwable) { return }
st.getTransformMatrix(texMatrix)

if (geometryDirty) {
 geometryDirty = false
 val x0 = if (flipH) 1f else -1f
 val y0 = if (flipV) 1f else -1f
 quadData[0] = x0;  quadData[1] = y0
 quadData[2] = -x0; quadData[3] = y0
 quadData[4] = x0;  quadData[5] = -y0
 quadData[6] = -x0; quadData[7] = -y0
 quad.position(0); quad.put(quadData); quad.position(0)
 texCoords.position(0); texCoords.put(TEX[rotation and 3]); texCoords.position(0)
}

GLES20.glUseProgram(program)
GLES20.glUniformMatrix4fv(uTexMatrix, 1, false, texMatrix, 0)
val cs = colors
if (uploadedColors !== cs) {
 GLES20.glUniform1f(uBrightness, cs.b)
 GLES20.glUniform1f(uContrast, cs.c)
 GLES20.glUniform1f(uSaturation, cs.s)
 GLES20.glUniform1f(uWarmth, cs.w)
 GLES20.glUniform1f(uVibrance, cs.v)
 GLES20.glUniform1f(uShadows, cs.sh)
 GLES20.glUniform1f(uSharp, cs.sharp)
 uploadedColors = cs
}
GLES20.glEnableVertexAttribArray(aPos)
GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, quad)
GLES20.glEnableVertexAttribArray(aUV)
GLES20.glVertexAttribPointer(aUV, 2, GLES20.GL_FLOAT, false, 0, texCoords)
GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
// 多个通知可能合并成一帧，调色重绘也可能再次使用同一帧。
val timestamp = st.timestamp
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
 private var fpsCount = 0
 private var fpsT0 = 0L
 private var prevFrameNs = 0L
 private val frameIntervalsMs = FloatArray(120)
 private var intervalIdx = 0
 private var intervalFilled = 0

 fun frameTimeMs(): Float = if (currentFps() > 0) meanFrameMs else 0f

 fun currentFps(): Int =
if (SystemClock.elapsedRealtime() - lastFrameAt > 1500) 0 else fpsValue

 fun low1Fps(): Int =
if (SystemClock.elapsedRealtime() - lastFrameAt > 1500) 0 else low1FpsValue

 /** 当前着色器里实际生效的画面参数（明度/对比/饱和/色温/vibrance/暗部/锐化），用于自检是否被清零 */
 fun stateColors(): FloatArray {
  val cs = colors
  return floatArrayOf(cs.b, cs.c, cs.s, cs.w, cs.v, cs.sh, cs.sharp)
 }

 override fun onFrameAvailable(st: SurfaceTexture) {
  if (st === surfaceTexture) view?.requestRender()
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
  val copy = frameIntervalsMs.copyOf(intervalFilled)
  copy.sort()
  val worstIdx = (copy.size * 0.99f).toInt().coerceIn(0, copy.size - 1)
  low1FpsValue = Math.round(1000f / copy[worstIdx])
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
 if (ok[0] == 0) Log.e(TAG, "着色器编译失败: " + GLES20.glGetShaderInfoLog(id))
 return id
}
val v = compile(GLES20.GL_VERTEX_SHADER, vs)
val f = compile(GLES20.GL_FRAGMENT_SHADER, fs)
val p = GLES20.glCreateProgram()
GLES20.glAttachShader(p, v)
GLES20.glAttachShader(p, f)
GLES20.glLinkProgram(p)
return p
 }

 companion object {
private const val TAG = "StretchRenderer"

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
varying vec2 vUV;
void main() { gl_Position = aPos; vUV = (uTexMatrix * vec4(aUV, 0.0, 1.0)).xy; }
"""

private const val FRAG = """
#extension GL_OES_EGL_image_external : require
precision mediump float;
uniform samplerExternalOES sTex;
uniform float uBrightness;
uniform float uContrast;
uniform float uSaturation;
uniform float uWarmth;
uniform float uVibrance;
uniform float uShadows;
uniform float uSharp;
uniform vec2 uTexel;
varying vec2 vUV;
void main() {
    vec3 rgb = texture2D(sTex, vUV).rgb;
    if (uSharp > 0.01) {
        vec3 n = texture2D(sTex, vUV + vec2(uTexel.x, 0.0)).rgb
               + texture2D(sTex, vUV - vec2(uTexel.x, 0.0)).rgb
               + texture2D(sTex, vUV + vec2(0.0, uTexel.y)).rgb
               + texture2D(sTex, vUV - vec2(0.0, uTexel.y)).rgb;
        vec3 detail = rgb * 4.0 - n;
        // 自适应：平坦区域不放大噪点，高对比边缘不加白边（限幅 0.12）
        vec3 mag = abs(detail);
        float amt = uSharp * 0.55 * smoothstep(0.02, 0.10, max(mag.r, max(mag.g, mag.b)));
        rgb = rgb + clamp(detail * amt, -0.12, 0.12);
    }
    if (abs(uBrightness) > 0.001 || abs(uContrast) > 0.001 || abs(uSaturation) > 0.001 || abs(uWarmth) > 0.001) {
        rgb = rgb + uBrightness;
        rgb = (rgb - 0.5) * (1.0 + uContrast) + 0.5;
        float g = dot(rgb, vec3(0.299, 0.587, 0.114));
        rgb = mix(vec3(g), rgb, 1.0 + uSaturation);
        rgb.r += uWarmth * 0.12;
        rgb.b -= uWarmth * 0.12;
    }
    if (uShadows > 0.001) {
        float luma2 = dot(rgb, vec3(0.299, 0.587, 0.114));
        float w = 1.0 - smoothstep(0.0, 0.55, luma2);   // 只作用于暗部
        rgb = rgb + rgb * uShadows * w * 1.4 + uShadows * w * 0.06;
    }
    if (abs(uVibrance) > 0.001) {
        float maxC = max(rgb.r, max(rgb.g, rgb.b));
        float minC = min(rgb.r, min(rgb.g, rgb.b));
        float sat = maxC - minC;
        float luma = dot(rgb, vec3(0.299, 0.587, 0.114));
        rgb = mix(vec3(luma), rgb, 1.0 + uVibrance * (1.0 - sat * 0.9));
    }
    gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), 1.0);
}
"""
 }
}
