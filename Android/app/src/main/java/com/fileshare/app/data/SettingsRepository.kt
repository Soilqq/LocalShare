package com.fileshare.app.data

import android.content.Context
import android.os.Build
import java.util.UUID

// Простое хранилище настроек. SharedPreferences достаточно — данных немного,
// а частых записей не будет (только при сохранении экрана настроек).
class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences("fileshare_settings", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_THEME = "theme" // "Light" | "Dark" | "System"
        private const val KEY_LANGUAGE = "language" // "en" | "ru"
        private const val KEY_DOWNLOAD_URI = "download_tree_uri"
        private const val KEY_DOWNLOAD_PLAIN_PATH = "download_plain_path"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_PARALLEL = "parallel_streams"
    }

    var theme: String
        get() = prefs.getString(KEY_THEME, "System") ?: "System"
        set(value) = prefs.edit().putString(KEY_THEME, value).apply()

    var language: String
        get() = prefs.getString(KEY_LANGUAGE, Strings.ENGLISH) ?: Strings.ENGLISH
        set(value) = prefs.edit().putString(KEY_LANGUAGE, value).apply()

    // Content URI дерева папки, выбранной через Storage Access Framework (Android 10+)
    var downloadTreeUri: String?
        get() = prefs.getString(KEY_DOWNLOAD_URI, null)
        set(value) = prefs.edit().putString(KEY_DOWNLOAD_URI, value).apply()

    // Прямой путь в файловой системе — используется только на Android 8.0-9 (API 26-28),
    // где ещё можно писать в публичную папку Downloads без Storage Access Framework.
    var downloadPlainPath: String?
        get() = prefs.getString(KEY_DOWNLOAD_PLAIN_PATH, null)
        set(value) = prefs.edit().putString(KEY_DOWNLOAD_PLAIN_PATH, value).apply()

    var deviceName: String
        get() = prefs.getString(KEY_DEVICE_NAME, Build.MODEL ?: "Android") ?: "Android"
        set(value) = prefs.edit().putString(KEY_DEVICE_NAME, value).apply()

    val deviceId: String
        get() {
            var id = prefs.getString(KEY_DEVICE_ID, null)
            if (id == null) {
                id = UUID.randomUUID().toString()
                prefs.edit().putString(KEY_DEVICE_ID, id).apply()
            }
            return id
        }

    var parallelStreams: Int
        get() = prefs.getInt(KEY_PARALLEL, 3)
        set(value) = prefs.edit().putInt(KEY_PARALLEL, value).apply()
}
