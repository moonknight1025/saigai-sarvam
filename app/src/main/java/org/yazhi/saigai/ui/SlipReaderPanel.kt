package org.yazhi.saigai.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.yazhi.saigai.R
import org.yazhi.saigai.model.LanguagePack
import org.yazhi.saigai.speech.Failure
import org.yazhi.saigai.speech.SlipReader
import org.yazhi.saigai.speech.SlipState

/**
 * Read a slip: the staff member hands over a prescription, form or receipt, the
 * Deaf user picks a photo of it, and Saigai shows what it says in their language.
 *
 * Uses the system photo picker, so the app needs no storage permission and sees
 * only the one image the user chooses. The machine-read original stays on screen
 * above any translation, with a reminder to confirm doses and amounts with staff.
 */
@Composable
fun SlipReaderPanel(pack: LanguagePack) {
    val context = LocalContext.current
    val reader = remember { SlipReader() }
    DisposableEffect(reader) {
        onDispose { reader.dispose() }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) reader.read(context.contentResolver, uri, pack.code)
    }

    val state = reader.state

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
                text = stringResource(R.string.slip_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = stringResource(R.string.slip_notice),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = {
                    picker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                enabled = state !is SlipState.Reading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.slip_pick))
            }

            when (state) {
                SlipState.Idle -> Unit
                SlipState.Reading -> Text(
                    text = stringResource(R.string.slip_reading),
                    style = MaterialTheme.typography.bodyLarge,
                )
                SlipState.Empty -> Text(
                    text = stringResource(R.string.slip_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                is SlipState.Failed -> Text(
                    text = stringResource(
                        when (state.kind) {
                            Failure.OFFLINE -> R.string.staff_fail_network
                            else -> R.string.slip_failed
                        }
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                is SlipState.Ready -> {
                    val translated = state.translated
                    if (translated != null) {
                        Text(
                            text = stringResource(R.string.slip_translated),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = translated,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    } else if (state.translationDropped) {
                        Text(
                            text = stringResource(R.string.slip_translate_skipped),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (state.summary.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.slip_summary),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        state.summary.forEach { bullet ->
                            Text(
                                text = "\u2022 $bullet",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.slip_original),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // Always shown: the dose or amount as Sarvam Vision read it.
                    Text(
                        text = state.original,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = stringResource(R.string.slip_check_staff),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
