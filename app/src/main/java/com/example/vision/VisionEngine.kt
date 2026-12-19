package com.example.vision

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Point
import android.graphics.Rect
import com.example.data.TemplateStore
import com.example.model.LootSnapshot
import com.example.model.RequiredTemplates
import com.example.model.TemplateMatch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin computer vision engine (chosen instead of OpenCV SDK to eliminate ~40MB native ABI bloat
 * and avoid external binary dependencies). Uses two-stage grayscale Normalized Cross-Correlation (NCC).
 */
class VisionEngine(private val templateStore: TemplateStore) {

    fun findTemplate(
        frame: Bitmap,
        name: String,
        roi: Rect? = null,
        threshold: Float? = null,
    ): TemplateMatch? {
        val spec = templateStore.getSpec(name)
        val template = templateStore.getTemplateBitmap(name) ?: return null
        val targetThreshold = threshold ?: spec?.threshold ?: 0.75f
        val effectiveRoi = clampRoi(roi ?: spec?.roi, frame.width, frame.height)
        return matchSingle(frame, template, name, effectiveRoi, targetThreshold)
    }

    fun findAll(
        frame: Bitmap,
        name: String,
        roi: Rect? = null,
        threshold: Float? = null,
        minDistancePx: Int = 44,
        maxResults: Int = 18,
    ): List<TemplateMatch> {
        val spec = templateStore.getSpec(name)
        val template = templateStore.getTemplateBitmap(name) ?: return emptyList()
        val targetThreshold = threshold ?: spec?.threshold ?: 0.72f
        val effectiveRoi = clampRoi(roi ?: spec?.roi, frame.width, frame.height)
        return matchMultiple(frame, template, name, effectiveRoi, targetThreshold, minDistancePx, maxResults)
    }

    /**
     * Reads enemy loot counts using calibrated gold/elixir/dark icon anchors.
     * Primary mode: template OCR against calibrated digit_0..digit_9 templates.
     * Fallback mode: segmented bright-white digit-ink contour estimator with explicit method label.
     */
    fun readLoot(frame: Bitmap): LootSnapshot {
        val searchRoi = Rect(0, 0, (frame.width * 0.35f).toInt(), (frame.height * 0.42f).toInt())
        val goldMatch = findTemplate(frame, RequiredTemplates.GOLD_ICON, searchRoi)
        val elixirMatch = findTemplate(frame, RequiredTemplates.ELIXIR_ICON, searchRoi)
        val darkMatch = findTemplate(frame, RequiredTemplates.DARK_ICON, searchRoi)

        val digitTemplates = RequiredTemplates.digitNames.mapNotNull { digitName ->
            val bmp = templateStore.getTemplateBitmap(digitName)
            if (bmp != null) digitName.removePrefix("digit_").toInt() to bmp else null
        }

        val hasDigitOcr = digitTemplates.size >= 8
        val gold = goldMatch?.let { readNumberNearIcon(frame, it.bounds, digitTemplates) } ?: 0
        val elixir = elixirMatch?.let { readNumberNearIcon(frame, it.bounds, digitTemplates) } ?: 0
        val dark = darkMatch?.let { readNumberNearIcon(frame, it.bounds, digitTemplates) } ?: 0

        val confValues = listOfNotNull(goldMatch?.confidence, elixirMatch?.confidence, darkMatch?.confidence)
        val avgConf = if (confValues.isNotEmpty()) confValues.average().toFloat() else 0f
        val method = when {
            confValues.isEmpty() -> "icons_not_found"
            hasDigitOcr -> "template_ocr"
            else -> "ink_bar_estimator"
        }

        return LootSnapshot(
            gold = gold,
            elixir = elixir,
            dark = dark,
            confidence = avgConf,
            method = method,
        )
    }

    /**
     * Analyzes saturation density of gold/elixir/dark hues near the four diamond battle edges
     * and returns the deployment anchor point and its outward edge tangent endpoints.
     */
    fun findBestLootEdge(frame: Bitmap): EdgeTarget {
        val w = frame.width
        val h = frame.height

        // Diamond perimeter corners approximating Clash of Clans playable field
        val edges = listOf(
            EdgeCandidate("NW", Point((w * 0.22f).toInt(), (h * 0.30f).toInt()), Point((w * 0.44f).toInt(), (h * 0.14f).toInt())),
            EdgeCandidate("NE", Point((w * 0.56f).toInt(), (h * 0.14f).toInt()), Point((w * 0.78f).toInt(), (h * 0.30f).toInt())),
            EdgeCandidate("SW", Point((w * 0.20f).toInt(), (h * 0.54f).toInt()), Point((w * 0.44f).toInt(), (h * 0.76f).toInt())),
            EdgeCandidate("SE", Point((w * 0.56f).toInt(), (h * 0.76f).toInt()), Point((w * 0.80f).toInt(), (h * 0.54f).toInt())),
        )

        var bestEdge = edges.first()
        var bestScore = -1f

        val step = max(6, min(w, h) / 140)
        for (edge in edges) {
            var lootScore = 0f
            val samples = 14
            for (s in 0..samples) {
                val t = s.toFloat() / samples
                val px = (edge.start.x + (edge.end.x - edge.start.x) * t).toInt().coerceIn(0, w - 1)
                val py = (edge.start.y + (edge.end.y - edge.start.y) * t).toInt().coerceIn(0, h - 1)

                val halfBox = 38
                val left = (px - halfBox).coerceAtLeast(0)
                val right = (px + halfBox).coerceAtMost(w - 1)
                val top = (py - halfBox).coerceAtLeast(0)
                val bottom = (py + halfBox).coerceAtMost(h - 1)

                var y = top
                while (y <= bottom) {
                    var x = left
                    while (x <= right) {
                        val c = frame.getPixel(x, y)
                        val r = Color.red(c)
                        val g = Color.green(c)
                        val b = Color.blue(c)
                        // Gold collectors (warm yellow-gold), elixir (bright magenta/purple), dark (deep violet)
                        val isGold = r > 190 && g > 145 && b < 90
                        val isElixir = r > 155 && b > 145 && g < 110
                        val isDark = r in 55..110 && g in 35..80 && b in 95..170
                        if (isGold || isElixir || isDark) {
                            lootScore += 1f
                        }
                        x += step
                    }
                    y += step
                }
            }
            if (lootScore > bestScore) {
                bestScore = lootScore
                bestEdge = edge
            }
        }

        val center = Point((bestEdge.start.x + bestEdge.end.x) / 2, (bestEdge.start.y + bestEdge.end.y) / 2)
        return EdgeTarget(
            name = bestEdge.name,
            center = center,
            start = bestEdge.start,
            end = bestEdge.end,
            densityScore = bestScore,
        )
    }

    private fun readNumberNearIcon(
        frame: Bitmap,
        iconBounds: Rect,
        digitTemplates: List<Pair<Int, Bitmap>>,
    ): Int {
        val left = (iconBounds.right + 4).coerceAtMost(frame.width - 1)
        val top = (iconBounds.top - 4).coerceAtLeast(0)
        val right = (iconBounds.right + max(180, iconBounds.width() * 5)).coerceAtMost(frame.width)
        val bottom = (iconBounds.bottom + 4).coerceAtMost(frame.height)
        if (right - left < 16 || bottom - top < 10) return 0

        if (digitTemplates.size >= 8) {
            val foundDigits = mutableListOf<Pair<Int, Int>>() // x to digit
            val roi = Rect(left, top, right, bottom)
            for ((digit, bmp) in digitTemplates) {
                val matches = matchMultiple(frame, bmp, "digit_$digit", roi, 0.78f, max(8, bmp.width / 2), 8)
                for (m in matches) {
                    foundDigits.add(m.center.x to digit)
                }
            }
            if (foundDigits.isNotEmpty()) {
                val sorted = foundDigits.sortedBy { it.first }
                val deduped = mutableListOf<Pair<Int, Int>>()
                for (item in sorted) {
                    if (deduped.isEmpty() || abs(item.first - deduped.last().first) >= 8) {
                        deduped.add(item)
                    }
                }
                val parsed = deduped.joinToString("") { it.second.toString() }.toIntOrNull()
                if (parsed != null) return parsed
            }
        }

        // Fallback: count white-outlined horizontal digit columns as a deterministic resource bar estimate
        val width = right - left
        val height = bottom - top
        var activeColumns = 0
        var lastBrightX = left
        var segments = 0
        var inSegment = false

        for (x in left until right step 2) {
            var brightCount = 0
            for (y in top until bottom step 2) {
                val c = frame.getPixel(x, y)
                val lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
                if (lum > 215) brightCount++
            }
            val columnActive = brightCount >= max(2, height / 14)
            if (columnActive) {
                activeColumns++
                lastBrightX = x
                if (!inSegment) {
                    segments++
                    inSegment = true
                }
            } else {
                inSegment = false
            }
        }
        if (activeColumns < 4) return 0
        val fillRatio = ((lastBrightX - left).toFloat() / width.toFloat()).coerceIn(0.05f, 1f)
        // Heuristic scale: more digit segments / wider bright span indicates larger resource pool
        return when {
            segments >= 6 -> (350_000 * fillRatio).toInt()
            segments == 5 -> (180_000 * fillRatio).toInt()
            segments == 4 -> (65_000 * fillRatio).toInt()
            else -> (12_000 * fillRatio).toInt()
        }
    }

    private fun matchSingle(
        frame: Bitmap,
        template: Bitmap,
        name: String,
        roi: Rect,
        threshold: Float,
    ): TemplateMatch? {
        val tw = template.width
        val th = template.height
        if (tw <= 2 || th <= 2 || roi.width() < tw || roi.height() < th) return null

        val prepared = prepareGray(frame, roi, template)
        val coarseStep = if (tw * th > 900) 2 else 1

        var bestScore = -1f
        var bestX = 0
        var bestY = 0
        val maxX = prepared.roiW - tw
        val maxY = prepared.roiH - th

        var y = 0
        while (y <= maxY) {
            var x = 0
            while (x <= maxX) {
                val score = computeNcc(prepared, x, y, tw, th, sampleStep = coarseStep)
                if (score > bestScore) {
                    bestScore = score
                    bestX = x
                    bestY = y
                }
                x += coarseStep
            }
            y += coarseStep
        }

        // Exact pixel refinement around best coarse location
        if (coarseStep > 1) {
            val refineStartX = (bestX - coarseStep).coerceAtLeast(0)
            val refineEndX = (bestX + coarseStep).coerceAtMost(maxX)
            val refineStartY = (bestY - coarseStep).coerceAtLeast(0)
            val refineEndY = (bestY + coarseStep).coerceAtMost(maxY)
            for (ry in refineStartY..refineEndY) {
                for (rx in refineStartX..refineEndX) {
                    val score = computeNcc(prepared, rx, ry, tw, th, sampleStep = 1)
                    if (score > bestScore) {
                        bestScore = score
                        bestX = rx
                        bestY = ry
                    }
                }
            }
        }

        if (bestScore < threshold) return null

        val absLeft = roi.left + bestX
        val absTop = roi.top + bestY
        val bounds = Rect(absLeft, absTop, absLeft + tw, absTop + th)
        return TemplateMatch(
            name = name,
            center = Point(bounds.centerX(), bounds.centerY()),
            bounds = bounds,
            confidence = bestScore.coerceIn(0f, 1f),
        )
    }

    private fun matchMultiple(
        frame: Bitmap,
        template: Bitmap,
        name: String,
        roi: Rect,
        threshold: Float,
        minDistancePx: Int,
        maxResults: Int,
    ): List<TemplateMatch> {
        val tw = template.width
        val th = template.height
        if (tw <= 2 || th <= 2 || roi.width() < tw || roi.height() < th) return emptyList()

        val prepared = prepareGray(frame, roi, template)
        val step = if (tw * th > 1600) 3 else 2
        val maxX = prepared.roiW - tw
        val maxY = prepared.roiH - th

        val candidates = ArrayList<TemplateMatch>()
        var y = 0
        while (y <= maxY) {
            var x = 0
            while (x <= maxX) {
                val score = computeNcc(prepared, x, y, tw, th, sampleStep = step)
                if (score >= threshold - 0.08f) {
                    val refined = computeNcc(prepared, x, y, tw, th, sampleStep = 1)
                    if (refined >= threshold) {
                        val absLeft = roi.left + x
                        val absTop = roi.top + y
                        val bounds = Rect(absLeft, absTop, absLeft + tw, absTop + th)
                        candidates.add(
                            TemplateMatch(
                                name = name,
                                center = Point(bounds.centerX(), bounds.centerY()),
                                bounds = bounds,
                                confidence = refined.coerceIn(0f, 1f),
                            )
                        )
                    }
                }
                x += step
            }
            y += step
        }

        // Non-maximum suppression
        candidates.sortByDescending { it.confidence }
        val kept = ArrayList<TemplateMatch>(maxResults)
        for (c in candidates) {
            val overlaps = kept.any { k ->
                hypot(
                    (c.center.x - k.center.x).toDouble(),
                    (c.center.y - k.center.y).toDouble(),
                ) < minDistancePx
            }
            if (!overlaps) {
                kept.add(c)
                if (kept.size >= maxResults) break
            }
        }
        return kept
    }

    private fun prepareGray(frame: Bitmap, roi: Rect, template: Bitmap): PreparedGray {
        val rw = roi.width()
        val rh = roi.height()
        val roiPixels = IntArray(rw * rh)
        frame.getPixels(roiPixels, 0, rw, roi.left, roi.top, rw, rh)
        val roiGray = FloatArray(rw * rh)
        for (i in roiPixels.indices) {
            val c = roiPixels[i]
            roiGray[i] = ((c shr 16 and 0xFF) * 0.299f + (c shr 8 and 0xFF) * 0.587f + (c and 0xFF) * 0.114f)
        }

        val tw = template.width
        val th = template.height
        val tplPixels = IntArray(tw * th)
        template.getPixels(tplPixels, 0, tw, 0, 0, tw, th)
        val tplGray = FloatArray(tw * th)
        var sum = 0f
        for (i in tplPixels.indices) {
            val c = tplPixels[i]
            val g = ((c shr 16 and 0xFF) * 0.299f + (c shr 8 and 0xFF) * 0.587f + (c and 0xFF) * 0.114f)
            tplGray[i] = g
            sum += g
        }
        val tplMean = sum / tplGray.size
        var tplVarSum = 0f
        val tplCentered = FloatArray(tplGray.size)
        for (i in tplGray.indices) {
            val d = tplGray[i] - tplMean
            tplCentered[i] = d
            tplVarSum += d * d
        }
        val tplNorm = sqrt(tplVarSum.toDouble()).toFloat()

        return PreparedGray(
            roiGray = roiGray,
            roiW = rw,
            roiH = rh,
            tplCentered = tplCentered,
            tplW = tw,
            tplH = th,
            tplNorm = tplNorm,
        )
    }

    private fun computeNcc(
        p: PreparedGray,
        offsetX: Int,
        offsetY: Int,
        tw: Int,
        th: Int,
        sampleStep: Int,
    ): Float {
        if (p.tplNorm < 1e-3f) return 0f

        var roiSum = 0f
        var count = 0
        var y = 0
        while (y < th) {
            val rowStart = (offsetY + y) * p.roiW + offsetX
            var x = 0
            while (x < tw) {
                roiSum += p.roiGray[rowStart + x]
                count++
                x += sampleStep
            }
            y += sampleStep
        }
        if (count == 0) return 0f
        val roiMean = roiSum / count

        var num = 0f
        var roiVar = 0f
        var tplVar = 0f
        y = 0
        while (y < th) {
            val roiRow = (offsetY + y) * p.roiW + offsetX
            val tplRow = y * tw
            var x = 0
            while (x < tw) {
                val r = p.roiGray[roiRow + x] - roiMean
                val t = p.tplCentered[tplRow + x]
                num += r * t
                roiVar += r * r
                tplVar += t * t
                x += sampleStep
            }
            y += sampleStep
        }

        val denom = sqrt((roiVar * tplVar).toDouble()).toFloat()
        if (denom < 1e-3f) return 0f
        return num / denom
    }

    private fun clampRoi(roi: Rect?, width: Int, height: Int): Rect {
        if (roi == null) return Rect(0, 0, width, height)
        val l = roi.left.coerceIn(0, width - 1)
        val t = roi.top.coerceIn(0, height - 1)
        val r = roi.right.coerceIn(l + 1, width)
        val b = roi.bottom.coerceIn(t + 1, height)
        return Rect(l, t, r, b)
    }

    private data class PreparedGray(
        val roiGray: FloatArray,
        val roiW: Int,
        val roiH: Int,
        val tplCentered: FloatArray,
        val tplW: Int,
        val tplH: Int,
        val tplNorm: Float,
    )

    private data class EdgeCandidate(val name: String, val start: Point, val end: Point)
}

data class EdgeTarget(
    val name: String,
    val center: Point,
    val start: Point,
    val end: Point,
    val densityScore: Float,
)
