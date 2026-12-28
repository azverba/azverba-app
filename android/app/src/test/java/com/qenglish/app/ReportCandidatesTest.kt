package com.qenglish.app

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class ReportCandidatesTest {
    @Test fun sharedBoundaryPrivacyAndRankingCases() {
        val cases=JSONArray(javaClass.classLoader!!.getResource("report_candidates05.json")!!.readText())
        for(case in cases.objects()) assertEquals(case.s("name"),case.a("expected").strings(),ReportCandidates.extract(case.s("input")))
        assertEquals(12,ReportCandidates.extract("AA BB CC DD EE FF GG HH II JJ KK LL MM NN OO").size)
        try {ReportCandidates.extract("x".repeat(12001));fail("Oversized input must be rejected")}catch(_:IllegalArgumentException){}
    }
}
