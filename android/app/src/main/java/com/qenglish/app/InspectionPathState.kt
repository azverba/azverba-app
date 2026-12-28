package com.qenglish.app

import org.json.JSONArray
import org.json.JSONObject

/** Recorded practice, not a trusted exam, free-writing grade or cloud activity. */
object InspectionPathState {
 const val VERSION="inspection-path-1"
 const val COUNT=12
 val helpKeys=listOf("audioRequested","transcript","feedback","model","review","language")
 fun freshWork()=obj("choices" to JSONObject(),"firstChoices" to JSONObject(),"checked" to false,"text" to "","reflection" to "","snapshots" to JSONArray()).also{w->helpKeys.forEach{w.put(it,false)}}
 fun fresh(version:String=VERSION)=obj("version" to version,"index" to 0,"steps" to JSONArray().also{a->repeat(COUNT){a.put(freshWork())}},"cards" to JSONObject())
 fun words(text:String)=Regex("\\S+").findAll(text).count()
 fun correct(w:JSONObject,c:JSONObject)=c.a("questions").objects().all{w.getJSONObject("choices").s(it.s("id"))==it.s("correct_option")}
 fun done(w:JSONObject,c:JSONObject)=w.a("snapshots").length()>=2&&correct(w.a("snapshots").getJSONObject(w.a("snapshots").length()-1),c)
 fun canOpen(state:JSONObject,index:Int,pack:JSONObject):Boolean {
  if(index !in 0 until COUNT)return false
  val w=state.a("steps").getJSONObject(index)
  return index==0||w.s("text").isNotBlank()||w.a("snapshots").length()>0||(0 until index).all{done(state.a("steps").getJSONObject(it),pack.a("steps").getJSONObject(it))}
 }
 fun canKeep(w:JSONObject,c:JSONObject):Boolean {
  val snaps=w.a("snapshots")
  return words(w.s("text")) in 60..160&&w.optBoolean("checked")&&c.a("questions").objects().all{w.getJSONObject("choices").has(it.s("id"))}&&snaps.length()<6&&(snaps.length()==0||(correct(w,c)&&words(w.s("reflection"))>=5&&w.s("text").trim()!=snaps.getJSONObject(snaps.length()-1).s("text").trim()))
 }
 fun keep(w:JSONObject,c:JSONObject,id:String,at:Long)=JSONObject(w.toString()).also{out->if(canKeep(w,c))out.a("snapshots").put(obj("id" to id,"at" to at,"kind" to if(w.a("snapshots").length()==0)"first" else "revision","text" to w.s("text"),"reflection" to w.s("reflection"),"choices" to JSONObject(w.getJSONObject("choices").toString()),"help" to JSONObject().also{h->helpKeys.forEach{h.put(it,w.getBoolean(it))}}))}
 fun change(state:JSONObject,values:JSONObject)=JSONObject(state.toString()).also{out->val w=out.a("steps").getJSONObject(out.getInt("index"));values.keys().forEach{w.put(it,values.get(it))}}
 fun rate(state:JSONObject,id:String,again:Boolean,at:Long):JSONObject=JSONObject(state.toString()).also{out->
  if(!Regex("[0-3]:[0-4]").matches(id)||at<=0)return@also
  val old=out.getJSONObject("cards").optJSONObject(id);val reviews=(old?.optInt("reviews")?:0)+1;if(reviews>10000)return@also
  val streak=if(again)0 else ((old?.optInt("streak")?:0)+1).coerceAtMost(5)
  val days=(1 shl (streak-1).coerceAtLeast(0)).coerceAtMost(14)
  out.getJSONObject("cards").put(id,obj("reviews" to reviews,"again" to ((old?.optInt("again")?:0)+if(again)1 else 0),"streak" to streak,"last" to at,"due" to (at+if(again)60000L else days*86400000L)))
 }
 fun completed(state:JSONObject,pack:JSONObject)=(0 until COUNT).count{done(state.a("steps").getJSONObject(it),pack.a("steps").getJSONObject(it))}
 fun due(state:JSONObject,at:Long)=(0..3).sumOf{m->(0..4).count{v->val c=state.getJSONObject("cards").optJSONObject("$m:$v");c==null||c.optLong("due")<=at}}
 fun parse(raw:String,pack:JSONObject):JSONObject?=runCatching{
  require(raw.length<=400000);val s=JSONObject(raw);require(s.s("version")==pack.s("version")&&s.opt("index") is Int&&s.getInt("index") in 0 until COUNT)
  require(s.a("steps").length()==COUNT)
  fun text(o:JSONObject,k:String,n:Int){require(o.opt(k) is String&&o.getString(k).length<=n)}
  fun help(o:JSONObject){helpKeys.forEach{require(o.opt(it) is Boolean)}}
  fun choices(o:JSONObject,c:JSONObject){o.keys().forEach{k->val q=c.a("questions").objects().find{it.s("id")==k};require(q!=null&&o.opt(k) is String&&q.a("options").objects().any{it.s("id")==o.s(k)})}}
  val seen=mutableSetOf<String>()
  for(i in 0 until COUNT){val w=s.a("steps").getJSONObject(i);val c=pack.a("steps").getJSONObject(i);help(w);require(w.opt("checked") is Boolean);text(w,"text",3000);text(w,"reflection",1000);choices(w.getJSONObject("choices"),c);choices(w.getJSONObject("firstChoices"),c);val snaps=w.getJSONArray("snapshots");require(snaps.length()<=6)
   for(n in 0 until snaps.length()){val x=snaps.getJSONObject(n);text(x,"id",100);require(x.s("id").isNotBlank()&&seen.add(x.s("id")));require(x.opt("at") is Number&&x.getDouble("at").isFinite()&&x.getDouble("at")>0);require(x.s("kind")==if(n==0)"first" else "revision");text(x,"text",3000);text(x,"reflection",1000);choices(x.getJSONObject("choices"),c);help(x.getJSONObject("help"))}
  }
  val cards=s.getJSONObject("cards");cards.keys().forEach{id->val c=cards.getJSONObject(id);require(Regex("[0-3]:[0-4]").matches(id));for(k in listOf("reviews","again","streak"))require(c.opt(k) is Int);require(c.getInt("reviews") in 1..10000&&c.getInt("again") in 0..c.getInt("reviews")&&c.getInt("streak") in 0..5&&c.getInt("streak")<=c.getInt("reviews"));for(k in listOf("due","last"))require(c.opt(k) is Number&&c.getDouble(k).isFinite());require(c.getDouble("last")>0&&c.getDouble("due")>c.getDouble("last")&&c.getDouble("due")<=c.getDouble("last")+30*86400000.0)}
  s
 }.getOrNull()
}
