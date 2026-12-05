package app.pageos.data.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DictionaryTest {
    @Test fun normalizesWords() {
        assertEquals("walden", normalizeWord("  “Walden,” "))
        assertEquals("don't", normalizeWord("Don't!"))
        assertEquals("well-being", normalizeWord("(well-being)"))
        assertEquals("", normalizeWord("…"))
    }

    @Test fun parsesAndMergesEntries() {
        val body = """
        [{"word":"pond","phonetics":[{"audio":""},{"text":"/pɒnd/","audio":"x.mp3"}],
          "meanings":[
            {"partOfSpeech":"noun","definitions":[
              {"definition":"An inland body of standing water.","example":"the pond froze","synonyms":[]},
              {"definition":"  "}]},
            {"partOfSpeech":"verb","definitions":[{"definition":"To block the flow of water."}]}],
          "license":{"name":"CC BY-SA 3.0"},"sourceUrls":["https://example.org"]},
         {"word":"pond","meanings":[{"partOfSpeech":"noun","definitions":[{"definition":"The Atlantic Ocean.","example":""}]}]}]
        """
        val e = parseDictionaryResponse(body)!!
        assertEquals("pond", e.word)
        assertEquals("/pɒnd/", e.phonetic)
        assertEquals(listOf("noun", "verb"), e.meanings.map { it.partOfSpeech })
        assertEquals(
            listOf(Sense("An inland body of standing water.", "the pond froze"), Sense("The Atlantic Ocean.", null)),
            e.meanings[0].senses,
        )
    }

    @Test fun emptyOrDefinitionlessIsNull() {
        assertNull(parseDictionaryResponse("[]"))
        assertNull(parseDictionaryResponse("""[{"word":"x","meanings":[]}]"""))
    }
}
