package com.qenglish.app

import org.json.JSONArray
import org.json.JSONObject

/** Controlled choice practice only. Never grades a free-written sentence. */
object SentenceCoachState {
    const val VERSION = "sentence-coach-1"
    fun fresh(module: JSONObject): JSONObject = obj("version" to VERSION,"index" to 0,"cases" to JSONArray().also { out ->
        module.a("cases").objects().forEach { out.put(obj("choice" to "","first" to "","checked" to false,"rewrite" to "","compared" to false)) }
    })
    fun fits(case: JSONObject, state: JSONObject): Boolean = state.optBoolean("checked") && case.a("options").objects().any { it.s("id")==state.s("choice") && it.optBoolean("correct") }
    fun parse(raw: String,module: JSONObject): JSONObject? = runCatching {
        val value=JSONObject(raw)
        require(value.s("version")==VERSION && value.opt("index") is Int)
        require(value.getInt("index") in 0 until module.a("cases").length())
        val saved=value.getJSONArray("cases");require(saved.length()==module.a("cases").length())
        val clean=fresh(module);clean.put("index",value.getInt("index"))
        for(i in 0 until saved.length()) {
            val state=saved.getJSONObject(i);val case=module.a("cases").getJSONObject(i)
            val ids=case.a("options").objects().map { it.s("id") }+""
            require(state.opt("choice") is String && state.s("choice") in ids)
            require(state.opt("first") is String && state.s("first") in ids)
            require(state.opt("rewrite") is String && state.s("rewrite").length<=1000)
            require(state.opt("checked") is Boolean && state.opt("compared") is Boolean)
            val row=obj("choice" to state.s("choice"),"first" to state.s("first"),"checked" to (state.optBoolean("checked")&&state.s("choice").isNotEmpty()),"rewrite" to state.s("rewrite"))
            row.put("compared",state.optBoolean("compared")&&fits(case,row)&&row.s("rewrite").trim().length>=10)
            clean.a("cases").put(i,row)
        }
        clean
    }.getOrNull()
    fun change(state: JSONObject,values: JSONObject): JSONObject = JSONObject(state.toString()).also { out ->
        val row=out.a("cases").getJSONObject(out.getInt("index"));values.keys().forEach { row.put(it,values.get(it)) }
    }
}
