package com.qenglish.app

import com.qenglish.app.store.Codec
import com.qenglish.app.store.Load
import com.qenglish.app.store.Store
import com.qenglish.app.store.StoreHealth
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The store layer: the versioned envelope, the upgrade path that keeps what 0.30 to 0.32 saved,
 * and a document that will not parse being visible instead of looking like an empty history.
 */
class StoreTest {

    private object Counter : Codec<Map<String, Int>> {
        override val path = "test/counter/v1"
        override val version = 2

        override fun read(body: JSONObject): Map<String, Int> {
            val out = LinkedHashMap<String, Int>()
            body.keys().forEach { key -> out[key] = body.getInt(key) }
            return out
        }

        override fun write(value: Map<String, Int>): JSONObject =
            JSONObject().apply { value.forEach { (key, n) -> put(key, n) } }
    }

    @Test
    fun aDocumentRoundTripsWithItsSchema() {
        val text = Store.encode(Counter, mapOf("a" to 1))
        assertTrue(text, text.contains("\"schema\":2"))
        val loaded = Store.decode(Counter, text)
        assertTrue(loaded is Load.Ok)
        assertEquals(mapOf("a" to 1), (loaded as Load.Ok).value)
        assertTrue("a current document is not an upgrade", !loaded.upgraded)
    }

    @Test
    fun aDocumentSavedBeforeTheSchemaLoadsAndIsMarkedForUpgrade() {
        val legacy = JSONObject().put("a", 7).toString()
        val loaded = Store.decode(Counter, legacy)
        assertTrue(loaded is Load.Ok)
        assertEquals(mapOf("a" to 7), (loaded as Load.Ok).value)
        assertTrue("an old document must be rewritten in the new shape", loaded.upgraded)
    }

    @Test
    fun aBrokenDocumentIsVisibleAndNotSilent() {
        StoreHealth.clear()
        val loaded = Store.decode(Counter, "{not json at all")
        assertTrue(loaded is Load.Broken)
        assertEquals("test/counter/v1", StoreHealth.all.first().path)
        assertTrue(StoreHealth.message().isNotEmpty())
        StoreHealth.clear()
    }

    @Test
    fun aDocumentFromANewerVersionIsNotGuessedAt() {
        StoreHealth.clear()
        val text = JSONObject().put("schema", 99).put("data", JSONObject()).toString()
        assertTrue(Store.decode(Counter, text) is Load.Broken)
        assertTrue(StoreHealth.message(), StoreHealth.message().contains("newer"))
        StoreHealth.clear()
    }

    @Test
    fun aMockSessionSavedBy032StillOpens() {
        val turn =
            JSONObject()
                .put("qid", "open-iqc")
                .put("question", "A lot arrives. What do you do?")
                .put("answer", "I found a 12 mm scratch and put the lot on hold.")
                .put("points", 4)
                .put("covered", JSONArray().put("checks the documents first"))
                .put("missing", JSONArray())
                .put("notes", JSONArray())
                .put("words", 11)
                .put("seconds", 9)
        val session =
            JSONObject()
                .put("id", "s1")
                .put("role", "iqc")
                .put("at", 1L)
                .put("seconds", 30)
                .put("score", 60)
                .put("turns", JSONArray().put(turn))
        val savedBy032 = JSONObject().put("sessions", JSONArray().put(session)).toString()

        val sessions = MockStore.parse(savedBy032)
        assertEquals(1, sessions.size)
        assertEquals("open-iqc", sessions.first().turns.first().qid)
        assertEquals(60, sessions.first().score)

        val upgraded = MockStore.parse(MockStore.encode(sessions))
        assertEquals(1, upgraded.size)
        assertEquals("open-iqc", upgraded.first().turns.first().qid)
        assertEquals(60, upgraded.first().score)
    }

    @Test
    fun theMistakeListSavedAsABareArrayStillOpens() {
        val bare = JSONArray().put(
            JSONObject()
                .put("original", "I have 3 years experience")
                .put("corrected", "I have 3 years of experience")
                .put("rule", "experience")
                .put("kind", "grammar")
                .put("sentence", "I have 3 years experience in IQC.")
                .put("times", 2)
                .put("correct", 1)
                .put("last_seen", 5L),
        ).toString()
        val mistakes = MistakeBook.parse(bare)
        assertEquals(1, mistakes.size)
        assertEquals("I have 3 years of experience", mistakes.first().corrected)
        assertEquals(1, MistakeBook.parse(MistakeBook.encode(mistakes)).size)
    }
}
