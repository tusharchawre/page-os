package app.pageos.data.sync

import org.junit.Assert.assertEquals
import org.junit.Test

/** The JSON Focus Protocol sends (src/sync/reading.ts readingSince) decodes as PageOS reads it. */
class SyncPayloadTest {
    @Test fun readsFocusProtocolRows() {
        val json = """
            {"books":[{"fileHash":"h","title":"Walden","author":null,"addedAt":1,"lastOpenedAt":null,
              "progress":0.5,"lastLocator":"{}","status":"READING","language":null,"updatedAt":200,"deleted":0}],
             "bookmarks":[{"uid":"m1","fileHash":null,"locator":null,"chapterTitle":null,"createdAt":null,"updatedAt":9,"deleted":1}],
             "highlights":[],
             "sessions":[{"uid":"s1","fileHash":"h","startedAt":1,"endedAt":2,"pagesTurned":3,"positionsRead":4,"updatedAt":2,"habitLogId":7}]}
        """.trimIndent()
        val p = syncJson.decodeFromString(SyncPayload.serializer(), json)
        assertEquals(0.5, p.books.single().progress!!, 0.0)
        assertEquals(1, p.bookmarks.single().deleted)
        assertEquals(4, p.sessions.single().positionsRead)
        val again = syncJson.decodeFromString(SyncPayload.serializer(), syncJson.encodeToString(SyncPayload.serializer(), p))
        assertEquals(p, again)
    }

    @Test fun anEmptyCallIsAnEmptyPayload() {
        assertEquals(SyncPayload(), syncJson.decodeFromString(SyncPayload.serializer(), "{}"))
    }
}
