package org.yazhi.saigai.sign

import java.io.File
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the bundled sign baseline (assets/signs.json) — the samples that let a
 * fresh install recognise something without re-recording.
 *
 * Assertions use the real [SignClassifier], so deleting the baseline or shipping
 * unnormalised landmarks fails here rather than silently producing a classifier
 * that never matches live frames.
 */
class SignBaselineTest {

    private val file = File("src/main/assets/signs.json")

    private fun load(): List<SignSample> {
        assertTrue("bundled baseline missing at ${file.absolutePath}", file.isFile)
        return SignSampleJson.parse(file.readText())
    }

    @Test
    fun `baseline is well formed and wrist-normalised`() {
        val samples = load()
        assertTrue("baseline has no samples", samples.isNotEmpty())
        samples.forEachIndexed { index, sample ->
            assertEquals("sample $index feature length", SignFeatures.DIMENSIONS, sample.features.size)
            assertTrue("sample $index label is blank", sample.label.isNotBlank())
            assertEquals("sample $index wrist x", 0f, sample.features[0], 1e-4f)
            assertEquals("sample $index wrist y", 0f, sample.features[1], 1e-4f)
            val radius = (0 until SignFeatures.LANDMARKS).maxOf { landmark ->
                val x = sample.features[landmark * 2]
                val y = sample.features[landmark * 2 + 1]
                kotlin.math.sqrt(x * x + y * y)
            }
            assertEquals("sample $index hand radius", 1f, radius, 1e-3f)
        }
    }

    @Test
    fun `every baseline sample is still named when held out`() {
        val samples = load()
        samples.forEachIndexed { index, sample ->
            val rest = samples.filterIndexed { other, _ -> other != index }
            val prediction = SignClassifier(rest).classify(sample.features.toFloatArray())
            assertEquals("held-out sample $index", sample.label, prediction.label)
        }
    }

    @Test
    fun `a hand unlike any recorded sign is rejected rather than guessed`() {
        val classifier = SignClassifier(load())
        val synthetic = FloatArray(SignFeatures.DIMENSIONS) { index ->
            val landmark = index / 2
            val radius = 0.2f + landmark * 0.04f
            val angle = landmark * 0.60f
            if (index % 2 == 0) radius * cos(angle) else radius * sin(angle)
        }
        val prediction = classifier.classify(SignFeatures.normalise(synthetic)!!)
        assertNull("synthetic hand should fall outside the gate", prediction.label)
        assertTrue("synthetic hand should be far away", prediction.distance > SignClassifier.DEFAULT_THRESHOLD)
    }
}
