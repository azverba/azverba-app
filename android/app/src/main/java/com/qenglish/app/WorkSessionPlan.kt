package com.qenglish.app

import org.json.JSONObject

/** Selection reads current owner-local records only. It never fetches or writes cloud copies. */
object WorkSessionPlan {
 data class Record(val path:Int,val pack:JSONObject,val state:JSONObject?,val invalid:Boolean=false)
 data class Pick(val path:Int,val index:Int,val reviewCard:Int?,val recovery:Boolean=false,val allDone:Boolean=false)
 fun hasWork(w:JSONObject)=w.s("text").isNotBlank()||w.getJSONObject("choices").length()>0||w.a("snapshots").length()>0
 fun nextIndex(r:Record):Int? {
  val state=r.state?:return if(r.invalid)null else 0
  val steps=state.a("steps");val current=state.getInt("index")
  if(!InspectionPathState.done(steps.getJSONObject(current),r.pack.a("steps").getJSONObject(current))&&hasWork(steps.getJSONObject(current)))return current
  return (0 until 12).firstOrNull{!InspectionPathState.done(steps.getJSONObject(it),r.pack.a("steps").getJSONObject(it))&&InspectionPathState.canOpen(state,it,r.pack)}
 }
 fun activity(r:Record):Long=r.state?.let{state->
  val snaps=state.a("steps").objects().flatMap{it.a("snapshots").objects()}.maxOfOrNull{it.optLong("at")}?:0L
  val cards=state.getJSONObject("cards");maxOf(snaps,cards.keys().asSequence().map{cards.getJSONObject(it).optLong("last")}.maxOrNull()?:0L)
 }?:0L
 fun reviewedDue(r:Record,now:Long):Int? {
  val cards=r.state?.getJSONObject("cards")?:return null
  return (0 until 20).filter{val c=cards.optJSONObject("${it/5}:${it%5}");c!=null&&c.optLong("due")<=now}.minByOrNull{cards.getJSONObject("${it/5}:${it%5}").optLong("due")}
 }
 fun pick(records:List<Record>,now:Long):Pick {
  require(records.isNotEmpty())
  val candidates=records.filter{!it.invalid&&nextIndex(it)!=null}
  val active=candidates.filter{it.state?.a("steps")?.objects()?.any(::hasWork)==true}
  val r=(if(active.isNotEmpty())active else candidates).maxWithOrNull(compareBy<Record>{activity(it)}.thenBy{-it.path})
  if(r!=null)return Pick(r.path,nextIndex(r)!!,reviewedDue(r,now))
  val due=records.filter{!it.invalid&&reviewedDue(it,now)!=null}.minByOrNull{it.path}
  if(due!=null)return Pick(due.path,due.state!!.getInt("index"),reviewedDue(due,now),allDone=true)
  val invalid=records.firstOrNull{it.invalid}
  if(invalid!=null)return Pick(invalid.path,0,null,recovery=true)
  val first=records.first();return Pick(first.path,first.state?.getInt("index")?:0,null,allDone=true)
 }
}
