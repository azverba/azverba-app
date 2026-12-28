package com.qenglish.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

@Composable
fun FailureAnalysis(m:AppModel,s:AppState) {
 val context=LocalContext.current
 val pack=remember{JSONObject(context.assets.open("failure_analysis08.json").bufferedReader().use{it.readText()})}
 val cases=remember{FailureAnalysisState.cases(pack)}
 val owner=m.repo.owner;val storageKey="failure08:${FailureAnalysisState.VERSION}"
 var stateText by remember(owner){mutableStateOf(FailureAnalysisState.fresh().toString())}
 var playbackEpoch by remember(owner){mutableIntStateOf(0)}
 var ready by remember(owner){mutableStateOf(false)}
 var dirty by remember(owner){mutableStateOf(false)}
 var persist by remember(owner){mutableStateOf(true)}
 var notice by remember(owner){mutableStateOf("")}
 var confirm by remember(owner){mutableStateOf(false)}
 var showTranscript by remember(owner){mutableStateOf(false)}
 var showModel by remember(owner){mutableStateOf(false)}
 var showReview by remember(owner){mutableStateOf(false)}
 var languageOpen by remember(owner){mutableStateOf(false)}
 var selfOpen by remember(owner){mutableStateOf(false)}
 var historyOpen by remember(owner){mutableStateOf(false)}
 val state=JSONObject(stateText);val index=state.getInt("index");val case=cases[index];val work=state.a("cases").getJSONObject(index);val snapshots=work.a("snapshots");val first=snapshots.optJSONObject(0);val latest=snapshots.optJSONObject(snapshots.length()-1)
 val disabled=!ready||s.busy||owner.isBlank()
 LaunchedEffect(owner){
  if(owner.isBlank())return@LaunchedEffect
  try{val raw=m.repo.draft(storageKey);if(m.repo.owner!=owner)return@LaunchedEffect
   if(raw.isNotBlank()){val parsed=FailureAnalysisState.parse(raw,pack);if(parsed!=null)stateText=parsed.toString() else {persist=false;notice=tr(s,"Saved work could not be opened and is kept unchanged. Start a new copy explicitly to replace it.","النسخة المحفوظة ما اتفتحتش وسيبتها زي ما هي. ابدأ نسخة جديدة بشكل صريح لو عايز تستبدلها.")}}
  }catch(e:Exception){if(e is CancellationException)throw e;persist=false;notice=tr(s,"Local storage unavailable. New work is temporary.","التخزين المحلي مش متاح. الشغل الجديد مؤقت.")};ready=true
 }
 LaunchedEffect(stateText,ready,dirty,persist,owner){if(ready&&dirty&&persist&&owner.isNotBlank()&&m.repo.owner==owner){try{m.repo.draft(storageKey,stateText);dirty=false;notice=tr(s,"Saved locally to this account on this phone. Not synced.","اتحفظ محليا للحساب ده على الموبايل. مش متزامن.")}catch(e:Exception){if(e is CancellationException)throw e;notice=tr(s,"Local saving failed. Copy your writing before leaving.","الحفظ المحلي فشل. انسخ كتابتك قبل الخروج.")}}}
 fun change(values:JSONObject){stateText=FailureAnalysisState.change(JSONObject(stateText),values).toString();dirty=true}
 fun choose(i:Int){stateText=JSONObject(stateText).put("index",i).toString();dirty=true;showTranscript=false;showModel=false;showReview=false;confirm=false;historyOpen=false}
 fun helpLabel(h:JSONObject):String=listOf(
  if(h.optBoolean("audioRequested"))tr(s,"Audio requested, not proof of listening","تم طلب الصوت، مش إثبات استماع")else tr(s,"No audio request recorded","مفيش طلب صوت مسجل"),
  if(h.optBoolean("transcript"))tr(s,"Transcript opened","النص اتفتح")else tr(s,"Transcript not opened in this local record","النص ما اتفتحش في السجل المحلي ده"),
  if(h.optBoolean("feedback"))tr(s,"Answer feedback opened","شرح الإجابات اتفتح")else tr(s,"No answer feedback opened","شرح الإجابات ما اتفتحش"),
  if(h.optBoolean("model"))tr(s,"Writing model opened","مثال الكتابة اتفتح")else tr(s,"No writing model opened","مثال الكتابة ما اتفتحش"),
  if(h.optBoolean("review"))tr(s,"Review facts opened","وقائع المراجعة اتفتحت")else tr(s,"Review facts not opened","وقائع المراجعة ما اتفتحتش")
 ).joinToString(" · ")
 Title(pack.s(if(s.arabic)"title_ar" else "title"),pack.s(if(s.arabic)"purpose_ar" else "purpose"))
 Text(pack.s(if(s.arabic)"disclaimer_ar" else "disclaimer"),style=MaterialTheme.typography.bodySmall)
 Panel {
  Text(tr(s,"One connected unit, three records","وحدة مترابطة، ثلاث سجلات"),fontWeight=FontWeight.Bold)
  Text(tr(s,"Learn with R17, revise it, then transfer to D28. The third record is for a later revisit. Not a graded exam or CEFR placement.","اتعلم من R17 وراجع صياغتك، وبعدها طبق على D28. السجل الثالث للرجوع في وقت لاحق. ده مش امتحان بدرجة ولا تحديد مستوى CEFR."))
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){cases.forEachIndexed{i,c->OutlinedButton(enabled=!disabled&&FailureAnalysisState.canOpen(state,i),onClick={choose(i)},modifier=Modifier.weight(1f)){Ltr{Text((if(i==index)"✓ " else "")+c.s("id").removePrefix("FA-"))}}}}
  Text(tr(s,"The next record opens after a first draft and a changed revision with a reflection. Saves document practice, not passing or mastery.","السجل التالي بيفتح بعد مسودة أولى ومراجعة مختلفة معاها تفسير للتعديل. الحفظ بيوثق التدريب، مش نجاح أو إتقان."))
  Text(tr(s,"Local to this account and phone. No cloud save, sync, activity credit or AI grading. Sign-out clears local data. Copy important writing before signing out.","الشغل محلي للحساب والموبايل. مفيش حفظ سحابي أو مزامنة أو احتساب نشاط أو تقييم ذكاء اصطناعي. الخروج بيمسح البيانات المحلية. انسخ كتابتك المهمة قبل الخروج."),style=MaterialTheme.typography.bodySmall)
 }
 if(index==2)Panel {
  Text(tr(s,"A later revisit, not an automatic independence result","رجوع في وقت لاحق، مش نتيجة استقلالية تلقائية"),fontWeight=FontWeight.Bold)
  val start=state.a("cases").getJSONObject(0).a("snapshots").optJSONObject(0)?.optLong("at")?:0L
  val later=start>0&&System.currentTimeMillis()-start>=48L*3600000L
  Text(if(later)tr(s,"At least 48 hours have elapsed since the first local R17 snapshot. Timing alone does not prove independent use.","مر على أول نسخة R17 محلية 48 ساعة على الأقل. الوقت لوحده مش دليل على استقلالية المحاولة.")else tr(s,"Fewer than 48 hours have elapsed, or the earlier time is unavailable. You can practise now, but this is an early retry, not delayed-use evidence.","لسه ما عداش 48 ساعة، أو الوقت السابق مش متاح. تقدر تتدرب دلوقتي، لكن دي إعادة مبكرة مش دليل استخدام بعد فترة."))
  Text(tr(s,"Two days is an authoring suggestion, not a validated spacing optimum. Help remains allowed and recorded.","اليومين اقتراح لتنظيم التدريب، مش مدة مثالية مثبتة. المساعدة متاحة وبتتسجل."))
 }
 Panel {
  Text(tr(s,"01 / Read the preliminary record","01 / اقرأ السجل المبدئي"),color=MaterialTheme.colorScheme.primary)
  Ltr{Text(case.s("id"),style=MaterialTheme.typography.titleLarge);Text(case.s("reading"))}
  Text(tr(s,"What is being counted: logged events or different physical units? Keep that question open for the update.","الحاجة اللي بتتعد إيه: مرات العطل المسجلة ولا وحدات مختلفة؟ خليك منتبه للسؤال ده وانت بتسمع التحديث."))
 }
 Panel {
  Text(tr(s,"02 / Hear the new information","02 / اسمع المعلومة الجديدة"),color=MaterialTheme.colorScheme.primary)
  Text(tr(s,"The update changes the record","التحديث بيصحح السجل"),style=MaterialTheme.typography.titleLarge)
  Text(tr(s,"Try listening before opening the transcript. Replay and slow playback are allowed. If audio is unavailable or unsuitable, use the transcript with no penalty. Access path is not an ability score.","جرّب تسمع قبل فتح النص. تقدر تعيد وتبطّأ الصوت. لو الصوت مش متاح أو مش مناسب استخدم النص من غير عقوبة. طريقة الوصول مش درجة قدرة."))
  key(owner,index,playbackEpoch){SpeakButton(case.a("audio").objects().joinToString(" "){it.s("speaker")+": "+it.s("text")},s,m.repo,onStart={change(obj("audioRequested" to true))})}
  Text(tr(s,"Server voice first, like the rest of the app. The device voice is only a fallback. If unavailable, open the transcript.","صوت السيرفر أولًا زي باقي التطبيق. صوت الجهاز احتياطي فقط. لو مش متاح افتح النص."),style=MaterialTheme.typography.bodySmall)
  OutlinedButton(enabled=!disabled,onClick={showTranscript=!showTranscript;if(showTranscript)change(obj("transcript" to true))}){Text(if(showTranscript)tr(s,"Hide transcript","اخفي النص")else tr(s,"Open transcript / accessible text path","افتح النص / مسار بديل للصوت"))}
  if(showTranscript)case.a("audio").objects().forEach{line->Ltr{Text(line.s("speaker")+": "+line.s("text"))}}
 }
 if(case.a("questions").length()>0)Panel {
  Text(tr(s,"03 / Reconcile both sources","03 / راجع المصدرين مع بعض"),color=MaterialTheme.colorScheme.primary)
  Text(tr(s,"Which facts changed?","إيه الوقائع اللي اتغيرت؟"),style=MaterialTheme.typography.titleLarge)
  case.a("questions").objects().forEachIndexed{n,q->
   HorizontalDivider();Ltr{Text("${n+1}. "+q.s("question"),fontWeight=FontWeight.Bold)};if(s.arabic)Text(q.s("question_ar"))
   q.a("options").objects().forEach{option->OutlinedButton(enabled=!disabled,onClick={change(obj("choices" to JSONObject(work.getJSONObject("choices").toString()).put(q.s("id"),option.s("id")),"checked" to false))},modifier=Modifier.fillMaxWidth().qeTag("failure-choice:${q.s("id")}:${option.s("id")}")){Ltr{Text((if(work.getJSONObject("choices").s(q.s("id"))==option.s("id"))"✓ " else "")+option.s("text"))}}}
   if(work.optBoolean("checked")){Text(if(work.getJSONObject("choices").s(q.s("id"))==q.s("correct_option"))tr(s,"This option fits.","الاختيار ده مناسب.")else tr(s,"Review this choice.","راجع الاختيار ده."),fontWeight=FontWeight.Bold);if(s.arabic)Text(q.s("feedback_ar"))else Ltr{Text(q.s("feedback"))}}
   val firstChoice=work.getJSONObject("firstChoices").s(q.s("id"));if(firstChoice.isNotBlank()){Text(tr(s,"First checked choice:","أول اختيار اتراجع:"),style=MaterialTheme.typography.bodySmall);Ltr{Text(q.a("options").objects().find{it.s("id")==firstChoice}?.s("text")?:"",style=MaterialTheme.typography.bodySmall)}}
  }
  Button(enabled=!disabled&&case.a("questions").objects().all{work.getJSONObject("choices").s(it.s("id")).isNotBlank()},onClick={change(obj("checked" to true,"feedback" to true,"firstChoices" to if(work.getJSONObject("firstChoices").length()>0)work.getJSONObject("firstChoices") else JSONObject(work.getJSONObject("choices").toString())))}){Text(tr(s,"Check these supplied choices","راجع الاختيارات المعروضة"))}
  Text(tr(s,"Feedback checks these options only. It does not grade original writing or prove unaided understanding.","الشرح بيخص البدائل دي فقط. مش تصحيح للكتابة الأصلية أو إثبات فهم من غير مساعدة."),style=MaterialTheme.typography.bodySmall)
 }
 if(index==0)Panel {
  Text(tr(s,"Use language that preserves the evidence","استخدم لغة بتحافظ على الدليل"),style=MaterialTheme.typography.titleLarge)
  TextButton(onClick={languageOpen=!languageOpen}){Text(tr(s,"Vocabulary and worked meaning contrasts","المفردات ومقارنات المعنى"))}
  if(languageOpen){pack.a("vocabulary").objects().forEach{v->Ltr{Text(v.s("term"),fontWeight=FontWeight.Bold);Text(v.s("meaning"));Text(v.s("example"))};if(s.arabic)Text(v.s("arabic"))}
   pack.a("grammar").objects().forEach{g->HorizontalDivider();Ltr{Text(g.s("contrast"),fontWeight=FontWeight.Bold);Text(g.s("explanation"))};if(s.arabic)Text(g.s("explanation_ar"));Ltr{Text("Unsupported: "+g.s("unsafe"));Text("Bounded example: "+g.s("safer"))}}
  }
 }
 Panel {
  Text(tr(s,"04 / Write before the model","04 / اكتب قبل المثال"),color=MaterialTheme.colorScheme.primary)
  Text(tr(s,"Your manager update","تحديثك لمدير الجودة"),style=MaterialTheme.typography.titleLarge)
  Ltr{Text(case.s("writing_prompt"))};if(s.arabic)Text(case.s("writing_prompt_ar"))
  Ltr{OutlinedTextField(value=work.s("text"),onValueChange={change(obj("text" to it.take(6000)))},enabled=!disabled,label={Text(tr(s,"Your English draft, fictional data only","مسودتك بالإنجليزي، ببيانات خيالية فقط"))},modifier=Modifier.fillMaxWidth().qeTag("failure-draft"),minLines=8)}
  Text(FailureAnalysisState.wordCount(work.s("text")).toString()+tr(s," words · aim for 80–140. Word count is not a quality score."," كلمة · المطلوب من 80 إلى 140. عدد الكلمات مش درجة جودة."),style=MaterialTheme.typography.bodySmall)
  OutlinedTextField(value=work.s("reflection"),onValueChange={change(obj("reflection" to it.take(1000)))},enabled=!disabled,label={Text(tr(s,"For a revision: what changed and why? At least five words.","للمراجعة: غيرت إيه وليه؟ خمس كلمات على الأقل."))},modifier=Modifier.fillMaxWidth().qeTag("failure-reflection"),minLines=3)
  if(notice.isNotBlank())Text(notice,style=MaterialTheme.typography.bodySmall)
  Button(enabled=!disabled&&persist&&FailureAnalysisState.canSnapshot(work,case),onClick={val updated=FailureAnalysisState.snapshot(work,case,UUID.randomUUID().toString(),System.currentTimeMillis());change(obj("snapshots" to updated.a("snapshots")))}){Text(if(snapshots.length()==0)tr(s,"Keep the first local snapshot","احفظ النسخة الأولى محليا")else tr(s,"Keep a revised local snapshot","احفظ نسخة مراجعة محلية"))}
  Text(tr(s,"Answer the questions, write 80–140 words, then keep a snapshot. A revision needs changed text and a five-word reflection. Up to 12 snapshots per case, without erasing earlier ones. No automatic pass.","جاوب الأسئلة واكتب من 80 إلى 140 كلمة قبل حفظ نسخة. المراجعة محتاجة نص مختلف وتفسير من خمس كلمات. الحد 12 نسخة لكل حالة من غير مسح النسخ السابقة. مفيش نجاح تلقائي."),style=MaterialTheme.typography.bodySmall)
  if(!case.s("model").isBlank()&&!case.isNull("model")){OutlinedButton(enabled=!disabled&&first!=null,onClick={showModel=!showModel;if(showModel)change(obj("model" to true))}){Text(tr(s,"Compare the writing model after your first snapshot","قارن بمثال الكتابة بعد النسخة الأولى"))};if(showModel&&first!=null){Text(tr(s,"One possible response, not a writing grade","صياغة ممكنة، مش درجة لكتابتك"),fontWeight=FontWeight.Bold);Ltr{Text(case.s("model"))}}}
  if(case.has("review_facts")){OutlinedButton(enabled=!disabled&&first!=null,onClick={showReview=!showReview;if(showReview)change(obj("review" to true))}){Text(tr(s,"Review the facts after your first snapshot","راجع الوقائع بعد النسخة الأولى"))};if(showReview&&first!=null)case.a(if(s.arabic)"review_facts_ar" else "review_facts").strings().forEach{line->if(s.arabic)Text("• $line")else Ltr{Text("• $line")}}}
  TextButton(onClick={selfOpen=!selfOpen}){Text(tr(s,"Self-review, not automatic marking","مراجعة ذاتية، مش تصحيح آلي"))}
  if(selfOpen)pack.a("self_review").objects().forEachIndexed{n,r->Text("• "+if(s.arabic)pack.a("self_review_ar").getString(n)else r.s("question"))}
 }
 Panel {
  Text(tr(s,"Local first draft and revisions","المسودة الأولى والمراجعات المحلية"),style=MaterialTheme.typography.titleLarge)
  if(first==null)Text(tr(s,"No snapshot yet. Your editable draft is separate.","لسه مفيش نسخة محفوظة. مسودتك القابلة للتعديل منفصلة."))else{
   Text(tr(s,"First snapshot, unchanged","النسخة الأولى، زي ما اتحفظت"),fontWeight=FontWeight.Bold);Ltr{Text(first.s("text"))};Text(helpLabel(first.getJSONObject("help")),style=MaterialTheme.typography.bodySmall)
   if(snapshots.length()>1&&latest!=null){HorizontalDivider();Text(tr(s,"Latest revised snapshot","آخر نسخة مراجعة"),fontWeight=FontWeight.Bold);Ltr{Text(latest.s("text"))};Text(latest.s("reflection"));Text(helpLabel(latest.getJSONObject("help")),style=MaterialTheme.typography.bodySmall)}
   TextButton(onClick={historyOpen=!historyOpen}){Text(tr(s,"All local snapshots","كل النسخ المحلية")+" (${snapshots.length()})")}
   if(historyOpen)snapshots.objects().forEach{snap->HorizontalDivider();Text(DateFormat.getDateTimeInstance().format(Date(snap.optLong("at"))),fontWeight=FontWeight.Bold);Ltr{Text(snap.s("text"))};Text(snap.s("reflection"));Text(helpLabel(snap.getJSONObject("help")),style=MaterialTheme.typography.bodySmall)}
  }
  if(index<2)Button(enabled=!disabled&&FailureAnalysisState.canOpen(state,index+1),onClick={choose(index+1)}){Text(if(index==0)tr(s,"Apply it to a different record","طبق على سجل مختلف")else tr(s,"Open the later-session record","افتح سجل الرجوع لاحقًا"))}
 }
 Panel {
  if(notice.isNotBlank())Text(notice)
  TextButton(enabled=!disabled,onClick={confirm=true}){Text(if(persist)tr(s,"Clear this case only","امسح الحالة دي فقط")else tr(s,"Start a new local copy","ابدأ نسخة محلية جديدة"))}
  if(confirm){Text(if(persist)tr(s,"Clear this case draft, answers, exposure and snapshots only? Other cases and all existing cloud data remain unchanged.","تمسح مسودة الحالة دي وإجاباتها والمساعدة المسجلة ونسخها فقط؟ باقي الحالات والبيانات السحابية مش هيتغيروا.")else tr(s,"Replace the unreadable saved copy for this unit? No other local or cloud data changes.","تستبدل نسخة الوحدة اللي ما اتفتحتش؟ باقي البيانات المحلية والسحابية مش هتتغير."))
   Button(enabled=!disabled,onClick={val next=if(persist)JSONObject(stateText).also{it.a("cases").put(index,FailureAnalysisState.freshWork())}else FailureAnalysisState.fresh();playbackEpoch++;stateText=next.toString();persist=true;dirty=true;confirm=false;showTranscript=false;showModel=false;showReview=false}){Text(tr(s,"Confirm reset","أكد المسح"))}
   TextButton(onClick={confirm=false}){Text(tr(s,"Cancel","إلغاء"))}
  }
 }
}
