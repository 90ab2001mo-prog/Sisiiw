package com.example.capture

import android.graphics.Bitmap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Thread-safe double buffer holding the latest RGBA_8888 screen frame.
 * Writing alternates between slot 0 and slot 1 so the VisionEngine can safely
 * snapshot the active frame without blocking the MediaProjection capture thread.
 */
class FrameBuffer {
    private val slots = arrayOfNulls<Bitmap>(2)
    private val activeIndex = AtomicInteger(-1)
    private val lock = Any()

    val frameTimestampMs = AtomicLong(0L)
    val frameSequence = AtomicLong(0L)

    private val _isCapturing = MutableStateFlow(false)
    val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

    private val _lastResolution = MutableStateFlow(0 to 0)
    val lastResolution: StateFlow<Pair<Int, Int>> = _lastResolution.asStateFlow()

    fun setCapturing(active: Boolean) {
        _isCapturing.value = active
        if (!active) {
            clear()
        }
    }

    fun writeFrame(source: Bitmap) {
        synchronized(lock) {
            val currentIdx = activeIndex.get()
            val nextIdx = if (currentIdx == 0) 1 else 0
            val existing = slots[nextIdx]
            if (existing == null || existing.isRecycled ||
                existing.width != source.width || existing.height != source.height
            ) {
                existing?.recycle()
                slots[nextIdx] = source.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                val target = slots[nextIdx]
                if (target != null && target.isMutable) {
                    val canvas = android.graphics.Canvas(target)
                    canvas.drawBitmap(source, 0f, 0f, null)
                } else {
                    target?.recycle()
                    slots[nextIdx] = source.copy(Bitmap.Config.ARGB_8888, false)
                }
            }
            activeIndex.set(nextIdx)
            frameTimestampMs.set(System.currentTimeMillis())
            frameSequence.incrementAndGet()
            _lastResolution.value = source.width to source.height
        }
    }

    /**
     * Returns an immutable safe copy of the newest frame for off-thread processing.
     */
    fun snapshot(): Bitmap? {
        synchronized(lock) {
            val idx = activeIndex.get()
            if (idx < 0) return null
            val bmp = slots[idx] ?: return null
            if (bmp.isRecycled) return null
            return bmp.copy(Bitmap.Config.ARGB_8888, false)
        }
    }

    fun clear() {
        synchronized(lock) {
            activeIndex.set(-1)
            for (i in slots.indices) {
                slots[i]?.recycle()
                slots[i] = null
            }
            frameTimestampMs.set(0L)
            _lastResolution.value = 0 to 0
        }
    }
}
