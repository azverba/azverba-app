package com.qenglish.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** The mistake book: what he keeps getting wrong, grouped, counted and drilled. */
class MistakeBookTest {

    private fun payload(vararg errors: JSONObject) =
        JSONObject().put("feedback", JSONObject().put("corrected_text", "fixed").put("errors", JSONArray(errors.toList())))

    private fun error(original: String, corrected: String, rule: String, category: String = "") =
        JSONObject().put("original", original).put("corrected", corrected).put("rule_en", rule).put("category", category)

    private fun mistake(
        original: String,
        corrected: String,
        kind: MistakeKind,
        times: Int = 1,
        correct: Int = 0,
        lastSeen: Long = 0L,
    ) = Mistake(original, corrected, "", kind, "my sentence", times, correct, lastSeen)

    @Test
    fun theBackendCategoryAndRuleLandOnTheSixTypes() {
        assertEquals(MistakeKind.ARTICLES, MistakeClassifier.kind("articles", "A singular countable noun needs an article."))
        assertEquals(MistakeKind.AGREEMENT, MistakeClassifier.kind("tense", "Third person singular takes -s in the present simple."))
        assertEquals(MistakeKind.TENSE, MistakeClassifier.kind("tense", "Use the past simple for a finished lot."))
        assertEquals(MistakeKind.PLURAL, MistakeClassifier.kind("plural", "Plural noun after three."))
        assertEquals(MistakeKind.PREPOSITION, MistakeClassifier.kind("preposition", "Use 'on hold', not 'in hold'."))
        assertEquals(MistakeKind.WORD_ORDER, MistakeClassifier.kind("", "Word order: the adjective comes before the noun."))
        assertEquals(MistakeKind.OTHER, MistakeClassifier.kind("", "Capitalise the first letter."))
    }

    @Test
    fun readingTheCorrectionKeepsOnlyRealFragments() {
        val raw =
            payload(
                error("I use sampling plan", "I use the sampling plan", "A singular countable noun needs an article.", "articles"),
                error("", "added text", "no original", ""),
                error("same", "same", "no change", ""),
                error("The lot size set the sample", "The lot size sets the sample", "Third person singular takes -s.", "tense"),
            )
        val got = MistakeBook.fromAi(raw, "I use sampling plan and the lot size set the sample.")
        assertEquals(2, got.size)
        assertEquals("I use sampling plan", got[0].original)
        assertEquals(MistakeKind.ARTICLES, got[0].kind)
        assertEquals("I use sampling plan and the lot size set the sample.", got[0].sentence)
        assertEquals(MistakeKind.AGREEMENT, got[1].kind)
    }

    @Test
    fun aRepeatedMistakeCountsUpInsteadOfDuplicating() {
        val first = MistakeBook.fromAi(payload(error("I use sampling plan", "I use the sampling plan", "article")), "a")
        val again = MistakeBook.fromAi(payload(error("i use sampling plan.", "I use the sampling plan", "article")), "b")
        val merged = MistakeBook.merge(first, again, now = 500L)
        assertEquals(1, merged.size)
        assertEquals(2, merged[0].times)
        assertEquals(2, merged[0].weight)
        assertEquals(500L, merged[0].lastSeen)
    }

    @Test
    fun theDrillLeadsWithTheHeaviestAndMixesTypes() {
        val list =
            listOf(
                mistake("a one", "a 1", MistakeKind.ARTICLES, times = 4),
                mistake("b two", "b 2", MistakeKind.ARTICLES, times = 3),
                mistake("c three", "c 3", MistakeKind.TENSE, times = 2),
                mistake("d four", "d 4", MistakeKind.PLURAL, times = 1),
            )
        val drill = MistakeBook.drill(list, 3)
        assertEquals(3, drill.size)
        assertEquals(MistakeKind.ARTICLES, drill[0].kind)
        assertEquals("a one", drill[0].original)
        // One per type before the second article comes back.
        assertEquals(3, drill.map { it.kind }.distinct().size)
    }

    @Test
    fun reproducingItAsOftenAsHeMadeItTakesItOutOfTheDrill() {
        val list = listOf(mistake("a one", "a 1", MistakeKind.ARTICLES, times = 2, correct = 2))
        assertTrue(MistakeBook.open(list).isEmpty())
        assertTrue(MistakeBook.drill(list).isEmpty())
        // It stays stored: nothing is deleted from his record.
        assertEquals(1, list.size)
    }

    @Test
    fun aMissPutsTheMistakeBackUp() {
        val list = listOf(mistake("a one", "a 1", MistakeKind.ARTICLES, times = 2, correct = 1))
        assertEquals(1, MistakeBook.open(list).size)
        val worse = list.map { it.copy(times = it.times + 1) }
        assertEquals(2, worse[0].weight)
    }

    @Test
    fun typingIsComparedOnWordsNotPunctuation() {
        assertTrue(MistakeBook.answersMatch("I use the sampling plan.", "I use the sampling plan"))
        assertTrue(MistakeBook.answersMatch("  i USE the  sampling   plan ", "I use the sampling plan"))
        assertFalse(MistakeBook.answersMatch("I use sampling plan", "I use the sampling plan"))
        assertFalse(MistakeBook.answersMatch("", "I use the sampling plan"))
    }

    @Test
    fun theStoredListSurvivesARoundTrip() {
        val list =
            listOf(
                Mistake("I use sampling plan", "I use the sampling plan", "article rule", MistakeKind.ARTICLES, "sentence", 3, 1, 42L),
                Mistake("lot size set", "lot size sets", "agreement", MistakeKind.AGREEMENT, "", 1, 0, 7L),
            )
        val back = MistakeBook.parse(MistakeBook.encode(list))
        assertEquals(2, back.size)
        assertEquals(list[0], back[0])
        assertEquals(list[1], back[1])
        // A damaged or empty store never crashes the screen.
        assertTrue(MistakeBook.parse("").isEmpty())
        assertTrue(MistakeBook.parse("not json").isEmpty())
        assertTrue(MistakeBook.parse("[]").isEmpty())
    }

    @Test
    fun theSummaryNamesTheTypesHeKeepsMissing() {
        val list =
            listOf(
                mistake("a one", "a 1", MistakeKind.ARTICLES, times = 3),
                mistake("b two", "b 2", MistakeKind.TENSE, times = 2),
            )
        val summary = MistakeBook.summary(list)
        assertTrue(summary, summary.startsWith("Articles 3"))
        assertTrue(summary, summary.contains("Tense 2"))
    }
}
