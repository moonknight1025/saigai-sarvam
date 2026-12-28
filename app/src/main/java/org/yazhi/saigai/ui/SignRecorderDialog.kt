package org.yazhi.saigai.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.PointF
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.yazhi.saigai.R
import org.yazhi.saigai.cam.HandTracker
import org.yazhi.saigai.sign.SignFeatures
import org.yazhi.saigai.sign.SignSample
import org.yazhi.saigai.sign.SignStore

/**
 * Converts MediaPipe's 21 landmarks to the flat 42-float vector the classifier uses.
 * The only place Android geometry meets the recognition core.
 */
fun List<PointF>.toSignFeatures(): FloatArray? {
    if (size != SignFeatures.LANDMARKS) return null
    val xy = FloatArray(SignFeatures.DIMENSIONS)
    forEachIndexed { index, point ->
        xy[index * 2] = point.x
        xy[index * 2 + 1] = point.y
    }
    return SignFeatures.normalise(xy)
}

/**
 * Sample recorder (M6).
 *
 * Deliberately a dialog over the live preview rather than a separate screen: the
 * camera is already running behind it, so every capture is the real landmark stream
 * that recognition will later see — not a re-created pipeline with different
 * preprocessing.
 *
 * Samples stay in app storage. They are the user's own hand data and are never
 * uploaded.
 */
@SuppressLint("AppBundleLocaleChanges")
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SignRecorderDialog(
    tracker: HandTracker,
    store: SignStore,
    signIds: List<String>,
    labels: (String) -> String,
    languageCode: String,
    onSamplesChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember { mutableStateOf(signIds.first()) }
    var counts by remember { mutableStateOf(store.load().groupingBy { it.label }.eachCount()) }
    var saved by remember { mutableStateOf(0) }
    var hasRecordings by remember { mutableStateOf(store.recordedJson() != null) }

    // A Dialog renders in its own window, so LocalContext overrides from
    // LocalizedContent do not reach it. Resolve strings from a context built for this
    // language instead — otherwise the recorder appeared in English inside a Tamil app.
    val baseContext = LocalContext.current
    val strings = remember(languageCode, baseContext) {
        val configuration = android.content.res.Configuration(baseContext.resources.configuration)
        configuration.setLocale(java.util.Locale.forLanguageTag(languageCode))
        baseContext.createConfigurationContext(configuration).resources
    }

    val hand = tracker.hands.firstOrNull()
    val features = hand?.points?.toSignFeatures()

    // A Dialog renders in its own window with the Activity's context, so the locale
    // override from LocalizedContent does not reach it: without this the recorder
    // appeared in English while the rest of the app was in Tamil.
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.getString(R.string.sign_record_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = strings.getString(R.string.sign_record_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    signIds.forEach { id ->
                        FilterChip(
                            selected = id == selected,
                            onClick = { selected = id },
                            label = { Text(labels(id)) },
                        )
                    }
                }

                Text(
                    text = strings.getString(R.string.sign_samples, counts[selected] ?: 0),
                    style = MaterialTheme.typography.bodyLarge,
                )

                if (features == null) {
                    Text(
                        text = strings.getString(R.string.sign_no_hand),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Button(
                        onClick = {
                            store.append(SignSample(selected, features.toList()))
                            counts = store.load().groupingBy { it.label }.eachCount()
                            saved += 1
                            hasRecordings = true
                            onSamplesChanged()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(strings.getString(R.string.sign_capture))
                    }
                }

                // FlowRow, not Row: the Tamil export label is long and was squeezed
                // into a one-word-wide vertical column beside Clear recordings.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    TextButton(
                        onClick = {
                            store.clearRecorded()
                            counts = store.load().groupingBy { it.label }.eachCount()
                            hasRecordings = false
                            onSamplesChanged()
                        },
                    ) {
                        Text(strings.getString(R.string.sign_clear))
                    }
                    if (hasRecordings) {
                        // Samples live only in app storage, lost on a fresh install.
                        // Export shares the JSON so a baseline can be committed.
                        TextButton(
                            onClick = {
                                val json = store.recordedJson() ?: return@TextButton
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Saigai sign samples")
                                    putExtra(Intent.EXTRA_TEXT, json)
                                }
                                // LocalizedContent hands down a configuration context, not
                                // an Activity — without NEW_TASK this throws
                                // "Calling startActivity() from outside of an Activity".
                                val chooser = Intent.createChooser(send, null)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                baseContext.startActivity(chooser)
                            },
                        ) {
                            Text(strings.getString(R.string.sign_export))
                        }
                    }
                    if (saved > 0) {
                        Text(
                            text = strings.getString(R.string.sign_saved, saved),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.getString(R.string.sign_done)) }
        },
    )
}
