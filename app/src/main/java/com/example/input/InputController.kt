package com.example.input

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Point
import android.graphics.Rect
import android.media.AudioManager
import android.os.PowerManager
import com.example.engine.BotLogger
import com.example.model.BotSettings
import com.example.model.BotState
import com.example.model.LogLevel
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay

/**
 * High-level human-like gesture controller enforcing:
 * - Random 5–10 px jitter inside detected button bounds
 * - Random 250–900 ms delay between taps (configurable in DataStore)
 * - No identical consecutive coordinates
 * - Safety guards: lock screen, screen off, phone call, foreground package
 */
class InputController(
    private val context: Context,
    private val logger: BotLogger,
) {
    private var lastTapX: Int = -1
    private var lastTapY: Int = -1
    private var lastTapTimeMs: Long = 0L

    fun isSafeToInteract(targetPackage: String, requireForeground: Boolean = true): SafetyCheck {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!powerManager.isInteractive) {
            return SafetyCheck(false, "الشاشة مطفأة")
        }
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (keyguard.isKeyguardLocked) {
            return SafetyCheck(false, "شاشة القفل مفعّلة")
        }
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (audio.mode == AudioManager.MODE_IN_CALL ||
            audio.mode == AudioManager.MODE_RINGTONE ||
            audio.mode == AudioManager.MODE_IN_COMMUNICATION
        ) {
            return SafetyCheck(false, "توجد مكالمة صوتية نشطة")
        }
        if (BotAccessibilityService.instance == null) {
            return SafetyCheck(false, "خدمة إمكانية الوصول غير متصلة")
        }
        if (requireForeground) {
            val fg = BotAccessibilityService.foregroundPackage.value
            if (fg.isNotEmpty() && fg != targetPackage) {
                return SafetyCheck(false, "اللعبة ليست في المقدمة ($fg)")
            }
        }
        return SafetyCheck(true, null)
    }

    suspend fun tapBounds(
        bounds: Rect,
        settings: BotSettings,
        state: BotState,
        reason: String,
        confidence: Float? = null,
    ): Boolean {
        val jitterRadius = Random.nextInt(5, 11) // 5–10 px random offset
        val angle = Random.nextDouble(0.0, Math.PI * 2.0)
        val rawX = bounds.centerX() + (cos(angle) * jitterRadius).toInt()
        val rawY = bounds.centerY() + (sin(angle) * jitterRadius).toInt()

        val safeX = rawX.coerceIn(bounds.left + 2, (bounds.right - 2).coerceAtLeast(bounds.left + 2))
        val safeY = rawY.coerceIn(bounds.top + 2, (bounds.bottom - 2).coerceAtLeast(bounds.top + 2))

        return tapPoint(Point(safeX, safeY), settings, state, reason, confidence)
    }

    suspend fun tapPoint(
        point: Point,
        settings: BotSettings,
        state: BotState,
        reason: String,
        confidence: Float? = null,
        intervalScale: Float = 1.0f,
    ): Boolean {
        val safety = isSafeToInteract(settings.targetPackageName)
        if (!safety.allowed) {
            logger.log(state, "إلغاء النقر ($reason): ${safety.reason}", LogLevel.WARN, confidence)
            return false
        }

        // Guarantee we never tap identical coordinates twice consecutively
        var finalX = point.x
        var finalY = point.y
        if (abs(finalX - lastTapX) < 3 && abs(finalY - lastTapY) < 3) {
            val shiftX = if (Random.nextBoolean()) Random.nextInt(5, 11) else -Random.nextInt(5, 11)
            val shiftY = if (Random.nextBoolean()) Random.nextInt(5, 11) else -Random.nextInt(5, 11)
            finalX = (finalX + shiftX).coerceAtLeast(10)
            finalY = (finalY + shiftY).coerceAtLeast(10)
        }

        enforceHumanDelay(settings, intervalScale)

        val svc = BotAccessibilityService.instance ?: return false
        val durationMs = Random.nextLong(42L, 85L)
        val ok = svc.performTap(finalX.toFloat(), finalY.toFloat(), durationMs)
        if (ok) {
            lastTapX = finalX
            lastTapY = finalY
            lastTapTimeMs = System.currentTimeMillis()
            logger.log(
                state,
                "نقر: $reason عند ($finalX, $finalY)",
                LogLevel.ACTION,
                confidence,
            )
        } else {
            logger.log(state, "فشل تنفيذ النقرة: $reason", LogLevel.WARN, confidence)
        }
        return ok
    }

    suspend fun swipe(
        start: Point,
        end: Point,
        settings: BotSettings,
        state: BotState,
        reason: String,
    ): Boolean {
        val safety = isSafeToInteract(settings.targetPackageName)
        if (!safety.allowed) {
            logger.log(state, "إلغاء السحب ($reason): ${safety.reason}", LogLevel.WARN)
            return false
        }
        enforceHumanDelay(settings, 1.0f)
        val svc = BotAccessibilityService.instance ?: return false
        val duration = Random.nextLong(260L, 480L)
        val ok = svc.performSwipe(
            start.x.toFloat(),
            start.y.toFloat(),
            end.x.toFloat(),
            end.y.toFloat(),
            duration,
        )
        if (ok) {
            lastTapTimeMs = System.currentTimeMillis()
            logger.log(state, "سحب: $reason", LogLevel.ACTION)
        }
        return ok
    }

    private suspend fun enforceHumanDelay(settings: BotSettings, scale: Float) {
        val minMs = (settings.tapDelayMinMs * scale).toInt().coerceAtLeast(150)
        val maxMs = (settings.tapDelayMaxMs * scale).toInt().coerceAtLeast(minMs + 50)
        val targetGap = Random.nextInt(minMs, maxMs + 1).toLong()
        val elapsed = System.currentTimeMillis() - lastTapTimeMs
        val waitMs = targetGap - elapsed
        if (waitMs > 0L) {
            delay(waitMs)
        }
    }

    data class SafetyCheck(val allowed: Boolean, val reason: String?)
}
