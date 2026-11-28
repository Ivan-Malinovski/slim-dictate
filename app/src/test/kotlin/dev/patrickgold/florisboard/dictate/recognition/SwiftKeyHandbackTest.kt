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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** When Slim Dictate inserts a popup result itself instead of handing it back, and when it does so. */
class SwiftKeyHandbackTest {

    private val closed = 10_000L

    private fun settled(after: Long, startedAfter: Long?, node: Boolean) = SwiftKeyHandback.isSettled(
        now = closed + after,
        closedAt = closed,
        inputStartedAt = startedAfter?.let { closed + it } ?: 0L,
        hasNode = node,
    )

    @Test
    fun `takes over for SwiftKey only while the accessibility service runs`() {
        assertTrue(SwiftKeyHandback.appliesTo("com.touchtype.swiftkey", serviceRunning = true))
        assertTrue(SwiftKeyHandback.appliesTo("com.touchtype.swiftkey.beta", serviceRunning = true))
        assertFalse(SwiftKeyHandback.appliesTo("com.touchtype.swiftkey", serviceRunning = false))
        assertFalse(SwiftKeyHandback.appliesTo("com.brave.browser", serviceRunning = true))
        assertFalse(SwiftKeyHandback.appliesTo(null, serviceRunning = true))
    }

    @Test
    fun `waits for the popup to be gone`() {
        assertFalse(settled(after = 200, startedAfter = null, node = true))
        assertTrue(settled(after = 400, startedAfter = null, node = true))
    }

    @Test
    fun `waits for the field to stop reconnecting`() {
        assertFalse(settled(after = 450, startedAfter = 250, node = true))
        assertTrue(settled(after = 550, startedAfter = 250, node = true))
    }

    @Test
    fun `needs a visible field or a connection made since the popup closed`() {
        assertFalse(settled(after = 1_000, startedAfter = null, node = false))
        assertFalse(settled(after = 1_000, startedAfter = -5_000, node = false))
        assertTrue(settled(after = 1_000, startedAfter = 80, node = false))
    }
}
