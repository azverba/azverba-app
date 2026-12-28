package com.qenglish.app
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class FailureAnalysisStateTest {
 private val pack=JSONObject(javaClass.getResource("/failure_analysis08.json")!!.readText())
 private val cases=FailureAnalysisState.cases(pack)
 private fun written():JSONObject=FailureAnalysisState.freshWork().put("text",cases[0].s("model")).also{w->cases[0].a("questions").objects().forEach{w.getJSONObject("choices").put(it.s("id"),it.s("correct_option"))}}
 @Test fun packetFactsAndNineQuestionKeysMatch(){
  assertEquals("failure-analysis-1",pack.s("version"));assertEquals(9,cases.sumOf{it.a("questions").length()})
  assertEquals(24,cases[0].getJSONObject("facts").getInt("sample_units"))
  assertEquals(3,cases[0].getJSONObject("facts").getInt("distinct_affected_units"))
  cases.forEach{c->assertFalse(c.getJSONObject("facts").getBoolean("cause_verified"));assertFalse(c.getJSONObject("facts").getBoolean("release_recorded"));assertNotEquals(c.s("reading"),c.a("audio").objects().joinToString(" "){it.s("text")})}
 }
 @Test fun firstSnapshotImmutableHelpNotBackdatedAndRevisionMustChange(){
  var w=written();assertTrue(FailureAnalysisState.canSnapshot(w,cases[0]))
  w=FailureAnalysisState.snapshot(w,cases[0],"first",1000L)
  w.put("model",true).put("reflection","I restored the distinct unit count.")
  assertFalse(FailureAnalysisState.canSnapshot(w,cases[0]))
  w.put("text",w.s("text").replace("initially checked","first examined"))
  w=FailureAnalysisState.snapshot(w,cases[0],"revision",2000L)
  assertEquals(2,w.a("snapshots").length())
  assertFalse(w.a("snapshots").getJSONObject(0).getJSONObject("help").getBoolean("model"))
  assertTrue(w.a("snapshots").getJSONObject(1).getJSONObject("help").getBoolean("model"))
  assertEquals(cases[0].s("model"),w.a("snapshots").getJSONObject(0).s("text"))
 }
 @Test fun stateRoundTripAndStepGate(){
  val state=FailureAnalysisState.fresh();assertFalse(FailureAnalysisState.canOpen(state,1))
  var w=written();w=FailureAnalysisState.snapshot(w,cases[0],"A",1000L);w.put("reflection","I restored the original sample scope.").put("text",w.s("text").replace("initially checked","first examined"));w=FailureAnalysisState.snapshot(w,cases[0],"B",2000L)
  state.a("cases").put(0,w);assertTrue(FailureAnalysisState.canOpen(state,1));assertFalse(FailureAnalysisState.canOpen(state,2));assertEquals(state.toString(),FailureAnalysisState.parse(state.toString(),pack)!!.toString())
 }
 @Test fun malformedOrUnknownSavedStateIsRejected(){
  assertNull(FailureAnalysisState.parse("broken",pack));val state=FailureAnalysisState.fresh();state.put("version","other");assertNull(FailureAnalysisState.parse(state.toString(),pack))
  val w=FailureAnalysisState.fresh();w.a("cases").getJSONObject(0).put("transcript","true");assertNull(FailureAnalysisState.parse(w.toString(),pack))
  val q=FailureAnalysisState.fresh();q.a("cases").getJSONObject(0).getJSONObject("choices").put("count","wrong");assertNull(FailureAnalysisState.parse(q.toString(),pack))
 }
 @Test fun overlongOrEmptyWritingCannotBecomeASnapshot(){
  val w=written().put("text","Too short.");assertFalse(FailureAnalysisState.canSnapshot(w,cases[0]));assertEquals(0,FailureAnalysisState.snapshot(w,cases[0],"none",1000L).a("snapshots").length())
  w.put("text","word ".repeat(141));assertFalse(FailureAnalysisState.canSnapshot(w,cases[0]))
 }
}
