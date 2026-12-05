package dev.plhome

import java.util.Locale

/**
 * The language preference, kept free of Android so it can be unit tested.
 *
 * English is the only catalogue for now and the default for every phone. Older settings
 * ("system", "pt-BR", anything unknown) all resolve to English. Indonesian is planned: when
 * its catalogue ships, add it to [offered] and to [normalize]. [tag] returns the BCP-47 tag
 * to apply over the phone's own locale.
 */
object LocaleCore {
    const val ENGLISH = "en"
    const val DEFAULT = ENGLISH

    /** Values stored in [Config.language], in the order the Settings sheet shows them. */
    val offered = listOf(ENGLISH)

    /** Maps any stored or hand-typed value to one of [offered]. */
    fun normalize(pref: String?): String = ENGLISH

    /** The language tag to apply over the phone's own locale. */
    fun tag(pref: String?): String = normalize(pref)

    /** Whether [tag] is a language this app ships a catalogue for. */
    fun supported(tag: String?): Boolean {
        val language = tag?.substringBefore('-')?.lowercase(Locale.ROOT) ?: return false
        return language == ENGLISH
    }

    /** A Locale for [tag]. */
    fun locale(tag: String?): Locale = Locale.forLanguageTag(tag ?: ENGLISH)
}
