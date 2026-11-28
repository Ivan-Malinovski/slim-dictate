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

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.dictate.overlay.DictateAccessibilityService
import dev.patrickgold.florisboard.dictate.transcriptSeparatorBefore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * SwiftKey asks for voice input through the popup and writes the result into whichever editor is connected as soon
 * as its helper screen closes. Many apps connect their field a second time a few milliseconds later, so the text
 * goes into the dead first connection and is lost. For that caller [RecognitionActivity] returns nothing, the
 * accessibility service shows the popup itself ([RecognitionOverlay]) and inserts the text once the field has
 * settled.
 */
object SwiftKeyHandback {
    private const val LOG_TAG = "DictateHandback"
    private val PACKAGES = setOf("com.touchtype.swiftkey", "com.touchtype.swiftkey.beta")

    /** The popup and SwiftKey's helper screen need this long to be out of the way. */
    private const val MIN_WAIT_MS = 400L

    /** How long no field may have (re)connected before the text is written. */
    private const val QUIET_MS = 300L

    /** After this the text is written, or put on the clipboard, whatever the field is doing. */
    private const val TIMEOUT_MS = 3_000L
    private const val POLL_MS = 50L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun isSwiftKey(caller: String?): Boolean = caller in PACKAGES

    /** Only when we can insert ourselves; otherwise SwiftKey gets the result as any caller does. */
    fun appliesTo(caller: String?, serviceRunning: Boolean): Boolean = serviceRunning && isSwiftKey(caller)

    /**
     * Whether it is time to write. Times are uptime milliseconds; [inputStartedAt] is 0 where Android cannot
     * tell (before 13), and [hasNode] is whether the service can see a focused text field.
     */
    internal fun isSettled(now: Long, closedAt: Long, inputStartedAt: Long, hasNode: Boolean): Boolean =
        now - closedAt >= MIN_WAIT_MS &&
            now - inputStartedAt >= QUIET_MS &&
            (hasNode || inputStartedAt >= closedAt)

    /** Writes [text] into the focused field; the popup has just been closed. */
    fun insert(context: Context, text: String) {
        val appContext = context.applicationContext
        val closedAt = SystemClock.uptimeMillis()
        scope.launch {
            var settled = false
            while (!settled && SystemClock.uptimeMillis() - closedAt < TIMEOUT_MS) {
                delay(POLL_MS)
                settled = isSettled(
                    now = SystemClock.uptimeMillis(),
                    closedAt = closedAt,
                    inputStartedAt = DictateAccessibilityService.inputStartedAt(),
                    hasNode = DictateAccessibilityService.hasInputNode(),
                )
            }
            val waitedMs = SystemClock.uptimeMillis() - closedAt
            val before = DictateAccessibilityService.textBeforeCursor(1)
            val lead = appContext.transcriptSeparatorBefore(before, text)
            val inserted = DictateAccessibilityService.injectText(lead + text)
            // Counts and timings only, never the text.
            Log.i(LOG_TAG, "inserted=$inserted settled=$settled waitedMs=$waitedMs chars=${text.length}")
            if (!inserted) withContext(Dispatchers.Main) { copyInstead(appContext, text) }
        }
    }

    private fun copyInstead(context: Context, text: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
        if (runCatching { clipboard.setPrimaryClip(ClipData.newPlainText("Dictate", text)) }.isFailure) return
        Toast.makeText(context, R.string.dictate__error_overlay_insert_clipboard, Toast.LENGTH_LONG).show()
    }
}
