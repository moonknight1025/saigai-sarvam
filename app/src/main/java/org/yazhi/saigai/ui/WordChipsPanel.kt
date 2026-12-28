package org.yazhi.saigai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.yazhi.saigai.R
import org.yazhi.saigai.model.LanguagePack
import org.yazhi.saigai.model.WordCatalog
import org.yazhi.saigai.speech.Failure
import org.yazhi.saigai.speech.WordSentenceClient
import org.yazhi.saigai.speech.WordState

/**
 * Word chips → sentence (M4).
 *
 * Tapping chips selects meanings. "Make sentence" asks 105B for one short sentence
 * using only them. Nothing is spoken until the user presses "Speak it" — the brief
 * requires an explicit confirmation between generation and speech.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun WordChipsPanel(pack: LanguagePack) {
    val context = LocalContext.current
    val words = remember { WordCatalog.load(context) }
    val client = remember { WordSentenceClient() }
    var selected by remember { mutableStateOf(setOf<String>()) }

    DisposableEffect(client) {
        onDispose { client.dispose() }
    }

    val languageCode = pack.code
    val state = client.state
    val chips = selected.mapNotNull { id -> words.firstOrNull { it.id == id } }
    val requester = remember { BringIntoViewRequester() }

    LaunchedEffect(state) {
        if (state is WordState.Ready) {
            runCatching { requester.bringIntoView() }
        }
    }

    // A dedicated tab, not a card among cards: blend into the page so it reads as
    // a screen rather than a floating grey panel.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.words_title),
                style = MaterialTheme.typography.titleLarge,
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                words.forEach { word ->
                    FilterChip(
                        selected = word.id in selected,
                        onClick = {
                            selected = if (word.id in selected) {
                                selected - word.id
                            } else {
                                selected + word.id
                            }
                        },
                        label = { Text(word.text(pack.id)) },
                    )
                }
            }

            Button(
                onClick = {
                    client.compose(chips.map { it.text("en") }, languageCode)
                },
                enabled = chips.isNotEmpty() && state !is WordState.Composing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(
                        if (state is WordState.Composing) {
                            R.string.words_composing
                        } else {
                            R.string.words_make_sentence
                        }
                    )
                )
            }

            when (state) {
                is WordState.Ready -> {
                    // The sentence is generated below the fold on a small screen. Without
                    // this it is never readable, which is what two demo recordings showed.
                    Column(
                        modifier = Modifier.bringIntoViewRequester(requester),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = state.sentence,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.words_confirm_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                onClick = { client.confirmAndSpeak(languageCode, pack.speaker) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.words_speak))
                            }
                            OutlinedButton(
                                onClick = { client.discard() },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.words_discard))
                            }
                        }
                    }
                }
                is WordState.Speaking -> Text(
                    text = stringResource(R.string.words_speaking),
                    style = MaterialTheme.typography.bodyLarge,
                )
                is WordState.Failed -> Text(
                    text = stringResource(
                        when (state.kind) {
                            Failure.OFFLINE, Failure.REFUSED, Failure.SERVER -> R.string.staff_fail_network
                            Failure.MEANING_CHECK -> R.string.words_check_failed
                            else -> R.string.words_failed
                        }
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                WordState.Idle, WordState.Composing -> Unit
            }
        }
    }
}
