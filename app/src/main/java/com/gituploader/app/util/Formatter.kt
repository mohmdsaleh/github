package com.gituploader.app.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.ExperimentalSerializationApi

/** One-tap formatting that never changes the meaning of the file. Returns null when the text cannot be formatted. */
@OptIn(ExperimentalSerializationApi::class)
object Formatter {
    private val parser = Json { isLenient = false }
    private fun pretty(indent: String) = Json { prettyPrint = true; prettyPrintIndent = indent }

    fun json(text: String, indent: String = "  "): String? = try {
        val el = parser.parseToJsonElement(text)
        pretty(indent).encodeToString(JsonElement.serializer(), el) + "\n"
    } catch (_: Exception) { null }

    fun minifyJson(text: String): String? = try {
        parser.encodeToString(JsonElement.serializer(), parser.parseToJsonElement(text))
    } catch (_: Exception) { null }

    /** Trims trailing spaces, converts tabs and makes sure the file ends with one newline. */
    fun tidy(text: String, tabSize: Int = 4): String =
        text.split('\n').joinToString("\n") { it.trimEnd().replace("\t", " ".repeat(tabSize)) }.trimEnd('\n') + "\n"
}
