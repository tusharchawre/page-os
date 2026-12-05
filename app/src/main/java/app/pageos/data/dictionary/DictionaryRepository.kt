package app.pageos.data.dictionary

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/** English definitions from dictionaryapi.dev (free, no key). The only network call in the app. */
@Singleton
class DictionaryRepository @Inject constructor() {
    private val cache = object : LinkedHashMap<String, Lookup>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Lookup>) = size > CACHE_SIZE
    }

    suspend fun lookup(raw: String): Lookup {
        val word = normalizeWord(raw)
        if (word.isEmpty()) return Lookup.NotFound
        synchronized(cache) { cache[word] }?.let { return it }
        val result = withContext(Dispatchers.IO) { fetch(word) }
        if (result is Lookup.Found || result is Lookup.NotFound) synchronized(cache) { cache[word] = result }
        return result
    }

    private fun fetch(word: String): Lookup {
        val path = URLEncoder.encode(word, "UTF-8").replace("+", "%20")
        val conn = URL("$BASE$path").openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.setRequestProperty("Accept", "application/json")
            when (val code = conn.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    parseDictionaryResponse(body)?.let { Lookup.Found(it) } ?: Lookup.NotFound
                }
                HttpURLConnection.HTTP_NOT_FOUND -> Lookup.NotFound
                else -> Lookup.Failed("Dictionary returned $code")
            }
        } catch (e: IOException) { // no network, DNS failure, timeout
            Lookup.Offline
        } catch (e: Exception) {
            Lookup.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            conn.disconnect()
        }
    }

    private companion object {
        const val BASE = "https://api.dictionaryapi.dev/api/v2/entries/en/"
        const val TIMEOUT_MS = 6_000
        const val CACHE_SIZE = 50
    }
}
