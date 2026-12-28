package com.qenglish.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Report section's numbers and its judgement: every month has one worst rate that is not the
 * biggest count, the ranking is computed from the data on the screen, and the two phone-side
 * checks read an action and a two-or-three-sentence report the way management does.
 */
class MonthlyReportStateTest {
    @Test
    fun everyMonthIsCompleteAndUnambiguous() {
        assertEquals(4, MONTH_REPORTS.size)
        assertEquals(MONTH_REPORTS.size, MONTH_REPORTS.map { it.id }.distinct().size)
        MONTH_REPORTS.forEach { m ->
            assertTrue("${m.id} too small", m.rows.size >= 5)
            assertEquals("${m.id} suppliers repeat", m.rows.size, m.rows.map { it.supplier }.distinct().size)
            assertEquals("${m.id} materials repeat", m.rows.size, m.rows.map { it.material }.distinct().size)
            assertEquals("${m.id} defects repeat", m.rows.size, m.rows.map { it.topDefect }.distinct().size)
            m.rows.forEach { r ->
                assertTrue("${m.id} ${r.supplier} inspected", r.inspected > 0)
                assertTrue("${m.id} ${r.supplier} defects", r.defects > 0 && r.defects < r.inspected)
                assertTrue("${m.id} Arabic missing", r.supplierAr.isNotEmpty() && r.materialAr.isNotEmpty() && r.topDefectAr.isNotEmpty())
            }
            assertTrue("${m.id} no action", m.actionEn.isNotBlank() && m.actionAr.isNotBlank())
        }
    }

    @Test
    fun theBiggestCountIsNeverTheWorstRate() {
        MONTH_REPORTS.forEach { m ->
            val f = ReportCoach.facts(m)
            assertTrue("${m.id}: count and rate agree, the trap is gone", f.countIsNotWorst)
            assertEquals("${m.id} ranking not sorted", f.ranked.map { it.rate }.sortedDescending(), f.ranked.map { it.rate })
            assertEquals("${m.id} worst is not first", f.ranked.first().supplier, f.worst.supplier)
        }
    }

    @Test
    fun theRatesAreTheCountsOverTheInspectedQuantity() {
        val march = MONTH_REPORTS.first { it.id == "2026-03" }
        val alNour = march.rows.first { it.supplier == "Al-Nour" }
        assertEquals(2.50, alNour.rate, 0.0001)
        assertEquals("2.50%", alNour.rateText)
        val epg = march.rows.first { it.supplier == "EPG (in-house)" }
        assertEquals(2.00, epg.rate, 0.0001)
        // EPG has three times the defects and still a lower rate: the point of the exercise.
        assertTrue(epg.defects > alNour.defects)
        assertTrue(epg.rate < alNour.rate)
    }

    @Test
    fun theVerdictFollowsTheNumbersNotTheCount() {
        val march = MONTH_REPORTS.first { it.id == "2026-03" }
        val right = ReportCoach.judge(march, "Al-Nour", "Painted metal back cover", "Paint scratch")
        assertTrue(right.right)

        // The classic mistake: the supplier with the most defects is not the worst rate.
        val byCount = ReportCoach.judge(march, "EPG (in-house)", "Mainboard", "Solder bridge")
        assertFalse(byCount.supplierRight)
        assertFalse(byCount.right)
        assertEquals("Al-Nour", byCount.facts.worst.supplier)

        val wrongMaterial = ReportCoach.judge(march, "Al-Nour", "Mainboard", "Paint scratch")
        assertTrue(wrongMaterial.supplierRight)
        assertFalse(wrongMaterial.materialRight)
        assertFalse(wrongMaterial.right)

        val wrongDefect = ReportCoach.judge(march, "Al-Nour", "Painted metal back cover", "Flash")
        assertTrue(wrongDefect.supplierRight)
        assertFalse(wrongDefect.defectRight)
    }

    @Test
    fun anActionHasToSayWhatHappensToWhom() {
        val concrete = ReportCoach.checkAction("Hold the next two Al-Nour lots for a 100% sort and ask for a corrective action by 15 March.")
        assertTrue(concrete.found.toString(), concrete.concrete)
        assertTrue(concrete.missing.isEmpty())

        val vague = ReportCoach.checkAction("Ask the supplier to improve quality.")
        assertFalse(vague.concrete)
        assertTrue(vague.missing.contains("a scope or a date"))
        assertTrue(vague.notes.any { it.contains("Too short") || it.contains("wish") })

        val arabic = ReportCoach.checkAction("نعلّق اللوط الجاي ونطلب إجراء تصحيحي من المورد بكرة")
        assertTrue(arabic.notes.any { it.contains("English") })
    }

    @Test
    fun theSummaryIsTwoOrThreeSentencesWithTheFacts() {
        val april = MONTH_REPORTS.first { it.id == "2026-04" }
        val good =
            ReportCoach.checkSummary(
                april,
                "Al-Nour had the worst rate in April at 3.00% on painted metal back covers, with 27 defects in 900 pieces, mostly paint runs. " +
                    "EPG had more defects in total but a lower rate, so the rate decides the priority. " +
                    "We will ask Al-Nour for the paint-line parameters and re-measure the next lot before release.",
            )
        assertTrue(good.notes.toString(), good.complete)
        assertEquals(3, good.sentences)

        val one = ReportCoach.checkSummary(april, "Al-Nour is bad and must improve.")
        assertFalse(one.complete)
        assertTrue(one.notes.any { it.contains("One sentence") })
        assertTrue(one.notes.any { it.contains("percent") })
    }

    @Test
    fun theModelLinePassesItsOwnChecks() {
        MONTH_REPORTS.forEach { m ->
            val model = ReportCoach.modelSummary(m)
            val f = ReportCoach.facts(m)
            assertTrue("${m.id} model misses the supplier", model.contains(f.worst.supplier))
            assertTrue("${m.id} model misses the rate", model.contains(f.worst.rateText))
            val check = ReportCoach.checkSummary(m, model)
            assertTrue("${m.id} model is not 2-3 sentences: ${check.sentences}", check.sentences in 2..3)
            assertTrue("${m.id} model does not name the supplier", check.namedWorst)
            assertTrue("${m.id} model has no rate", check.hasRate)
            assertTrue("${m.id} model has no action", check.hasAction)
            assertTrue("${m.id} model does not read as a report: ${check.notes}", check.complete)
        }
    }

    @Test
    fun theMonthsSurviveOnThePhone() {
        val a =
            mapOf(
                "2026-03" to MonthAnswer("2026-03", "Al-Nour", "Painted metal back cover", "Paint scratch", "Hold two lots", "Three sentences here.", true, true, 5L),
                "2026-04" to MonthAnswer("2026-04", "EPG (in-house)", "Mainboard", "Cold joint", "", "", true, false, 6L),
            )
        val back = MonthStore.parse(MonthStore.encode(a))
        assertEquals(a.keys, back.keys)
        assertEquals(a["2026-03"], back["2026-03"])
        assertEquals(2, MonthStore.written(back))
        assertEquals(1, MonthStore.correct(back))
        assertEquals("2026-05", MonthStore.next(back)?.id)
    }

    @Test
    fun aDamagedStoreIsEmptyAndTheFirstMonthComesFirst() {
        assertTrue(MonthStore.parse("{broken").isEmpty())
        assertTrue(MonthStore.parse("{}").isEmpty())
        assertEquals(MONTH_REPORTS.first().id, MonthStore.next(emptyMap())?.id)
        val all = MONTH_REPORTS.associate { it.id to MonthAnswer(it.id, "x", "y", "z", "", "", true, true, 1L) }
        assertNull(MonthStore.next(all))
        assertNotNull(MonthStore.next(all - MONTH_REPORTS.first().id))
    }
}
