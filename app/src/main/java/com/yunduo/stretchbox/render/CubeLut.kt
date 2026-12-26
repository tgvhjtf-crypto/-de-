package com.yunduo.stretchbox.render

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.InputStream
import kotlin.math.roundToInt

/** .cube 3D, unit domain, RGB in red-fastest order. Texture width N, height N*N. */
internal class CubeLut private constructor(val size: Int, val rgba: ByteArray) {
    fun map(pixel: Int): Int {
        val r = (pixel ushr 16 and 255) * (size - 1) / 255f
        val g = (pixel ushr 8 and 255) * (size - 1) / 255f
        val b = (pixel and 255) * (size - 1) / 255f
        val x = r.toInt().coerceAtMost(size-2)
        val y = g.toInt().coerceAtMost(size-2)
        val z = b.toInt().coerceAtMost(size-2)
        fun sample(c: Int, j: Int, k: Int): Float {
            val i = 4 * (x + size * (j + size * k)) + c
            val a = rgba[i].toInt() and 255
            return a + ((rgba[i+4].toInt() and 255) - a) * (r-x)
        }
        fun slice(c: Int, k: Int): Float {
            val a = sample(c,y,k)
            return a + (sample(c,y+1,k)-a) * (g-y)
        }
        fun channel(c: Int): Int {
            val a = slice(c,z)
            return (a + (slice(c,z+1)-a) * (b-z)).roundToInt().coerceIn(0,255)
        }
        return (pixel and -0x1000000) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
    }

    companion object {
        fun parse(input: InputStream): CubeLut {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                require(out.size() + n <= 2_097_152)
                out.write(buf, 0, n)
            }
            var size = 0
            var index = 0
            var rgba = byteArrayOf()
            val space = Regex("\\s+")
            for (line in out.toString("UTF-8").removePrefix("\uFEFF").lineSequence()) {
                val row = line.substringBefore('#').trim()
                if (row.isEmpty()) continue
                require(row.length <= 1024)
                val p = row.split(space)
                when (p[0]) {
                    "TITLE" -> continue
                    "DOMAIN_MIN", "DOMAIN_MAX" -> {
                        val expected = if (p[0]=="DOMAIN_MIN") 0f else 1f
                        require(p.size == 4 && p.drop(1).all { it.toFloat() == expected })
                    }
                    "LUT_3D_SIZE" -> {
                        require(size == 0 && p.size == 2)
                        size = p[1].toInt()
                        require(size in 2..33)
                        rgba = ByteArray(4 * size * size * size)
                    }
                    else -> {
                        require(p.size == 3 && index < rgba.size)
                        for (field in p) {
                            val f = field.toFloat()
                            require(f.isFinite())
                            rgba[index++] = (255 * f.coerceIn(0f,1f)).roundToInt().toByte()
                        }
                        rgba[index++] = (-1).toByte()
                    }
                }
            }
            require(size > 0 && index == rgba.size)
            return CubeLut(size, rgba)
        }

        private fun file(ctx: Context, profile: String?): AtomicFile {
            val key = profile ?: "global"
            require(key.matches(Regex("[a-zA-Z0-9_.]+")))
            return AtomicFile(File(ctx.filesDir, "lut_${key}.bin"))
        }
        @Synchronized fun load(ctx: Context, profile: String?): CubeLut? = runCatching {
            file(ctx,profile).openRead().use {
                val n = it.read()
                require(n in 2..33)
                val data = ByteArray(n*n*n*4)
                java.io.DataInputStream(it).readFully(data)
                CubeLut(n,data)
            }
        }.getOrNull()
        @Synchronized fun save(ctx: Context, profile: String?, lut: CubeLut?) {
            val f = file(ctx,profile)
            if (lut == null) { f.delete(); return }
            val stream = f.startWrite()
            try {
                stream.write(lut.size)
                stream.write(lut.rgba)
                f.finishWrite(stream)
            } catch (error: Exception) {
                f.failWrite(stream)
                throw error
            }
        }
    }
}
