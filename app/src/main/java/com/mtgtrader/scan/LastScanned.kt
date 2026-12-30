package com.mtgtrader.scan

import kotlin.math.sqrt

/**
 * What the inside of the scan frame looks like: the brightness of a coarse grid. Blur hardly changes it, so a card that went out of
 * focus still looks like itself, while an empty table or a hand doesn't (since 1.159).
 */
class CardLook(private val cells: FloatArray) {

    /** The same picture, allowing for a hand that moves a little and for lighter or darker light. */
    fun like(other: CardLook): Boolean = (-1..1).any { dx -> (-1..1).any { dy -> match(other, dx, dy) >= SAME } }

    /** Correlation (-1 to 1) of the cells both have when the other is moved by [dx], [dy]. */
    private fun match(other: CardLook, dx: Int, dy: Int): Float {
        var n = 0
        var a = 0f
        var b = 0f
        var aa = 0f
        var bb = 0f
        var ab = 0f
        for (y in 0 until ROWS) for (x in 0 until COLUMNS) {
            if (x + dx !in 0 until COLUMNS || y + dy !in 0 until ROWS) continue
            val p = cells[y * COLUMNS + x]
            val q = other.cells[(y + dy) * COLUMNS + x + dx]
            n++
            a += p
            b += q
            aa += p * p
            bb += q * q
            ab += p * q
        }
        val va = aa / n - (a / n) * (a / n)
        val vb = bb / n - (b / n) * (b / n)
        if (va < FLAT || vb < FLAT) return 0f // an even surface looks like nothing in particular
        return (ab / n - (a / n) * (b / n)) / sqrt(va * vb)
    }

    companion object {
        const val COLUMNS = 12
        const val ROWS = 16
        private const val SAMPLES = 4
        private const val SAME = 0.75f

        /** Variance of the brightness (0-255) under which there is nothing to compare. */
        private const val FLAT = 20f

        /**
         * From a camera picture of [width] by [height] that must be turned [rotation] degrees clockwise to be upright;
         * [luma] gives the brightness (0-255) of one of its points.
         */
        fun of(width: Int, height: Int, rotation: Int, luma: (x: Int, y: Int) -> Int): CardLook {
            val w = if (rotation % 180 == 0) width else height
            val h = if (rotation % 180 == 0) height else width
            val g = ScanGuide.boxFor(w.toFloat(), h.toFloat())
            val cells = FloatArray(COLUMNS * ROWS)
            for (sy in 0 until ROWS * SAMPLES) for (sx in 0 until COLUMNS * SAMPLES) {
                val x = (g.left + (g.right - g.left) * (sx + 0.5f) / (COLUMNS * SAMPLES)).toInt().coerceIn(0, w - 1)
                val y = (g.top + (g.bottom - g.top) * (sy + 0.5f) / (ROWS * SAMPLES)).toInt().coerceIn(0, h - 1)
                val value = when (rotation) {
                    90 -> luma(y, height - 1 - x)
                    180 -> luma(width - 1 - x, height - 1 - y)
                    270 -> luma(width - 1 - y, x)
                    else -> luma(x, y)
                }
                cells[sy / SAMPLES * COLUMNS + sx / SAMPLES] += value / (SAMPLES * SAMPLES).toFloat()
            }
            return CardLook(cells)
        }
    }
}

/**
 * The card that was scanned last, so it isn't added again for as long as the camera stays on it (since 1.159; before, a moment out
 * of focus was enough). It goes by name, because a second look can read another printing of the same card. A real second copy counts
 * once the first has been out of the picture for [GONE] milliseconds.
 */
class LastScanned {
    var name: String? = null
        private set
    private var look: CardLook? = null
    private var lastSeen = 0L

    fun isStillThere(cardName: String) = name == cardName

    /** [cardName] was just scanned, or read again. */
    fun scanned(cardName: String, look: CardLook?, now: Long) {
        name = cardName
        if (look != null) this.look = look
        lastSeen = now
    }

    /** Something could be read, or a card was being looked up, so the picture wasn't empty. */
    fun busy(now: Long) {
        lastSeen = now
    }

    /** Nothing could be read in a picture that looks like [looks]; true once the card is really gone. */
    fun unreadable(looks: CardLook?, now: Long): Boolean {
        val card = look
        if (name != null && card != null && looks != null && card.like(looks)) lastSeen = now
        if (now - lastSeen <= GONE) return false
        forget()
        return true
    }

    fun forget() {
        name = null
        look = null
    }

    companion object {
        const val GONE = 1500L
    }
}
