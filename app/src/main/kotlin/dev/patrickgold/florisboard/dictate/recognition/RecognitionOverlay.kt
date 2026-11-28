/*
 * Added for Slim Dictate (see README.md).
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.recognition

import android.graphics.PixelFormat
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.apptheme.FlorisAppTheme
import dev.patrickgold.florisboard.dictate.DictateController
import dev.patrickgold.florisboard.dictate.overlay.DictateAccessibilityService
import dev.patrickgold.florisboard.dictate.ui.AudioReactiveCloudOrbView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The voice popup as a window of the accessibility service, used for SwiftKey ([SwiftKeyHandback]). An app overlay,
 * such as a Messenger chat bubble, covers every activity, so [RecognitionActivity] would record unseen underneath
 * it; an accessibility overlay is drawn above it. The window takes no focus, so the caller's field stays connected
 * while the user speaks, and the service types the result into it.
 *
 * It lives until the result is in, the user cancels, the screen goes dark or the service goes away. Main thread only.
 */
internal class RecognitionOverlay(
    private val service: DictateAccessibilityService,
    private val onClosed: (RecognitionOverlay) -> Unit,
) : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore = ViewModelStore()
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val scope = CoroutineScope(Dispatchers.Main.immediate + Job())
    private var session: RecognitionSession? = null
    private var view: ComposeView? = null
    private var orb: AudioReactiveCloudOrbView? = null
    private var closed = false

    /** Why the request failed, while the card shows it. */
    private var failure by mutableStateOf<DictateController.UiState.Error?>(null)

    /** Whether a dictation is still on its way, so that asking again keeps this popup. */
    val isBusy: Boolean get() = !closed && failure == null

    /** Opens the window and starts recording; false if the window could not be added. */
    fun show(): Boolean {
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        val cloud = AudioReactiveCloudOrbView(service)
        orb = cloud
        val prefs by FlorisPreferenceStore
        val card = ComposeView(service).apply {
            setViewTreeLifecycleOwner(this@RecognitionOverlay)
            setViewTreeViewModelStoreOwner(this@RecognitionOverlay)
            setViewTreeSavedStateRegistryOwner(this@RecognitionOverlay)
            keepScreenOn = prefs.dictate.keepScreenAwake.get()
            setContent {
                val theme = remember { prefs.other.settingsTheme.get() }
                val accent = remember { prefs.theme.accentColor.get() }
                FlorisAppTheme(theme) {
                    RecognitionCard(
                        cloud = cloud,
                        accent = accent,
                        failure = failure,
                        onSend = { session?.stop() },
                        onCancel = { dismiss() },
                        onFailureTap = { actOnFailure() },
                    )
                }
            }
        }
        // As tall as the card only: everything above it stays usable.
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL }
        if (runCatching { windowManager.addView(card, params) }.isFailure) {
            Log.w(LOG_TAG, "overlay refused")
            close()
            return false
        }
        view = card
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        Log.i(LOG_TAG, "overlay shown")
        scope.launch {
            DictateAccessibilityService.screenOn.first { !it }
            dismiss()
        }
        session = RecognitionSession(service.applicationContext, host).also { it.start() }
        return true
    }

    private val host = object : RecognitionSession.Host {
        override fun onResults(text: String) {
            if (closed) return
            close()
            SwiftKeyHandback.insert(service.applicationContext, text)
        }

        override fun onError(code: Int) {
            if (closed) return
            // A failure with a reason stays on the card; silence and cancellations just close it.
            val error = DictateController.state.value as? DictateController.UiState.Error
            if (error == null || error.neutral) {
                close()
                return
            }
            failure = error
            // No activity takes this window away when the user moves on, so it leaves by itself.
            scope.launch {
                delay(FAILURE_SHOWN_MS)
                dismiss()
            }
        }
    }

    /** A tap on the card while it shows a failure: to the setting that fixes it, where there is one. */
    private fun actOnFailure() {
        if (closed) return
        if (failure?.action == DictateController.ErrorAction.OPEN_SETTINGS) {
            DictateController.openProviderSettings(service)
        } else {
            DictateController.clearError()
        }
        close()
    }

    /** The user, or the dark screen, ends the request without taking up what it offers. */
    private fun dismiss() {
        if (closed) return
        // A missing setting is not worth repeating elsewhere; other failures keep their resend offer.
        if (failure?.action == DictateController.ErrorAction.OPEN_SETTINGS) DictateController.clearError()
        close()
    }

    /** Cancels what is still running and removes the window. */
    fun close() {
        if (closed) return
        closed = true
        scope.cancel()
        session?.cancel()
        session = null
        view?.let { runCatching { windowManager.removeView(it) } }
        view = null
        orb?.stop()
        orb = null
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        viewModelStore.clear()
        onClosed(this)
    }

    private companion object {
        const val LOG_TAG = "DictateHandback"
        const val FAILURE_SHOWN_MS = 15_000L
    }
}
