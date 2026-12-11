package com.andrewjsohn.malpan.data

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/** Keeps settings, phrases and history in one JSON file in the app's private storage. */
class Store(private val file: File, private val io: CoroutineDispatcher = Dispatchers.IO) {
    constructor(context: Context) : this(File(context.filesDir, "malpan.json"))

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun loadBlocking(): AppData = try {
        if (file.exists()) json.decodeFromString(AppData.serializer(), file.readText()) else AppData()
    } catch (e: Exception) {
        // A damaged file must never stop the patient from communicating: start fresh, keep a copy.
        runCatching { file.copyTo(File(file.parentFile, "malpan.broken.json"), overwrite = true) }
        AppData()
    }

    /** Everything saved, as the text of a backup file. */
    fun encode(data: AppData): String = json.encodeToString(AppData.serializer(), data)

    /**
     * Reads a backup file. Throws if it is not one: it must be a JSON object holding this app's settings and phrases,
     * so a stray JSON file can't replace everything with the defaults.
     */
    fun decode(text: String): AppData {
        val obj = json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject
            ?: throw IllegalArgumentException("not a backup")
        require("settings" in obj && "categories" in obj) { "not a backup" }
        return json.decodeFromJsonElement(AppData.serializer(), obj)
    }

    suspend fun save(data: AppData) = withContext(io) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(AppData.serializer(), data))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText()); tmp.delete()
        }
    }
}
