/*
 * Copyright (C) 2026 DevEmperor (Dictate)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

// Modified for Slim Dictate (see README.md).

package dev.patrickgold.florisboard.dictate.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** When a downloaded on-device model takes over from a transcription provider that cannot work. */
class OnDeviceDefaultTest {

    private val openai = ProviderRegistry.OPENAI.id
    private val local = ProviderRegistry.LOCAL.id

    private fun accountsOf(vararg accounts: ProviderAccount) =
        ProviderAccounts(accounts.associateBy { it.providerId })

    @Test
    fun `a cloud provider without a key gives way to a downloaded model`() {
        val change = OnDeviceDefault.plan(openai, accountsOf(), listOf("whisper-small"))!!
        assertTrue(change.switchProvider)
        assertEquals("whisper-small", change.accounts[local]!!.transcriptionModel)
    }

    @Test
    fun `the preset's default model needs no stored choice`() {
        val change = OnDeviceDefault.plan(openai, accountsOf(), listOf("whisper-base"))!!
        assertTrue(change.switchProvider)
        assertEquals(accountsOf(), change.accounts)
    }

    @Test
    fun `a provider with its key is left alone`() {
        val accounts = accountsOf(ProviderAccount(providerId = openai, apiKey = "made-up"))
        assertNull(OnDeviceDefault.plan(openai, accounts, listOf("whisper-base")))
    }

    @Test
    fun `nothing changes without a downloaded model`() {
        assertNull(OnDeviceDefault.plan(openai, accountsOf(), emptyList()))
    }

    @Test
    fun `an installed choice is kept`() {
        val accounts = accountsOf(ProviderAccount(providerId = local, transcriptionModel = "whisper-small"))
        val change = OnDeviceDefault.plan(openai, accounts, listOf("whisper-base", "whisper-small"))!!
        assertTrue(change.switchProvider)
        assertEquals("whisper-small", change.accounts[local]!!.transcriptionModel)
        assertNull(OnDeviceDefault.plan(local, accounts, listOf("whisper-base", "whisper-small")))
    }

    @Test
    fun `on device already, a model that is gone is replaced`() {
        val accounts = accountsOf(ProviderAccount(providerId = local, transcriptionModel = "whisper-small"))
        val change = OnDeviceDefault.plan(local, accounts, listOf("whisper-base"))!!
        assertFalse(change.switchProvider)
        assertEquals("whisper-base", change.accounts[local]!!.transcriptionModel)
    }

    @Test
    fun `a streaming model alone becomes the live model`() {
        val streaming = LocalModelCatalog.streaming.first().id
        val change = OnDeviceDefault.plan(openai, accountsOf(), listOf(streaming))!!
        assertEquals(streaming, change.accounts[local]!!.realtimeModel)
    }
}
