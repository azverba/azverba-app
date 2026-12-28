package com.qenglish.app

import java.util.Locale
import org.json.JSONObject

data class ReportEntry(val id:String,val kind:String,val term:String,val arabic:String,val definition:String,val example:String,val matches:Int=0)
data class NumberToken(val value:String,val context:String)
data class ReportResult(val entries:List<ReportEntry>,val numbers:List<NumberToken>,val truncatedNumbers:Boolean)

class ReportPatternEngine(data:JSONObject) {
    private val limit=data.optInt("limit",12000)
    private val entries=data.getJSONArray("entries").objects()
    private fun normalize(text:String)=text.lowercase(Locale.ROOT).replace(Regex("[\u064B-\u065F\u0670\u0640]"),"")
        .replace(Regex("[أإآ]"),"ا").replace("ى","ي").replace(Regex("[\\s\\p{Z}]+")," ").trim()
    fun extract(input:String):ReportResult {
        require(input.length<=limit) { "Report exceeds 12,000 characters." }
        val text=normalize(input)
        val found=entries.mapNotNull { e ->
            val positions=mutableSetOf<Int>()
            e.a("aliases").strings().map(::normalize).toSet().forEach { alias ->
                val regex=Regex("(^|[^\\p{L}\\p{N}_])(${Regex.escape(alias)})(?=$|[^\\p{L}\\p{N}_])")
                regex.findAll(text).forEach { m -> positions.add(m.range.first+m.groupValues[1].length) }
            }
            if(positions.isEmpty()) null else ReportEntry(e.s("id"),e.s("kind"),e.s("term"),e.s("arabic"),e.s("definition"),e.s("example"),positions.size)
        }
        val regex=Regex("(?<![\\p{L}\\p{N}_])[-+]?\\p{Nd}+(?:[.,\u066B\u066C]\\p{Nd}+)*(?:\\s?[%٪])?(?![\\p{L}\\p{N}_])")
        val matches=regex.findAll(input).take(21).toList()
        val numbers=matches.take(20).map { m ->
            val at=m.range.first
            val start=maxOf(0,input.lastIndexOf('\n',at)+1,at-55)
            val next=input.indexOf('\n',at)
            val end=minOf(input.length,if(next<0) input.length else next,at+m.value.length+75)
            NumberToken(m.value,input.substring(start,end).trim())
        }
        return ReportResult(found,numbers,matches.size>20)
    }
    companion object {
        const val SAMPLE="Fictional Line 2 day shift: We inspected 1,200 units. Eighteen units were nonconforming (1.5%). Lot D17 remains on hold. The root cause is not yet verified. The next update needs an action owner and a dated checkpoint."
    }
}
