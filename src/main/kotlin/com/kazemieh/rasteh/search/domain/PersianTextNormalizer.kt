package com.kazemieh.rasteh.search.domain

import java.text.Normalizer

/**
 * Deterministic Persian/Arabic/Latin search normalization.
 * Never mutates display text; always store or return original strings alongside normalized values.
 */
object PersianTextNormalizer {
    private val diacritics = Regex("[\\u064B-\\u065F\\u0670\\u0640]")
    private val whitespace = Regex("[\\s\\u200C\\u200D\\u00A0]+")

    fun normalize(input: String?): String {
        if (input.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFKC)
        val out = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            val mapped = when (ch) {
                '\u064A', '\u0649', '\u06CC' -> '\u06CC' // Arabic Yeh / Alef Maksura -> Persian Yeh
                '\u0643', '\u06AA', '\u06A9' -> '\u06A9' // Arabic/Swash Kaf -> Persian Kaf
                '\u0623', '\u0625', '\u0622' -> '\u0627' // Hamza/Madda Alef -> Alef
                '\u0629' -> '\u0647' // Teh Marbuta -> Heh
                in '\u06F0'..'\u06F9' -> ('0' + (ch - '\u06F0')) // Persian digits -> ASCII
                in '\u0660'..'\u0669' -> ('0' + (ch - '\u0660')) // Arabic-Indic digits -> ASCII
                else -> ch.lowercaseChar()
            }
            out.append(mapped)
        }
        return out.toString()
            .replace(diacritics, "")
            .replace(whitespace, " ")
            .trim()
    }

    fun tokenize(input: String?): List<String> =
        normalize(input).split(' ').filter { it.isNotBlank() }.distinct()
}
