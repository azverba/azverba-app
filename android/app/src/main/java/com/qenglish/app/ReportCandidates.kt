package com.qenglish.app

import java.util.Locale

/** Word-group suggestions only. No translation, meaning inference or report upload. */
object ReportCandidates {
    private val stop="a an the this that these those is are was were be been being am and or but so if then than to of in on at by for from with as it its we our you your they their he she not no had has have did do does can could will would should may might were was".split(" ").toSet()
    fun extract(input:String):List<String> {
        require(input.length<=12000) {"Report exceeds 12,000 characters."}
        val words=Regex("(?<![\\p{L}\\p{N}_])[A-Za-z]{2,}(?![\\p{L}\\p{N}_])").findAll(input).toList()
        data class Candidate(val text:String,var count:Int,val first:Int)
        val found=linkedMapOf<String,Candidate>()
        for(i in 0 until words.size-1) {
            val a=words[i];val b=words[i+1]
            val gap=input.substring(a.range.last+1,b.range.first)
            if(!Regex("[ \\t]+").matches(gap)||a.value.lowercase(Locale.ROOT) in stop||b.value.lowercase(Locale.ROOT) in stop)continue
            val text=a.value+" "+b.value
            if(text.length !in 5..80)continue
            val key=text.lowercase(Locale.ROOT)
            val old=found[key]
            if(old!=null)old.count++ else found[key]=Candidate(text,1,i)
        }
        return found.values.sortedWith(compareByDescending<Candidate>{it.count}.thenBy{it.first}).take(12).map{it.text}
    }
}
