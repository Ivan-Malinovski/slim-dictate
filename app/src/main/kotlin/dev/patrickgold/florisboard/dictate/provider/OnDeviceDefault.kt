/*
 * Local addition: a downloaded on-device model is used when the chosen transcription provider cannot work.
 * Upstream selects it in its setup wizard, which this fork skips, so the default (OpenAI, no key) stayed.
 */

package dev.patrickgold.florisboard.dictate.provider

import android.content.Context
import android.util.Log
import dev.patrickgold.florisboard.app.FlorisPreferenceStore

object OnDeviceDefault {
    data class Change(val accounts: ProviderAccounts, val switchProvider: Boolean)

    /**
     * What to change so that transcription works, or null to leave everything alone. A provider that has its
     * key, or needs none, is never switched away from.
     */
    fun plan(activeId: String, accounts: ProviderAccounts, installed: List<String>): Change? {
        val active = accounts.getOrEmpty(activeId)
        val onDevice = activeId == ProviderRegistry.LOCAL.id
        if (!onDevice && (!active.requiresCredential || active.hasKey)) return null
        if (installed.isEmpty()) return null
        val local = accounts.getOrEmpty(ProviderRegistry.LOCAL.id)
        val oneShot = local.transcriptionModel.ifBlank { ProviderRegistry.LOCAL.defaultTranscriptionModel.orEmpty() }
        // Keep the user's choice while it is installed; otherwise take a one-shot model before a live one.
        val picked = if (oneShot in installed || local.realtimeModel in installed) {
            null
        } else {
            val batch = installed.firstOrNull { !LocalModelCatalog.isStreaming(it) }
            if (batch != null) local.copy(transcriptionModel = batch) else local.copy(realtimeModel = installed.first())
        }
        if (onDevice && picked == null) return null
        return Change(picked?.let { accounts.put(it) } ?: accounts, switchProvider = !onDevice)
    }

    /**
     * Applies [plan] to the saved settings. [keyring] is for a caller that has just written the accounts and
     * must not read the older value back.
     */
    suspend fun apply(context: Context, keyring: ProviderAccounts? = null) {
        val prefs by FlorisPreferenceStore
        val accounts = keyring ?: prefs.dictate.providerAccounts.get()
        val installed = LocalModelManager.installedIds(context)
        val change = plan(prefs.dictate.transcriptionProviderId.get(), accounts, installed) ?: return
        if (change.accounts != accounts) prefs.dictate.providerAccounts.set(change.accounts)
        if (change.switchProvider) prefs.dictate.transcriptionProviderId.set(ProviderRegistry.LOCAL.id)
        Log.i("DictateStt", "on-device model selected switched=${change.switchProvider}")
    }
}
