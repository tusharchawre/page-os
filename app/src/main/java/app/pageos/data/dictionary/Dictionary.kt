package app.pageos.data.dictionary

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class Sense(val definition: String, val example: String?)
data class Meaning(val partOfSpeech: String, val senses: List<Sense>)
data class DictionaryEntry(val word: String, val phonetic: String?, val meanings: List<Meaning>)

sealed interface Lookup {
    data class Found(val entry: DictionaryEntry) : Lookup
    data object NotFound : Lookup
    data object Offline : Lookup
    data class Failed(val message: String) : Lookup
}

/** Trim, strip surrounding punctuation/quotes (keeps inner ' and -), lowercase. "“Walden,”" → "walden". */
fun normalizeWord(raw: String): String = raw.trim { !it.isLetterOrDigit() }.lowercase()

// dictionaryapi.dev wire format (only the fields we use).
@Serializable private data class WireEntry(
    val word: String = "",
    val phonetic: String? = null,
    val phonetics: List<WirePhonetic> = emptyList(),
    val meanings: List<WireMeaning> = emptyList(),
)
@Serializable private data class WirePhonetic(val text: String? = null)
@Serializable private data class WireMeaning(val partOfSpeech: String = "", val definitions: List<WireDefinition> = emptyList())
@Serializable private data class WireDefinition(val definition: String = "", val example: String? = null)

private val json = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * Parses the API's array of entries into one entry: first phonetic found, meanings merged by part of
 * speech in first-seen order. Null if there is nothing to show.
 */
fun parseDictionaryResponse(body: String): DictionaryEntry? {
    val entries = json.decodeFromString<List<WireEntry>>(body)
    val first = entries.firstOrNull() ?: return null
    val phonetic = entries.asSequence()
        .flatMap { sequenceOf(it.phonetic) + it.phonetics.asSequence().map { p -> p.text } }
        .firstOrNull { !it.isNullOrBlank() }
    val byPart = LinkedHashMap<String, MutableList<Sense>>()
    entries.flatMap { it.meanings }.forEach { m ->
        val senses = m.definitions.filter { it.definition.isNotBlank() }
            .map { Sense(it.definition.trim(), it.example?.trim()?.takeIf(String::isNotEmpty)) }
        if (senses.isNotEmpty()) byPart.getOrPut(m.partOfSpeech.trim()) { mutableListOf() } += senses
    }
    if (byPart.isEmpty()) return null
    return DictionaryEntry(first.word, phonetic, byPart.map { (part, senses) -> Meaning(part, senses) })
}
