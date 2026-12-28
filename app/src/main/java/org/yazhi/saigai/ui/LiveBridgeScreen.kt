package org.yazhi.saigai.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.os.SystemClock
import org.yazhi.saigai.sign.SignClassifier
import org.yazhi.saigai.sign.SignRecognizer
import org.yazhi.saigai.sign.SignStore
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt
import org.yazhi.saigai.R
import org.yazhi.saigai.cam.HandTracker
import org.yazhi.saigai.cam.TrackerStatus
import org.yazhi.saigai.model.LanguagePack
import org.yazhi.saigai.model.Phrase
import org.yazhi.saigai.tts.SpeakerStatus

/**
 * Live Bridge screen (design doc §4).
 *
 * M1 scope: camera permission flow, caption surface, replay, and the mic affordance
 * as a disabled placeholder. CameraX preview and MediaPipe inference are M2, STT is M3 —
 * the placeholders name the milestone so the screen never implies capability it lacks.
 */
@Composable
fun LiveBridgeScreen(
    caption: Phrase?,
    pack: LanguagePack,
    speakerStatus: SpeakerStatus,
    onReplay: () -> Unit,
    onRecognisedSign: (String) -> Unit,
) {
    val context = LocalContext.current
    var cameraGranted by remember { mutableStateOf(hasCameraPermission(context)) }
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    var lensFacing by rememberSaveable { mutableStateOf(CameraSelector.LENS_FACING_BACK) }
    var cameraStatus by remember { mutableStateOf(CameraStatus.STARTING) }

    val handTracker = remember { HandTracker(context) }

    // M6: recognition runs on the same per-frame landmarks the skeleton draws.
    // Sign labels are phrase ids, so a recognised sign reuses the caption surface
    // and the bundled audio that already exist for that phrase.
    val signStore = remember { SignStore(context) }
    var sampleVersion by remember { mutableStateOf(0) }
    val signRecognizer = remember(sampleVersion) {
        SignRecognizer(SignClassifier(signStore.load()))
    }
    var showRecorder by remember { mutableStateOf(false) }
    var recognised by remember { mutableStateOf<String?>(null) }

    // The collector started once, so it would keep the callback (and therefore the
    // language pack) captured at start-up: showing a sign after switching to English
    // still spoke Tamil. rememberUpdatedState makes it call the latest lambda.
    val currentOnRecognisedSign by rememberUpdatedState(onRecognisedSign)
    // While recording, a held hand should not trigger the classifier's caption/audio
    // with a guessed label — the same staleness trap as the language closure above.
    val recorderOpen by rememberUpdatedState(showRecorder)

    LaunchedEffect(signRecognizer, cameraGranted) {
        if (!cameraGranted) return@LaunchedEffect
        snapshotFlow { handTracker.hands.firstOrNull()?.points }
            .collect { points ->
                val label = signRecognizer.onFeatures(
                    points?.toSignFeatures(),
                    SystemClock.elapsedRealtime(),
                )
                if (label != null) {
                    recognised = label
                    if (!recorderOpen) currentOnRecognisedSign(label)
                }
            }
    }
    // Only run inference while the camera is actually granted and bound: starting
    // MediaPipe with no frame source would show "no hand in frame" for a camera
    // that is simply switched off.
    DisposableEffect(handTracker, cameraGranted) {
        if (cameraGranted) handTracker.start() else handTracker.stop()
        onDispose { handTracker.stop() }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        cameraGranted = granted
        askedOnce = true
    }

    val scrollState = rememberScrollState()
    // Opening the recorder replaces the lower cards; scroll back to the top so the
    // camera preview (220dp) and the panel sit in view together.
    LaunchedEffect(showRecorder) {
        if (showRecorder) scrollState.scrollTo(0)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CameraPanel(
            granted = cameraGranted,
            askedOnce = askedOnce,
            lensFacing = lensFacing,
            cameraStatus = cameraStatus,
            analyzer = handTracker,
            onFlip = {
                lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                    CameraSelector.LENS_FACING_FRONT
                } else {
                    CameraSelector.LENS_FACING_BACK
                }
            },
            onStatus = { cameraStatus = it },
            onRequestPermission = {
                if (hasCameraPermission(context)) {
                    cameraGranted = true
                } else {
                    permissionLauncher.launch(Manifest.permission.CAMERA)
                }
            },
            onOpenSettings = { context.openAppSettings() },
        )

        if (showRecorder) {
            // Inline under the preview, not a modal dialog: the user must see the
            // camera feed while holding the sign. TrackingStrip is hidden here so
            // the preview and the whole panel (chips, Capture, Export, Done) fit
            // on one screen without scrolling the camera out of view.
            SignRecorderPanel(
                tracker = handTracker,
                store = signStore,
                signIds = SIGN_PHRASE_IDS,
                labels = { id -> SIGN_LABELS[id] ?: id },
                onSamplesChanged = { sampleVersion += 1 },
                onDismiss = { showRecorder = false },
            )
        } else {
            TrackingStrip(
                tracker = handTracker,
                cameraGranted = cameraGranted,
                speakerStatus = speakerStatus,
            )

            SignRecognitionRow(
                recognised = recognised,
                sampleCount = signRecognizer.counts().values.sum(),
                pack = pack,
                canRecord = cameraGranted,
                onRecord = { showRecorder = true },
            )

            CaptionSurface(
                caption = caption,
                pack = pack,
            )

            OutputActions(
                canReplay = caption != null,
                onReplay = onReplay,
            )

            StaffSpeechPanel(pack = pack)

            SlipReaderPanel(pack = pack)
        }

    }
}

@Composable
private fun CameraPanel(
    granted: Boolean,
    askedOnce: Boolean,
    lensFacing: Int,
    cameraStatus: CameraStatus,
    analyzer: ImageAnalysis.Analyzer?,
    onFlip: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onStatus: (CameraStatus) -> Unit,
) {
    if (granted) {
        LivePreviewPanel(
            lensFacing = lensFacing,
            cameraStatus = cameraStatus,
            analyzer = analyzer,
            onFlip = onFlip,
            onStatus = onStatus,
        )
        return
    }

    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.camera_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = stringResource(R.string.camera_rationale),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (askedOnce) {
                Text(
                    text = stringResource(R.string.camera_denied),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Button(
                onClick = onRequestPermission,
                modifier = Modifier.padding(top = 12.dp),
            ) {
                Text(stringResource(R.string.camera_allow))
            }
            if (askedOnce) {
                TextButton(onClick = onOpenSettings) {
                    Text(stringResource(R.string.camera_open_settings))
                }
            }
        }
    }
}

/**
 * Granted state: the real CameraX preview plus the camera-flip control from design
 * doc §4. The line under the frame reports STARTING / ACTIVE / UNAVAILABLE / FAILED,
 * so a device with no usable camera says so instead of showing a blank rectangle.
 */
@Composable
private fun LivePreviewPanel(
    lensFacing: Int,
    cameraStatus: CameraStatus,
    analyzer: ImageAnalysis.Analyzer?,
    onFlip: () -> Unit,
    onStatus: (CameraStatus) -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(shape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        ) {
            CameraPreview(
                lensFacing = lensFacing,
                modifier = Modifier.fillMaxSize(),
                analyzer = analyzer,
                onStatus = onStatus,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(
                    when (cameraStatus) {
                        CameraStatus.STARTING -> R.string.camera_starting
                        CameraStatus.ACTIVE -> R.string.camera_active
                        CameraStatus.UNAVAILABLE -> R.string.camera_unavailable
                        CameraStatus.FAILED -> R.string.camera_failed
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = if (cameraStatus == CameraStatus.ACTIVE) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onFlip) {
                Text(stringResource(R.string.camera_flip))
            }
        }
    }
}

/**
 * Design doc §10 open question: budget Android devices often ship without a Tamil
 * offline voice. Say so on screen instead of failing silently into English-only audio.
 */
/** The eight static signs this prototype ships; ids are phrase ids (M6). */
private val SIGN_PHRASE_IDS = listOf(
    "have-pain-here",
    "have-fever",
    "need-medicine",
    "need-doctor",
    "withdraw-money",
    "where-atm",
    "help-urgently",
    "thank-you",
)

private val SIGN_LABELS = mapOf(
    "have-pain-here" to "PAIN",
    "have-fever" to "FEVER",
    "need-medicine" to "MEDICINE",
    "need-doctor" to "DOCTOR",
    "withdraw-money" to "MONEY",
    "where-atm" to "ATM",
    "help-urgently" to "HELP",
    "thank-you" to "THANK_YOU",
)

/**
 * Recognition status plus the recorder entry point.
 *
 * States are named honestly: with no samples the row says so instead of showing an
 * idle "listening" affordance that could never fire.
 */
@Composable
private fun SignRecognitionRow(
    recognised: String?,
    sampleCount: Int,
    pack: LanguagePack,
    canRecord: Boolean,
    onRecord: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        // Stacked, not space-between: the status sentence is long in every language
        // and a shared row squeezed it into a tall, unreadable block.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = if (sampleCount == 0) {
                    stringResource(R.string.sign_train_needed)
                } else {
                    stringResource(
                        R.string.sign_recognised,
                        recognised?.let { SIGN_LABELS[it] ?: it } ?: "—",
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onRecord,
                enabled = canRecord,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.sign_record_title))
            }
        }
    }
}

/**
 * One compact strip for everything the camera proves: hand landmarks, the presence
 * score, and whether speech output is ready.
 *
 * This used to be three separate bordered cards stacked under the preview, which
 * made the Bridge screen read as a wall of boxes. Same information, one block.
 */
@Composable
private fun TrackingStrip(
    tracker: HandTracker,
    cameraGranted: Boolean,
    speakerStatus: SpeakerStatus,
) {
    val shape = RoundedCornerShape(16.dp)
    val count = tracker.hands.size
    val confidence = tracker.hands.maxOfOrNull { it.score }
    val isProblem = tracker.status == TrackerStatus.MODEL_MISSING ||
        tracker.status == TrackerStatus.FAILED

    val statusText = when {
        !cameraGranted -> stringResource(R.string.hand_idle)
        tracker.status == TrackerStatus.MODEL_MISSING -> stringResource(R.string.hand_model_missing)
        tracker.status == TrackerStatus.FAILED -> stringResource(R.string.hand_failed)
        tracker.status == TrackerStatus.IDLE -> stringResource(R.string.hand_idle)
        count == 0 -> stringResource(R.string.hand_none)
        else -> stringResource(R.string.hand_detected, count)
    }

    val (speechRes, speechIsProblem) = when (speakerStatus) {
        SpeakerStatus.READY -> R.string.tts_ready to false
        SpeakerStatus.INITIALISING -> R.string.tts_initialising to false
        SpeakerStatus.VOICE_MISSING -> R.string.tts_voice_missing to true
        SpeakerStatus.UNAVAILABLE -> R.string.tts_unavailable to true
    }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Stacked, not space-between: Tamil status text is long enough to wrap
            // into three lines and used to overlap the title.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.hand_tracking_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isProblem) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            if (isProblem) {
                tracker.error?.let { detail ->
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            if (count > 0) {
                HandSkeleton(
                    hands = tracker.hands,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth(0.45f),
                )
            }

            // Presence score, drawn only when there is something to score.
            if (confidence != null) {
                LinearProgressIndicator(
                    progress = { confidence },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Text(
                text = stringResource(R.string.hand_sign_prototype),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(speechRes),
                style = MaterialTheme.typography.bodySmall,
                color = if (speechIsProblem) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun CaptionSurface(
    caption: Phrase?,
    pack: LanguagePack,
) {
    val shape = RoundedCornerShape(16.dp)
    val emptyText = stringResource(R.string.captions_placeholder)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (caption == null) {
                Text(
                    text = emptyText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = caption.text(pack.id),
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}

@Composable
private fun OutputActions(
    canReplay: Boolean,
    onReplay: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(
            onClick = onReplay,
            enabled = canReplay,
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = stringResource(R.string.replay),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

private fun hasCameraPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED

private fun Context.openAppSettings() {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(intent)
}
