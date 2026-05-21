package com.tabana.OrunmilaR2

import android.content.Context
import android.content.SharedPreferences

class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "orunmila_prefs"
        private const val KEY_PODCAST_UUID = "last_podcast_uuid"
        private const val KEY_PODCAST_NAME = "last_podcast_name"
        private const val KEY_PODCAST_IMAGE_URL = "last_podcast_image_url"
        private const val KEY_EPISODE_UUID = "last_episode_uuid"
        private const val KEY_EPISODE_NAME = "last_episode_name"
        private const val KEY_POSITION_MS = "last_position_ms"
        private const val KEY_EPISODE_INDEX = "last_episode_index"
    }

    var lastPodcastUuid: String?
        get() = prefs.getString(KEY_PODCAST_UUID, null)
        set(v) = prefs.edit().putString(KEY_PODCAST_UUID, v).apply()

    var lastPodcastName: String?
        get() = prefs.getString(KEY_PODCAST_NAME, null)
        set(v) = prefs.edit().putString(KEY_PODCAST_NAME, v).apply()

    var lastPodcastImageUrl: String?
        get() = prefs.getString(KEY_PODCAST_IMAGE_URL, null)
        set(v) = prefs.edit().putString(KEY_PODCAST_IMAGE_URL, v).apply()

    var lastEpisodeUuid: String?
        get() = prefs.getString(KEY_EPISODE_UUID, null)
        set(v) = prefs.edit().putString(KEY_EPISODE_UUID, v).apply()

    var lastEpisodeName: String?
        get() = prefs.getString(KEY_EPISODE_NAME, null)
        set(v) = prefs.edit().putString(KEY_EPISODE_NAME, v).apply()

    var lastPositionMs: Long
        get() = prefs.getLong(KEY_POSITION_MS, 0L)
        set(v) = prefs.edit().putLong(KEY_POSITION_MS, v).apply()

    var lastEpisodeIndex: Int
        get() = prefs.getInt(KEY_EPISODE_INDEX, 0)
        set(v) = prefs.edit().putInt(KEY_EPISODE_INDEX, v).apply()

    fun clear() = prefs.edit().clear().apply()
}
