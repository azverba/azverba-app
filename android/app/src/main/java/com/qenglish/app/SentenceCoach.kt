package com.qenglish.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import kotlinx.coroutines.CancellationException

@Composable
fun SentenceCoach(m: AppModel,s: AppState,module: JSONObject,locked: Boolean,onExample: ()->Unit) {
    val owner=m.repo.owner;val moduleId=module.s("id");val storageKey="sentencecoach07:$moduleId:${SentenceCoachState.VERSION}"
    var state by remember(owner,moduleId) { mutableStateOf(SentenceCoachState.fresh(module).toString()) }
    var ready by remember(owner,moduleId) { mutableStateOf(false) }
    var dirty by remember(owner,moduleId) { mutableStateOf(false) }
    var persist by remember(owner,moduleId) { mutableStateOf(true) }
    var open by remember(owner,moduleId) { mutableStateOf(false) }
    var about by remember(owner,moduleId) { mutableStateOf(false) }
    var confirm by remember(owner,moduleId) { mutableStateOf(false) }
    var storageError by remember(owner,moduleId) { mutableStateOf("") }
    val snapshot=JSONObject(state);val index=snapshot.getInt("index");val case=module.a("cases").getJSONObject(index);val answer=snapshot.a("cases").getJSONObject(index)
    val fits=SentenceCoachState.fits(case,answer);val selected=case.a("options").objects().find { it.s("id")==answer.s("choice") }
    LaunchedEffect(owner,moduleId) {
        if(owner.isBlank())return@LaunchedEffect
        try {
            val raw=m.repo.draft(storageKey)
            if(m.repo.owner!=owner)return@LaunchedEffect
            if(raw.isNotBlank()) {
                val parsed=SentenceCoachState.parse(raw,module)
                if(parsed!=null)state=parsed.toString() else {persist=false;storageError=tr(s,"Saved workshop could not be opened and was kept unchanged. New work is temporary until you start a new copy.","نسخة الورشة ما اتفتحتش وسيبتها زي ما هي. الشغل الجديد مؤقت لحد ما تبدأ نسخة جديدة.")}
            }
        }catch(e:Exception) {if(e is CancellationException)throw e;persist=false;storageError=tr(s,"Local storage unavailable. Work lasts only in this session.","التخزين المحلي مش متاح. الشغل للجلسة دي بس.")}
        ready=true
    }
    LaunchedEffect(state,ready,dirty,persist,owner,moduleId) {
        if(ready&&dirty&&persist&&owner.isNotBlank()&&m.repo.owner==owner) {
            try {m.repo.draft(storageKey,state);dirty=false}
            catch(e:Exception) {if(e is CancellationException)throw e;storageError=tr(s,"Local saving failed. Copy your rewrite before leaving.","الحفظ المحلي فشل. انسخ صياغتك قبل الخروج.")}
        }
    }
    LaunchedEffect(open,answer.optBoolean("compared"),locked) {if(open&&answer.optBoolean("compared")&&!locked)onExample()}
    fun change(values: JSONObject) {state=SentenceCoachState.change(JSONObject(state),values).toString();dirty=true}
    val disabled=s.busy||!ready
    Panel {
        Text(tr(s,"Sentence workshop / guided practice","ورشة الجملة / ممارسة موجهة"),color=MaterialTheme.colorScheme.primary)
        Text(tr(s,"Repair the meaning before making the message longer","صلح المعنى قبل ما تطول الرسالة"),style=MaterialTheme.typography.titleLarge)
        Text(tr(s,"Identify the problem, write your repair, then compare an example and try another case. Choice feedback applies only to the supplied options, not your free writing.","اختار سبب المشكلة، اكتب إصلاحك، وبعدها قارن بمثال وجرب حالة مختلفة. تقييم الاختيار خاص بالبدائل المكتوبة، مش درجة لكتابتك الحرة."))
        TextButton(onClick={about=!about}) {Text(tr(s,"Local work and limits","عن الحفظ وحدود التدريب"))}
        if(about)Text(tr(s,"Separate from lesson drafts/history. Work is local to this account on this phone, not synced or counted toward activity or level. These fictional cases differ from the lesson; do not copy their names or figures into its draft.","منفصلة عن مسودة الدرس وسجله. الشغل محلي للحساب ده على الموبايل، مش بيتزامن أو يرفع نشاطك ومستواك. الحالات خيالية ومختلفة عن الدرس؛ ما تنقلش أسماءها وأرقامها لمسودته."),style=MaterialTheme.typography.bodySmall)
        if(locked)Text(tr(s,"In a fresh-case stage, the workshop and examples open after its first cloud draft save. You can draft locally now.","في مرحلة الحالة الجديدة، الورشة والأمثلة بتظهر بعد حفظ أول مسودة سحابية. تقدر تكتب محليا دلوقتي."))
        else {
            OutlinedButton(enabled=!disabled&&owner.isNotBlank(),onClick={open=!open}) {Text(if(open)tr(s,"Close workshop","اقفل الورشة") else tr(s,"Open sentence workshop","افتح ورشة الجملة"))}
            if(open) {
                Text(module.s(if(s.arabic)"title_ar" else "title"),fontWeight=FontWeight.Bold)
                Text(module.s(if(s.arabic)"goal_ar" else "goal"))
                Text(tr(s,"Case ${index+1} / ${module.a("cases").length()} · not a mastery score","حالة ${index+1} من ${module.a("cases").length()} · مش نسبة إتقان"))
                Text(tr(s,"Fictional record","السجل الخيالي"),fontWeight=FontWeight.Bold);Ltr {Text(case.s("record"))}
                Text(tr(s,"Sentence to repair","الجملة اللي محتاجة إصلاح"),fontWeight=FontWeight.Bold);Ltr {Text(case.s("review"))}
                Text(tr(s,"What is the main problem here?","إيه المشكلة الأساسية هنا؟"),fontWeight=FontWeight.Bold)
                case.a("options").objects().forEach { option ->
                    OutlinedButton(enabled=!disabled,onClick={change(obj("choice" to option.s("id"),"checked" to false,"compared" to false))},modifier=Modifier.fillMaxWidth()) {
                        Column {Ltr {Text((if(answer.s("choice")==option.s("id"))"✓ " else "")+option.s("text"))};if(s.arabic)Text(option.s("text_ar"))}
                    }
                }
                Button(enabled=!disabled&&answer.s("choice").isNotBlank(),onClick={change(obj("checked" to true,"first" to answer.s("first").ifBlank {answer.s("choice")}))}) {Text(tr(s,"Check my choice","راجع اختياري"))}
                if(answer.optBoolean("checked")&&selected!=null) {
                    Text(if(fits)tr(s,"This reason fits the case.","السبب ده مناسب للحالة.") else tr(s,"Review this reason and try again.","راجع السبب ده وجرب تاني."),fontWeight=FontWeight.Bold)
                    Ltr {Text(selected.s("feedback"))};if(s.arabic)Text(selected.s("feedback_ar"))
                }
                if(answer.s("first").isNotBlank()) {
                    val firstFits=case.a("options").objects().any {it.s("id")==answer.s("first")&&it.optBoolean("correct")}
                    Text(if(firstFits)tr(s,"Your first checked choice fit these options. This is not a general assessment.","أول اختيار اتراجع كان مناسب للبدائل دي. ده مش تقييم عام.") else tr(s,"Your first checked choice needed review. A correction after help is practice, not independent success.","أول اختيار اتراجع احتاج مراجعة. التصحيح بعد المساعدة تدريب، مش نجاح مستقل."),style=MaterialTheme.typography.bodySmall)
                }
                Ltr {Text(case.s("rewrite_prompt"))}
                Ltr {OutlinedTextField(value=answer.s("rewrite"),onValueChange={change(obj("rewrite" to it.take(1000),"compared" to false))},enabled=!disabled,label={Text(tr(s,"Your English repair before the example","إصلاحك بالإنجليزي قبل المثال"))},modifier=Modifier.fillMaxWidth(),minLines=4)}
                OutlinedButton(enabled=!disabled&&fits&&answer.s("rewrite").trim().length>=10,onClick={change(obj("compared" to true))}) {Text(tr(s,"Compare my repair with an example","قارن إصلاحي بمثال"))}
                if(!answer.optBoolean("compared"))Text(tr(s,"Check a fitting reason and write a real sentence first. Different wording is not automatically wrong.","راجع سبب مناسب واكتب جملة فعلية الأول. اختلاف الصياغة مش معناه إنها غلط."),style=MaterialTheme.typography.bodySmall)
                if(answer.optBoolean("compared")) {
                    Text(tr(s,"Example for comparison, not an automatic grade","مثال للمقارنة، مش تصحيح آلي"),fontWeight=FontWeight.Bold)
                    Ltr {Text(case.s("model"));Text(case.s("explanation"))};if(s.arabic)Text(case.s("explanation_ar"))
                    Ltr {Text(case.s("focus"),fontWeight=FontWeight.Bold)};if(s.arabic)Text(case.s("focus_ar"))
                    Text(tr(s,"Return to your rewrite. Did it preserve figures, scope, timing and limits? Choose one phrase to revise yourself, or note what you are still unsure about.","ارجع لصياغتك: هل حافظت على الأرقام والنطاق والزمن والحدود؟ اختار عبارة تصلحها بنفسك، أو سجل نقطة لسه مش متأكد منها."))
                }
                if(index>0)OutlinedButton(enabled=!disabled,onClick={state=JSONObject(state).put("index",index-1).toString();dirty=true}) {Text(tr(s,"Previous case","ارجع للحالة السابقة"))}
                if(index<module.a("cases").length()-1)Button(enabled=!disabled&&answer.optBoolean("compared"),onClick={state=JSONObject(state).put("index",index+1).toString();dirty=true}) {Text(tr(s,"Try another case","جرب حالة مختلفة"))}
                if(answer.optBoolean("compared")&&index==module.a("cases").length()-1)Text(tr(s,"You compared both cases with support, not mastery certification. Apply this review to the lesson task using its own facts.","قارنت الحالتين بمساعدة، مش شهادة إتقان. طبق المراجعة على مهمة الدرس بوقائعها هي."))
                Text(tr(s,"Return to the lesson draft below. No workshop text is inserted automatically.","ارجع لمسودة الدرس تحت. مفيش نص من الورشة بيتنقل تلقائيا."))
                TextButton(enabled=!disabled,onClick={confirm=true}) {Text(if(persist)tr(s,"Clear this workshop only","امسح شغل الورشة دي فقط") else tr(s,"Start a new copy","ابدأ نسخة جديدة"))}
                if(confirm) {
                    Text(tr(s,"Clear only this module workshop choices and rewrites? Lesson drafts, cloud attempts and other data will not change.","تمسح اختيارات وصياغات ورشة الوحدة دي بس؟ مسودة الدرس والسحابة وباقي البيانات مش هيتغيروا."))
                    Button(enabled=!disabled,onClick={state=SentenceCoachState.fresh(module).toString();persist=true;dirty=true;storageError="";confirm=false}) {Text(tr(s,"Clear workshop","امسح الورشة"))}
                    TextButton(onClick={confirm=false}) {Text(tr(s,"Cancel","إلغاء"))}
                }
            }
        }
        if(storageError.isNotBlank())Text(storageError,color=MaterialTheme.colorScheme.error)
    }
}
