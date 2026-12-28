package com.qenglish.app

import org.json.JSONArray
import org.json.JSONObject

/** Keep an unacknowledged 0.5 save byte-shape compatible when only new metadata differs.
 * The caller retains its original request ID. This does not classify writing quality.
 */
object PracticeSaveCompatibility {
    private val fields=listOf("unit_id","stage","text","answers","reflection","baseline_client_id")
    private fun same(a:Any?,b:Any?):Boolean = when {
        a==null || a===JSONObject.NULL -> b==null || b===JSONObject.NULL
        b==null || b===JSONObject.NULL -> false
        a is JSONObject && b is JSONObject -> a.length()==b.length() && a.keys().asSequence().all { b.has(it) && same(a.opt(it),b.opt(it)) }
        a is JSONArray && b is JSONArray -> a.length()==b.length() && (0 until a.length()).all { same(a.opt(it),b.opt(it)) }
        else -> a==b
    }
    fun originalBodyIfUnchanged(current:JSONObject,pendingSignature:String):JSONObject {
        if(pendingSignature.isBlank())return current
        val original=runCatching { JSONObject(pendingSignature) }.getOrNull() ?: return current
        return if(fields.all { original.has(it) && current.has(it) && same(original.opt(it),current.opt(it)) }) original else current
    }
}
