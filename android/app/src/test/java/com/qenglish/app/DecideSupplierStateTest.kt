package com.qenglish.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Decide and Supplier, without a screen: the ISO 2859-1 ladder Decide works from, the decision
 * rule on a sample result, and the five asks a supplier message has to contain with the rate the
 * numbers say.
 */
class DecideSupplierStateTest {
    @Test
    fun theLadderIsContiguousAndMonotonic() {
        assertEquals(8, AQL_LADDER.size)
        assertEquals(26, AQL_LADDER.first().minLot)
        assertEquals(10_000, AQL_LADDER.last().maxLot)
        AQL_LADDER.zipWithNext().forEach { (a, b) ->
            assertEquals("gap between ${a.code} and ${b.code}", a.maxLot + 1, b.minLot)
            assertTrue("sample must grow", b.sample > a.sample)
        }
        // AQL 0.65, level II: the published accept/reject numbers for these code letters.
        assertEquals("0/1", AQL_LADDER.first { it.code == "G" }.acRe)
        assertEquals("1/2", AQL_LADDER.first { it.code == "J" }.acRe)
        assertEquals("2/3", AQL_LADDER.first { it.code == "K" }.acRe)
        assertEquals("3/4", AQL_LADDER.first { it.code == "L" }.acRe)
    }

    @Test
    fun theLotSizePicksTheRow() {
        assertEquals("D", planFor(26)?.code)
        assertEquals("D", planFor(50)?.code)
        assertEquals("H", planFor(500)?.code)
        assertEquals("J", planFor(501)?.code)
        assertEquals("J", planFor(1_200)?.code)
        assertEquals("K", planFor(1_201)?.code)
        assertEquals("L", planFor(3_201)?.code)
        assertEquals("L", planFor(10_000)?.code)
        assertNull(planFor(25))
        assertNull(planFor(10_001))
    }

    @Test
    fun everyLotOnTheBenchIsInsideTheLadder() {
        assertEquals(8, LOT_DECISIONS.size)
        assertEquals(LOT_DECISIONS.size, LOT_DECISIONS.map { it.id }.distinct().size)
        LOT_DECISIONS.forEach { d ->
            val plan = planFor(d.lot)
            assertNotNull("${d.id} outside the ladder", plan)
            assertTrue("${d.id} found more than the sample", d.found <= plan!!.sample)
        }
    }

    @Test
    fun theDecisionFollowsTheAcceptNumber() {
        val thousand = LOT_DECISIONS.first { it.id == "mbc-1000" }
        val plan = planFor(thousand.lot)!!
        assertEquals(80, plan.sample)
        assertEquals("1/2", plan.acRe)

        val right = DecideCoach.judge(thousand, 80, "1/2", accept = false)!!
        assertTrue(right.right)
        assertFalse(right.shouldAccept)
        assertTrue(right.explanationEn.contains("rejected"))

        // Two defects reaches the reject number, so accepting is wrong even though 2 looks small.
        val accepted = DecideCoach.judge(thousand, 80, "1/2", accept = true)!!
        assertTrue(accepted.sampleRight && accepted.acReRight)
        assertFalse(accepted.decisionRight)
        assertFalse(accepted.right)

        val wrongSample = DecideCoach.judge(thousand, 125, "1/2", accept = false)!!
        assertFalse(wrongSample.sampleRight)
        assertFalse(wrongSample.right)

        // A lot that passes: 1 defect against accept 1.
        val sixHundred = LOT_DECISIONS.first { it.id == "pcba-600" }
        val passes = DecideCoach.judge(sixHundred, 80, "1/2", accept = true)!!
        assertTrue(passes.right)
        assertTrue(passes.shouldAccept)
    }

    @Test
    fun theOptionsOfferTheRightAnswer() {
        AQL_LADDER.forEach { plan ->
            val samples = DecideCoach.sampleOptions(plan)
            assertTrue("${plan.code} sample missing", samples.contains(plan.sample))
            assertTrue("${plan.code} too many options", samples.size in 3..4)
            val pairs = DecideCoach.acReOptions(plan)
            assertTrue("${plan.code} pair missing", pairs.contains(plan.acRe))
        }
    }

    @Test
    fun decideAnswersSurviveOnThePhone() {
        val a = mapOf("mbc-1000" to DecideAnswer("mbc-1000", 80, "1/2", false, true, true, 7L))
        val back = DecideStore.parse(DecideStore.encode(a))
        assertEquals(a, back)
        assertEquals(1, DecideStore.done(back))
        assertEquals(1, DecideStore.correct(back))
        assertEquals("pcba-600", DecideStore.next(back)?.id)
        assertTrue(DecideStore.parse("{broken").isEmpty())
        assertEquals("mbc-1000", DecideStore.next(emptyMap())?.id)
    }

    @Test
    fun everySupplierMonthHasItsNumbers() {
        assertEquals(4, SUPPLIER_MONTHS.size)
        assertEquals(SUPPLIER_MONTHS.size, SUPPLIER_MONTHS.map { it.id }.distinct().size)
        SUPPLIER_MONTHS.forEach { m ->
            assertTrue(m.pieces > 0 && m.defects > 0 && m.defects < m.pieces)
            assertTrue(m.lots > 0)
            assertTrue(m.defectEn.isNotBlank() && m.defectAr.isNotBlank())
        }
        assertEquals(2.50, SUPPLIER_MONTHS.first { it.id == "alnour-03" }.rate, 0.0001)
        assertEquals("2.50%", SUPPLIER_MONTHS.first { it.id == "alnour-03" }.rateText)
    }

    @Test
    fun theModelMessagePassesTheAskCheck() {
        SUPPLIER_MONTHS.forEach { m ->
            val check = SupplierCoach.check(m, SupplierCoach.model(m))
            assertTrue("${m.id} containment", check.containment)
            assertTrue("${m.id} root cause", check.rootCause)
            assertTrue("${m.id} corrective", check.corrective)
            assertTrue("${m.id} verification", check.verification)
            assertTrue("${m.id} deadline", check.deadline)
            assertTrue("${m.id} rate: found ${check.rateFound} for ${m.rateText}", check.rateRight)
            assertTrue("${m.id} not concrete: ${check.notes}", check.concrete)
        }
    }

    @Test
    fun aVagueMessageIsCaught() {
        val m = SUPPLIER_MONTHS.first { it.id == "alnour-03" }
        val vague = SupplierCoach.check(m, "Dear Al-Nour, we are not happy with the quality this month. Please improve and reply soon. Best regards.")
        assertFalse(vague.concrete)
        assertFalse(vague.containment)
        assertFalse(vague.rootCause)
        assertFalse(vague.corrective)
        assertFalse(vague.verification)
        assertTrue(vague.notes.any { it.contains("rate") })
    }

    @Test
    fun aWrongRateIsNamedWithTheRightOne() {
        val m = SUPPLIER_MONTHS.first { it.id == "alnour-03" }
        val wrong = SupplierCoach.check(m, "We inspected 1,200 pieces and the rate is 5% this month. Please contain the lots, send the root cause, the corrective action and the verification by 20 April.")
        assertFalse(wrong.rateRight)
        assertTrue(wrong.notes.any { it.contains("2.50%") })
        val right = SupplierCoach.check(m, "We inspected 1,200 pieces and the rate is 2.5% this month. Please contain the lots, send the root cause, the corrective action and the verification by 20 April.")
        assertTrue(right.rateRight)
        assertTrue(right.concrete)
    }

    @Test
    fun supplierAnswersSurviveOnThePhone() {
        val a = mapOf("alnour-03" to SupplierAnswer("alnour-03", "Dear Al-Nour …", true, true, 9L))
        assertEquals(a, SupplierStore.parse(SupplierStore.encode(a)))
        assertEquals(1, SupplierStore.written(a))
        assertEquals(1, SupplierStore.concrete(a))
        assertEquals("delta-05", SupplierStore.next(a)?.id)
        assertTrue(SupplierStore.parse("").isEmpty())
    }
}
