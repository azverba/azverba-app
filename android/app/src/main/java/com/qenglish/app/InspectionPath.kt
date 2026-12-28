package com.qenglish.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun InspectionPath(m:AppModel,s:AppState,path:Int=0,sessionMode:Boolean=false,entryIndex:Int?=null,sessionReviewCard:Int?=null,reviewOnly:Boolean=false,onSessionNext:()->Unit={},onSessionExit:()->Unit={}){
 val top=remember{BringIntoViewRequester()}
 val context=LocalContext.current
 val def=WorkPaths.all[path]
 val pack=remember(path){JSONObject(context.assets.open(def.asset).bufferedReader().use{it.readText()})}
 val owner=m.repo.owner;val version=pack.s("version");val resource=def.resource;val storage="${def.storagePrefix}:$version"
 var sessionPhase by remember(owner){mutableIntStateOf(if(reviewOnly)4 else 0)}
 var reviewFinished by remember(owner){mutableStateOf(false)}
 LaunchedEffect(sessionPhase){if(sessionMode){delay(100);top.bringIntoView()}}
 var stateText by remember(owner){mutableStateOf(InspectionPathState.fresh(version).toString())}
 var ready by remember(owner){mutableStateOf(false)};var persist by remember(owner){mutableStateOf(true)};var dirty by remember(owner){mutableStateOf(false)}
 var notice by remember(owner){mutableStateOf("")};var confirm by remember(owner){mutableStateOf(false)};var transcript by remember(owner){mutableStateOf(false)};var model by remember(owner){mutableStateOf(false)};var review by remember(owner){mutableStateOf(false)};var language by remember(owner){mutableStateOf(false)};var selfReview by remember(owner){mutableStateOf(false)}
 var tab by remember(owner){mutableIntStateOf(0)};var wordIndex by remember(owner){mutableIntStateOf(0)};var reveal by remember(owner){mutableStateOf(false)};var now by remember{mutableLongStateOf(System.currentTimeMillis())};var contentEpoch by remember(owner){mutableIntStateOf(0)};var exportText by remember{mutableStateOf("")}
 fun label(x:JSONObject)=x.s(if(s.arabic)"ar" else "en")
 val state=JSONObject(stateText);val index=state.getInt("index");val step=pack.a("steps").getJSONObject(index);val module=pack.a("modules").getJSONObject(step.getInt("module"));val work=state.a("steps").getJSONObject(index);val snaps=work.a("snapshots");val first=snaps.optJSONObject(0);val last=snaps.optJSONObject(snaps.length()-1)
 val disabled=!ready||s.busy||owner.isBlank();val complete=InspectionPathState.completed(state,pack)
 val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->if(uri!=null)m.launch{try{withContext(Dispatchers.IO){context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use{it.write(exportText)}?:error("No output stream")};notice=tr(s,"Local record exported. Store it privately; it contains your writing.","السجل المحلي اتصدر. احفظه بشكل خاص لأنه فيه كتابتك.")}catch(e:Exception){if(e is CancellationException)throw e;notice=tr(s,"Export failed. Copy important text before leaving.","التصدير فشل. انسخ النص المهم قبل الخروج.")}}}
 LaunchedEffect(owner){if(owner.isBlank())return@LaunchedEffect;try{val raw=m.repo.draft(storage);
  // Only a different, non-blank owner means the record belongs to someone else and must not be
  // read. A blank owner is the session restore passing through, and treating it as a different
  // owner left the screen on "Loading local work…" for good with the draft disabled: the box the
  // learner writes in was dead because a coroutine ran at the wrong moment.
  val live=m.repo.owner;if(live.isNotBlank()&&live!=owner)return@LaunchedEffect;if(raw.isNotBlank()){val parsed=InspectionPathState.parse(raw,pack);if(parsed!=null)stateText=parsed.toString()else{persist=false;notice=tr(s,"Unreadable saved work is kept unchanged. Export or explicitly replace it before saving new records.","النسخة المحفوظة ما اتفتحتش وسيبتها زي ما هي. صدّرها أو استبدلها صراحة قبل حفظ سجل جديد.")}}}catch(e:Exception){if(e is CancellationException)throw e;persist=false;notice=tr(s,"Local storage unavailable. Copy your writing before leaving.","التخزين المحلي مش متاح. انسخ كتابتك قبل الخروج.")};if(sessionMode&&persist){val loaded=JSONObject(stateText);if(entryIndex!=null&&InspectionPathState.canOpen(loaded,entryIndex,pack)){loaded.put("index",entryIndex);stateText=loaded.toString()};val w=loaded.a("steps").getJSONObject(loaded.getInt("index"));sessionPhase=if(reviewOnly)4 else if(InspectionPathState.done(w,pack.a("steps").getJSONObject(loaded.getInt("index"))))3 else if(w.optBoolean("checked")||w.a("snapshots").length()>0)2 else 0};ready=true}
 LaunchedEffect(stateText,ready,dirty,persist,owner){if(ready&&dirty&&persist&&owner.isNotBlank()&&m.repo.owner==owner){try{m.repo.draft(storage,stateText);dirty=false;notice=tr(s,"Saved locally to this account. Cloud changes only when you choose Save online.","اتحفظ محليا للحساب ده. السحابة بتتغير بس لما تختار الحفظ أونلاين.")}catch(e:Exception){if(e is CancellationException)throw e;persist=false;notice=tr(s,"Local save failed. Export or copy before leaving.","الحفظ المحلي فشل. صدّر أو انسخ قبل الخروج.")}}}
 LaunchedEffect(Unit){while(true){delay(60000);now=System.currentTimeMillis()}}
 fun commit(next:JSONObject){if(ready&&owner.isNotBlank()&&m.repo.owner==owner){stateText=next.toString();dirty=true}}
 fun change(values:JSONObject)=commit(InspectionPathState.change(JSONObject(stateText),values))
 fun choose(i:Int){contentEpoch++;if(InspectionPathState.canOpen(JSONObject(stateText),i,pack)){commit(JSONObject(stateText).put("index",i));tab=0;transcript=false;model=false;review=false;language=false;selfReview=false;confirm=false}}
 fun help(h:JSONObject)=InspectionPathState.helpKeys.filter{h.optBoolean(it)}.map{when(it){"audioRequested"->tr(s,"audio requested, not proof of hearing","طلب صوت، مش إثبات سماع");"transcript"->tr(s,"transcript","النص");"feedback"->tr(s,"choice feedback","شرح الاختيارات");"model"->tr(s,"writing model","نموذج الكتابة");"review"->tr(s,"fact review","مراجعة الوقائع");else->tr(s,"language notes","شرح اللغة")}}.joinToString(" · ").ifBlank{tr(s,"No help access recorded in this local snapshot.","مفيش فتح مساعدة مسجل في النسخة المحلية دي.")}
 if(sessionMode){
  Column(Modifier.bringIntoViewRequester(top)){Title(tr(s,"Workplace practice today","تدريب الشغل النهارده"),label(step.getJSONObject("title")))}
  Text(tr(s,"Current local record. No automatic cloud upload.","سجلك المحلي الحالي. مفيش رفع تلقائي للسحابة."),style=MaterialTheme.typography.bodySmall)
  Text(tr(s,"Read & listen → questions → write & revise → your record","قراءة وسماع ← أسئلة ← كتابة ومراجعة ← سجلك"),style=MaterialTheme.typography.bodySmall)
  if(!ready){Text(tr(s,"Loading local work…","جارٍ تحميل الشغل المحلي…"));return}
  if(!persist){Text(notice);Text(tr(s,"Open this path from Practice to export or recover it. It has not been overwritten.","افتح المسار من التدريب للتصدير أو الاسترجاع. السجل ما اتبدلش."));return}
  if(sessionPhase in 1..3)TextButton(onClick={sessionPhase--}){Text(tr(s,"Previous part","الجزء السابق"))}
  if(notice.isNotBlank())Text(notice,style=MaterialTheme.typography.bodySmall)
  if(sessionPhase==3&&reviewOnly)Panel{Text(tr(s,"One due word reviewed. Your self-rating is saved locally, not a measured retention score.","راجعت كلمة مستحقة. تقييمك لنفسك اتحفظ محليا، مش درجة احتفاظ مقاسة."));Button(enabled=!dirty&&persist,onClick=onSessionExit){Text(tr(s,"Finish this session","إنهاء التدريب"))}}
  if(sessionPhase==3&&!reviewOnly)Panel{
   Text(tr(s,"What you actually kept","اللي حفظته فعلا"),style=MaterialTheme.typography.titleLarge)
   step.a("questions").objects().forEach{q->Ltr{Text(q.s("question"));Text(q.a("options").objects().find{it.s("id")==work.getJSONObject("choices").s(q.s("id"))}?.s("text")?:"—")}}
   Text(tr(s,"First writing","كتابتك الأولى"));Ltr{Text(first?.s("text")?:"—")}
   Text(tr(s,"Revised writing","كتابتك بعد المراجعة"));Ltr{Text(last?.s("text")?:"—")};Text(last?.s("reflection")?:"")
   Text(tr(s,"Choices checked; original writing is not graded. These are local records, not a mastery score.","الاختيارات اتراجعت، الكتابة الأصلية مش متقيّمة. ده سجل محلي، مش درجة إتقان."))
   if(sessionReviewCard!=null&&!reviewFinished)Button(enabled=!dirty&&persist,onClick={sessionPhase=4;tab=1;wordIndex=sessionReviewCard}){Text(tr(s,"Review one due word","راجع كلمة مستحقة"))}
   val next=(index+1 until 12).firstOrNull{!InspectionPathState.done(state.a("steps").getJSONObject(it),pack.a("steps").getJSONObject(it))&&InspectionPathState.canOpen(state,it,pack)}
   Text(tr(s,"Next: ","بعد كده: ")+(next?.let{label(pack.a("steps").getJSONObject(it).getJSONObject("title"))}?:tr(s,"another available path or due review","مسار متاح تاني أو مراجعة مستحقة")))
   Button(enabled=!dirty&&persist,onClick=onSessionExit){Text(tr(s,"Finish this session","إنهاء التدريب"))}
   TextButton(enabled=!dirty&&persist,onClick=onSessionNext){Text(tr(s,"Continue with the next task","كمّل المهمة التالية"))}
  }
  if(sessionPhase==4){tab=1;if(sessionReviewCard!=null&&!reviewFinished)wordIndex=sessionReviewCard}
 }else{
 Title(label(pack.getJSONObject("title")),label(pack.getJSONObject("purpose")))
 Text(label(pack.getJSONObject("prerequisites")),style=MaterialTheme.typography.bodySmall)
 Panel(accent=true){Text(tr(s,"CURRENT WORK STEP","خطوة الشغل الحالية"),style=MaterialTheme.typography.labelLarge);Text(label(step.getJSONObject("title")),style=MaterialTheme.typography.titleLarge);Text("${index+1} / 12 · "+label(module.getJSONObject("title")));LinearProgressIndicator(progress={complete/12f},modifier=Modifier.fillMaxWidth());Text(tr(s,"Saved records and checks, not a proficiency score.","سجلات واختيارات محفوظة، مش درجة إتقان."),style=MaterialTheme.typography.bodySmall)}
 Panel{Text("$complete / 12 "+tr(s,"record-and-revision steps","خطوة بسجل ومراجعة"),fontWeight=FontWeight.Bold);Text(InspectionPathState.due(state,now).toString()+" / 20 "+tr(s,"self-review cards due","كارت مراجعة ذاتية مستحق"));Text(tr(s,"Practice records only, not writing grades or mastery. These figures are separate from cloud lessons and streaks.","سجل تدريب فقط، مش درجة كتابة أو إتقان. الأرقام دي منفصلة عن دروس وأنشطة السحابة."),style=MaterialTheme.typography.bodySmall)}
 Panel{
  Text(tr(s,"One chain, a new situation, a later revisit","سلسلة كاملة، موقف مختلف، ورجوع لاحق"),style=MaterialTheme.typography.titleMedium)
  pack.a("chains").objects().forEachIndexed{n,chain->
   TextButton(enabled=!disabled&&(n*4 until n*4+4).any{InspectionPathState.canOpen(state,it,pack)},onClick={choose((n*4 until n*4+4).first{InspectionPathState.canOpen(state,it,pack)})}){Text((if(step.getInt("chain")==n)"✓ " else "")+label(chain.getJSONObject("name")))}
  }
  val chain=step.getInt("chain")
  for(k in 0..3){val j=chain*4+k;val def=pack.a("steps").getJSONObject(j);OutlinedButton(enabled=!disabled&&InspectionPathState.canOpen(state,j,pack),onClick={choose(j)},modifier=Modifier.fillMaxWidth().qeTag("path-step:$j")){Text((if(InspectionPathState.done(state.a("steps").getJSONObject(j),def))"✓ " else "")+label(def.getJSONObject("title")))}}
  Text(tr(s,"Next step: check choices, keep a first draft, then a changed revision with a reflection and correct supplied choices. This does not validate original writing. Existing later drafts stay accessible after an earlier reset.","للخطوة التالية: راجع البدائل واحفظ مسودة أولى ومراجعة مختلفة بتفسير واختيارات صحيحة. ده مش اعتماد للكتابة الأصلية. المسودات اللاحقة بتفضل متاحة لو مسحت خطوة سابقة."),style=MaterialTheme.typography.bodySmall)
 }
 Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){listOf(tr(s,"Learn & write","اتعلم واكتب"),tr(s,"Words","المفردات"),tr(s,"Evidence","السجل")).forEachIndexed{n,name->OutlinedButton(onClick={tab=n},modifier=Modifier.fillMaxWidth()){Text((if(tab==n)"✓ " else "")+name)}}}
 }
 if(tab==0&&(!sessionMode||sessionPhase in 0..2)){
  if(!sessionMode||sessionPhase==0){
  Panel{
   Ltr{Text(step.s("id")+" · ${index+1}/12",style=MaterialTheme.typography.labelLarge)};Text(label(module.getJSONObject("title")),style=MaterialTheme.typography.titleLarge);Text(label(module.getJSONObject("goal")))
   if(step.getInt("chain")==2){val end=state.a("steps").getJSONObject(3).a("snapshots");val at=end.optJSONObject(end.length()-1)?.optLong("at")?:0L;Text(if(at>0&&now-at>=48L*3600000)tr(s,"At least two days since the guided-chain revision. Timing does not prove independent use.","مر يومين على الأقل من مراجعة السلسلة الموجهة. الوقت مش دليل استقلالية.")else tr(s,"Practise now if useful. This is an early retry or the earlier time is unavailable, not delayed-use evidence. Two days is a suggestion, not a validated optimum.","تقدر تتدرب دلوقتي. دي إعادة مبكرة أو الوقت السابق غير متاح، مش دليل استخدام بعد فترة. اليومين اقتراح، مش مدة مثالية مثبتة."))}
   Text(tr(s,"Read the starting record","اقرأ السجل المبدئي"),fontWeight=FontWeight.Bold);Ltr{Text(step.s("reading"))}
  }
  Panel{
   Text(tr(s,"Listen for what changes","اسمع إيه اللي اتغير"),style=MaterialTheme.typography.titleLarge)
   Text(tr(s,"New information follows. Replay or use the transcript without penalty. Audio requests are not proof of hearing.","التحديث فيه معلومة جديدة. أعده أو استخدم النص من غير عقوبة. طلب الصوت مش إثبات سماع."))
   key(owner,index){SpeakButton(step.a("audio").objects().joinToString(" "){it.s("text")},s,m.repo,onStart={change(obj("audioRequested" to true))})}
   Text(tr(s,"Server voice first, like the rest of the app. The device voice is only a fallback. If unavailable, open the transcript.","صوت السيرفر أولًا زي باقي التطبيق. صوت الجهاز احتياطي فقط. لو مش متاح افتح النص."),style=MaterialTheme.typography.bodySmall)
   OutlinedButton(enabled=!disabled,onClick={transcript=!transcript;if(transcript)change(obj("transcript" to true))}){Text(if(transcript)tr(s,"Hide transcript","اخفي النص")else tr(s,"Open transcript","افتح النص"))}
   if(transcript)step.a("audio").objects().forEach{Ltr{Text(it.s("text"))}}
  }
  if(sessionMode)Button(enabled=!disabled,onClick={sessionPhase=1}){Text(tr(s,"Continue to questions","كمّل للأسئلة"))}
  }
  if(!sessionMode||sessionPhase==1){
  PathQuestions(s,step,work,disabled,::change)
  if(sessionMode)Button(enabled=!disabled&&work.optBoolean("checked"),onClick={sessionPhase=2}){Text(tr(s,"Continue to your writing","كمّل لكتابتك"))}
  }
  if(!sessionMode||sessionPhase==2){
  key(owner,index,contentEpoch){PathLanguage(s,module,::change)}
  key(owner,index,contentEpoch){PathWriting(s,step,work,pack,disabled,persist,::change)}
  Panel{
   Text(tr(s,"First and revised writing","الكتابة الأولى والمراجعة"),style=MaterialTheme.typography.titleLarge)
   if(first==null)Text(tr(s,"No snapshot yet. Editable draft is separate.","لسه مفيش نسخة. المسودة القابلة للتعديل منفصلة."))else{Text(tr(s,"First snapshot, unchanged","النسخة الأولى، زي ما هي"),fontWeight=FontWeight.Bold);Ltr{Text(first.s("text"))};Text(help(first.getJSONObject("help")),style=MaterialTheme.typography.bodySmall);if(last!=null&&snaps.length()>1){HorizontalDivider();Text(tr(s,"Latest revision","آخر مراجعة"),fontWeight=FontWeight.Bold);Ltr{Text(last.s("text"))};Text(last.s("reflection"));Text(help(last.getJSONObject("help")),style=MaterialTheme.typography.bodySmall)}}
   if(sessionMode)Button(enabled=!disabled&&!dirty&&InspectionPathState.done(work,step),onClick={sessionPhase=3}){Text(tr(s,"See your session record","شوف سجل تدريبك"))}
   if(!sessionMode&&index<11)Button(enabled=!disabled&&InspectionPathState.canOpen(state,index+1,pack),onClick={choose(index+1)}){Text(tr(s,"Continue to the next work step","كمّل لخطوة الشغل التالية"))}
   if(complete==12)Text(tr(s,"All 12 practice steps have first/revised records and supplied-choice checks. Not a proficiency certificate or completion of the full 14-domain project.","الـ١٢ خطوة ليهم سجل أول ومراجعة واختيارات متراجعة. ده مش شهادة مستوى ولا إكمال مشروع الـ١٤ مجال."))
  }
 }
 }
 if(tab==1)Panel{
  Text(tr(s,"Recall before opening the meaning","افتكر قبل فتح المعنى"),style=MaterialTheme.typography.titleLarge)
  Text(tr(s,"20 self-rated cards, not measured retention. Again: one minute. Remembered: one to fourteen days, reset after Again. A simple schedule, not a validated optimum.","٢٠ كارت بتقييمك لنفسك، مش قياس احتفاظ. تاني بعد دقيقة. افتكرت من يوم لأربعتاشر، وبيبدأ من الأول بعد تاني. جدول بسيط مش توقيت مثالي مثبت."))
  val mod=wordIndex/5;val n=wordIndex%5;val id="$mod:$n";val v=pack.a("modules").getJSONObject(mod).a("vocabulary").getJSONObject(n);val card=state.getJSONObject("cards").optJSONObject(id)
  Ltr{Text("${wordIndex+1}/20 · "+v.s("term"),style=MaterialTheme.typography.titleLarge)}
  if(!sessionMode)Row{TextButton(enabled=wordIndex>0,onClick={wordIndex--;reveal=false}){Text(tr(s,"Previous","السابق"))};TextButton(enabled=wordIndex<19,onClick={wordIndex++;reveal=false}){Text(tr(s,"Next","التالي"))}}
  OutlinedButton(onClick={reveal=true}){Text(tr(s,"Show meaning and example","اعرض المعنى والمثال"))};if(reveal){Text(v.s("arabic"));Ltr{Text(v.s("meaning"));Text(v.s("example"))}}
  Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf(true,false).forEach{again->Button(enabled=!disabled&&persist&&reveal,onClick={commit(InspectionPathState.rate(state,id,again,System.currentTimeMillis()));now=System.currentTimeMillis();reveal=false;if(sessionMode){reviewFinished=true;sessionPhase=3;tab=0}else wordIndex=(wordIndex+1)%20}){Text(if(again)tr(s,"Again","تاني")else tr(s,"Remembered","افتكرت"))}}}
  if(card!=null)Text(tr(s,"Self-reviews: ","مراجعات ذاتية: ")+card.optInt("reviews")+" · "+tr(s,"Next due: ","الاستحقاق التالي: ")+DateFormat.getDateTimeInstance().format(Date(card.optLong("due"))))else Text(tr(s,"Not reviewed yet.","لسه ما اتراجعش."))
  Text(tr(s,"These cards are separate from existing cloud vocabulary. They travel only in your explicit full-path copy. No background enrolment or upload.","الكروت دي منفصلة عن مفردات السحابة الموجودة. بتتنقل بس ضمن نسخة المسار الكاملة اللي تحفظها بإيدك. مفيش إضافة أو رفع في الخلفية."),style=MaterialTheme.typography.bodySmall)
 }
 if(!sessionMode&&tab==2)Panel{
  Text(tr(s,"Evidence, not an invented proficiency score","سجل، مش درجة مستوى مخترعة"),style=MaterialTheme.typography.titleLarge)
  val answered=state.a("steps").objects().sumOf{it.getJSONObject("firstChoices").length()};val right=(0 until 12).sumOf{j->pack.a("steps").getJSONObject(j).a("questions").objects().count{state.a("steps").getJSONObject(j).getJSONObject("firstChoices").s(it.s("id"))==it.s("correct_option")}}
  Text(tr(s,"First checked supplied choices: ","أول مراجعة للبدائل: ")+if(answered==0)tr(s,"not available yet","لسه مش متاح")else "$right / $answered")
  state.a("steps").objects().forEachIndexed{j,w->if(w.a("snapshots").length()>0){Ltr{Text(pack.a("steps").getJSONObject(j).s("id"),fontWeight=FontWeight.Bold)};w.a("snapshots").objects().forEach{snap->Text(DateFormat.getDateTimeInstance().format(Date(snap.optLong("at"))));Ltr{Text(snap.s("text"))};Text(snap.s("reflection"));Text(help(snap.getJSONObject("help")),style=MaterialTheme.typography.bodySmall);HorizontalDivider()}}}
 }
 if(!sessionMode)Panel{
  Text(tr(s,"Saving and recovery","الحفظ والاسترجاع"),style=MaterialTheme.typography.titleLarge)
  Text(tr(s,"Auto-save stays local to this account and phone. Optional cloud copy contains this whole path: drafts, snapshots, choices, help and vocabulary schedules. Not automatic sync or lesson activity credit. Sign-out clears native local data. Export before sign-out.","الحفظ التلقائي محلي للحساب والموبايل. النسخة السحابية الاختيارية بتشمل المسار كله: المسودات والنسخ والاختيارات والمساعدة وجدول المفردات. مش مزامنة تلقائية ولا رصيد نشاط دروس. تسجيل الخروج بيمسح المحلي على أندرويد. صدّر قبل الخروج."))
  if(notice.isNotBlank())Text(notice)
  OutlinedButton(enabled=!disabled,onClick={m.launch{exportText=if(persist)stateText else m.repo.draft(storage).ifBlank{stateText};export.launch("QEnglish-$resource-work.json")}}){Text(tr(s,"Export this local record","صدّر السجل المحلي"))}
  TextButton(enabled=!disabled,onClick={confirm=true}){Text(if(persist)tr(s,"Reset this step only","امسح الخطوة دي فقط")else tr(s,"Replace unreadable local copy","استبدل النسخة المحلية غير المقروءة"))}
  if(confirm){Text(if(persist)tr(s,"Remove this step draft, answers and snapshots only? Other steps, word schedules and cloud copy stay unchanged.","تمسح مسودة وإجابات ونسخ الخطوة دي فقط؟ باقي الخطوات وجدول المفردات والسحابة هيفضلوا.")else tr(s,"Replace the unreadable full local record? Export first if needed. Cloud stays unchanged.","تستبدل السجل المحلي الكامل غير المقروء؟ صدّره الأول لو محتاجه. السحابة مش هتتغير."));Button(onClick={contentEpoch++;stateText=(if(persist)JSONObject(stateText).also{it.a("steps").put(index,InspectionPathState.freshWork())}else InspectionPathState.fresh(version)).toString();persist=true;dirty=true;confirm=false;model=false;review=false;transcript=false}){Text(tr(s,"Confirm reset","أكد المسح"))};TextButton(onClick={confirm=false}){Text(tr(s,"Cancel","إلغاء"))}}
 }
 if(!sessionMode)CloudCopy(m,s,resource,obj("state" to state),disabled=disabled||!persist,canUse={InspectionPathState.parse(it.optJSONObject("state")?.toString()?:"",pack)!=null},preview={payload->
  val remote=InspectionPathState.parse(payload.optJSONObject("state")?.toString()?:"",pack)
  if(remote==null)Text(tr(s,"Unsupported record. Keep your local copy.","سجل غير مدعوم. احتفظ بنسختك المحلية."))else{
   Text(tr(s,"Local completed steps / cloud: ","خطوات محلية / سحابة: ")+"$complete / "+InspectionPathState.completed(remote,pack))
   for(j in 0 until 12){val cloud=remote.a("steps").getJSONObject(j);Ltr{Text(pack.a("steps").getJSONObject(j).s("id")+" · "+cloud.a("snapshots").length()+" snapshots",fontWeight=FontWeight.Bold)};Text(tr(s,"Local editable draft","المسودة المحلية"));Ltr{Text(state.a("steps").getJSONObject(j).s("text").ifBlank{"—"})};Text(tr(s,"Cloud editable draft","مسودة السحابة"));Ltr{Text(cloud.s("text").ifBlank{"—"})};HorizontalDivider()}
   Text(tr(s,"Using this copy replaces choice history, snapshots and word schedules too. The previous full local copy stays as a recoverable backup.","استخدام النسخة بيستبدل كمان تاريخ الاختيارات والنسخ وجدول المفردات. نسختك المحلية الكاملة السابقة بتفضل احتياطية للاسترجاع."))
  }
 }){payload->val parsed=InspectionPathState.parse(payload.optJSONObject("state")?.toString()?:"",pack)?:error("Unsupported path format");contentEpoch++;commit(parsed);transcript=false;model=false;review=false}
 Text(label(pack.getJSONObject("disclaimer")),style=MaterialTheme.typography.bodySmall)
}

@Composable
private fun PathQuestions(s:AppState,step:JSONObject,work:JSONObject,disabled:Boolean,change:(JSONObject)->Unit){
  Panel{
   Text(tr(s,"Reconcile meaning, not just keywords","راجع المعنى، مش الكلمات بس"),style=MaterialTheme.typography.titleLarge)
   step.a("questions").objects().forEachIndexed{n,q->HorizontalDivider();Ltr{Text("${n+1}. "+q.s("question"),fontWeight=FontWeight.Bold)};if(s.arabic)Text(q.s("question_ar"));q.a("options").objects().forEach{o->OutlinedButton(enabled=!disabled,onClick={change(obj("choices" to JSONObject(work.getJSONObject("choices").toString()).put(q.s("id"),o.s("id")),"checked" to false))},modifier=Modifier.fillMaxWidth().qeTag("path-choice:${q.s("id")}:${o.s("id")}")){Ltr{Text((if(work.getJSONObject("choices").s(q.s("id"))==o.s("id"))"✓ " else "")+o.s("text"))}}};if(work.optBoolean("checked"))Text((if(work.getJSONObject("choices").s(q.s("id"))==q.s("correct_option"))"✓ " else "↻ ")+q.s(if(s.arabic)"feedback_ar" else "feedback"));if(work.getJSONObject("firstChoices").has(q.s("id"))){Text(tr(s,"First checked choice:","أول اختيار اتراجع:"),style=MaterialTheme.typography.bodySmall);Ltr{Text(q.a("options").objects().find{it.s("id")==work.getJSONObject("firstChoices").s(q.s("id"))}?.s("text")?:"")}}}
   Button(enabled=!disabled&&step.a("questions").objects().all{work.getJSONObject("choices").has(it.s("id"))},onClick={change(obj("checked" to true,"feedback" to true,"firstChoices" to if(work.getJSONObject("firstChoices").length()>0)work.getJSONObject("firstChoices")else JSONObject(work.getJSONObject("choices").toString())))}){Text(tr(s,"Check supplied choices","راجع البدائل المعروضة"))}
   Text(tr(s,"Only supplied alternatives are checked. Original writing is not assessed.","المراجعة تخص البدائل دي بس. الكتابة الأصلية مش متقيّمة."),style=MaterialTheme.typography.bodySmall)
  }
}

@Composable
private fun PathLanguage(s:AppState,module:JSONObject,change:(JSONObject)->Unit){
 var language by remember{mutableStateOf(false)}
  Panel{
   Text(tr(s,"Language for this work skill","لغة المهارة دي"),style=MaterialTheme.typography.titleLarge)
   TextButton(onClick={language=!language;if(language)change(obj("language" to true))}){Text(tr(s,"Vocabulary, grammar and contrasts","المفردات والقواعد ومقارنات المعنى"))}
   if(language){module.a("vocabulary").objects().forEach{v->Ltr{Text(v.s("term"),fontWeight=FontWeight.Bold);Text(v.s("meaning"));Text(v.s("example"))};Text(v.s("arabic"))};module.a("grammar").objects().forEach{g->HorizontalDivider();Ltr{Text(g.s("contrast"),fontWeight=FontWeight.Bold);Text(g.s("explanation"))};if(s.arabic)Text(g.s("explanation_ar"));Ltr{Text("✕ "+g.s("unsafe"));Text("✓ "+g.s("safer"))}}}
  }
}

@Composable
private fun PathWriting(s:AppState,step:JSONObject,work:JSONObject,pack:JSONObject,disabled:Boolean,persist:Boolean,change:(JSONObject)->Unit){
 val first=work.a("snapshots").optJSONObject(0)
 var model by remember{mutableStateOf(false)};var review by remember{mutableStateOf(false)};var selfReview by remember{mutableStateOf(false)}
 fun label(x:JSONObject)=x.s(if(s.arabic)"ar" else "en")
  Panel{
   Text(tr(s,"Write before the model","اكتب قبل النموذج"),style=MaterialTheme.typography.titleLarge);Ltr{Text(step.s("writing_prompt"))};if(s.arabic)Text(step.s("writing_prompt_ar"))
   Ltr{OutlinedTextField(value=work.s("text"),onValueChange={change(obj("text" to it.take(3000)))},enabled=!disabled,label={Text(tr(s,"Your English draft · fictional details only","مسودتك بالإنجليزي · بيانات خيالية فقط"))},modifier=Modifier.fillMaxWidth().qeTag("path-draft"),minLines=8)}
   Text(InspectionPathState.words(work.s("text")).toString()+tr(s," / 60–160 words, not a quality grade"," / ٦٠–١٦٠ كلمة، مش درجة جودة"))
   OutlinedTextField(value=work.s("reflection"),onValueChange={change(obj("reflection" to it.take(1000)))},enabled=!disabled,label={Text(tr(s,"Revision: what changed and why? At least five words.","للمراجعة: غيرت إيه وليه؟ خمس كلمات على الأقل."))},modifier=Modifier.fillMaxWidth().qeTag("path-reflection"),minLines=3)
   Button(enabled=!disabled&&persist&&InspectionPathState.canKeep(work,step),onClick={val next=InspectionPathState.keep(work,step,UUID.randomUUID().toString(),System.currentTimeMillis());change(obj("snapshots" to next.a("snapshots")))}){Text(if(first==null)tr(s,"Keep first snapshot","احفظ النسخة الأولى")else tr(s,"Keep revised snapshot","احفظ نسخة المراجعة"))}
   Text(tr(s,"Check questions before saving. Revision requires changed text, correct supplied choices and a five-word reflection. Six snapshots per step, no silent deletion. No writing-quality grade.","راجع الأسئلة قبل الحفظ. المراجعة تحتاج نص مختلف وبدائل صحيحة وتفسير من خمس كلمات. ست نسخ للخطوة من غير مسح صامت. مفيش درجة جودة كتابة."),style=MaterialTheme.typography.bodySmall)
   if(!step.isNull("model")){OutlinedButton(enabled=!disabled&&first!=null,onClick={model=!model;if(model)change(obj("model" to true))}){Text(tr(s,"Compare model after first snapshot","قارن النموذج بعد النسخة الأولى"))};if(model&&first!=null){Text(tr(s,"One possible response, not a grade","صياغة ممكنة، مش درجة"),fontWeight=FontWeight.Bold);Ltr{Text(step.s("model"))}}}
   OutlinedButton(enabled=!disabled&&first!=null,onClick={review=!review;if(review)change(obj("review" to true))}){Text(tr(s,"Review source facts after first snapshot","راجع وقائع المصدر بعد النسخة الأولى"))};if(review&&first!=null)step.a(if(s.arabic)"review_facts_ar" else "review_facts").strings().forEach{if(s.arabic)Text("• $it")else Ltr{Text("• $it")}}
   TextButton(onClick={selfReview=!selfReview}){Text(tr(s,"Self-review before revising","راجع نفسك قبل التعديل"))};if(selfReview)pack.a("self_review").objects().forEach{Text("• "+label(it))}
  }
}
