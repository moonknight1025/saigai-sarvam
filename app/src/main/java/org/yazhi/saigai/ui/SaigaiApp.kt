package org.yazhi.saigai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.yazhi.saigai.R
import org.yazhi.saigai.model.LanguagePack
import org.yazhi.saigai.model.LanguagePacks
import org.yazhi.saigai.model.Phrase
import org.yazhi.saigai.model.PhraseCatalog
import org.yazhi.saigai.tts.PhraseSpeaker

private enum class AppTab { BRIDGE, CARDS, WORDS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaigaiApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val phrases = remember { PhraseCatalog.load(context) }
    val packs = remember { LanguagePacks.load(context) }
    val speaker = remember { PhraseSpeaker(context) }

    var packId by rememberSaveable { mutableStateOf(packs.first().id) }
    var tab by rememberSaveable { mutableStateOf(AppTab.BRIDGE) }
    var spokenId by rememberSaveable { mutableStateOf<String?>(null) }

    val pack = LanguagePacks.byId(packs, packId)

    DisposableEffect(speaker) {
        speaker.start()
        onDispose { speaker.stop() }
    }

    val spoken = PhraseCatalog.byId(phrases, spokenId)
    val speak: (Phrase) -> Unit = { phrase ->
        spokenId = phrase.id
        speaker.speak(phrase, pack)
    }

    LocalizedContent(pack.code) {
        Scaffold(
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_saigai_mark),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                        .padding(6.dp),
                                )
                                Column {
                                    Text(
                                        text = stringResource(R.string.app_name),
                                        style = MaterialTheme.typography.headlineMedium,
                                    )
                                    if (!pack.reviewed) {
                                        Text(
                                            text = stringResource(R.string.translation_unreviewed),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                    )

                    LanguageSelector(
                        packs = packs,
                        selectedId = pack.id,
                        onSelect = { packId = it },
                    )

                    TabRow(selectedTabIndex = tab.ordinal) {
                        Tab(
                            selected = tab == AppTab.BRIDGE,
                            onClick = { tab = AppTab.BRIDGE },
                            text = { Text(stringResource(R.string.tab_live)) },
                        )
                        Tab(
                            selected = tab == AppTab.CARDS,
                            onClick = { tab = AppTab.CARDS },
                            text = { Text(stringResource(R.string.tab_cards)) },
                        )
                        Tab(
                            selected = tab == AppTab.WORDS,
                            onClick = { tab = AppTab.WORDS },
                            text = { Text(stringResource(R.string.tab_words)) },
                        )
                    }
                }
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when (tab) {
                    AppTab.BRIDGE -> LiveBridgeScreen(
                        caption = spoken,
                        pack = pack,
                        speakerStatus = speaker.status,
                        onReplay = { spoken?.let { speak(it) } },
                        onRecognisedSign = { id ->
                            PhraseCatalog.byId(phrases, id)?.let { phrase -> speak(phrase) }
                        },
                    )
                    AppTab.CARDS -> QuickCardsScreen(
                        phrases = phrases,
                        pack = pack,
                        onSpeak = speak,
                    )
                    AppTab.WORDS -> WordChipsPanel(pack = pack)
                }
            }
        }
    }
}


/**
 * One chip per language pack, labelled in its own script so a Tamil speaker can find
 * Tamil without reading English. Horizontally scrollable because five labels plus
 * Tamil's wider glyphs overflow a 360dp-wide phone.
 */
@Composable
private fun LanguageSelector(
    packs: List<LanguagePack>,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    val label = stringResource(R.string.language_toggle_label)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        packs.forEach { pack ->
            FilterChip(
                selected = pack.id == selectedId,
                onClick = { onSelect(pack.id) },
                label = {
                    Text(text = pack.label, style = MaterialTheme.typography.labelLarge)
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        }
    }
}
