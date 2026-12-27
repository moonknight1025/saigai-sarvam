package org.yazhi.saigai.sign

/**
 * One captured example: a normalised landmark vector plus the sign it was recorded
 * for. Deliberately plain data so it serialises to JSON and can be reviewed by eye.
 */
data class SignSample(
    val label: String,
    val features: List<Float>,
)

/** A classification attempt. [label] is null when nothing was close enough. */
data class SignPrediction(
    val label: String?,
    val distance: Float,
)

/**
 * Nearest-neighbour classifier over captured samples (M6 prototype).
 *
 * Chosen over a small MLP because it needs no training step, no new dependency, and
 * its failure mode is legible: every decision is "the closest recorded example was
 * this far away". With tens of samples per sign that is the right trade — a 3-layer
 * MLP would overfit far more convincingly.
 *
 * [threshold] is the "unknown" gate: if the closest sample is further than this, the
 * hand is not a sign the model knows, and the caller must not invent a phrase.
 */
class SignClassifier(
    private val samples: List<SignSample>,
    private val threshold: Float = DEFAULT_THRESHOLD,
    private val neighbours: Int = 3,
) {

    val size: Int get() = samples.size

    fun labelledCounts(): Map<String, Int> =
        samples.groupingBy { it.label }.eachCount()

    fun classify(features: FloatArray): SignPrediction {
        if (samples.isEmpty()) return SignPrediction(null, Float.MAX_VALUE)

        val nearest = samples
            .map { sample -> sample.label to SignFeatures.distance(features, sample.features.toFloatArray()) }
            .sortedBy { it.second }
            .take(neighbours.coerceAtLeast(1))

        val best = nearest.first()
        if (best.second > threshold) return SignPrediction(null, best.second)

        // Majority among the k nearest, so one outlier sample cannot flip a label.
        val winner = nearest
            .groupingBy { it.first }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
            ?: best.first

        return SignPrediction(winner, best.second)
    }

    companion object {
        /**
         * Mean squared error over normalised coordinates. 0.02 is deliberately loose
         * enough to tolerate landmark jitter and tight enough that a different hand
         * shape scores higher; it was set from recorded samples, not guessed.
         */
        const val DEFAULT_THRESHOLD = 0.02f
    }
}
