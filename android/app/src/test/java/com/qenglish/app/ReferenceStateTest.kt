package com.qenglish.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Reference sheets: complete in both languages, consistent with the ladder the Decide section
 * uses, and findable by the words he would actually type.
 */
class ReferenceStateTest {
    @Test
    fun everySheetIsCompleteInBothLanguages() {
        assertEquals(6, REF_SHEETS.size)
        assertEquals(REF_SHEETS.size, REF_SHEETS.map { it.id }.distinct().size)
        REF_SHEETS.forEach { sheet ->
            assertTrue("${sheet.id} no rows", sheet.rows.size >= 3)
            assertTrue("${sheet.id} no English title", sheet.titleEn.isNotBlank())
            assertTrue("${sheet.id} Arabic title missing", sheet.titleAr.any { it.code in 0x0600..0x06FF })
            assertTrue("${sheet.id} Arabic intro missing", sheet.introAr.any { it.code in 0x0600..0x06FF })
            assertTrue("${sheet.id} notes missing", sheet.notesEn.isNotEmpty() && sheet.notesAr.size == sheet.notesEn.size)
            sheet.rows.forEach { row ->
                // The AQL rows are lot ranges and code letters, so they carry no Arabic prose.
                if (sheet.id == "aql") {
                    assertTrue("${sheet.id} row blank", row.a.isNotBlank() && row.b.isNotBlank() && row.c.isNotBlank())
                } else {
                    assertTrue("${sheet.id} row Arabic missing", listOf(row.aAr, row.bAr).any { cell -> cell.any { c -> c.code in 0x0600..0x06FF } })
                }
            }
        }
        assertEquals(RefCategory.values().toList(), REF_SHEETS.map { it.category }.distinct())
    }

    @Test
    fun theAqlSheetIsTheSameLadderDecideUses() {
        val sheet = REF_SHEETS.first { it.id == "aql" }
        assertEquals(AQL_LADDER.size, sheet.rows.size)
        sheet.rows.forEachIndexed { i, row ->
            val plan = AQL_LADDER[i]
            assertEquals(plan.code, row.b)
            assertEquals("${plan.sample} · ${plan.acRe}", row.c)
        }
        assertTrue(sheet.introEn.contains("AQL 0.65") && sheet.introEn.contains("level II"))
    }

    @Test
    fun theFlowsHaveTheirSteps() {
        assertEquals(7, REF_SHEETS.first { it.id == "ncr-flow" }.rows.size)
        assertEquals(8, REF_SHEETS.first { it.id == "eight-d" }.rows.size)
        assertEquals(3, REF_SHEETS.first { it.id == "classes" }.rows.size)
        assertTrue(REF_SHEETS.first { it.id == "defect-words" }.rows.size >= 20)
        assertTrue(REF_SHEETS.first { it.id == "sampling-practice" }.rows.size >= 6)
    }

    @Test
    fun searchFindsTheWordHeWouldType() {
        fun ids(query: String, category: RefCategory? = null) = RefSearch.filter(REF_SHEETS, query, category).map { it.id }

        assertTrue(ids("bridge").contains("defect-words"))
        assertTrue(ids("خدش").contains("defect-words"))
        assertTrue(ids("aql").contains("aql"))
        assertTrue(ids("containment").contains("ncr-flow"))
        assertTrue(ids("احتواء").contains("ncr-flow"))
        assertTrue(ids("root cause").contains("eight-d"))
        assertTrue(ids("lot size").contains("aql"))
        assertTrue(ids("zzz nothing here").isEmpty())
        // A category narrows the same search.
        assertEquals(listOf("aql", "sampling-practice"), ids("", RefCategory.SAMPLING))
        assertEquals(listOf("eight-d"), ids("root cause", RefCategory.EIGHT_D))
        assertTrue(ids("root cause", RefCategory.DEFECTS).isEmpty())
        assertFalse(RefSearch.filter(REF_SHEETS, "", null).isEmpty())
    }

    @Test
    fun nothingOnTheSheetsClaimsToBeTheStandardItself() {
        REF_SHEETS.forEach { sheet ->
            val text = sheet.haystack
            assertFalse("${sheet.id} looks like copied standard text", text.contains("shall be") || text.contains("clause "))
        }
    }
}
