package com.qenglish.app
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WorkSessionPlanTest {
 private fun record(path:Int=0)=WorkSessionPlan.Record(path,JSONObject(javaClass.getResource("/"+WorkPaths.all[path].asset)!!.readText()),null)
 private fun fresh(path:Int=0)=record(path).let{it.copy(state=InspectionPathState.fresh(it.pack.s("version")))}
 @Test fun freshStartsAtFirstPathWithoutCountingUnseenCardsAsDue(){val p=WorkSessionPlan.pick((0..3).map{record(it)},1000);assertEquals(0,p.path);assertEquals(0,p.index);assertNull(p.reviewCard)}
 @Test fun savedDraftBeatsFreshPathAndUsesItsExactIndex(){val r=fresh(2);r.state!!.put("index",7);r.state!!.a("steps").getJSONObject(7).put("text","Existing later draft");val raw=r.state!!.toString();val p=WorkSessionPlan.pick(listOf(record(),r),1000);assertEquals(2,p.path);assertEquals(7,p.index);assertEquals(raw,r.state!!.toString())}
 @Test fun questionsAlsoCountAsUnfinishedWork(){val r=fresh(3);r.state!!.a("steps").getJSONObject(0).getJSONObject("choices").put("q1","0");assertEquals(3,WorkSessionPlan.pick(listOf(record(),r),1000).path)}
 @Test fun mostRecentSavedPracticeWinsWithStableTie(){val a=fresh(1);val b=fresh(2);listOf(a,b).forEach{it.state!!.a("steps").getJSONObject(0).put("text","Synthetic saved draft")};val rated=InspectionPathState.rate(b.state!!,"1:2",true,500);val newer=b.copy(state=rated);val p=WorkSessionPlan.pick(listOf(a,newer),70000);assertEquals(2,p.path);assertEquals(7,p.reviewCard)}
 @Test fun invalidRecordsAreNotReplacedOrSelectedAsFresh(){val invalid=record().copy(invalid=true);val p=WorkSessionPlan.pick(listOf(invalid,record(1)),1000);assertEquals(1,p.path);val blocked=WorkSessionPlan.pick(listOf(invalid),1000);assertTrue(blocked.recovery)}
 @Test fun completedCurrentStepAdvancesAndDoesNotEraseSnapshots(){val r=fresh();val state=r.state!!;val step=r.pack.a("steps").getJSONObject(0);var w=InspectionPathState.freshWork().put("text",step.s("model")).put("checked",true);step.a("questions").objects().forEach{w.getJSONObject("choices").put(it.s("id"),it.s("correct_option"))};w=InspectionPathState.keep(w,step,"first",1000);w.put("text",w.s("text")+" Updated.").put("reflection","I corrected the scope and next action.");w=InspectionPathState.keep(w,step,"revision",2000);state.a("steps").put(0,w);assertTrue(InspectionPathState.done(w,step));val before=state.toString();assertEquals(1,WorkSessionPlan.nextIndex(r));assertEquals(before,state.toString())}
}
