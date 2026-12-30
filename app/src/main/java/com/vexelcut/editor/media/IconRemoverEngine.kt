package com.vexelcut.editor.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.LruCache
import com.vexelcut.editor.model.IconRemovalRegion
import com.vexelcut.editor.model.RemovalFillMode
import com.vexelcut.editor.model.RemovalStroke
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Smart Icon & Object Removal Engine.
 *
 * Given a source frame/image and user-highlighted regions (freehand brush strokes or box selections):
 * 1. Reconstructs a clean nearby-color reference background using directional Fast-Marching
 *    boundary propagation + multi-stride harmonic relaxation + subtle nearby texture grain matching.
 * 2. Automatically detects whether highlighted icon/watermark pixels are semi-transparent
 *    (blended over the underneath image) and performs spatially-regularized reverse-alpha unmixing
 *    to recover the true underneath color & fine detail, while seamlessly falling back to the
 *    nearby-color inpainted fill where the icon/object is solid/opaque.
 */
object IconRemoverEngine {

    private val previewCache = object : LruCache<String, Bitmap>(8) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    fun getCachedPreview(key: String): Bitmap? {
        val bmp = previewCache.get(key)
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    fun putCachedPreview(key: String, bitmap: Bitmap) {
        previewCache.put(key, bitmap)
    }

    /**
     * Renders a center-cropped bitmap matching [targetW] x [targetH] and applies all [regions]
     * sequentially so overlapping removals compose cleanly.
     */
    fun applyRemovalsToCroppedBitmap(
        source: Bitmap,
        targetW: Int,
        targetH: Int,
        regions: List<IconRemovalRegion>
    ): Bitmap {
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val scale = maxOf(
            targetW.toFloat() / source.width.coerceAtLeast(1),
            targetH.toFloat() / source.height.coerceAtLeast(1)
        )
        val drawW = source.width * scale
        val drawH = source.height * scale
        val left = (targetW - drawW) / 2f
        val top = (targetH - drawH) / 2f
        canvas.drawBitmap(source, null, RectF(left, top, left + drawW, top + drawH), paint)

        if (regions.isNotEmpty()) {
            applyRemovalsInPlace(out, regions)
        }
        return out
    }

    /**
     * Converts any captured Bitmap (such as a TextureView video surface readback that may carry
     * a hardware/BT.709 ColorSpace or opaque alpha flag) into a clean mutable sRGB ARGB_8888 Bitmap
     * with opaque A=255 pixels, preventing Skia ColorSpace/premultiply black-halo artifacts.
     */
    fun toCleanSrgbBitmap(source: Bitmap): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            pixels[i] = pixels[i] or -0x1000000 // force A = 255
        }
        val clean = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        clean.setPixels(pixels, 0, w, 0, 0, w, h)
        return clean
    }

    /**
     * Builds a clean sRGB overlay Bitmap containing ONLY the removed/inpainted icon patches.
     * Note: [applyRemovalsInPlace] already smoothly feathers the boundary in pure float RGB against
     * the surrounding video pixels, so every pixel inside the outer dilated mask is stored with
     * A=255 (100% opaque) and every pixel outside is A=0 — zero semi-transparent pixels that could
     * cause dark premultiplication outlines over a video TextureView!
     */
    fun buildOverlayPatchBitmap(
        frameBitmap: Bitmap,
        regions: List<IconRemovalRegion>
    ): Bitmap? {
        if (regions.isEmpty()) return null
        val w = frameBitmap.width
        val h = frameBitmap.height
        if (w < 4 || h < 4) return null

        val count = w * h
        val unionAlpha = IntArray(count)
        var anyMask = false
        regions.forEach { reg ->
            val rast = rasterizeStrokesMask(w, h, reg.strokes) ?: return@forEach
            anyMask = true
            for (i in 0 until count) {
                val a = rast.alpha[i].toInt() and 0xFF
                if (a > unionAlpha[i]) unionAlpha[i] = a
            }
        }
        if (!anyMask) return null

        val patch = toCleanSrgbBitmap(frameBitmap)
        applyRemovalsInPlace(patch, regions)

        val solid = BooleanArray(count) { unionAlpha[it] >= 20 }
        val innerExpandPx = (min(w, h) * 0.0045f).roundToInt().coerceIn(2, 6)
        val outerExpandPx = innerExpandPx + 2
        val outerMask = dilateBooleanMask(solid, w, h, outerExpandPx)

        val pixels = IntArray(count)
        patch.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in 0 until count) {
            pixels[i] = if (outerMask[i]) {
                (pixels[i] and 0x00FFFFFF) or -0x1000000 // A = 255 opaque (already RGB-feathered into frame!)
            } else {
                0 // A = 0 completely transparent outside patch
            }
        }
        val outPatch = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outPatch.setHasAlpha(true)
        outPatch.setPixels(pixels, 0, w, 0, 0, w, h)
        patch.recycle()
        return outPatch
    }

    /**
     * Applies [regions] directly onto a mutable [bitmap] whose dimensions already match the
     * normalized 0..1 canvas coordinate space.
     */
    fun applyRemovalsInPlace(
        bitmap: Bitmap,
        regions: List<IconRemovalRegion>
    ) {
        if (regions.isEmpty()) return
        val w = bitmap.width
        val h = bitmap.height
        if (w < 4 || h < 4) return

        regions.forEach { region ->
            if (region.strokes.isEmpty()) return@forEach
            applySingleRegion(bitmap, w, h, region.strokes, region.fillMode)
        }
    }

    /**
     * Rasterizes [strokes] onto an ALPHA_8 or ARGB mask and returns the alpha array (0..255)
     * plus tight bounding box `[minX, minY, maxX, maxY]`, or null if empty.
     */
    fun rasterizeStrokesMask(
        width: Int,
        height: Int,
        strokes: List<RemovalStroke>
    ): RasterizedMask? {
        if (strokes.isEmpty() || width <= 0 || height <= 0) return null
        val maskBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(maskBmp)
        val minDim = min(width, height).toFloat()

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        strokes.forEach { s ->
            if (s.points.isEmpty()) return@forEach
            if (s.isBox) {
                val p0 = s.points.first()
                val p1 = s.points.last()
                val left = (min(p0.x, p1.x) * width).coerceIn(0f, width.toFloat())
                val top = (min(p0.y, p1.y) * height).coerceIn(0f, height.toFloat())
                val right = (max(p0.x, p1.x) * width).coerceIn(0f, width.toFloat())
                val bottom = (max(p0.y, p1.y) * height).coerceIn(0f, height.toFloat())
                if (right - left >= 2f && bottom - top >= 2f) {
                    val r = min(6f, min(right - left, bottom - top) * 0.12f)
                    canvas.drawRoundRect(RectF(left, top, right, bottom), r, r, fillPaint)
                }
            } else {
                val radiusPx = (s.brushRadiusFraction * minDim).coerceAtLeast(3f)
                if (s.points.size == 1) {
                    val pt = s.points[0]
                    canvas.drawCircle(pt.x * width, pt.y * height, radiusPx, fillPaint)
                } else {
                    strokePaint.strokeWidth = radiusPx * 2f
                    val path = Path()
                    val first = s.points[0]
                    path.moveTo(first.x * width, first.y * height)
                    for (i in 1 until s.points.size) {
                        val prev = s.points[i - 1]
                        val curr = s.points[i]
                        val midX = (prev.x + curr.x) * 0.5f * width
                        val midY = (prev.y + curr.y) * 0.5f * height
                        path.quadTo(prev.x * width, prev.y * height, midX, midY)
                    }
                    val last = s.points.last()
                    path.lineTo(last.x * width, last.y * height)
                    canvas.drawPath(path, strokePaint)
                }
            }
        }

        val raw = IntArray(width * height)
        maskBmp.getPixels(raw, 0, width, 0, 0, width, height)
        maskBmp.recycle()

        val alpha = ByteArray(width * height)
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1
        for (y in 0 until height) {
            val rowOff = y * width
            for (x in 0 until width) {
                val a = (raw[rowOff + x] ushr 24) and 0xFF
                if (a > 4) {
                    alpha[rowOff + x] = a.toByte()
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return null
        return RasterizedMask(alpha, minX, minY, maxX, maxY)
    }

    data class RasterizedMask(
        val alpha: ByteArray,
        val minX: Int,
        val minY: Int,
        val maxX: Int,
        val maxY: Int
    )

    private fun applySingleRegion(
        bitmap: Bitmap,
        fullW: Int,
        fullH: Int,
        strokes: List<RemovalStroke>,
        fillMode: RemovalFillMode
    ) {
        val maskInfo = rasterizeStrokesMask(fullW, fullH, strokes) ?: return

        // Expand ROI with context margin so nearby background colors and texture can be sampled cleanly
        val boxW = maskInfo.maxX - maskInfo.minX + 1
        val boxH = maskInfo.maxY - maskInfo.minY + 1
        val innerExpandPx = (min(fullW, fullH) * 0.0045f).roundToInt().coerceIn(2, 6)
        val dilationPx = innerExpandPx + 2
        val margin = max(18, (max(boxW, boxH) * 0.25f).roundToInt().coerceAtMost(96)) + dilationPx

        val roiX0 = (maskInfo.minX - margin).coerceAtLeast(0)
        val roiY0 = (maskInfo.minY - margin).coerceAtLeast(0)
        val roiX1 = (maskInfo.maxX + margin).coerceAtMost(fullW - 1)
        val roiY1 = (maskInfo.maxY + margin).coerceAtMost(fullH - 1)
        val rw = roiX1 - roiX0 + 1
        val rh = roiY1 - roiY0 + 1
        val count = rw * rh
        if (rw < 3 || rh < 3) return

        val origPixels = IntArray(count)
        bitmap.getPixels(origPixels, 0, rw, roiX0, roiY0, rw, rh)

        // Extract ROI user mask (0..255), expand core mask slightly to swallow anti-aliased icon outlines,
        // and add a 2px outer feather ring in clean background territory
        val userMask = IntArray(count)
        val solidMask = BooleanArray(count)
        for (ry in 0 until rh) {
            val fullRow = (roiY0 + ry) * fullW
            val roiRow = ry * rw
            for (rx in 0 until rw) {
                val a = maskInfo.alpha[fullRow + (roiX0 + rx)].toInt() and 0xFF
                userMask[roiRow + rx] = a
                if (a >= 20) {
                    solidMask[roiRow + rx] = true
                }
            }
        }

        val coreMask = dilateBooleanMask(solidMask, rw, rh, innerExpandPx)
        val dilatedMask = dilateBooleanMask(solidMask, rw, rh, dilationPx)

        // Keep original RGB & Alpha channels in float arrays (0..255)
        val origR = FloatArray(count)
        val origG = FloatArray(count)
        val origB = FloatArray(count)
        val origA = IntArray(count)
        var unmaskedCount = 0
        for (i in 0 until count) {
            val c = origPixels[i]
            origA[i] = (c ushr 24) and 0xFF
            origR[i] = ((c ushr 16) and 0xFF).toFloat()
            origG[i] = ((c ushr 8) and 0xFF).toFloat()
            origB[i] = (c and 0xFF).toFloat()
            if (!dilatedMask[i] && origA[i] > 16) {
                unmaskedCount++
            }
        }

        // Edge case: if user highlighted the entire image leaving no unmasked pixels, cannot sample nearby
        if (unmaskedCount == 0) return

        // 1. Reconstruct clean nearby-color background (inpaintR, inpaintG, inpaintB)
        val inpaintR = origR.copyOf()
        val inpaintG = origG.copyOf()
        val inpaintB = origB.copyOf()
        val distField = fastMarchBoundaryFill(rw, rh, dilatedMask, origA, inpaintR, inpaintG, inpaintB)

        // Multi-stride Gauss-Seidel harmonic relaxation inside dilatedMask for smooth seamless gradients
        harmonicRelax(rw, rh, dilatedMask, inpaintR, inpaintG, inpaintB)

        // Compute clean boundary neighborhood statistics (min/max RGB, noise std, and texture detail)
        val ringStats = computeBoundaryRingStats(rw, rh, dilatedMask, origR, origG, origB)

        // Prepare nearby texture high-frequency grain buffer for opaque fill pixels
        val texDetailR = FloatArray(count)
        val texDetailG = FloatArray(count)
        val texDetailB = FloatArray(count)
        if (ringStats.textureSigma > 2.2f && ringStats.sampleIndices.isNotEmpty()) {
            synthesizeNearbyTextureDetail(
                rw, rh, dilatedMask, distField, ringStats,
                origR, origG, origB, inpaintR, inpaintG, inpaintB,
                texDetailR, texDetailG, texDetailB
            )
        }

        // 2. Combine Underneath Transparent Color Recovery + Nearby Color Fill
        val outPixels = origPixels.copyOf()

        if (fillMode == RemovalFillMode.NEARBY_COLOR) {
            // Pure nearby-color & texture fill with smooth feathered perimeter outside coreMask
            val featherBlend = computeSoftFeatherWeights(rw, rh, coreMask, dilatedMask)
            for (i in 0 until count) {
                val w = featherBlend[i]
                if (w <= 0.001f) continue
                val nr = (inpaintR[i] + texDetailR[i]).coerceIn(0f, 255f)
                val ng = (inpaintG[i] + texDetailG[i]).coerceIn(0f, 255f)
                val nb = (inpaintB[i] + texDetailB[i]).coerceIn(0f, 255f)
                val fr = (origR[i] * (1f - w) + nr * w).roundToInt().coerceIn(0, 255)
                val fg = (origG[i] * (1f - w) + ng * w).roundToInt().coerceIn(0, 255)
                val fb = (origB[i] * (1f - w) + nb * w).roundToInt().coerceIn(0, 255)
                val fa = max(origA[i], ringStats.meanAlpha)
                outPixels[i] = (fa shl 24) or (fr shl 16) or (fg shl 8) or fb
            }
        } else {
            // AUTO or TRANSPARENT_UNDERNEATH:
            // Estimate candidate translucent overlay foreground colors (White, Black, and dominant ROI tint)
            val dominantTint = estimateDominantOverlayTint(
                count, solidMask, origR, origG, origB, inpaintR, inpaintG, inpaintB
            )
            val candidates = buildCandidateForegrounds(dominantTint)

            // Per-pixel best foreground match & raw estimated overlay alpha
            val rawAlpha = FloatArray(count)
            val bestCandIdx = IntArray(count)
            val residualErr = FloatArray(count)

            for (i in 0 until count) {
                if (!dilatedMask[i]) continue
                val ir = origR[i]
                val ig = origG[i]
                val ib = origB[i]
                val br = inpaintR[i]
                val bg = inpaintG[i]
                val bb = inpaintB[i]

                val dr0 = ir - br
                val dg0 = ig - bg
                val db0 = ib - bb
                val diffMag = sqrt((dr0 * dr0 + dg0 * dg0 + db0 * db0) / 3f)

                if (diffMag < 2.5f) {
                    rawAlpha[i] = 0f
                    residualErr[i] = 0f
                    bestCandIdx[i] = 0
                    continue
                }

                var bestScore = Float.MAX_VALUE
                var chosenIdx = 0
                var chosenAlpha = 1f
                var chosenRes = 999f

                for (cIdx in candidates.indices) {
                    val fg = candidates[cIdx]
                    val vx = fg[0] - br
                    val vy = fg[1] - bg
                    val vz = fg[2] - bb
                    val lenSq = vx * vx + vy * vy + vz * vz
                    if (lenSq < 144f) continue // Foreground too close to background color to separate

                    val a = ((dr0 * vx + dg0 * vy + db0 * vz) / lenSq).coerceIn(0f, 1f)
                    if (a <= 0.01f) continue
                    val ex = dr0 - a * vx
                    val ey = dg0 - a * vy
                    val ez = db0 - a * vz
                    val res = sqrt((ex * ex + ey * ey + ez * ez) / 3f)
                    // Prefer low collinearity residual and moderate physical alpha
                    val score = res + a * 4.5f
                    if (score < bestScore) {
                        bestScore = score
                        chosenIdx = cIdx
                        chosenAlpha = a
                        chosenRes = res
                    }
                }
                rawAlpha[i] = chosenAlpha
                bestCandIdx[i] = chosenIdx
                residualErr[i] = chosenRes
            }

            // Spatially smooth alpha over 3x3 same-candidate neighbors so fine underneath background
            // texture isn't cancelled out during reverse-alpha unmixing!
            val smoothAlpha = smoothOverlayAlpha3x3(rw, rh, dilatedMask, rawAlpha, bestCandIdx)
            val featherBlend = computeSoftFeatherWeights(rw, rh, coreMask, dilatedMask)

            val isForceUnderneath = fillMode == RemovalFillMode.TRANSPARENT_UNDERNEATH
            val alphaFullCutoff = if (isForceUnderneath) 0.68f else 0.54f
            val alphaMaxCutoff = if (isForceUnderneath) 0.88f else 0.78f
            val resFullCutoff = if (isForceUnderneath) 18f else 12f
            val resMaxCutoff = if (isForceUnderneath) 34f else 25f
            val untouchedThresh = max(4.5f, ringStats.noiseSigma * 1.15f).coerceAtMost(11f)

            for (ry in 0 until rh) {
                val row = ry * rw
                for (rx in 0 until rw) {
                    val i = row + rx
                    val maskW = featherBlend[i]
                    if (maskW <= 0.001f) continue

                    val ir = origR[i]
                    val ig = origG[i]
                    val ib = origB[i]
                    val br = inpaintR[i]
                    val bg = inpaintG[i]
                    val bb = inpaintB[i]

                    // Check if this pixel (and its immediate 3x3 neighborhood) is untouched background
                    // inside a loose finger-brush stroke
                    val maxLocalDiff = max3x3ColorDiff(rx, ry, rw, rh, origR, origG, origB, inpaintR, inpaintG, inpaintB)
                    if (maxLocalDiff <= untouchedThresh && origA[i] >= 240) {
                        // Already clean background underneath loose brush highlight!
                        continue
                    }

                    // Nearby-color fill target (with subtle matched texture)
                    val nearR = (br + texDetailR[i]).coerceIn(0f, 255f)
                    val nearG = (bg + texDetailG[i]).coerceIn(0f, 255f)
                    val nearB = (bb + texDetailB[i]).coerceIn(0f, 255f)

                    val a = smoothAlpha[i]
                    val res = residualErr[i]
                    var transWeight = 0f
                    var recR = nearR
                    var recG = nearG
                    var recB = nearB

                    if (origA[i] in 1..245) {
                        // Actual PNG alpha channel semi-transparency: unpremultiply/recover or fill nearby
                        if (isForceUnderneath && origA[i] > 25) {
                            val af = origA[i] / 255f
                            recR = (ir / af).coerceIn(0f, 255f)
                            recG = (ig / af).coerceIn(0f, 255f)
                            recB = (ib / af).coerceIn(0f, 255f)
                            transWeight = af
                        }
                    } else if (a in 0.015f..alphaMaxCutoff && res < resMaxCutoff) {
                        val fg = candidates[bestCandIdx[i]]
                        val inv = 1f / (1f - a).coerceAtLeast(0.12f)
                        val ur = (ir - a * fg[0]) * inv
                        val ug = (ig - a * fg[1]) * inv
                        val ub = (ib - a * fg[2]) * inv

                        // Check gamut & neighborhood color plausibility so opaque pixels never blow out
                        val gamutOvershoot = maxOf(
                            0f,
                            -ur, ur - 255f,
                            -ug, ug - 255f,
                            -ub, ub - 255f
                        )
                        val rangePad = if (isForceUnderneath) 55f else 36f
                        val rangeOvershoot = maxOf(
                            0f,
                            ringStats.minR - rangePad - ur, ur - (ringStats.maxR + rangePad),
                            ringStats.minG - rangePad - ug, ug - (ringStats.maxG + rangePad),
                            ringStats.minB - rangePad - ub, ub - (ringStats.maxB + rangePad)
                        )

                        if (gamutOvershoot < 28f && rangeOvershoot < 42f) {
                            val wAlpha = when {
                                a <= alphaFullCutoff -> 1f
                                else -> 1f - ((a - alphaFullCutoff) / (alphaMaxCutoff - alphaFullCutoff)).coerceIn(0f, 1f)
                            }
                            val wRes = when {
                                res <= resFullCutoff -> 1f
                                else -> 1f - ((res - resFullCutoff) / (resMaxCutoff - resFullCutoff)).coerceIn(0f, 1f)
                            }
                            val wGamut = (1f - gamutOvershoot / 28f) * (1f - rangeOvershoot / 42f)
                            transWeight = (wAlpha * wRes * wGamut).coerceIn(0f, 1f)
                            recR = ur.coerceIn(0f, 255f)
                            recG = ug.coerceIn(0f, 255f)
                            recB = ub.coerceIn(0f, 255f)
                        }
                    }

                    val targetR = recR * transWeight + nearR * (1f - transWeight)
                    val targetG = recG * transWeight + nearG * (1f - transWeight)
                    val targetB = recB * transWeight + nearB * (1f - transWeight)

                    val fr = (ir * (1f - maskW) + targetR * maskW).roundToInt().coerceIn(0, 255)
                    val fgCol = (ig * (1f - maskW) + targetG * maskW).roundToInt().coerceIn(0, 255)
                    val fb = (ib * (1f - maskW) + targetB * maskW).roundToInt().coerceIn(0, 255)
                    val fa = max(origA[i], ringStats.meanAlpha)
                    outPixels[i] = (fa shl 24) or (fr shl 16) or (fgCol shl 8) or fb
                }
            }
        }

        bitmap.setPixels(outPixels, 0, rw, roiX0, roiY0, rw, rh)
    }

    private fun dilateBooleanMask(mask: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        if (radius <= 0) return mask.copyOf()
        val horiz = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if (mask[row + x]) {
                    val x0 = (x - radius).coerceAtLeast(0)
                    val x1 = (x + radius).coerceAtMost(w - 1)
                    for (nx in x0..x1) horiz[row + nx] = true
                }
            }
        }
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if (horiz[row + x]) {
                    val y0 = (y - radius).coerceAtLeast(0)
                    val y1 = (y + radius).coerceAtMost(h - 1)
                    for (ny in y0..y1) out[ny * w + x] = true
                }
            }
        }
        return out
    }

    /**
     * Multi-layer Fast-Marching / Onion-Peel boundary propagation (Telea-inspired).
     * Returns integer distance field (0 outside mask, >=1 inside mask).
     */
    private fun fastMarchBoundaryFill(
        w: Int,
        h: Int,
        mask: BooleanArray,
        origA: IntArray,
        rBuf: FloatArray,
        gBuf: FloatArray,
        bBuf: FloatArray
    ): IntArray {
        val count = w * h
        val dist = IntArray(count) { -1 }
        val queue = IntArray(count)
        var head = 0
        var tail = 0

        for (i in 0 until count) {
            if (!mask[i] && origA[i] > 16) {
                dist[i] = 0
                queue[tail++] = i
            }
        }

        val dx4 = intArrayOf(-1, 1, 0, 0)
        val dy4 = intArrayOf(0, 0, -1, 1)

        while (head < tail) {
            val curr = queue[head++]
            val cx = curr % w
            val cy = curr / w
            val nextD = dist[curr] + 1
            for (k in 0..3) {
                val nx = cx + dx4[k]
                val ny = cy + dy4[k]
                if (nx in 0 until w && ny in 0 until h) {
                    val ni = ny * w + nx
                    if (dist[ni] == -1) {
                        dist[ni] = nextD
                        queue[tail++] = ni
                    }
                }
            }
        }

        // Propagate known colors inward in exact BFS wave order using a radius-3 directional kernel
        val rad = 3
        for (qIdx in 0 until tail) {
            val idx = queue[qIdx]
            val d = dist[idx]
            if (d <= 0) continue

            val cx = idx % w
            val cy = idx / w

            // Estimate inward normal from distance field
            val dL = if (cx > 0 && dist[idx - 1] >= 0) dist[idx - 1] else d
            val dR = if (cx < w - 1 && dist[idx + 1] >= 0) dist[idx + 1] else d
            val dU = if (cy > 0 && dist[idx - w] >= 0) dist[idx - w] else d
            val dD = if (cy < h - 1 && dist[idx + w] >= 0) dist[idx + w] else d
            var gx = (dR - dL).toFloat()
            var gy = (dD - dU).toFloat()
            val gLen = sqrt(gx * gx + gy * gy)
            if (gLen > 0.01f) {
                gx /= gLen
                gy /= gLen
            }

            var sumW = 0f
            var sumR = 0f
            var sumG = 0f
            var sumB = 0f

            val y0 = (cy - rad).coerceAtLeast(0)
            val y1 = (cy + rad).coerceAtMost(h - 1)
            val x0 = (cx - rad).coerceAtLeast(0)
            val x1 = (cx + rad).coerceAtMost(w - 1)

            for (ny in y0..y1) {
                val nRow = ny * w
                val oy = (cy - ny).toFloat()
                for (nx in x0..x1) {
                    val ni = nRow + nx
                    val nd = dist[ni]
                    if (nd in 0 until d) {
                        val ox = (cx - nx).toFloat()
                        val rSq = ox * ox + oy * oy
                        if (rSq < 0.5f) continue
                        val invLen = 1f / sqrt(rSq)
                        val dirDot = abs((ox * gx + oy * gy) * invLen).coerceAtLeast(0.25f)
                        val layerBonus = 1f / (1f + nd * 0.15f)
                        val wgt = (dirDot * layerBonus) / rSq
                        sumW += wgt
                        sumR += rBuf[ni] * wgt
                        sumG += gBuf[ni] * wgt
                        sumB += bBuf[ni] * wgt
                    }
                }
            }

            if (sumW > 0f) {
                val invW = 1f / sumW
                rBuf[idx] = sumR * invW
                gBuf[idx] = sumG * invW
                bBuf[idx] = sumB * invW
            }
        }
        return dist
    }

    /**
     * Multi-stride Gauss-Seidel harmonic smoothing inside [mask] so large removed objects
     * blend smoothly across all directions without streaks.
     */
    private fun harmonicRelax(
        w: Int,
        h: Int,
        mask: BooleanArray,
        rBuf: FloatArray,
        gBuf: FloatArray,
        bBuf: FloatArray
    ) {
        val strides = intArrayOf(4, 2, 1)
        val itersPerStride = intArrayOf(6, 6, 10)

        for (sIdx in strides.indices) {
            val step = strides[sIdx]
            val iters = itersPerStride[sIdx]
            if (w <= step * 2 || h <= step * 2) continue

            repeat(iters) {
                for (y in step until h - step) {
                    val row = y * w
                    val upRow = (y - step) * w
                    val dnRow = (y + step) * w
                    for (x in step until w - step) {
                        val i = row + x
                        if (!mask[i]) continue
                        val l = i - step
                        val r = i + step
                        val u = upRow + x
                        val d = dnRow + x
                        val ul = upRow + x - step
                        val ur = upRow + x + step
                        val dl = dnRow + x - step
                        val dr = dnRow + x + step

                        rBuf[i] = (rBuf[l] + rBuf[r] + rBuf[u] + rBuf[d]) * 0.175f +
                            (rBuf[ul] + rBuf[ur] + rBuf[dl] + rBuf[dr]) * 0.075f
                        gBuf[i] = (gBuf[l] + gBuf[r] + gBuf[u] + gBuf[d]) * 0.175f +
                            (gBuf[ul] + gBuf[ur] + gBuf[dl] + gBuf[dr]) * 0.075f
                        bBuf[i] = (bBuf[l] + bBuf[r] + bBuf[u] + bBuf[d]) * 0.175f +
                            (bBuf[ul] + bBuf[ur] + bBuf[dl] + bBuf[dr]) * 0.075f
                    }
                }
            }
        }
    }

    private class BoundaryRingStats(
        val minR: Float,
        val maxR: Float,
        val minG: Float,
        val maxG: Float,
        val minB: Float,
        val maxB: Float,
        val noiseSigma: Float,
        val textureSigma: Float,
        val meanAlpha: Int,
        val sampleIndices: IntArray,
        val highFreqR: FloatArray,
        val highFreqG: FloatArray,
        val highFreqB: FloatArray
    )

    private fun computeBoundaryRingStats(
        w: Int,
        h: Int,
        mask: BooleanArray,
        origR: FloatArray,
        origG: FloatArray,
        origB: FloatArray
    ): BoundaryRingStats {
        val count = w * h
        var minR = 255f
        var maxR = 0f
        var minG = 255f
        var maxG = 0f
        var minB = 255f
        var maxB = 0f

        val hfR = FloatArray(count)
        val hfG = FloatArray(count)
        val hfB = FloatArray(count)
        val samples = ArrayList<Int>(256)
        var hfSqSum = 0.0
        var hfCount = 0

        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                if (mask[i]) continue
                val r = origR[i]
                val g = origG[i]
                val b = origB[i]
                if (r < minR) minR = r
                if (r > maxR) maxR = r
                if (g < minG) minG = g
                if (g > maxG) maxG = g
                if (b < minB) minB = b
                if (b > maxB) maxB = b

                // Check if all 3x3 neighbors are unmasked so high-frequency grain is uncontaminated
                if (!mask[i - 1] && !mask[i + 1] && !mask[i - w] && !mask[i + w]) {
                    val avgR = (origR[i - 1] + origR[i + 1] + origR[i - w] + origR[i + w] + r) * 0.2f
                    val avgG = (origG[i - 1] + origG[i + 1] + origG[i - w] + origG[i + w] + g) * 0.2f
                    val avgB = (origB[i - 1] + origB[i + 1] + origB[i - w] + origB[i + w] + b) * 0.2f
                    val dr = r - avgR
                    val dg = g - avgG
                    val db = b - avgB
                    hfR[i] = dr
                    hfG[i] = dg
                    hfB[i] = db
                    hfSqSum += (dr * dr + dg * dg + db * db) / 3.0
                    hfCount++
                    samples.add(i)
                }
            }
        }

        if (minR > maxR) {
            minR = 0f; maxR = 255f
            minG = 0f; maxG = 255f
            minB = 0f; maxB = 255f
        }
        val sigma = if (hfCount > 0) sqrt(hfSqSum / hfCount).toFloat() else 2f
        return BoundaryRingStats(
            minR = minR, maxR = maxR,
            minG = minG, maxG = maxG,
            minB = minB, maxB = maxB,
            noiseSigma = sigma.coerceIn(1.5f, 14f),
            textureSigma = sigma,
            meanAlpha = 255,
            sampleIndices = samples.toIntArray(),
            highFreqR = hfR,
            highFreqG = hfG,
            highFreqB = hfB
        )
    }

    /**
     * Transfers subtle nearby clean texture detail into the filled mask so textured photos
     * (skin, foliage, fabric, film grain) don't look artificially flat after removing an opaque icon.
     */
    private fun synthesizeNearbyTextureDetail(
        w: Int,
        h: Int,
        mask: BooleanArray,
        dist: IntArray,
        stats: BoundaryRingStats,
        origR: FloatArray,
        origG: FloatArray,
        origB: FloatArray,
        baseR: FloatArray,
        baseG: FloatArray,
        baseB: FloatArray,
        outTexR: FloatArray,
        outTexG: FloatArray,
        outTexB: FloatArray
    ) {
        val samples = stats.sampleIndices
        val nSamples = samples.size
        if (nSamples == 0) return

        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                if (!mask[i]) continue
                val d = dist[i].coerceAtLeast(1)
                // Coherent spatial hash tiling into clean nearby boundary samples, picking best color match among 4 candidates
                val baseHash = ((x * 73856093) xor (y * 19349663)) and 0x7FFFFFFF
                var bestIdx = samples[baseHash % nSamples]
                var bestColorDiff = Float.MAX_VALUE
                for (k in 0..3) {
                    val cand = samples[(baseHash + k * 997) % nSamples]
                    val cd = abs(origR[cand] - baseR[i]) + abs(origG[cand] - baseG[i]) + abs(origB[cand] - baseB[i])
                    if (cd < bestColorDiff) {
                        bestColorDiff = cd
                        bestIdx = cand
                    }
                }
                val gain = (0.75f / (1f + d * 0.015f)).coerceIn(0.25f, 0.75f)
                outTexR[i] = (stats.highFreqR[bestIdx] * gain).coerceIn(-22f, 22f)
                outTexG[i] = (stats.highFreqG[bestIdx] * gain).coerceIn(-22f, 22f)
                outTexB[i] = (stats.highFreqB[bestIdx] * gain).coerceIn(-22f, 22f)
            }
        }
    }

    private fun estimateDominantOverlayTint(
        count: Int,
        solidMask: BooleanArray,
        origR: FloatArray,
        origG: FloatArray,
        origB: FloatArray,
        baseR: FloatArray,
        baseG: FloatArray,
        baseB: FloatArray
    ): FloatArray? {
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        var wSum = 0.0
        for (i in 0 until count) {
            if (!solidMask[i]) continue
            val dr = origR[i] - baseR[i]
            val dg = origG[i] - baseG[i]
            val db = origB[i] - baseB[i]
            val mag = sqrt((dr * dr + dg * dg + db * db) / 3f)
            if (mag > 12f) {
                // Project along deviation ray toward gamut boundary to estimate pure overlay color
                val rayScale = findGamutBoundaryScale(baseR[i], baseG[i], baseB[i], dr, dg, db)
                val estR = (baseR[i] + dr * rayScale).coerceIn(0f, 255f)
                val estG = (baseG[i] + dg * rayScale).coerceIn(0f, 255f)
                val estB = (baseB[i] + db * rayScale).coerceIn(0f, 255f)
                val w = mag.toDouble()
                sumR += estR * w
                sumG += estG * w
                sumB += estB * w
                wSum += w
            }
        }
        if (wSum < 20.0) return null
        return floatArrayOf(
            (sumR / wSum).toFloat(),
            (sumG / wSum).toFloat(),
            (sumB / wSum).toFloat()
        )
    }

    private fun findGamutBoundaryScale(
        br: Float, bg: Float, bb: Float,
        dr: Float, dg: Float, db: Float
    ): Float {
        var maxScale = 4f
        if (dr > 1f) maxScale = min(maxScale, (255f - br) / dr)
        else if (dr < -1f) maxScale = min(maxScale, -br / dr)
        if (dg > 1f) maxScale = min(maxScale, (255f - bg) / dg)
        else if (dg < -1f) maxScale = min(maxScale, -bg / dg)
        if (db > 1f) maxScale = min(maxScale, (255f - bb) / db)
        else if (db < -1f) maxScale = min(maxScale, -bb / db)
        return maxScale.coerceIn(1f, 4f)
    }

    private fun buildCandidateForegrounds(dominantTint: FloatArray?): Array<FloatArray> {
        val white = floatArrayOf(255f, 255f, 255f)
        val black = floatArrayOf(0f, 0f, 0f)
        val lightGray = floatArrayOf(220f, 220f, 224f)
        return if (dominantTint != null) {
            arrayOf(white, black, lightGray, dominantTint)
        } else {
            arrayOf(white, black, lightGray)
        }
    }

    private fun smoothOverlayAlpha3x3(
        w: Int,
        h: Int,
        mask: BooleanArray,
        rawAlpha: FloatArray,
        candIdx: IntArray
    ): FloatArray {
        val out = rawAlpha.copyOf()
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                if (!mask[i]) continue
                val c = candIdx[i]
                val centerA = rawAlpha[i]
                if (centerA <= 0.01f) continue
                var sum = centerA * 2f
                var wgt = 2f
                for (dy in -1..1) {
                    val nr = (y + dy) * w
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val ni = nr + (x + dx)
                        if (mask[ni] && candIdx[ni] == c && rawAlpha[ni] > 0.01f) {
                            sum += rawAlpha[ni]
                            wgt += 1f
                        }
                    }
                }
                out[i] = sum / wgt
            }
        }
        return out
    }

    private fun max3x3ColorDiff(
        cx: Int, cy: Int, w: Int, h: Int,
        origR: FloatArray, origG: FloatArray, origB: FloatArray,
        baseR: FloatArray, baseG: FloatArray, baseB: FloatArray
    ): Float {
        var maxDiff = 0f
        val y0 = (cy - 1).coerceAtLeast(0)
        val y1 = (cy + 1).coerceAtMost(h - 1)
        val x0 = (cx - 1).coerceAtLeast(0)
        val x1 = (cx + 1).coerceAtMost(w - 1)
        for (y in y0..y1) {
            val r = y * w
            for (x in x0..x1) {
                val i = r + x
                val dr = origR[i] - baseR[i]
                val dg = origG[i] - baseG[i]
                val db = origB[i] - baseB[i]
                val d = sqrt((dr * dr + dg * dg + db * db) / 3f)
                if (d > maxDiff) maxDiff = d
            }
        }
        return maxDiff
    }

    private fun computeSoftFeatherWeights(
        w: Int,
        h: Int,
        coreMask: BooleanArray,
        dilatedMask: BooleanArray
    ): FloatArray {
        val count = w * h
        val raw = FloatArray(count)
        for (i in 0 until count) {
            raw[i] = when {
                coreMask[i] -> 1f
                dilatedMask[i] -> 0.5f
                else -> 0f
            }
        }
        // Two 3x3 smoothing passes strictly in the outer feather band (outside coreMask)
        // so 100% of the highlighted icon + inner halo is completely replaced while the outer edge melts invisibly
        var cur = raw
        repeat(2) {
            val next = cur.copyOf()
            for (y in 0 until h) {
                val y0 = (y - 1).coerceAtLeast(0)
                val y1 = (y + 1).coerceAtMost(h - 1)
                for (x in 0 until w) {
                    val i = y * w + x
                    if (coreMask[i]) {
                        next[i] = 1f
                        continue
                    }
                    if (!dilatedMask[i]) {
                        next[i] = 0f
                        continue
                    }
                    val x0 = (x - 1).coerceAtLeast(0)
                    val x1 = (x + 1).coerceAtMost(w - 1)
                    var sum = 0f
                    var cnt = 0
                    for (ny in y0..y1) {
                        val nr = ny * w
                        for (nx in x0..x1) {
                            sum += cur[nr + nx]
                            cnt++
                        }
                    }
                    next[i] = (sum / cnt).coerceIn(0f, 1f)
                }
            }
            cur = next
        }
        return cur
    }
}
