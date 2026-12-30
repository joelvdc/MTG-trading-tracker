package com.mtgtrader.scan

import kotlin.math.max
import kotlin.math.min

/**
 * Decides when the scanner focuses by itself (since 1.159): once when the camera starts, and again when no card could be read
 * for a while. All times are elapsed-realtime milliseconds.
 */
class RefocusTimer {
    private var running = false
    private var lastFocus = 0L
    private var lastGood = 0L
    private var tries = 0

    /**
     * True when the camera should focus now; it then counts as done. [lastFrame] is when the camera last gave a picture, [lastRead]
     * when a card could last be read, [busy] while a card is being looked up (no pictures are read then).
     */
    fun due(now: Long, lastFrame: Long, lastRead: Long, busy: Boolean): Boolean {
        if (lastFrame == 0L || now - lastFrame > NO_CAMERA) {
            running = false
            return false
        }
        if (!running) {
            running = true
            lastFocus = now
            lastGood = now
            tries = 0
            return true
        }
        lastGood = max(lastGood, if (busy) now else lastRead)
        if (now - lastGood < UNREADABLE) {
            tries = 0
            return false
        }
        if (now - lastFocus < if (tries == 0) UNREADABLE else PAUSE) return false
        tries++
        lastFocus = now
        return true
    }

    /** The owner tapped to focus: leave that alone for a while. */
    fun tapped(now: Long) {
        lastFocus = now
        tries = 1
    }

    companion object {
        /** Nothing readable for this long: focus again. */
        const val UNREADABLE = 2000L

        /** Between further attempts, so the camera doesn't keep hunting on an empty table. */
        const val PAUSE = 4000L

        /** Without a picture for this long the camera isn't running (app in the background). */
        const val NO_CAMERA = 1500L
    }
}

/** How far to zoom in so that a card filling the scan frame isn't closer than the camera can focus (since 1.159). */
object ScanZoom {
    private const val CARD_WIDTH_MM = 63f

    /** A little further away than the closest distance, where focusing is quicker. */
    private const val MARGIN = 1.15f

    /** Below 2, where many phones change to their telephoto lens, which focuses even less close. */
    const val MAX = 1.8f

    /**
     * [minFocusDioptres] is 1 / the closest focus distance in metres (0 or null: fixed focus or unknown); [focalMm] and the sensor
     * sides are the lens's own. Returns 1 (no zoom) when anything is unknown.
     */
    fun ratioFor(minFocusDioptres: Float?, focalMm: Float?, sensorWidthMm: Float?, sensorHeightMm: Float?): Float {
        val known = listOf(minFocusDioptres, focalMm, sensorWidthMm, sensorHeightMm)
        if (known.any { it == null || !it.isFinite() || it <= 0f }) return 1f
        val closestMm = 1000f / minFocusDioptres!!
        val long = max(sensorWidthMm!!, sensorHeightMm!!)
        val short = min(sensorWidthMm, sensorHeightMm)
        // The picture is 3:4 upright, so its width is the sensor's short side.
        val pictureMm = min(short, long * 3f / 4f)
        val frame = ScanGuide.boxFor(3f, 4f)
        val seenMm = CARD_WIDTH_MM / ((frame.right - frame.left) / 3f)
        val cardAtMm = seenMm * focalMm!! / pictureMm
        return (closestMm * MARGIN / cardAtMm).coerceIn(1f, MAX)
    }
}
