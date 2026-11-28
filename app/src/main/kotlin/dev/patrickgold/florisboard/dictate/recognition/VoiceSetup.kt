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

/**
 * What the voice popup has to say about unfinished setup: someone who only uses a keyboard's mic key may never open
 * the app, where the Home screen asks for these.
 */
internal enum class VoiceSetup {
    COMPLETE,

    /** Nothing can be recorded. */
    MICROPHONE_MISSING,

    /** SwiftKey is asking and the accessibility service is off, so the text may be lost ([SwiftKeyHandback]). */
    ACCESSIBILITY_ADVISED,
    ;

    companion object {
        fun of(caller: String?, micGranted: Boolean, serviceEnabled: Boolean): VoiceSetup = when {
            !micGranted -> MICROPHONE_MISSING
            !serviceEnabled && SwiftKeyHandback.isSwiftKey(caller) -> ACCESSIBILITY_ADVISED
            else -> COMPLETE
        }
    }
}
