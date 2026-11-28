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

import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.apptheme.FlorisAppTheme
import dev.patrickgold.florisboard.dictate.DictateController
import dev.patrickgold.florisboard.dictate.overlay.DictateAccessibilityService
import dev.patrickgold.florisboard.dictate.ui.AudioReactiveCloudOrbView

/**
 * The classic voice-input popup — `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` (issue #67). Many keyboards
 * and apps launch this intent for their mic button (rather than binding [DictateRecognitionService]), so
 * this covers the broad case. A slim card at the bottom of the screen (local change) with the
 * audio-reactive cloud orb and the live text, leaving the caller visible above it. It records and
 * transcribes through the shared [RecognitionSession] and returns the text via
 * [RecognizerIntent.EXTRA_RESULTS] for the caller to insert. A failure stays on the card with its reason.
 * SwiftKey is the exception (local change): this activity only hands it to [RecognitionOverlay].
 */
class RecognitionActivity : ComponentActivity() {

    private var session: RecognitionSession? = null
    private var orb: AudioReactiveCloudOrbView? = null
    private var finished = false

    /** Why the request failed, while the card shows it. */
    private var failure by mutableStateOf<DictateController.UiState.Error?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Local change: for SwiftKey the accessibility service shows the popup, in a window that also covers app
        // overlays such as chat bubbles (an activity opens underneath those), and inserts the text itself.
        if (SwiftKeyHandback.appliesTo(callingPackage, DictateAccessibilityService.isRunning) &&
            DictateAccessibilityService.showVoiceOverlay()
        ) {
            finished = true
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        // The platform's translucent theme paints both system bars black, which would frame the caller.
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        val clear = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = clear, navigationBarStyle = clear)
        val cloud = AudioReactiveCloudOrbView(this)
        orb = cloud

        setContent {
            val prefs by FlorisPreferenceStore
            // Read once — theme/accent don't change during the few seconds this popup is open (and this
            // avoids the jetpref collectAsState clashing by name with the runtime one used for the flows).
            val theme = remember { prefs.other.settingsTheme.get() }
            val accent = remember { prefs.theme.accentColor.get() }
            FlorisAppTheme(theme) {
                RecognitionPopup(cloud, accent)
            }
        }
        session = RecognitionSession(applicationContext, host).also { it.start() }
    }

    @Composable
    private fun RecognitionPopup(cloud: AudioReactiveCloudOrbView, accent: Color) {
        // Nothing dims the caller; a tap outside the card cancels.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { cancelAndFinish() }
                .safeDrawingPadding(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            RecognitionCard(
                cloud = cloud,
                accent = accent,
                failure = failure,
                onSend = { session?.stop() },
                onCancel = { cancelAndFinish() },
                onFailureTap = { actOnFailure() },
            )
        }
    }

    private val host = object : RecognitionSession.Host {
        override fun onResults(text: String) {
            if (finished) return
            finished = true
            setResult(
                RESULT_OK,
                Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf(text)),
            )
            finish()
        }

        override fun onError(code: Int) {
            if (finished) return
            setResult(RESULT_CANCELED)
            // A failure with a reason stays on the card; silence and cancellations just close it.
            val error = DictateController.state.value as? DictateController.UiState.Error
            if (error != null && !error.neutral) {
                failure = error
                return
            }
            finished = true
            finish()
        }
    }

    /** A tap on the card while it shows a failure: to the setting that fixes it, where there is one. */
    private fun actOnFailure() {
        if (finished) return
        finished = true
        if (failure?.action == DictateController.ErrorAction.OPEN_SETTINGS) {
            DictateController.openProviderSettings(this)
        } else {
            DictateController.clearError()
        }
        finish()
    }

    private fun cancelAndFinish() {
        if (finished) return
        finished = true
        session?.cancel()
        // A missing setting is not worth repeating elsewhere; other failures keep their resend offer.
        if (failure?.action == DictateController.ErrorAction.OPEN_SETTINGS) DictateController.clearError()
        setResult(RESULT_CANCELED)
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        cancelAndFinish()
    }

    override fun onDestroy() {
        if (!finished) session?.cancel()
        session = null
        orb?.stop()
        orb = null
        super.onDestroy()
    }
}
