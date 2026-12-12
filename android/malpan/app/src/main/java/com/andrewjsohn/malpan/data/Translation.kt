package com.andrewjsohn.malpan.data

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await

/** Machine translation between two languages (ML Kit codes such as "ko", "en"). */
interface MachineTranslator {
    /** The translation, or null when the language pack isn't on the phone yet or translation failed. */
    suspend fun translate(text: String, from: String, to: String): String?
    suspend fun isDownloaded(lang: String): Boolean
    /** Downloads a language pack; returns whether it is now on the phone. */
    suspend fun download(lang: String, wifiOnly: Boolean): Boolean
}

/**
 * Google ML Kit on-device translation: free, private (text never leaves the phone) and offline once each language
 * pack (about 30 MB) is downloaded.
 */
class MlKitTranslator : MachineTranslator {
    private val clients = HashMap<String, Translator>()
    private val models = RemoteModelManager.getInstance()

    private fun client(from: String, to: String): Translator = synchronized(clients) {
        clients.getOrPut("$from>$to") {
            Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(to).build())
        }
    }

    override suspend fun translate(text: String, from: String, to: String): String? {
        if (text.isBlank()) return ""
        if (from == to) return text
        if (!isDownloaded(from) || !isDownloaded(to)) return null
        return runCatching { client(from, to).translate(text).await() }.getOrNull()
    }

    override suspend fun isDownloaded(lang: String): Boolean {
        return runCatching {
            models.isModelDownloaded(TranslateRemoteModel.Builder(lang).build()).await()
        }.getOrDefault(false)
    }

    override suspend fun download(lang: String, wifiOnly: Boolean): Boolean {
        if (isDownloaded(lang)) return true
        val conditions = DownloadConditions.Builder().apply { if (wifiOnly) requireWifi() }.build()
        return runCatching {
            models.download(TranslateRemoteModel.Builder(lang).build(), conditions).await()
            true
        }.getOrDefault(false)
    }

    companion object {
        /** Languages staff might speak: every ML Kit translation language, as (code, English name). */
        fun languages(): List<Pair<String, String>> = TranslateLanguage.getAllLanguages()
            .filter { it != TranslateLanguage.KOREAN }
            .map { it to java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale.ENGLISH) }
            .sortedBy { it.second }
    }
}

/**
 * Translates the patient's Korean message for staff. Sentences that match a ready-made phrase use its hand-written
 * English; the rest go through the machine translator.
 */
class MessageTranslator(private val machine: MachineTranslator) {
    @Volatile private var curated: Map<String, String> = emptyMap()

    fun setPhrases(phrases: List<Phrase>) {
        curated = phrases.filter { it.en.isNotBlank() }.associate { key(it.ko) to it.en }
    }

    /** [missing] holds the Korean sentences that couldn't be translated (no language pack yet). */
    data class Result(val text: String, val complete: Boolean, val missing: List<String> = emptyList())

    /**
     * Translates [ko] into [to]. [Result.complete] is false when some sentence couldn't be translated
     * (no language pack yet); those sentences are left out of [Result.text].
     */
    suspend fun translate(ko: String, to: String): Result {
        val sentences = splitSentences(ko)
        if (sentences.isEmpty()) return Result("", true)
        val out = ArrayList<String>()
        val missing = ArrayList<String>()
        for (s in sentences) {
            val hand = if (to == "en") curated[key(s)] else null
            val t = hand ?: machine.translate(s, "ko", to)
            if (t == null) missing += s else if (t.isNotBlank()) out += t.trim()
        }
        return Result(out.joinToString(" "), missing.isEmpty(), missing)
    }

    /** Looks up a hand-written English version of [ko], if there is one. */
    fun curatedEnglish(ko: String): String? = curated[key(ko)]

    companion object {
        /**
         * Spacing and most punctuation don't matter when matching a ready-made phrase, but a question mark does:
         * "네?" is not "Yes."
         */
        fun key(s: String) = s.replace('？', '?').filter { it.isLetterOrDigit() || it == '?' }

        /** Splits after . ? ! (and their full-width forms), keeping the punctuation with its sentence. */
        fun splitSentences(s: String): List<String> {
            val out = ArrayList<String>()
            val cur = StringBuilder()
            for (c in s) {
                cur.append(c)
                if (c == '.' || c == '?' || c == '!' || c == '。' || c == '？' || c == '！' || c == '\n') {
                    cur.toString().trim().takeIf { it.isNotEmpty() && it.any(Char::isLetterOrDigit) }?.let(out::add)
                    cur.clear()
                }
            }
            cur.toString().trim().takeIf { it.isNotEmpty() && it.any(Char::isLetterOrDigit) }?.let(out::add)
            return out
        }
    }
}
