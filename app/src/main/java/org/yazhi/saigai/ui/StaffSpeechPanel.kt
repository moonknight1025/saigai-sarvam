package org.yazhi.saigai.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import org.yazhi.saigai.R
import org.yazhi.saigai.model.LanguagePack
import org.yazhi.saigai.speech.Failure
import org.yazhi.saigai.speech.SimplifyNote
import org.yazhi.saigai.speech.SpeechState
import org.yazhi.saigai.speech.StaffSpeechClient

/**
 * Staff speech panel (M3).
 *
 * Hold to record, release to transcribe. The transcript is always shown; the 105B
 * rewrite appears below it and is dropped if it changed a number
 * ([org.yazhi.saigai.speech.ReplySimplifier.preservesNumbers]).
 *
 * The recording indicator is the button itself turning red and counting seconds:
 * the brief requires the user to see when the mic is live, and no audio is stored.
 */
@Composable
fun StaffSpeechPanel(pack: LanguagePack) {
    val context = LocalContext.current
    val client = remember { StaffSpeechClient() }
    var granted by remember { mutableStateOf(hasRecordAudioPermission(context)) }
    var deniedOnce by rememberSaveable { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { result ->
        granted = result
        deniedOnce = true
    }

    LaunchedEffect(pack) {
        client.language = pack.code
    }
    DisposableEffect(client) {
        onDispose { client.dispose() }
    }

    val state = client.state

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.staff_speech_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = stringResource(R.string.staff_audio_notice),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!granted) {
                Text(
                    text = stringResource(
                        if (deniedOnce) R.string.mic_denied else R.string.mic_rationale
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (deniedOnce) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = { launcher.launch(Manifest.permission.RECORD_AUDIO) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.mic_allow))
                }
                return@Column
            }

            HoldTarget(
                state = state,
                onStart = { client.startRecording() },
                onStop = { client.stopAndProcess() },
            )

            when (state) {
                is SpeechState.Recording -> Unit // the button already shows the timer
                is SpeechState.Working -> Text(
                    text = stringResource(R.string.staff_transcribing),
                    style = MaterialTheme.typography.bodyLarge,
                )
                is SpeechState.Ready -> {
                    Text(
                        text = stringResource(R.string.staff_original),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // The transcript is never hidden, per the brief.
                    Text(
                        text = state.transcript,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    val simplified = state.simplified
                    if (simplified != null) {
                        Text(
                            text = stringResource(R.string.staff_simplified),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = simplified,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    } else {
                        Text(
                            text = stringResource(
                                when (state.note) {
                                    SimplifyNote.NUMBERS_CHANGED -> R.string.staff_simplify_numbers
                                    SimplifyNote.MEANING_CHANGED -> R.string.staff_simplify_meaning
                                    else -> R.string.staff_simplify_skipped
                                }
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                is SpeechState.Failed -> Text(
                    text = stringResource(state.kind.messageRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                SpeechState.Idle -> Unit
            }
        }
    }
}

/**
 * Press-and-hold surface. Recording starts on press and processes on release;
 * the label and colour are the "mic is live" indicator.
 */
@Composable
private fun HoldTarget(
    state: SpeechState,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val recording = state as? SpeechState.Recording
    val busy = state is SpeechState.Working
    val enabled = !busy

    val container = when {
        recording != null -> MaterialTheme.colorScheme.error
        busy -> MaterialTheme.colorScheme.surface
        else -> MaterialTheme.colorScheme.primary
    }
    val content = when {
        recording != null -> MaterialTheme.colorScheme.onError
        busy -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onPrimary
    }

    Surface(
        color = container,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .then(
                if (enabled) {
                    Modifier.pointerInput(enabled) {
                        detectTapGestures(
                            onPress = {
                                onStart()
                                tryAwaitRelease()
                                onStop()
                            },
                        )
                    }
                } else {
                    Modifier
                }
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(container)
                .padding(16.dp),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = when {
                    recording != null -> stringResource(R.string.staff_listening, recording.seconds)
                    busy -> stringResource(R.string.staff_transcribing)
                    else -> stringResource(R.string.hold_to_speak)
                },
                color = content,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (recording != null) {
                Text(
                    text = stringResource(R.string.staff_recording_indicator),
                    color = content,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

private fun Failure.messageRes(): Int = when (this) {
    Failure.MIC_UNAVAILABLE -> R.string.staff_fail_mic
    Failure.NOTHING_RECORDED -> R.string.staff_fail_nothing
    Failure.EMPTY_TRANSCRIPT -> R.string.staff_fail_empty
    Failure.OFFLINE, Failure.REFUSED, Failure.SERVER -> R.string.staff_fail_network
    Failure.MEANING_CHECK -> R.string.staff_simplify_meaning
}

private fun hasRecordAudioPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
