/*
 * Modified for Slim Dictate (see README.md).
 *
 * Copyright (C) 2026 DevEmperor (Dictate)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.recognition

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.dictate.DictateController
import dev.patrickgold.florisboard.dictate.ui.AudioReactiveCloudOrbView

/**
 * The voice popup's card (local change: moved out of [RecognitionActivity] so [RecognitionOverlay] draws the same
 * one): the audio-reactive cloud orb, the live text, and a failure with its reason.
 */
@Composable
internal fun RecognitionCard(
    cloud: AudioReactiveCloudOrbView,
    accent: Color,
    /** Why the request failed, while the card shows it. */
    failure: DictateController.UiState.Error?,
    onSend: () -> Unit,
    onCancel: () -> Unit,
    onFailureTap: () -> Unit,
    modifier: Modifier = Modifier,
    /** Replaces the line under a failure, where a tap leads somewhere else than usual. */
    failureHint: Int? = null,
    /** While set, the card says that the accessibility service is off, with a button that calls this. */
    onSetUpAccessibility: (() -> Unit)? = null,
) {
    val state by DictateController.state.collectAsState()
    val level by DictateController.audioLevel.collectAsState()
    val interim by DictateController.interimText.collectAsState()
    // The controller clears the live text once the recording ends; the card keeps showing it until the
    // finished text is handed over.
    var liveText by remember { mutableStateOf("") }
    LaunchedEffect(interim) { if (interim.isNotBlank()) liveText = interim }

    val error = failure
    val working = state is DictateController.UiState.Transcribing ||
        state is DictateController.UiState.Rewording
    val status = when {
        error != null -> error.message
        working -> stringResource(R.string.dictate__voice_input_transcribing)
        else -> stringResource(R.string.dictate__voice_input_listening)
    }
    val orbMode = when {
        error != null -> AudioReactiveCloudOrbView.Mode.ERROR
        working -> AudioReactiveCloudOrbView.Mode.THINKING
        else -> AudioReactiveCloudOrbView.Mode.LISTENING
    }

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 12.dp,
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            // Tap the card to send now; auto-stop on silence still applies.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { if (failure != null) onFailureTap() else onSend() },
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            if (liveText.isNotBlank() && error == null) {
                val scroll = rememberScrollState()
                // Follow the newest words.
                LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
                Text(
                    text = liveText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 96.dp)
                        .verticalScroll(scroll)
                        .padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 8.dp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(52.dp)) {
                    // Accent halo behind the orb.
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(accent.copy(alpha = 0.35f), Color.Transparent),
                                ),
                            ),
                    )
                    AndroidView(
                        factory = { cloud },
                        modifier = Modifier.size(42.dp),
                        update = {
                            it.setMode(orbMode)
                            it.setLevel(level)
                        },
                    )
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(
                        text = status,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (error != null) {
                        Text(
                            text = stringResource(
                                failureHint ?: if (error.action == DictateController.ErrorAction.OPEN_SETTINGS) {
                                    R.string.slim__voice_error_settings_hint
                                } else {
                                    R.string.slim__voice_error_close_hint
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onCancel) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(android.R.string.cancel))
                }
                if (error == null) {
                    FilledIconButton(onClick = onSend, enabled = !working) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.dictate__voice_input_stop),
                        )
                    }
                }
            }
            if (onSetUpAccessibility != null && error == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.slim__voice_accessibility_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onSetUpAccessibility) {
                        Text(stringResource(R.string.slim__voice_accessibility_set_up))
                    }
                }
            }
        }
    }
}
