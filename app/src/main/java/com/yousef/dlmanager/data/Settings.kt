package com.yousef.dlmanager.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore

val Context.dataStore by preferencesDataStore("settings")

object SettingsKeys {
    val TREE_URI = stringPreferencesKey("tree_uri")
    val SPEED_LIMIT = longPreferencesKey("speed_limit")
    val WIFI_ONLY = booleanPreferencesKey("wifi_only")
    val CLIP_WATCH = booleanPreferencesKey("clip_watch")
}
