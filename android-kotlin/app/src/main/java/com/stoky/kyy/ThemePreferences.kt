package com.stoky.kyy

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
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
    val alerts = context.preferences.data.map { it[alertKey] ?: false }
    suspend fun setAlerts(enabled: Boolean) { context.preferences.edit { it[alertKey] = enabled } }
    val theme = context.preferences.data.map { it[key] ?: "system" }
    val savedSuggestions = context.preferences.data.map { it[savedKey].orEmpty() }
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
