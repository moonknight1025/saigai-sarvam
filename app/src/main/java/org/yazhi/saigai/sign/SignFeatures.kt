package org.yazhi.saigai.sign

import kotlin.math.hypot
import kotlin.math.max

/**
 * Turns 21 hand landmarks into a comparable feature vector.
 *
 * MediaPipe gives normalised image coordinates, so the same sign changes completely
 * when the hand moves across the frame or closer to the lens. Mapping is therefore
 * translation- and scale-invariant: every point is measured relative to the wrist
 * (landmark 0) and divided by the hand's own radius. No rotation normalisation — a
 * rotated hand genuinely is a different sign shape, and pretending otherwise would
 * merge signs that only differ by orientation.
 */
object SignFeatures {

    const val LANDMARKS = 21
    const val DIMENSIONS = LANDMARKS * 2

    /** Below this the hand is a dot and normalising would amplify noise. */
    private const val MIN_RADIUS = 1e-3f

    /**
     * @param xy 42 floats, x/y interleaved, in MediaPipe landmark order.
     * @return normalised features, or null when the input is unusable.
     */
    fun normalise(xy: FloatArray): FloatArray? {
        if (xy.size != DIMENSIONS) return null

        val wristX = xy[0]
        val wristY = xy[1]
        val relative = FloatArray(DIMENSIONS)
        var radius = 0f

        for (index in 0 until LANDMARKS) {
            val dx = xy[index * 2] - wristX
            val dy = xy[index * 2 + 1] - wristY
            relative[index * 2] = dx
            relative[index * 2 + 1] = dy
            radius = max(radius, hypot(dx, dy))
        }

        if (radius < MIN_RADIUS) return null
        for (index in relative.indices) relative[index] /= radius
        return relative
    }

    /** Mean squared error: cheap, and scale-free because features are normalised. */
    fun distance(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return Float.MAX_VALUE
        var total = 0f
        for (index in a.indices) {
            val delta = a[index] - b[index]
            total += delta * delta
        }
        return total / a.size
    }
}
