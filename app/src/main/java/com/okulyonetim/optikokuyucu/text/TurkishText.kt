package com.okulyonetim.optikokuyucu.text

import java.text.Collator
import java.util.Locale

/** Turkish-aware search and ordering used by every list in the app. */
object TurkishText {
    val LOCALE: Locale = Locale.forLanguageTag("tr-TR")

    /**
     * Case- and accent-insensitive form for searching. e-Okul names are upper case ("İSMAİL IŞIK");
     * the default lowercase() turns them into "i̇smai̇l işik", which never contains "ismail" or "ışık".
     */
    fun searchKey(value: String): String = buildString(value.length) {
        value.trim().lowercase(LOCALE).forEach { char ->
            append(
                when (char) {
                    'ı', 'î' -> 'i'
                    'ğ' -> 'g'
                    'ü', 'û' -> 'u'
                    'ş' -> 's'
                    'ö' -> 'o'
                    'ç' -> 'c'
                    'â' -> 'a'
                    else -> char
                }
            )
        }
    }

    fun matches(value: String, query: String): Boolean = searchKey(query).let { key ->
        key.isEmpty() || searchKey(value).contains(key)
    }

    /** Alphabetical order in which Ç follows C and İ, Ş, Ü are not pushed behind Z. */
    val ORDER: Comparator<String> = object : Comparator<String> {
        // Collator is not thread-safe; lists are sorted on both the UI and background threads.
        private val collators = ThreadLocal.withInitial { Collator.getInstance(LOCALE) }
        override fun compare(first: String, second: String): Int =
            requireNotNull(collators.get()).compare(first, second)
    }

    /** "5-A" before "10-A": grade as a number first, then the branch in Turkish order. */
    val CLASS_ORDER: Comparator<String> = compareBy<String> { name ->
        name.trim().takeWhile(Char::isDigit).toIntOrNull() ?: Int.MAX_VALUE
    }.thenComparing(ORDER)
}
