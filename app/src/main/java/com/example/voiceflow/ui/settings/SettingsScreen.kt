@file:OptIn(ExperimentalLayoutApi::class)

package com.example.voiceflow.ui.settings

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.voiceflow.domain.model.CleanupPreset
import com.example.voiceflow.domain.model.LlmProvider
import com.example.voiceflow.domain.model.SttModel
import com.example.voiceflow.domain.model.parseVocabulary
import com.example.voiceflow.service.OverlayForegroundService
import com.example.voiceflow.ui.drop.Drop
import com.example.voiceflow.ui.drop.DropChevron
import com.example.voiceflow.ui.drop.LiquidIcon
import com.example.voiceflow.ui.drop.LiquidMorph
import com.example.voiceflow.ui.drop.LiquidOptions
import com.example.voiceflow.ui.drop.LiquidPane
import com.example.voiceflow.ui.drop.LiquidReveal
import com.example.voiceflow.ui.drop.DropButton
import com.example.voiceflow.ui.drop.DropButtonKind
import com.example.voiceflow.ui.drop.DropCard
import com.example.voiceflow.ui.drop.DropChip
import com.example.voiceflow.ui.drop.DropField
import com.example.voiceflow.ui.drop.DropIcon
import com.example.voiceflow.ui.drop.DropIconButton
import com.example.voiceflow.ui.drop.DropMark
import com.example.voiceflow.ui.drop.DropRadio
import com.example.voiceflow.ui.drop.DropSpinner
import com.example.voiceflow.ui.drop.DropSwitch
import com.example.voiceflow.ui.drop.DropSwitcher
import com.example.voiceflow.ui.drop.DropText
import com.example.voiceflow.ui.drop.DropTile
import com.example.voiceflow.ui.drop.FieldShape
import com.example.voiceflow.ui.drop.FillingDrop
import com.example.voiceflow.ui.drop.ambientWater
import com.example.voiceflow.ui.drop.dropIn
import com.example.voiceflow.ui.drop.dropPage
import com.example.voiceflow.ui.drop.dropPress
import com.example.voiceflow.util.findActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    onOpenGuide: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val usage by viewModel.usage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val overlayRunning by OverlayForegroundService.running.collectAsStateWithLifecycle()

    // Overlay / accessibility are granted in system Settings: re-check whenever we come back.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshPermissions()
        onPauseOrDispose { }
    }

    Box(
        Modifier
            .fillMaxSize()
            .dropPage(),
    ) {
        if (state.loading) {
            DropMark(Modifier.align(Alignment.Center).size(40.dp, 56.dp))
            return@Box
        }
        val canStart = state.permissions.microphone && state.permissions.overlay
        val toggleService = { enable: Boolean ->
            if (enable) OverlayForegroundService.start(context) else OverlayForegroundService.stop(context)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
        ) {
            Header(onClose = { context.findActivity()?.finish() })

            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column {
                    HeroCard(
                        running = overlayRunning,
                        canStart = canStart,
                        missingSteps = state.missingSteps,
                        onToggle = toggleService,
                        modifier = Modifier.dropIn(0),
                    )
                    // Keeps its last text while it flows away.
                    val notice = remember { arrayOf(state.missingSteps) }
                    if (state.missingSteps.isNotEmpty()) notice[0] = state.missingSteps
                    LiquidReveal(state.missingSteps.isNotEmpty()) {
                        Box(Modifier.padding(top = 14.dp)) { SetupNotice(notice[0]) }
                    }
                }
                UsageCard(usage, Modifier.dropIn(1))

                PermissionsGroup(
                    permissions = state.permissions,
                    serviceRunning = overlayRunning,
                    canStartService = canStart,
                    modifier = Modifier.dropIn(2),
                    onServiceToggle = toggleService,
                    onPermissionResult = viewModel::refreshPermissions,
                )

                SettingsGroup(title = "API keys", modifier = Modifier.dropIn(3)) {
                    item {
                    ApiKeyRow(
                        title = "Groq",
                        required = true,
                        purpose = if (state.settings.llmProvider == LlmProvider.GROQ) "speech-to-text and cleanup" else "speech-to-text",
                        value = state.groqKey,
                        onValueChange = viewModel::onGroqKeyChange,
                        testState = state.groqTest,
                        onTest = viewModel::testGroq,
                        getKeyUrl = "https://console.groq.com/keys",
                    )
                    }
                    item {
                    ApiKeyRow(
                        title = "Gemini",
                        required = state.settings.llmProvider == LlmProvider.GEMINI,
                        purpose = if (state.settings.llmProvider == LlmProvider.GEMINI) "text cleanup" else "optional, for Gemini cleanup",
                        value = state.geminiKey,
                        onValueChange = viewModel::onGeminiKeyChange,
                        testState = state.geminiTest,
                        onTest = viewModel::testGemini,
                        getKeyUrl = "https://aistudio.google.com/apikey",
                    )
                    }
                }

                SettingsGroup(title = "Speech & cleanup") {
                    item { TranscriptionRow(state.settings.sttModel, viewModel::onSttModelSelected) }
                    item {
                        CleanupModelRow(
                            provider = state.settings.llmProvider,
                            onProviderSelected = viewModel::onProviderSelected,
                            model = state.modelDraft,
                            availableModels = state.availableModels[state.settings.llmProvider],
                            onModelChange = viewModel::onModelChange,
                        )
                    }
                    item { CleanupStyleRow(state.settings.cleanupPreset, viewModel::onPresetSelected) }
                }

                SettingsGroup(title = "Writing") {
                    item {
                        Column {
                            LoudCapsRows(
                                enabled = state.settings.loudCapsEnabled,
                                onEnabledChange = viewModel::onLoudCapsChange,
                                sensitivity = state.loudSensitivityDraft,
                                onSensitivityChange = viewModel::onLoudSensitivityChange,
                            )
                        }
                    }
                    item { VocabularyRow(state.vocabularyDraft, viewModel::onVocabularyChange) }
                }

                OverlayGroup(state.settings.accentColor, viewModel::onAccentSelected)

                SettingsGroup(title = "Help") {
                    item {
                        SettingsRow(
                            icon = Icons.Outlined.School,
                            title = "How it works / Setup guide",
                            subtitle = "Replay the demo, setup and practice field",
                            onClick = onOpenGuide,
                        )
                    }
                }

                DropText(
                    text = "MurmurDrop ${com.example.voiceflow.BUILD_LABEL}",
                    style = Drop.type.tiny,
                    color = Drop.colors.inkSoft,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 24.dp),
                )
            }
        }
    }
}

/** Close on the left, the drop and the name in the middle. */
@Composable
private fun Header(onClose: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(64.dp)) {
        DropIconButton(
            onClick = onClose,
            color = Drop.colors.card,
            modifier = Modifier.align(Alignment.CenterStart).size(44.dp),
        ) {
            DropIcon(Icons.Outlined.Close, contentDescription = "Close", modifier = Modifier.size(20.dp))
        }
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
            DropMark(Modifier.size(18.dp, 25.dp))
            Spacer(Modifier.width(10.dp))
            DropText("MurmurDrop", style = Drop.type.title)
        }
    }
}

/** The "account" card: what the app is doing right now, with its main switch. */
@Composable
private fun HeroCard(running: Boolean, canStart: Boolean, missingSteps: List<String>, onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val colors = Drop.colors
    val interaction = remember { MutableInteractionSource() }
    DropCard(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .ambientWater(awake = running)
                .heightIn(min = 76.dp)
                .toggleable(running, interaction, LocalIndication.current, running || canStart, Role.Switch, onToggle)
                .dropPress(interaction)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Fills with water when the floating mic is on.
            FillingDrop(running, Modifier.size(48.dp, 66.dp)) { level ->
                DropIcon(
                    Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = lerp(colors.onMist, colors.onAccent, level),
                    modifier = Modifier.offset(y = 9.dp).size(24.dp), // the drop's belly is below its middle
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                DropText("Floating mic", style = Drop.type.heading, color = colors.ink)
                val n = missingSteps.size
                DropText(
                    text = when {
                        !canStart -> "Allow Microphone and Display over other apps"
                        n > 0 -> (if (running) "On" else "Off") + " · $n setup step${if (n == 1) "" else "s"} left"
                        running -> "On · ready to dictate"
                        else -> "Off · ready to dictate"
                    },
                    style = Drop.type.note,
                    color = colors.inkSoft,
                )
            }
            Spacer(Modifier.width(12.dp))
            DropSwitch(running, enabled = running || canStart)
        }
    }
}

@Composable
private fun SetupNotice(missingSteps: List<String>) {
    DropCard(color = Drop.colors.dangerWash, pool = Drop.colors.dangerWash, ink = Drop.colors.onDangerWash) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = RowPadding, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DropTile(size = 38.dp, color = Drop.colors.onDangerWash.copy(alpha = 0.1f)) {
                DropIcon(Icons.Outlined.ErrorOutline, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                DropText("Finish setup", style = Drop.type.body)
                DropText("Still needed: " + missingSteps.joinToString(", "), style = Drop.type.note)
            }
        }
    }
}

@Composable
private fun ApiKeyRow(
    title: String,
    required: Boolean,
    purpose: String,
    value: String,
    onValueChange: (String) -> Unit,
    testState: TestState,
    onTest: () -> Unit,
    getKeyUrl: String,
) {
    var expanded by rememberSaveable { mutableStateOf(value.isBlank() && required) }
    var visible by rememberSaveable { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val colors = Drop.colors

    val masked = "••••${value.trim().takeLast(4)}"
    val status = when {
        testState is TestState.Failed -> testState.message
        testState == TestState.Running -> "Testing…"
        testState == TestState.Success -> "$masked · Connected"
        value.isBlank() -> if (required) "Not set · required for $purpose" else "Not set · $purpose"
        else -> "$masked · $purpose"
    }
    ExpandableRow(
        icon = Icons.Outlined.Key,
        title = title,
        subtitle = status,
        subtitleColor = if (testState is TestState.Failed || (value.isBlank() && required)) colors.danger else colors.inkSoft,
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        DropField(
            value = value,
            onValueChange = onValueChange,
            label = "$title API key",
            singleLine = true,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            trailing = {
                DropIconButton(onClick = { visible = !visible }) {
                    LiquidIcon(
                        icon = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (visible) "Hide key" else "Show key",
                    )
                }
            },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            DropButton(onClick = { uriHandler.openUri(getKeyUrl) }, kind = DropButtonKind.Quiet) {
                DropText("Get a key", style = Drop.type.label)
                Spacer(Modifier.width(4.dp))
                DropIcon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.weight(1f))
            DropButton(onClick = onTest, kind = DropButtonKind.Soft, enabled = testState != TestState.Running && value.isNotBlank()) {
                LiquidMorph(testState == TestState.Running) { running ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (running) {
                            DropSpinner(16.dp, Drop.colors.accent)
                            Spacer(Modifier.width(8.dp))
                        }
                        DropText("Test", style = Drop.type.label)
                    }
                }
            }
        }
    }
}

@Composable
private fun TranscriptionRow(sttModel: SttModel, onSelected: (SttModel) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    ExpandableRow(
        icon = Icons.Outlined.GraphicEq,
        title = "Transcription",
        subtitle = "Groq Whisper · ${sttModel.label}",
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        DropSwitcher(
            options = SttModel.entries.map { it.label },
            selected = SttModel.entries.indexOf(sttModel),
            onSelect = { onSelected(SttModel.entries[it]) },
            modifier = Modifier.fillMaxWidth(),
        )
        LiquidPane(SttModel.entries.indexOf(sttModel)) {
            DropText(SttModel.entries[it].description, style = Drop.type.small, color = Drop.colors.inkSoft)
        }
    }
}

@Composable
private fun CleanupModelRow(
    provider: LlmProvider,
    onProviderSelected: (LlmProvider) -> Unit,
    model: String,
    availableModels: List<String>?,
    onModelChange: (String) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    ExpandableRow(
        icon = Icons.Outlined.AutoAwesome,
        title = "Text cleanup",
        subtitle = "${provider.label} · ${model.ifBlank { provider.defaultModel }}",
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        DropSwitcher(
            options = LlmProvider.entries.map { it.label },
            selected = LlmProvider.entries.indexOf(provider),
            onSelect = { onProviderSelected(LlmProvider.entries[it]) },
            modifier = Modifier.fillMaxWidth(),
        )
        ModelDropdownField(
            value = model,
            // Live list from the provider when loaded (suggested ones first), else our defaults.
            suggestions = availableModels
                ?.let { live -> provider.suggestedModels.filter { it in live } + live.filterNot { it in provider.suggestedModels } }
                ?: provider.suggestedModels,
            supporting = when {
                availableModels == null ->
                    "Pick one or type any model ID. Test the key to load the models it can use."
                model.trim() in availableModels || model.trim().endsWith("-latest") ->
                    "${availableModels.size} models available for this key"
                else -> "Not in this key's model list. Pick another, or it will be replaced automatically"
            },
            isWarning = availableModels != null && model.trim() !in availableModels && !model.trim().endsWith("-latest"),
            onValueChange = onModelChange,
        )
    }
}

/** Field with a fold-out list: pick a suggested model or type any model id the provider supports. */
@Composable
private fun ModelDropdownField(
    value: String,
    suggestions: List<String>,
    supporting: String,
    isWarning: Boolean,
    onValueChange: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column {
        DropField(
            value = value,
            onValueChange = onValueChange,
            label = "Model",
            helper = supporting,
            isError = isWarning,
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
            trailing = {
                DropIconButton(onClick = { expanded = !expanded }) {
                    DropChevron(expanded, if (expanded) "Hide models" else "Show models", color = Drop.colors.ink)
                }
            },
        )
        LiquidReveal(expanded) {
            LiquidOptions(
                selected = suggestions.indexOf(value),
                modifier = Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .clip(FieldShape)
                    .background(Drop.colors.well)
                    .verticalScroll(rememberScrollState()),
            ) {
                suggestions.forEachIndexed { i, option ->
                    DropText(
                        option,
                        style = Drop.type.note,
                        fontWeight = if (option == value) FontWeight.SemiBold else null,
                        color = if (option == value) Drop.colors.onWash else Drop.colors.ink,
                        modifier = Modifier
                            .option(i)
                            .fillMaxWidth()
                            .clip(FieldShape)
                            .selectable(selected = option == value, role = Role.RadioButton) {
                                onValueChange(option)
                                scope.launch {
                                    delay(260) // let the pool reach it
                                    expanded = false
                                }
                            }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CleanupStyleRow(selected: CleanupPreset, onSelect: (CleanupPreset) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    ExpandableRow(
        icon = Icons.Outlined.EditNote,
        title = "Cleanup style",
        subtitle = selected.label,
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        LiquidOptions(CleanupPreset.entries.indexOf(selected)) {
            CleanupPreset.entries.forEachIndexed { i, preset ->
                Row(
                    modifier = Modifier
                        .option(i)
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(FieldShape)
                        .selectable(selected = preset == selected, onClick = { onSelect(preset) }, role = Role.RadioButton)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DropRadio(selected = preset == selected)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        DropText(preset.label, style = Drop.type.body)
                        DropText(
                            preset.description,
                            style = Drop.type.small,
                            color = Drop.colors.inkSoft,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VocabularyRow(value: String, onValueChange: (String) -> Unit) {
    val terms = remember(value) { parseVocabulary(value) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    ExpandableRow(
        icon = Icons.AutoMirrored.Outlined.MenuBook,
        title = "Custom vocabulary",
        subtitle = if (terms.isEmpty()) "Names and terms to spell right" else "${terms.size} term${if (terms.size == 1) "" else "s"} · " + terms.take(3).joinToString(", ") + if (terms.size > 3) "…" else "",
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        DropField(
            value = value,
            onValueChange = onValueChange,
            label = "Names, terms, projects",
            placeholder = "Kotlin, Jetpack Compose, Groq, Kubernetes",
            helper = if (value.length > VOCAB_WHISPER_SOFT_LIMIT) {
                "Long list: Whisper only reads roughly the first 200 words; the cleanup step still gets all terms."
            } else {
                "Comma-separated. Helps Whisper spell proper nouns and keeps them intact during cleanup."
            },
            minLines = 3,
            maxLines = 8,
        )
        if (terms.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                terms.forEachIndexed { i, term -> key(i) { DropChip(term, Modifier.dropIn(i)) } }
            }
        }
    }
}

private const val VOCAB_WHISPER_SOFT_LIMIT = 800
