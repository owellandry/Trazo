package com.trazo.engine

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class WorkingBufferSpec(
    val bufferWidth: Int,
    val bufferHeight: Int,
    val scaleFromNative: Float,
    val estimatedBufferMb: Float,
    val nativeUncompressedMb: Float,
    val isDownsampledForSafety: Boolean
)

data class MemoryTelemetry(
    val usedHeapMb: Int,
    val maxHeapMb: Int,
    val workingSpec: WorkingBufferSpec,
    val journalSizeKb: Float
) {
    val heapUsageFraction: Float
        get() = if (maxHeapMb > 0) (usedHeapMb.toFloat() / maxHeapMb.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Prevents OutOfMemoryError crashes on large-format canvases (3000x4000, 4096x4096, etc.)
 * by sizing live interactive backing bitmaps to a safe fraction of the runtime JVM heap
 * while preserving full native-resolution coordinates inside the stroke journal.
 */
object MemoryBudgetManager {

    private const val BYTES_PER_PIXEL = 4L // ARGB_8888

    fun computeWorkingBuffer(nativeWidth: Int, nativeHeight: Int): WorkingBufferSpec {
        val runtime = Runtime.getRuntime()
        val maxHeapBytes = runtime.maxMemory().coerceAtLeast(128L * 1024L * 1024L)

        // On Android 8+, Bitmap pixels live in native memory, not the Java heap. Keep a
        // bounded working-buffer budget that can hold common 4K canvases at native resolution.
        // Older Android releases keep bitmap pixels on the Java heap, so use a heap-relative cap.
        val mb = 1024L * 1024L
        val maxSafeBufferBytes = if (android.os.Build.VERSION.SDK_INT >= 26) {
            72L * mb
        } else {
            min(maxHeapBytes / 6L, 32L * mb)
        }
        val nativeBytes = nativeWidth.toLong() * nativeHeight.toLong() * BYTES_PER_PIXEL

        var scale = 1.0f
        if (nativeBytes > maxSafeBufferBytes) {
            val memScale = sqrt(maxSafeBufferBytes.toDouble() / nativeBytes.toDouble()).toFloat()
            scale = min(scale, memScale)
        }

        scale = scale.coerceIn(0.25f, 1.0f)
        val bw = max(256, (nativeWidth * scale).toInt())
        val bh = max(256, (nativeHeight * scale).toInt())
        val actualScale = bw.toFloat() / nativeWidth.toFloat()

        return WorkingBufferSpec(
            bufferWidth = bw,
            bufferHeight = bh,
            scaleFromNative = actualScale,
            estimatedBufferMb = (bw.toLong() * bh.toLong() * BYTES_PER_PIXEL) / (1024f * 1024f),
            nativeUncompressedMb = nativeBytes / (1024f * 1024f),
            isDownsampledForSafety = actualScale < 0.99f
        )
    }

    /**
     * Computes maximum safe pixel scale for high-resolution PNG export without OOM.
     */
    fun computeMaxSafeExportScale(nativeWidth: Int, nativeHeight: Int, requestedScale: Float): Float {
        val runtime = Runtime.getRuntime()
        val freeBytes = (runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory())).coerceAtLeast(32L * 1024L * 1024L)
        // Reserve room for ARGB_8888 output + layer saveLayer buffer (~45% of available headroom)
        val budgetBytes = (freeBytes * 0.45).toLong().coerceAtMost(80L * 1024L * 1024L)
        val targetPixels = nativeWidth.toDouble() * nativeHeight.toDouble() * requestedScale * requestedScale
        val targetBytes = targetPixels * BYTES_PER_PIXEL

        return if (targetBytes <= budgetBytes) {
            requestedScale
        } else {
            val safeFactor = sqrt(budgetBytes.toDouble() / (nativeWidth.toDouble() * nativeHeight.toDouble() * BYTES_PER_PIXEL)).toFloat()
            safeFactor.coerceIn(0.5f, requestedScale)
        }
    }

    fun snapshotTelemetry(nativeWidth: Int, nativeHeight: Int, journalSizeBytes: Long): MemoryTelemetry {
        val rt = Runtime.getRuntime()
        val usedMb = ((rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)).toInt()
        val maxMb = (rt.maxMemory() / (1024L * 1024L)).toInt()
        return MemoryTelemetry(
            usedHeapMb = usedMb,
            maxHeapMb = maxMb,
            workingSpec = computeWorkingBuffer(nativeWidth, nativeHeight),
            journalSizeKb = journalSizeBytes / 1024f
        )
    }
}
