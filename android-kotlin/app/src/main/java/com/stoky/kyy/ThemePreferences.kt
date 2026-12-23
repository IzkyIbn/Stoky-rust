package com.stoky.kyy

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.preferences by preferencesDataStore("appearance")

@Singleton
class ThemePreferences @Inject constructor(@ApplicationContext private val context: Context) {
    private val key = stringPreferencesKey("theme")
    private val savedKey = stringSetPreferencesKey("saved_suggestions")
    private val alertKey = booleanPreferencesKey("stock_alerts")
    private val accentPresetKey = stringPreferencesKey("accent_preset")
    private val accentHexKey = stringPreferencesKey("accent_hex")
    private val glassLevelKey = stringPreferencesKey("glass_level")
    private val logoPathKey = stringPreferencesKey("store_logo_path")
    private val cloudOcrKey = booleanPreferencesKey("cloud_ocr_fallback")

    val alerts = context.preferences.data.map { it[alertKey] ?: false }
    val theme = context.preferences.data.map { it[key] ?: "dark" }
    val savedSuggestions = context.preferences.data.map { it[savedKey].orEmpty() }
    val accentPreset = context.preferences.data.map { it[accentPresetKey] ?: "cyber" }
    val accentHex = context.preferences.data.map { it[accentHexKey] ?: "#4F6EFF" }
    val glassLevel = context.preferences.data.map { it[glassLevelKey] ?: "sedang" }
    val logoPath = context.preferences.data.map { it[logoPathKey].orEmpty() }
    val cloudOcrFallback = context.preferences.data.map { it[cloudOcrKey] ?: false }

    suspend fun setAlerts(enabled: Boolean) { context.preferences.edit { it[alertKey] = enabled } }
    suspend fun setAccentPreset(preset: String, hex: String) {
        context.preferences.edit {
            it[accentPresetKey] = preset
            it[accentHexKey] = hex.uppercase()
        }
    }
    suspend fun setGlassLevel(level: String) {
        require(level in listOf("tinggi", "sedang", "solid"))
        context.preferences.edit { it[glassLevelKey] = level }
    }
    suspend fun setLogoPath(path: String) { context.preferences.edit { it[logoPathKey] = path } }
    suspend fun setCloudOcrFallback(enabled: Boolean) { context.preferences.edit { it[cloudOcrKey] = enabled } }
    suspend fun toggleSuggestion(id: String) {
        context.preferences.edit { p ->
            val old = p[savedKey].orEmpty()
            p[savedKey] = if (id in old) old - id else old + id
        }
    }
    suspend fun mergeSuggestions(ids: Set<String>) {
        context.preferences.edit { p -> p[savedKey] = p[savedKey].orEmpty() + ids }
    }
    suspend fun set(value: String) {
        require(value in listOf("system", "light", "dark"))
        context.preferences.edit { it[key] = value }
    }
}
