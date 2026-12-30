package com.vexelcut.editor.media

import android.graphics.ColorMatrix
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix as ComposeColorMatrix
import com.vexelcut.editor.model.ColorAdjustments
import com.vexelcut.editor.model.FilterPreset
import kotlin.math.pow

/**
 * Computes a combined Android/Compose ColorMatrix from fine-grained adjustments
 * (temperature, tint, contrast, brightness, exposure, saturation, highlights,
 * shadows, fade) plus an optional CapCut-style filter preset.
 */
object ColorFilterEngine {

    fun presetBaseAdjustments(preset: FilterPreset): ColorAdjustments {
        return when (preset) {
            FilterPreset.ORIGINAL -> ColorAdjustments()
            FilterPreset.VIVID -> ColorAdjustments(contrast = 1.18f, saturation = 1.38f, brightness = 0.04f)
            FilterPreset.WARM -> ColorAdjustments(temperature = 0.45f, contrast = 1.06f, saturation = 1.12f)
            FilterPreset.COOL -> ColorAdjustments(temperature = -0.45f, contrast = 1.08f, saturation = 0.95f)
            FilterPreset.CINEMATIC -> ColorAdjustments(contrast = 1.22f, saturation = 0.82f, temperature = -0.15f, tint = -0.1f, fade = 0.14f, vignette = 0.35f)
            FilterPreset.VINTAGE -> ColorAdjustments(temperature = 0.35f, saturation = 0.68f, contrast = 0.92f, fade = 0.25f, vignette = 0.3f)
            FilterPreset.SUNSET -> ColorAdjustments(temperature = 0.6f, tint = 0.22f, contrast = 1.12f, saturation = 1.25f, brightness = 0.03f)
            FilterPreset.MOODY -> ColorAdjustments(contrast = 1.25f, saturation = 0.65f, brightness = -0.08f, temperature = -0.2f, vignette = 0.45f)
            FilterPreset.BW -> ColorAdjustments(saturation = 0f, contrast = 1.15f)
            FilterPreset.NOIR -> ColorAdjustments(saturation = 0f, contrast = 1.45f, brightness = -0.05f, vignette = 0.5f)
        }
    }

    fun resolveEffectiveAdjustments(adj: ColorAdjustments): ColorAdjustments {
        val preset = presetBaseAdjustments(adj.filterPreset)
        val k = adj.filterIntensity.coerceIn(0f, 1f)
        return ColorAdjustments(
            brightness = (adj.brightness + preset.brightness * k).coerceIn(-1f, 1f),
            contrast = (adj.contrast * lerp(1f, preset.contrast, k)).coerceIn(0.2f, 2.5f),
            saturation = (adj.saturation * lerp(1f, preset.saturation, k)).coerceIn(0f, 2.5f),
            temperature = (adj.temperature + preset.temperature * k).coerceIn(-1f, 1f),
            tint = (adj.tint + preset.tint * k).coerceIn(-1f, 1f),
            exposure = (adj.exposure + preset.exposure * k).coerceIn(-1f, 1f),
            highlights = (adj.highlights + preset.highlights * k).coerceIn(-1f, 1f),
            shadows = (adj.shadows + preset.shadows * k).coerceIn(-1f, 1f),
            fade = (adj.fade + preset.fade * k).coerceIn(0f, 1f),
            vignette = (adj.vignette + preset.vignette * k).coerceIn(0f, 1f),
            sharpness = adj.sharpness.coerceIn(0f, 1f),
            filterPreset = adj.filterPreset,
            filterIntensity = adj.filterIntensity
        )
    }

    fun toAndroidColorMatrix(adjustments: ColorAdjustments): ColorMatrix {
        val e = resolveEffectiveAdjustments(adjustments)
        val result = ColorMatrix()

        // 1. Exposure (EV multiplier)
        val exposureMul = 2f.pow(e.exposure * 1.1f)
        if (e.exposure != 0f) {
            result.postConcat(ColorMatrix(floatArrayOf(
                exposureMul, 0f, 0f, 0f, 0f,
                0f, exposureMul, 0f, 0f, 0f,
                0f, 0f, exposureMul, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )))
        }

        // 2. Temperature (warm/cool) and Tint (green/magenta)
        val tempShift = e.temperature * 38f
        val tintShift = e.tint * 28f
        if (e.temperature != 0f || e.tint != 0f) {
            result.postConcat(ColorMatrix(floatArrayOf(
                1f + e.temperature * 0.08f, 0f, 0f, 0f, tempShift + tintShift * 0.4f,
                0f, 1f - kotlin.math.abs(e.tint) * 0.04f, 0f, 0f, -tintShift * 0.6f,
                0f, 0f, 1f - e.temperature * 0.08f, 0f, -tempShift + tintShift * 0.4f,
                0f, 0f, 0f, 1f, 0f
            )))
        }

        // 3. Saturation
        if (e.saturation != 1f) {
            val satMatrix = ColorMatrix().apply { setSaturation(e.saturation) }
            result.postConcat(satMatrix)
        }

        // 4. Contrast + Brightness + Shadows/Highlights approximation
        val c = e.contrast + e.highlights * 0.12f - e.shadows * 0.08f
        val shadowLift = e.shadows * 26f
        val highlightOffset = e.highlights * 14f
        val fadeLift = e.fade * 36f
        val fadeScale = 1f - e.fade * 0.16f
        val finalScale = c * fadeScale
        val translate = (-0.5f * finalScale + 0.5f) * 255f + (e.brightness * 90f) + shadowLift + highlightOffset + fadeLift

        result.postConcat(ColorMatrix(floatArrayOf(
            finalScale, 0f, 0f, 0f, translate,
            0f, finalScale, 0f, 0f, translate,
            0f, 0f, finalScale, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )))

        return result
    }

    fun toComposeColorFilter(adjustments: ColorAdjustments): ColorFilter? {
        if (adjustments.isDefault) return null
        val androidMatrix = toAndroidColorMatrix(adjustments)
        return ColorFilter.colorMatrix(ComposeColorMatrix(androidMatrix.array))
    }

    /**
     * Converts ColorMatrix to a 4x4 float array for Media3/OpenGL shader use.
     */
    fun toOpenGl4x4Matrix(adjustments: ColorAdjustments): FloatArray {
        val m = toAndroidColorMatrix(adjustments).array
        return floatArrayOf(
            m[0], m[5], m[10], m[15],
            m[1], m[6], m[11], m[16],
            m[2], m[7], m[12], m[17],
            m[3], m[8], m[13], m[18]
        )
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
