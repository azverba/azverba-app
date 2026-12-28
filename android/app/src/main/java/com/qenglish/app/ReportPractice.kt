package com.qenglish.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import org.json.JSONObject

@Composable
fun ReportPractice(s:AppState,account:String,onCustomSave:((JSONObject,(Boolean,String)->Unit)->Unit)?=null,onSave:(List<String>,(String)->Unit)->Unit) {
    val context=LocalContext.current
    val engine=remember { ReportPatternEngine(JSONObject(context.assets.open("report_patterns.json").bufferedReader().use { it.readText() })) }
    // Deliberately not rememberSaveable, Room, a draft or a queued request.
    var customExpanded by remember(account) { mutableStateOf(false) }
    var customChoice by remember(account) { mutableStateOf("") }
    var customChoiceId by remember(account) { mutableStateOf(0) }
    var reset by remember(account) { mutableStateOf(0) }
    var expanded by remember(account) { mutableStateOf(false) }
    var report by remember(account) { mutableStateOf("") }
    var result by remember(account) { mutableStateOf<ReportResult?>(null) }
    var selected by remember(account) { mutableStateOf(setOf<String>()) }
    var status by remember(account) { mutableStateOf("") }
    fun update(text:String){ report=text.take(12000);result=null;selected=emptySet();status="" }
    Panel {
        Text(tr(s,"Local report practice","تدريب من تقريرك على الجهاز"),fontWeight=FontWeight.Bold)
        Text(tr(s,"Find reusable terms and phrase patterns without AI or uploading your report.","استخرج مصطلحات وقوالب جمل من غير AI ومن غير رفع التقرير."))
        TextButton(onClick={expanded=!expanded},enabled=!s.busy) { Text(tr(s,if(expanded)"Close report practice" else "Open report practice",if(expanded)"إغلاق التدريب" else "افتح تدريب التقرير")) }
        if(expanded){
            Text(tr(s,"Remove confidential details before pasting. English and Arabic keyword matching only. No translation, grammar review, technical judgement or fact checking.","امسح المعلومات السرية قبل اللصق. ده تطابق كلمات إنجليزي وعربي فقط، مش ترجمة أو تصحيح أو مراجعة فنية أو تأكيد للحقائق."))
            Text(tr(s,"The report is temporary in this screen, not a saved draft. Saving sends selected dictionary terms and placeholder patterns only. Number excerpts stay on this device.","التقرير مؤقت في الشاشة ومش مسودة محفوظة. الحفظ يرسل المصطلحات وقوالب الجمل المختارة فقط لحسابك. الأرقام ومقتطفاتها تفضل على جهازك."))
            Ltr { OutlinedTextField(report,{update(it)},label={Text(tr(s,"Paste report, up to 12,000 characters","الصق التقرير، بحد أقصى 12000 حرف"))},minLines=4,enabled=!s.busy,modifier=Modifier.fillMaxWidth()) }
            Text("${report.length}/12000")
            Button(onClick={result=engine.extract(report);selected=emptySet();status=""},enabled=report.isNotBlank()&&!s.busy){Text(tr(s,"Find language locally","استخرج على الجهاز"))}
            OutlinedButton(onClick={update(ReportPatternEngine.SAMPLE)},enabled=!s.busy){Text(tr(s,"Use fictional example","مثال خيالي"))}
            TextButton(onClick={update("");customChoice="";customChoiceId++;reset++},enabled=!s.busy){Text(tr(s,"Clear report and results","مسح النص والنتيجة"))}
            result?.let { r ->
                Text(tr(s,"Matches do not interpret negation or verify status. A release keyword does not mean release was approved. Phrase suggestions are reusable placeholders, not factual claims.","المطابقات ما بتفهمش النفي أو الحالة. ظهور release مش معناه الموافقة على الإفراج. الجمل خانات لإعادة الاستخدام، مش حقائق مستخرجة."))
                listOf("term","phrase").forEach { kind ->
                    Text(tr(s,if(kind=="term")"Matched terms" else "Suggested phrase patterns",if(kind=="term")"مصطلحات متطابقة" else "قوالب جمل مقترحة"),fontWeight=FontWeight.Bold)
                    if(r.entries.none{it.kind==kind})Text(tr(s,"No match in this small dictionary. Try a specific quality term.","مفيش مطابقات في القاموس الصغير ده. جرّب مصطلح جودة واضح."))
                    r.entries.filter{it.kind==kind}.forEach { e ->
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                            Checkbox(e.id in selected,{checked->selected=if(checked)selected+e.id else selected-e.id},enabled=!s.busy,modifier=Modifier.semantics {contentDescription=if(s.arabic)e.arabic else e.term})
                            Column(Modifier.weight(1f)){
                                Ltr { Text(e.term,fontWeight=FontWeight.Bold) }
                                Text(e.arabic)
                                Ltr { Text(e.definition) }
                                if(kind=="term")Text(tr(s,"Related keyword matches: ","مرات ظهور كلمات مرتبطة: ")+e.matches)
                            }
                        }
                    }
                }
                Button(onClick={onSave(selected.toList()){message->status=message;selected=emptySet()}},enabled=selected.isNotEmpty()&&!s.busy){Text(tr(s,"Save ${selected.size} selected items to my account","حفظ ${selected.size} مختار في حسابي"))}
                Text(tr(s,"Number tokens to check, not validated","أرقام لاحظتها القواعد، مش متحقق منها"),fontWeight=FontWeight.Bold)
                Text(tr(s,"No calculations or assignment to metrics. Dates or codes may appear. Check units, denominators and period yourself. Number excerpts are not saved or sent.","مفيش حساب أو ربط تلقائي بالمؤشرات. ممكن يظهر تاريخ أو كود. راجع الوحدة والمقام والفترة بنفسك. الأرقام ومقتطفاتها مش بتتحفظ ولا بتتبعت."))
                if(r.numbers.isEmpty())Text(tr(s,"No number tokens found.","مفيش أرقام متطابقة."))
                r.numbers.forEach { n-> Ltr { Text(n.value,fontWeight=FontWeight.Bold) }; Text(n.context) }
                if(r.truncatedNumbers)Text(tr(s,"First 20 number tokens only.","أول 20 رقم فقط."))
            }
            if(onCustomSave!=null) {
                TextButton(onClick={customExpanded=!customExpanded},enabled=!s.busy) {Text(tr(s,"Add a phrase outside the dictionary","ضيف عبارة مش موجودة في القاموس"))}
                if(customExpanded) {
                    if(result!=null) {
                        Text(tr(s,"Local English word groups only, not meanings or validated terms. Choose one to fill the phrase field.","مجموعات كلمات إنجليزي فقط، مش معاني أو مصطلحات معتمدة. اختار واحدة لملء خانة العبارة."))
                        ReportCandidates.extract(report).forEach {candidate->
                            TextButton(onClick={customChoice=candidate;customChoiceId++},enabled=!s.busy) {Ltr {Text(candidate)}}
                        }
                    }
                    key(account) {PersonalPhraseForm(s,customChoice,customChoiceId,reset,onCustomSave)}
                }
            }
            if(status.isNotEmpty())Text(status)
        }
    }
}
