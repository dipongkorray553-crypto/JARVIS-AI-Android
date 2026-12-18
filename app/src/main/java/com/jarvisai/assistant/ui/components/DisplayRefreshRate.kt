package com.jarvisai.assistant.ui.components

/**
 * Display-refresh-rate helpers for the holographic brain.
 *
 * The animation is driven by the Compose frame clock, so it naturally follows
 * the active display mode. These helpers only decide *quality budgets* per
 * refresh-rate bucket and never claim a measured frame rate: real FPS must be
 * measured on a device (e.g. with `dumpsys gfxinfo`), otherwise it is unknown.
 */
object DisplayRefreshRate {

    /** Common Android display modes, highest first. */
    val SUPPORTED_HZ: List<Int> = listOf(144, 120, 90, 60)

    /**
     * Snaps a reported refresh rate (e.g. 59.94 or 143.9) to the nearest
     * supported bucket. Unknown or absurd values fall back to 60.
     */
    fun bucket(rateHz: Float): Int = when {
        rateHz >= 132f -> 144
        rateHz >= 105f -> 120
        rateHz >= 75f -> 90
        else -> 60
    }

    /** Frame interval for a bucket, used for stepped animation fallbacks. */
    fun frameIntervalMillis(bucketHz: Int): Long =
        (1000L / bucketHz.coerceIn(60, 144)).coerceAtLeast(6L)

    /** Rotation step (degrees) per frame for a full turn of [durationMillis]. */
    fun rotationStep(durationMillis: Long, frameIntervalMillis: Long): Float {
        if (durationMillis <= 0L || frameIntervalMillis <= 0L) return 0f
        return 360f * frameIntervalMillis / durationMillis
    }

    /** How many orbit particles a device can afford at this bucket. */
    fun particleBudget(bucketHz: Int, lowPower: Boolean): Int {
        if (lowPower) return 4
        return when (bucketHz) {
            144 -> 14
            120 -> 12
            90 -> 10
            else -> 8
        }
    }

    /** Rings drawn per frame; low-power keeps a single ring. */
    fun ringBudget(bucketHz: Int, lowPower: Boolean): Int {
        if (lowPower) return 1
        return if (bucketHz >= 120) 2 else 1
    }
}
