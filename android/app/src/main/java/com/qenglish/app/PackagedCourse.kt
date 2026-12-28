package com.qenglish.app

import android.content.Context
import org.json.JSONObject

/** Read-only original course content, without grading keys or learner state. */
class PackagedCourse(private val context:Context) {
    private val snapshot by lazy {JSONObject(context.assets.open("offline_course05.json").bufferedReader().use {it.readText()})}
    fun read(path:String):String?=when {
        path=="lessons" -> snapshot.getJSONArray("catalog").toString()
        path=="learning-paths" -> snapshot.getJSONObject("paths").toString()
        path.startsWith("lessons/") && path.count{it=='/'}==1 -> snapshot.getJSONObject("lessons").optJSONObject(path.substringAfter('/'))?.toString()
        else -> null
    }
}
