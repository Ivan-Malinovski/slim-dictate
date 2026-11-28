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

import kotlin.test.Test
import kotlin.test.assertEquals

/** What the voice popup points out about unfinished setup. */
class VoiceSetupTest {

    private val swiftKey = "com.touchtype.swiftkey"

    @Test
    fun `a missing microphone permission comes first`() {
        assertEquals(VoiceSetup.MICROPHONE_MISSING, VoiceSetup.of(swiftKey, micGranted = false, serviceEnabled = false))
        assertEquals(VoiceSetup.MICROPHONE_MISSING, VoiceSetup.of(null, micGranted = false, serviceEnabled = true))
    }

    @Test
    fun `only SwiftKey is told about the accessibility service`() {
        assertEquals(VoiceSetup.ACCESSIBILITY_ADVISED, VoiceSetup.of(swiftKey, micGranted = true, serviceEnabled = false))
        assertEquals(VoiceSetup.COMPLETE, VoiceSetup.of(swiftKey, micGranted = true, serviceEnabled = true))
        assertEquals(VoiceSetup.COMPLETE, VoiceSetup.of("com.brave.browser", micGranted = true, serviceEnabled = false))
    }
}
