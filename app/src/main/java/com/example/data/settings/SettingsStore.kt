package com.example.data.settings

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppSettings
import com.example.data.model.ThemePreference
import com.example.data.security.SecurityUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "localshare_settings")

class SettingsStore(private val context: Context) {

    private object Keys {
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val PORT = intPreferencesKey("server_port")
        val PIN_REQUIRED = booleanPreferencesKey("pin_required")
        val SESSION_PIN = stringPreferencesKey("session_pin")
        val ALLOW_DELETE_BY_PEERS = booleanPreferencesKey("allow_delete_by_peers")
        val MAX_CONCURRENT_TRANSFERS = intPreferencesKey("max_concurrent_transfers")
        val MAX_UPLOAD_SIZE_MB = intPreferencesKey("max_upload_size_mb")
        val DIRECT_TRANSFER_ENABLED = booleanPreferencesKey("direct_transfer_enabled")
        val AUTO_STOP_MINUTES = intPreferencesKey("auto_stop_minutes")
        val SESSION_EXPIRE_MINUTES = intPreferencesKey("session_expire_minutes")
        val THEME_PREFERENCE = stringPreferencesKey("theme_preference")
        val CUSTOM_STORAGE_LABEL = stringPreferencesKey("custom_storage_label")
    }

    private fun defaultDeviceName(): String {
        val model = Build.MODEL?.trim().orEmpty()
        return if (model.isNotEmpty() && model != "unknown") model else "Android Hub"
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            deviceName = prefs[Keys.DEVICE_NAME] ?: defaultDeviceName(),
            port = (prefs[Keys.PORT] ?: 8080).coerceIn(1024, 65535),
            pinRequired = prefs[Keys.PIN_REQUIRED] ?: true,
            sessionPin = prefs[Keys.SESSION_PIN] ?: SecurityUtils.generatePin(),
            allowDeleteByPeers = prefs[Keys.ALLOW_DELETE_BY_PEERS] ?: true,
            maxConcurrentTransfers = (prefs[Keys.MAX_CONCURRENT_TRANSFERS] ?: 4).coerceIn(1, 10),
            maxUploadSizeMb = prefs[Keys.MAX_UPLOAD_SIZE_MB]?.let { if (it <= 0) 0 else it.coerceIn(10, 102_400) } ?: 0,
            directTransferEnabled = prefs[Keys.DIRECT_TRANSFER_ENABLED] ?: true,
            autoStopMinutes = (prefs[Keys.AUTO_STOP_MINUTES] ?: 0).coerceIn(0, 240),
            sessionExpireMinutes = (prefs[Keys.SESSION_EXPIRE_MINUTES] ?: 120).coerceIn(15, 720),
            themePreference = prefs[Keys.THEME_PREFERENCE]
                ?.let { runCatching { ThemePreference.valueOf(it) }.getOrNull() }
                ?: ThemePreference.SYSTEM,
            customStorageLabel = prefs[Keys.CUSTOM_STORAGE_LABEL] ?: "LocalShare/Received",
        )
    }

    suspend fun ensurePinInitialized() {
        context.dataStore.edit { prefs ->
            if (prefs[Keys.SESSION_PIN].isNullOrBlank()) {
                prefs[Keys.SESSION_PIN] = SecurityUtils.generatePin()
            }
        }
    }

    suspend fun current(): AppSettings = settingsFlow.first()

    suspend fun updateDeviceName(name: String) {
        val clean = name.trim().take(48).ifEmpty { defaultDeviceName() }
        context.dataStore.edit { it[Keys.DEVICE_NAME] = clean }
    }

    suspend fun updatePort(port: Int) {
        context.dataStore.edit { it[Keys.PORT] = port.coerceIn(1024, 65535) }
    }

    suspend fun updatePinRequired(required: Boolean) {
        context.dataStore.edit { it[Keys.PIN_REQUIRED] = required }
    }

    suspend fun updateSessionPin(pin: String) {
        val digits = pin.filter { it.isDigit() }.take(8)
        if (digits.length >= 4) {
            context.dataStore.edit { it[Keys.SESSION_PIN] = digits }
        }
    }

    suspend fun regeneratePin(): String {
        val newPin = SecurityUtils.generatePin()
        context.dataStore.edit { it[Keys.SESSION_PIN] = newPin }
        return newPin
    }

    suspend fun updateAllowDeleteByPeers(allowed: Boolean) {
        context.dataStore.edit { it[Keys.ALLOW_DELETE_BY_PEERS] = allowed }
    }

    suspend fun updateMaxConcurrentTransfers(value: Int) {
        context.dataStore.edit { it[Keys.MAX_CONCURRENT_TRANSFERS] = value.coerceIn(1, 10) }
    }

    suspend fun updateMaxUploadSizeMb(mb: Int) {
        val sanitized = if (mb <= 0) 0 else mb.coerceIn(10, 102_400)
        context.dataStore.edit { it[Keys.MAX_UPLOAD_SIZE_MB] = sanitized }
    }

    suspend fun updateDirectTransferEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DIRECT_TRANSFER_ENABLED] = enabled }
    }

    suspend fun updateAutoStopMinutes(minutes: Int) {
        context.dataStore.edit { it[Keys.AUTO_STOP_MINUTES] = minutes.coerceIn(0, 240) }
    }

    suspend fun updateSessionExpireMinutes(minutes: Int) {
        context.dataStore.edit { it[Keys.SESSION_EXPIRE_MINUTES] = minutes.coerceIn(15, 720) }
    }

    suspend fun updateThemePreference(theme: ThemePreference) {
        context.dataStore.edit { it[Keys.THEME_PREFERENCE] = theme.name }
    }

    suspend fun updateStorageLabel(label: String) {
        context.dataStore.edit { it[Keys.CUSTOM_STORAGE_LABEL] = label.take(64) }
    }
}
