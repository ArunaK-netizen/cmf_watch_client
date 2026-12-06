package com.cmfwatch.companion.storage

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Persists community watch-face favourites on this phone. */
class WatchFaceFavoritesStore private constructor(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val _favorites = MutableStateFlow(preferences.getStringSet(KEY_FAVORITES, emptySet()).orEmpty().toSet())
    val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()

    @Synchronized
    fun toggle(faceId: String) {
        val updated = _favorites.value.toMutableSet().apply {
            if (!add(faceId)) remove(faceId)
        }
        _favorites.value = updated
        preferences.edit().putStringSet(KEY_FAVORITES, updated).apply()
    }

    companion object {
        private const val PREFERENCES = "watch_face_favorites"
        private const val KEY_FAVORITES = "face_ids"

        @Volatile private var instance: WatchFaceFavoritesStore? = null

        fun getInstance(context: Context): WatchFaceFavoritesStore =
            instance ?: synchronized(this) {
                instance ?: WatchFaceFavoritesStore(context.applicationContext).also { instance = it }
            }
    }
}
