package org.yazhi.saigai.sign

import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the M6 recognition core.
 *
 * The point is the two things a demo would otherwise hide: normalisation really is
 * position/scale invariant, and the classifier refuses to name a hand it does not
 * recognise instead of always returning something.
 *
 * Note on the fixtures: an early version of these differed only by scale, which
 * normalisation deliberately removes — every "different" shape was therefore the
 * same vector. Shapes here differ by geometry (finger angles), and are then placed
 * with a separate translate/scale step.
 */
class SignClassifierTest {

    /** A hand shape with a given finger fan-out, wrist at the origin, radius ~1. */
    private fun shape(angleStep: Float): FloatArray {
        val xy = FloatArray(SignFeatures.DIMENSIONS)
        for (index in 0 until SignFeatures.LANDMARKS) {
            val radius = 0.2f + index * 0.04f
            val angle = index * angleStep
            xy[index * 2] = radius * cos(angle)
            xy[index * 2 + 1] = radius * sin(angle)
        }
        return xy
    }

    /** Places a shape on the frame; normalisation should undo this entirely. */
    private fun place(shape: FloatArray, dx: Float = 0f, dy: Float = 0f, scale: Float = 1f): FloatArray =
        FloatArray(shape.size) { index ->
            val value = shape[index] * scale
            value + if (index % 2 == 0) dx else dy
        }

    /** Nothing like a fan of fingers: every landmark strung along one line. */
    private fun line(): FloatArray = FloatArray(SignFeatures.DIMENSIONS) { index ->
        if (index % 2 == 0) index * 0.03f else 0f
    }

    private fun samplesFor(vararg shapes: Pair<String, FloatArray>): List<SignSample> =
        shapes.map { (label, xy) -> SignSample(label, SignFeatures.normalise(xy)!!.toList()) }

    private val open = shape(0.10f)
    private val fanned = shape(0.60f)

    @Test
    fun `normalisation is invariant to position and scale`() {
        val base = SignFeatures.normalise(open)!!
        val moved = SignFeatures.normalise(place(open, dx = 0.3f, dy = -0.2f))!!
        val bigger = SignFeatures.normalise(place(open, scale = 2.5f))!!

        assertTrue("translation must not change features", SignFeatures.distance(base, moved) < 1e-5f)
        assertTrue("scale must not change features", SignFeatures.distance(base, bigger) < 1e-5f)
    }

    @Test
    fun `different geometry stays different after normalisation`() {
        val a = SignFeatures.normalise(open)!!
        val b = SignFeatures.normalise(fanned)!!

        assertTrue("distinct shapes must not collapse", SignFeatures.distance(a, b) > 0.02f)
    }

    @Test
    fun `normalisation rejects a degenerate hand`() {
        assertNull(SignFeatures.normalise(FloatArray(SignFeatures.DIMENSIONS)))
        assertNull(SignFeatures.normalise(FloatArray(10)))
    }

    @Test
    fun `classifier returns the matching label for a known shape`() {
        val classifier = SignClassifier(samplesFor("OPEN" to open, "FANNED" to fanned))

        assertEquals("OPEN", classifier.classify(SignFeatures.normalise(place(open, dx = 0.1f))!!).label)
        assertEquals("FANNED", classifier.classify(SignFeatures.normalise(place(fanned, dy = 0.2f))!!).label)
    }

    @Test
    fun `classifier refuses an unrecognised shape`() {
        val classifier = SignClassifier(samplesFor("OPEN" to open, "FANNED" to fanned), threshold = 0.02f)

        // A line of landmarks belongs to no recorded sign: it must be refused, not guessed.
        val prediction = classifier.classify(SignFeatures.normalise(line())!!)
        assertNull("unrelated shape must not be named", prediction.label)
        assertTrue(prediction.distance > 0.02f)
    }

    @Test
    fun `classifier with no samples never guesses`() {
        assertNull(SignClassifier(emptyList()).classify(open).label)
    }

    @Test
    fun `recogniser waits for stability before emitting`() {
        val recogniser = SignRecognizer(
            SignClassifier(samplesFor("OPEN" to open)),
            stableFrames = 5,
            cooldownMs = 1_000,
        )
        val frame = SignFeatures.normalise(open)!!

        repeat(4) { index ->
            assertNull("frame $index must stay silent", recogniser.onFeatures(frame, index * 33L))
        }
        assertEquals("OPEN", recogniser.onFeatures(frame, 200L))
    }

    @Test
    fun `recogniser respects the cooldown`() {
        val recogniser = SignRecognizer(
            SignClassifier(samplesFor("OPEN" to open)),
            stableFrames = 1,
            cooldownMs = 1_000,
        )
        val frame = SignFeatures.normalise(open)!!

        assertEquals("OPEN", recogniser.onFeatures(frame, 0L))
        assertNull("repeat inside cooldown must be suppressed", recogniser.onFeatures(frame, 500L))
        assertEquals("emits again after cooldown", "OPEN", recogniser.onFeatures(frame, 1_500L))
    }

    @Test
    fun `recogniser stays silent when there is no hand`() {
        val recogniser = SignRecognizer(SignClassifier(samplesFor("OPEN" to open)), stableFrames = 1)
        assertNull(recogniser.onFeatures(null, 0L))
    }

    @Test
    fun `samples survive a JSON round trip`() {
        val samples = samplesFor("OPEN" to open, "FANNED" to fanned)

        val restored = SignSampleJson.parse(SignSampleJson.write(samples))

        assertEquals(samples.size, restored.size)
        assertEquals(samples.map { it.label }, restored.map { it.label })
        restored.forEachIndexed { index, sample ->
            assertEquals(samples[index].features.size, sample.features.size)
            assertFalse("features must not be empty", sample.features.isEmpty())
        }
    }

    @Test
    fun `malformed sample JSON is skipped rather than throwing`() {
        val parsed = SignSampleJson.parse("""{"samples":[{"label":"","features":[1,2]},{"label":"OK"}]}""")
        assertTrue("invalid entries must be dropped", parsed.isEmpty())
    }
}
