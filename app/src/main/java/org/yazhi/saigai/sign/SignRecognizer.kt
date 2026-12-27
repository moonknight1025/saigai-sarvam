package org.yazhi.saigai.sign

/**
 * Turns a stream of per-frame predictions into a single confident sign event.
 *
 * Two guards, both required or the demo is unusable:
 *  - **stability**: the same label must win [stableFrames] frames in a row, so a
 *    hand passing through a shape on its way to another does not fire;
 *  - **cooldown**: after emitting, stay quiet for [cooldownMs] so holding a sign
 *    does not repeat it dozens of times per second.
 *
 * Withheld frames return null, which the UI must treat as "nothing recognised"
 * rather than as a negative result.
 */
class SignRecognizer(
    private val classifier: SignClassifier,
    private val stableFrames: Int = 10,
    private val cooldownMs: Long = 2_500,
) {

    private var lastLabel: String? = null
    private var streak = 0
    private var lastEmitMs = Long.MIN_VALUE / 2

    /** Most recent raw prediction, for a debug readout. Null when no hand. */
    var lastPrediction: SignPrediction? = null
        private set

    val sampleCount: Int get() = classifier.size

    fun counts(): Map<String, Int> = classifier.labelledCounts()

    /** @return a stable label, or null when nothing should be shown yet. */
    fun onFeatures(features: FloatArray?, nowMs: Long): String? {
        if (features == null) {
            forget()
            return null
        }

        val prediction = classifier.classify(features)
        lastPrediction = prediction
        val label = prediction.label

        if (label == null) {
            forget()
            return null
        }
        if (label == lastLabel) {
            streak += 1
        } else {
            lastLabel = label
            streak = 1
        }

        if (streak < stableFrames) return null
        if (nowMs - lastEmitMs < cooldownMs) return null
        lastEmitMs = nowMs
        return label
    }

    fun forget() {
        lastLabel = null
        streak = 0
    }
}
