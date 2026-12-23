package com.yunduo.stretchbox.render

import android.graphics.SurfaceTexture
import android.opengl.GLES20
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowGLES20
import org.robolectric.shadows.ShadowSurfaceTexture
import java.nio.Buffer
import java.nio.FloatBuffer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, shadows = [RendererTest.GL::class, RendererTest.Texture::class])
class RendererTest {
    @Implements(GLES20::class)
    @Suppress("UNUSED_PARAMETER")
    class GL : ShadowGLES20() {
        companion object {
            var programs = 0
            var matrices = 0
            var positions = 0
            var draws = 0
            var firstX = 0f
            val attributes = mutableMapOf<String, Int>()

            @Implementation @JvmStatic fun glUseProgram(id: Int) { programs++ }
            @Implementation @JvmStatic fun glBindAttribLocation(id: Int, index: Int, name: String) {
                attributes[name] = index
            }
            @Implementation @JvmStatic fun glUniformMatrix4fv(
                loc: Int, count: Int, transpose: Boolean, data: FloatArray, offset: Int
            ) { matrices++ }
            @Implementation @JvmStatic fun glVertexAttribPointer(
                index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, data: Buffer
            ) {
                positions++
                if (index == attributes["aPos"]) firstX = (data as FloatBuffer).get(0)
            }
            @Implementation @JvmStatic fun glDrawArrays(mode: Int, first: Int, count: Int) { draws++ }
        }
    }

    @Implements(SurfaceTexture::class)
    class Texture : ShadowSurfaceTexture() {
        companion object { var tx = 0f }
        @Implementation fun getTransformMatrix(m: FloatArray) {
            android.opengl.Matrix.setIdentityM(m, 0)
            m[12] = tx
        }
    }

    @Test fun newImagesReuseStateAndRebindOnRealChanges() {
        val renderer = StretchRenderer(1920, 1080) {}
        val texture = renderer.javaClass.getDeclaredField("surfaceTexture").apply { isAccessible = true }
        fun frame() {
            renderer.onFrameAvailable(texture.get(renderer) as SurfaceTexture)
            renderer.onDrawFrame(null)
        }
        try {
            renderer.onSurfaceCreated(null, null)
            renderer.onDrawFrame(null)
            assertEquals(0, GL.draws)
            val setup = GL.programs
            repeat(120) { frame() }
            assertEquals(120, GL.draws)
            assertEquals(1, GL.programs - setup)
            assertEquals(2, GL.positions)
            assertEquals(1, GL.matrices)
            assertEquals(-1f, GL.firstX)
            Texture.tx = 0.2f
            frame()
            assertEquals(2, GL.matrices)
            renderer.setFlip(true, false)
            renderer.onDrawFrame(null)
            assertEquals(4, GL.positions)
            assertEquals(1f, GL.firstX)
            renderer.setRotation(3)
            frame()
            assertEquals(6, GL.positions)
            renderer.setAll(.1f, 0f, 0f, 0f, 0f, 0f, 0f)
            renderer.onDrawFrame(null)
            assertEquals(2, GL.programs - setup)
            assertEquals(3, GL.matrices)
            renderer.setAll(.2f, 0f, 0f, 0f, 0f, 0f, 0f)
            frame()
            assertEquals(3, GL.matrices)
            renderer.setAll(.2f, 0f, 0f, 0f, 0f, 0f, .4f)
            frame()
            assertEquals(3, GL.programs - setup)
            assertEquals(4, GL.matrices)
            assertEquals(6, GL.positions)
            val oldTexture = texture.get(renderer) as SurfaceTexture
            renderer.releasePausedSurface()
            assertNull(texture.get(renderer))
            renderer.onFrameAvailable(oldTexture)
            renderer.onDrawFrame(null)
            assertEquals(126, GL.draws)
            renderer.onSurfaceCreated(null, null)
            renderer.onFrameAvailable(oldTexture)
            renderer.onDrawFrame(null)
            assertEquals(126, GL.draws)
            frame()
            assertEquals(127, GL.draws)
            assertEquals(5, GL.matrices)
            assertEquals(8, GL.positions)
        } finally { renderer.release() }
    }
}
