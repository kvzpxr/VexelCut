package com.vexelcut.editor.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLES20
import android.opengl.GLUtils
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.vexelcut.editor.model.IconRemovalRegion
import com.vexelcut.editor.model.RemovalFillMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Real-time GPU per-frame icon/object removal [GlEffect] for AndroidX Media3 Transformer.
 *
 * Precomputes a compact 2D directional distance & mode lookup map from the user's highlighted
 * [IconRemovalRegion]s once on CPU, then executes per-frame nearby-color harmonic boundary
 * interpolation AND semi-transparent reverse-alpha underneath-color recovery on every video frame!
 */
@OptIn(UnstableApi::class)
class VideoIconRemovalGlEffect(
    private val regions: List<IconRemovalRegion>
) : GlEffect {

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = regions.isEmpty()

    override fun toGlShaderProgram(
        context: Context,
        useHdr: Boolean
    ): GlShaderProgram = IconRemovalShaderProgram(useHdr, regions)
}

@OptIn(UnstableApi::class)
private class IconRemovalShaderProgram(
    useHdr: Boolean,
    private val regions: List<IconRemovalRegion>
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity = */ 1) {

    private var programId: Int = 0
    private var maskTexId: Int = -1
    private var distTexId: Int = -1
    private var quadBuffer: FloatBuffer? = null

    private var aPosLoc = -1
    private var aUvLoc = -1
    private var uVideoTexLoc = -1
    private var uMaskTexLoc = -1
    private var uDistTexLoc = -1
    private var uMaxSpanLoc = -1

    private var configuredW = 0
    private var configuredH = 0
    private val maxUvSpan = 0.45f // max UV offset encoded by byte 255 in uDistTex

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        if (programId == 0) {
            initGlProgram()
        }
        if (inputWidth != configuredW || inputHeight != configuredH || maskTexId == -1) {
            configuredW = inputWidth
            configuredH = inputHeight
            buildAndUploadLookupTextures(inputWidth, inputHeight)
        }
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val buf = quadBuffer ?: return
        GLES20.glUseProgram(programId)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, inputTexId)
        GLES20.glUniform1i(uVideoTexLoc, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, maskTexId)
        GLES20.glUniform1i(uMaskTexLoc, 1)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, distTexId)
        GLES20.glUniform1i(uDistTexLoc, 2)

        GLES20.glUniform1f(uMaxSpanLoc, maxUvSpan)

        buf.position(0)
        GLES20.glEnableVertexAttribArray(aPosLoc)
        GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, 16, buf)

        buf.position(2)
        GLES20.glEnableVertexAttribArray(aUvLoc)
        GLES20.glVertexAttribPointer(aUvLoc, 2, GLES20.GL_FLOAT, false, 16, buf)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(aPosLoc)
        GLES20.glDisableVertexAttribArray(aUvLoc)
    }

    override fun release() {
        super.release()
        if (maskTexId != -1) {
            GLES20.glDeleteTextures(1, intArrayOf(maskTexId), 0)
            maskTexId = -1
        }
        if (distTexId != -1) {
            GLES20.glDeleteTextures(1, intArrayOf(distTexId), 0)
            distTexId = -1
        }
        if (programId != 0) {
            GLES20.glDeleteProgram(programId)
            programId = 0
        }
    }

    private fun initGlProgram() {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (status[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(prog)
            GLES20.glDeleteProgram(prog)
            throw VideoFrameProcessingException("Failed to link IconRemovalShaderProgram: $log")
        }
        programId = prog
        aPosLoc = GLES20.glGetAttribLocation(prog, "aPos")
        aUvLoc = GLES20.glGetAttribLocation(prog, "aUv")
        uVideoTexLoc = GLES20.glGetUniformLocation(prog, "uVideoTex")
        uMaskTexLoc = GLES20.glGetUniformLocation(prog, "uMaskTex")
        uDistTexLoc = GLES20.glGetUniformLocation(prog, "uDistTex")
        uMaxSpanLoc = GLES20.glGetUniformLocation(prog, "uMaxSpan")

        val verts = floatArrayOf(
            // x, y,   u, v
            -1f, -1f, 0f, 0f,
             1f, -1f, 1f, 0f,
            -1f,  1f, 0f, 1f,
             1f,  1f, 1f, 1f
        )
        quadBuffer = ByteBuffer.allocateDirect(verts.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(verts)
                position(0)
            }
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw VideoFrameProcessingException("Shader compile error: $log")
        }
        return shader
    }

    /**
     * Builds two downsampled (max 360p) lookup bitmaps:
     * - [maskTexId]: R = feathered mask weight (0..255), G = mode (0=AUTO, 128=UNDERNEATH, 255=NEARBY)
     * - [distTexId]: R = dLeft, G = dRight, B = dUp, A = dDown (UV distances divided by [maxUvSpan])
     */
    private fun buildAndUploadLookupTextures(inputW: Int, inputH: Int) {
        val scale = min(1f, 540f / min(inputW, inputH).coerceAtLeast(1))
        val gw = (inputW * scale).roundToInt().coerceAtLeast(32)
        val gh = (inputH * scale).roundToInt().coerceAtLeast(32)
        val count = gw * gh

        val combinedAlpha = IntArray(count)
        val modeCode = IntArray(count) // 0=AUTO, 128=UNDERNEATH, 255=NEARBY

        regions.forEach { reg ->
            val rast = IconRemoverEngine.rasterizeStrokesMask(gw, gh, reg.strokes) ?: return@forEach
            val mc = when (reg.fillMode) {
                RemovalFillMode.AUTO -> 0
                RemovalFillMode.TRANSPARENT_UNDERNEATH -> 128
                RemovalFillMode.NEARBY_COLOR -> 255
            }
            for (i in 0 until count) {
                val a = rast.alpha[i].toInt() and 0xFF
                if (a > combinedAlpha[i]) {
                    combinedAlpha[i] = a
                    modeCode[i] = mc
                }
            }
        }

        // Core dilation (2 cells) for 100% halo-free icon removal, plus 1-cell outer feather ring
        val coreDilated = BooleanArray(count)
        val dilated = BooleanArray(count)
        val dilatedMode = modeCode.copyOf()
        val coreRad = 2
        val outerRad = 3
        for (y in 0 until gh) {
            for (x in 0 until gw) {
                val idx = y * gw + x
                if (combinedAlpha[idx] >= 20) {
                    val mc = modeCode[idx]
                    val y0 = (y - outerRad).coerceAtLeast(0)
                    val y1 = (y + outerRad).coerceAtMost(gh - 1)
                    val x0 = (x - outerRad).coerceAtLeast(0)
                    val x1 = (x + outerRad).coerceAtMost(gw - 1)
                    for (ny in y0..y1) {
                        val nr = ny * gw
                        val dy = kotlin.math.abs(ny - y)
                        for (nx in x0..x1) {
                            val ni = nr + nx
                            dilated[ni] = true
                            if (combinedAlpha[ni] == 0) dilatedMode[ni] = mc
                            if (dy <= coreRad && kotlin.math.abs(nx - x) <= coreRad) {
                                coreDilated[ni] = true
                            }
                        }
                    }
                }
            }
        }

        // Precompute exact Left, Right, Up, Down distances to nearest unmasked grid cell
        val dLeftPx = IntArray(count)
        val dRightPx = IntArray(count)
        val dUpPx = IntArray(count)
        val dDownPx = IntArray(count)

        for (y in 0 until gh) {
            val row = y * gw
            var dist = gw
            for (x in 0 until gw) {
                dist = if (!dilated[row + x]) 0 else dist + 1
                dLeftPx[row + x] = dist + 1
            }
            dist = gw
            for (x in gw - 1 downTo 0) {
                dist = if (!dilated[row + x]) 0 else dist + 1
                dRightPx[row + x] = dist + 1
            }
        }
        for (x in 0 until gw) {
            var dist = gh
            for (y in 0 until gh) {
                dist = if (!dilated[y * gw + x]) 0 else dist + 1
                dUpPx[y * gw + x] = dist + 1
            }
            dist = gh
            for (y in gh - 1 downTo 0) {
                dist = if (!dilated[y * gw + x]) 0 else dist + 1
                dDownPx[y * gw + x] = dist + 1
            }
        }

        val maskPixels = IntArray(count)
        val distPixels = IntArray(count)
        val invGwSpan = 1f / (gw * maxUvSpan)
        val invGhSpan = 1f / (gh * maxUvSpan)

        for (y in 0 until gh) {
            val row = y * gw
            for (x in 0 until gw) {
                val i = row + x
                val softW = when {
                    coreDilated[i] -> 255
                    dilated[i] -> 128
                    else -> 0
                }
                maskPixels[i] = Color.argb(255, softW, dilatedMode[i], 0)

                // Populate valid boundary distances on a 1-cell guard ring outside dilated too
                // so GL_LINEAR mask interpolation never reads zeroed distances
                val rl = (dLeftPx[i] * invGwSpan * 255f).roundToInt().coerceIn(1, 255)
                val rr = (dRightPx[i] * invGwSpan * 255f).roundToInt().coerceIn(1, 255)
                val ru = (dUpPx[i] * invGhSpan * 255f).roundToInt().coerceIn(1, 255)
                val rd = (dDownPx[i] * invGhSpan * 255f).roundToInt().coerceIn(1, 255)
                distPixels[i] = (rd shl 24) or (ru shl 16) or (rr shl 8) or rl
            }
        }

        // Upload mask texture via Bitmap (A=255 everywhere so zero premultiplication distortion!)
        val maskBmp = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888)
        maskBmp.setPixels(maskPixels, 0, gw, 0, 0, gw, gh)
        if (maskTexId != -1) GLES20.glDeleteTextures(1, intArrayOf(maskTexId), 0)
        maskTexId = createGlTexture()
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, maskBmp, 0)
        maskBmp.recycle()

        // Upload distance texture via raw unpremultiplied GL_RGBA ByteBuffer so all 4 channels (R,G,B,A) stay exact!
        val distBytes = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until count) {
            val packed = distPixels[i]
            distBytes.put((packed and 0xFF).toByte())         // R = dLeft
            distBytes.put(((packed ushr 8) and 0xFF).toByte())  // G = dRight
            distBytes.put(((packed ushr 16) and 0xFF).toByte()) // B = dUp
            distBytes.put(((packed ushr 24) and 0xFF).toByte()) // A = dDown
        }
        distBytes.position(0)
        if (distTexId != -1) GLES20.glDeleteTextures(1, intArrayOf(distTexId), 0)
        distTexId = createGlTexture(nearest = true)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA,
            gw, gh, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, distBytes
        )
    }

    private fun createGlTexture(nearest: Boolean = false): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
        val filter = if (nearest) GLES20.GL_NEAREST else GLES20.GL_LINEAR
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, filter)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, filter)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return ids[0]
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec2 aPos;
            attribute vec2 aUv;
            varying vec2 vUv;
            void main() {
                vUv = aUv;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
        """

        private const val FRAGMENT_SHADER = """
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            varying vec2 vUv;
            uniform sampler2D uVideoTex;
            uniform sampler2D uMaskTex;
            uniform sampler2D uDistTex;
            uniform float uMaxSpan;

            void evalCandidate(
                vec3 orig, vec3 base, vec3 fg,
                inout float bestScore, inout float bestAlpha, inout float bestRes, inout vec3 bestFg
            ) {
                vec3 v = fg - base;
                float lenSq = dot(v, v);
                if (lenSq > 0.022) {
                    vec3 d = orig - base;
                    float a = clamp(dot(d, v) / lenSq, 0.0, 1.0);
                    if (a > 0.01) {
                        vec3 err = d - a * v;
                        float res = sqrt(max(dot(err, err) / 3.0, 0.0));
                        float score = res + a * 0.018;
                        if (score < bestScore) {
                            bestScore = score;
                            bestAlpha = a;
                            bestRes = res;
                            bestFg = fg;
                        }
                    }
                }
            }

            void main() {
                vec4 vid = texture2D(uVideoTex, vUv);
                // Top-down CPU grid maps to (vUv.x, 1.0 - vUv.y) in OpenGL FBO space
                vec2 gridUv = vec2(vUv.x, 1.0 - vUv.y);
                vec4 maskInfo = texture2D(uMaskTex, gridUv);
                float maskW = clamp(maskInfo.r, 0.0, 1.0);
                if (maskW <= 0.004) {
                    gl_FragColor = vid;
                    return;
                }

                vec4 distEnc = texture2D(uDistTex, gridUv) * uMaxSpan;
                float dL = max(distEnc.r, 0.002);
                float dR = max(distEnc.g, 0.002);
                float dU = max(distEnc.b, 0.002);
                float dD = max(distEnc.a, 0.002);

                // Sample clean unmasked pixels around the icon in current video frame
                // Note: Up on screen = +y in OpenGL FBO vUv; Down on screen = -y in OpenGL FBO vUv
                vec3 cL = texture2D(uVideoTex, clamp(vUv + vec2(-dL, 0.0), 0.001, 0.999)).rgb;
                vec3 cR = texture2D(uVideoTex, clamp(vUv + vec2( dR, 0.0), 0.001, 0.999)).rgb;
                vec3 cU = texture2D(uVideoTex, clamp(vUv + vec2(0.0,  dU), 0.001, 0.999)).rgb;
                vec3 cD = texture2D(uVideoTex, clamp(vUv + vec2(0.0, -dD), 0.001, 0.999)).rgb;

                vec3 cUL = texture2D(uVideoTex, clamp(vUv + vec2(-dL * 0.75,  dU * 0.75), 0.001, 0.999)).rgb;
                vec3 cUR = texture2D(uVideoTex, clamp(vUv + vec2( dR * 0.75,  dU * 0.75), 0.001, 0.999)).rgb;
                vec3 cDL = texture2D(uVideoTex, clamp(vUv + vec2(-dL * 0.75, -dD * 0.75), 0.001, 0.999)).rgb;
                vec3 cDR = texture2D(uVideoTex, clamp(vUv + vec2( dR * 0.75, -dD * 0.75), 0.001, 0.999)).rgb;

                // Normalized inverse-square weights kept strictly in [0.001, 1.0] to avoid fp16 overflow/NaN
                float minD = min(min(dL, dR), min(dU, dD)) + 0.004;
                float sL = minD / (dL + 0.004);
                float sR = minD / (dR + 0.004);
                float sU = minD / (dU + 0.004);
                float sD = minD / (dD + 0.004);

                float wL = (vUv.x - dL > 0.002) ? (sL * sL) : 0.001;
                float wR = (vUv.x + dR < 0.998) ? (sR * sR) : 0.001;
                float wU = (vUv.y + dU < 0.998) ? (sU * sU) : 0.001;
                float wD = (vUv.y - dD > 0.002) ? (sD * sD) : 0.001;

                float wUL = sqrt(max(wL * wU, 0.0)) * 0.45;
                float wUR = sqrt(max(wR * wU, 0.0)) * 0.45;
                float wDL = sqrt(max(wL * wD, 0.0)) * 0.45;
                float wDR = sqrt(max(wR * wD, 0.0)) * 0.45;

                float wSum = wL + wR + wU + wD + wUL + wUR + wDL + wDR;
                vec3 nearCol = clamp((cL * wL + cR * wR + cU * wU + cD * wD +
                                      cUL * wUL + cUR * wUR + cDL * wDL + cDR * wDR) / max(wSum, 0.0001), 0.0, 1.0);

                float mode = maskInfo.g; // 0.0=AUTO, ~0.5=UNDERNEATH, 1.0=NEARBY
                vec3 targetCol = nearCol;

                if (mode < 0.85) {
                    vec3 orig = vid.rgb;
                    vec3 diff = orig - nearCol;
                    float diffMag = sqrt(max(dot(diff, diff) / 3.0, 0.0));

                    if (diffMag < 0.022) {
                        // Untouched background pixel inside loose brush stroke
                        targetCol = orig;
                    } else {
                        float bestScore = 999.0;
                        float bestAlpha = 1.0;
                        float bestRes = 999.0;
                        vec3 bestFg = vec3(1.0);

                        evalCandidate(orig, nearCol, vec3(1.0, 1.0, 1.0), bestScore, bestAlpha, bestRes, bestFg);
                        evalCandidate(orig, nearCol, vec3(0.0, 0.0, 0.0), bestScore, bestAlpha, bestRes, bestFg);
                        evalCandidate(orig, nearCol, vec3(0.86, 0.86, 0.88), bestScore, bestAlpha, bestRes, bestFg);

                        bool forceUnder = mode > 0.25;
                        float alphaCutFull = forceUnder ? 0.68 : 0.54;
                        float alphaCutMax  = forceUnder ? 0.88 : 0.78;
                        float resCutFull   = forceUnder ? 0.070 : 0.048;
                        float resCutMax    = forceUnder ? 0.135 : 0.098;

                        if (bestAlpha > 0.015 && bestAlpha < alphaCutMax && bestRes < resCutMax) {
                            vec3 rec = (orig - bestAlpha * bestFg) / max(1.0 - bestAlpha, 0.12);
                            float over = max(0.0, max(max(-rec.r, rec.r - 1.0), max(max(-rec.g, rec.g - 1.0), max(-rec.b, rec.b - 1.0))));
                            if (over < 0.12) {
                                float wA = 1.0 - clamp((bestAlpha - alphaCutFull) / (alphaCutMax - alphaCutFull), 0.0, 1.0);
                                float wR2 = 1.0 - clamp((bestRes - resCutFull) / (resCutMax - resCutFull), 0.0, 1.0);
                                float wG = 1.0 - over / 0.12;
                                float tw = clamp(wA * wR2 * wG, 0.0, 1.0);
                                targetCol = mix(nearCol, clamp(rec, 0.0, 1.0), tw);
                            }
                        }
                    }
                }

                gl_FragColor = vec4(mix(vid.rgb, targetCol, maskW), vid.a);
            }
        """
    }
}
