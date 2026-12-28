package com.qenglish.app

import org.json.JSONArray
import org.json.JSONObject

/** Local practice records only. No grade, upload, inferred mastery or secure-exam claim. */
object FailureAnalysisState {
 const val VERSION="failure-analysis-1"
 val helpKeys=listOf("audioRequested","transcript","feedback","model","review")
 fun cases(pack:JSONObject)=listOf(pack.getJSONObject("worked_case"),pack.getJSONObject("transfer_case"),pack.getJSONObject("delayed_case"))
 fun freshWork():JSONObject=obj("choices" to JSONObject(),"firstChoices" to JSONObject(),"checked" to false,"text" to "","reflection" to "","snapshots" to JSONArray()).also{w->helpKeys.forEach{w.put(it,false)}}
 fun fresh():JSONObject=obj("version" to VERSION,"index" to 0,"cases" to JSONArray().also{a->repeat(3){a.put(freshWork())}})
 fun wordCount(text:String)=Regex("\\S+").findAll(text).count()
 fun canOpen(state:JSONObject,index:Int)=index==0||state.a("cases").getJSONObject(index-1).a("snapshots").length()>=2
 fun canSnapshot(work:JSONObject,case:JSONObject):Boolean {
  val snapshots=work.a("snapshots");val words=wordCount(work.s("text"))
  return words in 80..140&&case.a("questions").objects().all{work.getJSONObject("choices").s(it.s("id")).isNotBlank()}&&snapshots.length()<12&&
   (snapshots.length()==0||(wordCount(work.s("reflection"))>=5&&work.s("text").trim()!=snapshots.getJSONObject(snapshots.length()-1).s("text").trim()))
 }
 fun change(state:JSONObject,values:JSONObject):JSONObject=JSONObject(state.toString()).also{out->val w=out.a("cases").getJSONObject(out.getInt("index"));values.keys().forEach{w.put(it,values.get(it))}}
 fun snapshot(work:JSONObject,case:JSONObject,id:String,at:Long):JSONObject=JSONObject(work.toString()).also{out->
  if(canSnapshot(work,case))out.a("snapshots").put(obj("id" to id,"at" to at,"kind" to if(work.a("snapshots").length()==0)"first" else "revision","text" to work.s("text"),"reflection" to work.s("reflection"),"choices" to JSONObject(work.getJSONObject("choices").toString()),"help" to JSONObject().also{h->helpKeys.forEach{h.put(it,work.getBoolean(it))}}))
 }
 fun parse(raw:String,pack:JSONObject):JSONObject?=runCatching{
  val state=JSONObject(raw);require(state.s("version")==VERSION&&state.opt("index") is Int&&state.getInt("index") in 0..2)
  val rows=state.getJSONArray("cases");require(rows.length()==3)
  val definitions=cases(pack)
  fun text(o:JSONObject,key:String,max:Int){require(o.opt(key) is String&&o.getString(key).length<=max)}
  fun help(o:JSONObject){helpKeys.forEach{require(o.opt(it) is Boolean)}}
  fun choices(o:JSONObject,case:JSONObject){o.keys().forEach{key->val q=case.a("questions").objects().find{it.s("id")==key};require(q!=null&&o.opt(key) is String&&q.a("options").objects().any{it.s("id")==o.s(key)})}}
  for(i in 0..2){val w=rows.getJSONObject(i);val c=definitions[i];help(w);require(w.opt("checked") is Boolean);text(w,"text",6000);text(w,"reflection",1000);choices(w.getJSONObject("choices"),c);choices(w.getJSONObject("firstChoices"),c)
   val snaps=w.getJSONArray("snapshots");require(snaps.length()<=12);val seen=mutableSetOf<String>()
   for(n in 0 until snaps.length()){val snap=snaps.getJSONObject(n);text(snap,"id",100);require(snap.s("id").isNotBlank()&&seen.add(snap.s("id")));require(snap.opt("at") is Number&&snap.getDouble("at").isFinite()&&snap.getDouble("at")>0);require(snap.s("kind")==if(n==0)"first" else "revision");text(snap,"text",6000);text(snap,"reflection",1000);choices(snap.getJSONObject("choices"),c);help(snap.getJSONObject("help"))}
  };state
 }.getOrNull()
}
