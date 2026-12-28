package com.qenglish.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Inspect section's content and judgement, without a screen: every lot has one right defect
 * name, the verdict follows the standard written into the lot, the phone-side NCR check finds the
 * facts an inspector needs, and the answers survive on the phone.
 */
class InspectStateTest {
    @Test
    fun everyLotIsCompleteAndHasOneRightName() {
        assertEquals(10, INSPECT_SCENARIOS.size)
        assertEquals(INSPECT_SCENARIOS.size, INSPECT_SCENARIOS.map { it.id }.distinct().size)
        assertEquals(
            listOf("Painted metal back cover", "PCBA", "Labels and packaging", "Plastic parts", "Connectors"),
            INSPECT_FAMILIES.map { it.first },
        )
        INSPECT_SCENARIOS.forEach { sc ->
            assertEquals("one right name in ${sc.id}", 1, sc.defects.count { it.right })
            assertEquals("four names in ${sc.id}", 4, sc.defects.size)
            assertEquals("unique names in ${sc.id}", sc.defects.size, sc.defects.map { it.key }.distinct().size)
            listOf(sc.partEn, sc.arrivedEn, sc.standardEn, sc.observedEn, sc.whyEn, sc.ncrModel, sc.sourceEn).forEach {
                assertTrue("empty field in ${sc.id}", it.isNotBlank())
            }
            listOf(sc.partAr, sc.arrivedAr, sc.standardAr, sc.observedAr, sc.whyAr, sc.sourceAr).forEach {
                assertTrue("empty Arabic in ${sc.id}", it.any { c -> c.code in 0x0600..0x06FF })
            }
            // The pallet is checked 100%, not sampled; every other lot carries its sampling plan.
            if (sc.id == "pack-crushed") assertTrue("no 100% check in ${sc.id}", sc.arrivedEn.contains("Pallet"))
            else assertTrue("no sampling plan in ${sc.id}", sc.arrivedEn.contains("AQL 0.65") && sc.arrivedEn.contains("sample"))
            assertTrue("model line without the lot in ${sc.id}", sc.ncrModel.contains(sc.lotWord))
            assertTrue("model line without a number in ${sc.id}", sc.ncrModel.any { it.isDigit() })
        }
    }

    @Test
    fun theLotsCoverAllThreeDecisions() {
        assertEquals(6, INSPECT_SCENARIOS.count { it.decision == InspectDecision.REJECT })
        assertEquals(2, INSPECT_SCENARIOS.count { it.decision == InspectDecision.ACCEPT })
        assertEquals(2, INSPECT_SCENARIOS.count { it.decision == InspectDecision.HOLD })
    }

    @Test
    fun theSamplingPlanMatchesTheLotSize() {
        // ISO 2859-1, general level II, AQL 0.65: the lot sizes used here land on J, K, H, G and L.
        val expected =
            mapOf(
                "LN-2412" to "sample 80, accept 1, reject 2",
                "LN-2431" to "sample 80, accept 1, reject 2",
                "LN-2440" to "sample 125, accept 2, reject 3",
                "PCB-1188" to "sample 80, accept 1, reject 2",
                "PCB-1195" to "sample 50, accept 1, reject 2",
                "PCB-1201" to "sample 125, accept 2, reject 3",
                "LBL-0455" to "sample 32, accept 0, reject 1",
                "PL-778" to "sample 125, accept 2, reject 3",
                "CN-4412" to "sample 200, accept 3, reject 4",
            )
        expected.forEach { (lot, plan) ->
            val sc = INSPECT_SCENARIOS.first { it.lotWord == lot }
            assertTrue("$lot: ${sc.arrivedEn}", sc.arrivedEn.contains(plan))
        }
    }

    @Test
    fun theVerdictFollowsTheDecisionAndTheName() {
        val sc = INSPECT_SCENARIOS.first { it.id == "mbc-scratch" }
        val right = InspectCoach.judge(sc, InspectDecision.REJECT, sc.rightDefect.key)
        assertTrue(right.decisionRight)
        assertTrue(right.defectRight)
        assertTrue(right.right)
        assertEquals(InspectDecision.REJECT, right.correctDecision)

        val wrongDecision = InspectCoach.judge(sc, InspectDecision.ACCEPT, sc.rightDefect.key)
        assertFalse(wrongDecision.decisionRight)
        assertTrue(wrongDecision.defectRight)
        assertFalse(wrongDecision.right)
        assertEquals(InspectDecision.REJECT, wrongDecision.correctDecision)
        assertTrue(wrongDecision.whyEn.isNotBlank())

        val wrongName = InspectCoach.judge(sc, InspectDecision.REJECT, "sag")
        assertTrue(wrongName.decisionRight)
        assertFalse(wrongName.defectRight)
        assertFalse(wrongName.right)
        assertEquals("scratch", wrongName.correctDefect.key)

        // No decision made yet is never right.
        assertFalse(InspectCoach.judge(sc, null, sc.rightDefect.key).decisionRight)
    }

    @Test
    fun theNcrCheckReadsTheFactsAnInspectorNeeds() {
        val sc = INSPECT_SCENARIOS.first { it.id == "mbc-scratch" }
        val full = InspectCoach.checkNcr(sc, sc.ncrModel)
        assertTrue(full.found.toString(), full.found.contains("the part"))
        assertTrue(full.found.toString(), full.found.contains("the lot number"))
        assertTrue(full.found.toString(), full.found.contains("a quantity or a count"))
        assertTrue(full.found.toString(), full.found.contains("the requirement it breaks"))
        assertTrue(full.found.toString(), full.found.contains("the disposition"))
        assertTrue(full.missing.isEmpty())

        val thin = InspectCoach.checkNcr(sc, "The parts are bad. Please check.")
        assertTrue(thin.missing.contains("the lot number"))
        assertTrue(thin.missing.contains("a quantity or a count"))
        assertTrue(thin.missing.contains("the disposition"))
        assertTrue(thin.notes.any { it.contains("Too short") })
    }

    @Test
    fun theNcrCheckKeepsTheEnglishAndTheLength() {
        val sc = INSPECT_SCENARIOS.first { it.id == "pcba-bridge" }
        val arabic = InspectCoach.checkNcr(sc, "لقط PCB-1188 فيه 2 عيب في البوردة والمواصفة IPC-A-610 والقرار reject ونرفض اللوط ده النهاردة بالكامل")
        assertTrue(arabic.notes.any { it.contains("English only") })

        val long = InspectCoach.checkNcr(sc, "Lot PCB-1188 board 2 IPC-A-610 reject " + "word ".repeat(120))
        assertTrue(long.notes.any { it.contains("Long") })

        val clean = InspectCoach.checkNcr(sc, sc.ncrModel)
        assertTrue(clean.notes.any { it.contains("Every fact is there") })
    }

    @Test
    fun theAnswersRoundTripAndCountProgress() {
        val a =
            mapOf(
                "mbc-scratch" to InspectAnswer("mbc-scratch", "reject", "scratch", "Lot LN-2412 …", true, true, 11L),
                "pcba-bridge" to InspectAnswer("pcba-bridge", "accept", "bridge", "Lot PCB-1188 …", true, false, 12L),
                "pcba-coc" to InspectAnswer("pcba-coc", "", "", "half written", false, false, 13L),
            )
        val back = InspectStore.parse(InspectStore.encode(a))
        assertEquals(a.keys, back.keys)
        assertEquals(a["mbc-scratch"], back["mbc-scratch"])
        assertEquals(2, InspectStore.inspected(back))
        assertEquals(1, InspectStore.correct(back))
        assertEquals("mbc-thickness", InspectStore.next(back)?.id)
    }

    @Test
    fun aDamagedStoreIsEmptyAndTheNextLotIsTheFirst() {
        assertTrue(InspectStore.parse("{broken").isEmpty())
        assertTrue(InspectStore.parse("{}").isEmpty())
        assertTrue(InspectStore.parse("").isEmpty())
        assertEquals(INSPECT_SCENARIOS.first().id, InspectStore.next(emptyMap())?.id)
        val all = INSPECT_SCENARIOS.associate { it.id to InspectAnswer(it.id, "reject", "scratch", "", true, true, 1L) }
        assertNull(InspectStore.next(all))
    }

    @Test
    fun everyLotCanBeFoundByItsOwnId() {
        INSPECT_SCENARIOS.forEach { sc ->
            assertNotNull("${sc.id} not reachable", INSPECT_SCENARIOS.firstOrNull { it.id == sc.id })
            assertTrue("${sc.id} has no part words", sc.partWords.isNotEmpty())
            assertTrue("${sc.id} has no requirement words", sc.requirementWords.isNotEmpty())
        }
    }
}
