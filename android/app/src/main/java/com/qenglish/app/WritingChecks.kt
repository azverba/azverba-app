package com.qenglish.app

/** Local formatting hints. No grammar/fact score and no network. */
fun writingChecks(text: String, doc: String = "supplier_email"): List<String> {
    if (text.isBlank()) return listOf("Draft is empty.")
    val issues=mutableListOf<String>()
    val lines=text.lines()
    fun has(pattern:String)=Regex(pattern,setOf(RegexOption.IGNORE_CASE,RegexOption.MULTILINE)).containsMatchIn(text)
    if(Regex("\\[[^\\]]+\\]").containsMatchIn(text)) issues.add("Unfilled bracketed placeholders remain.")
    if(lines.any { Regex("^\\s*[^:\\n]{1,55}:\\s*$").matches(it) }) issues.add("A labelled section is empty.")
    if(doc in listOf("supplier_email","followup_email") && !has("^subject\\s*:\\s*\\S")) issues.add("Add a nonempty Subject: line.")
    if(doc in listOf("quality_report","iqc_report","rma_report","presentation") && !has("^(title|period|subject)( and reference)?\\s*:\\s*\\S")) issues.add("Add a title or period heading.")
    val required=mapOf("ncr" to listOf("Requirement","Observed evidence","Requested action"),"capa" to listOf("Effectiveness criteria","Results","Pending evidence"),"meeting_minutes" to listOf("Decisions","Actions"),"quality_report" to listOf("Scope","Results","Limitations"),"8d" to listOf("D2","D3","D4"))
    for(section in required[doc].orEmpty()) if(!has("^\\s*"+section+"[^:\\n]*:\\s*\\S")) issues.add("Check required section: $section.")
    val prose=text.replace(Regex("^Subject:.*$",setOf(RegexOption.IGNORE_CASE,RegexOption.MULTILINE)),"")
    if(Regex("(^|[.!?]\\s+)[a-z]",RegexOption.MULTILINE).containsMatchIn(prose)) issues.add("Check sentence-start capitalization.")
    if(Regex("\\S {2,}\\S").containsMatchIn(text)) issues.add("Repeated spaces inside a line.")
    if(Regex("[ ,;:]$").containsMatchIn(text.trim()) || Regex("[!?.,]{2,}|\\s+[,.!?;]").containsMatchIn(text)) issues.add("Check basic punctuation or spacing.")
    if(lines.any { Regex("^\\s*-\\s+").containsMatchIn(it) } && lines.any { Regex("^\\s*[•*]\\s+").containsMatchIn(it) }) issues.add("Use a consistent bullet style.")
    if(lines.any { '\t' in it }) issues.add("Tabs may misalign; use consistent spacing.")
    return issues
}
