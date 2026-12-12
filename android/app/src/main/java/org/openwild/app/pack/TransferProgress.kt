package org.openwild.app.pack

import java.util.Locale

/**
 * Byte-level progress for a pack or model transfer.
 * [bytesTotal] is 0 when the size is not yet known; callers must not invent a percentage then.
 */
data class TransferProgress(
    val bytesDone: Long,
    val bytesTotal: Long = 0L,
    val installing: Boolean = false,
) {
    val known: Boolean get() = bytesTotal > 0L
    val fraction: Float?
        get() = if (known) (bytesDone.toDouble() / bytesTotal).toFloat().coerceIn(0f, 1f) else null
    val percent: Int?
        get() = fraction?.let { (it * 100f).toInt().coerceIn(0, 100) }
}

/** Decimal byte sizes, matching how pack sizes are already shown in the app. */
object ByteSize {
    private const val KB = 1_000L
    private const val MB = 1_000_000L
    private const val GB = 1_000_000_000L

    fun format(bytes: Long): String {
        val n = bytes.coerceAtLeast(0L)
        return when {
            n >= GB -> String.format(Locale.US, "%.1f GB", n / GB.toDouble())
            n >= MB -> String.format(Locale.US, "%d MB", Math.round(n / MB.toDouble()))
            n >= KB -> String.format(Locale.US, "%d KB", Math.round(n / KB.toDouble()))
            else -> String.format(Locale.US, "%d B", n)
        }
    }

    /** Shared unit, e.g. "120 of 290 MB". */
    fun formatRange(done: Long, total: Long): String {
        val d = done.coerceAtLeast(0L)
        val t = total.coerceAtLeast(0L)
        val scale = t.coerceAtLeast(d)
        return when {
            scale >= GB -> String.format(Locale.US, "%.1f of %.1f GB", d / GB.toDouble(), t / GB.toDouble())
            scale >= MB -> String.format(Locale.US, "%d of %d MB", Math.round(d / MB.toDouble()), Math.round(t / MB.toDouble()))
            scale >= KB -> String.format(Locale.US, "%d of %d KB", Math.round(d / KB.toDouble()), Math.round(t / KB.toDouble()))
            else -> String.format(Locale.US, "%d of %d B", d, t)
        }
    }
}
