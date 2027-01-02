package com.qenglish.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable private fun peachColor():Color = MaterialTheme.colorScheme.primaryContainer
@Composable private fun peachInk():Color = MaterialTheme.colorScheme.onPrimaryContainer
private fun metric(d:JSONObject?,key:String):String = (d?.opt(key) as? Number)?.toString()?.removeSuffix(".0") ?: "—"
private fun activityDate(value:String,ar:Boolean,pattern:String="d MMM"):String = try { LocalDate.parse(value).format(DateTimeFormatter.ofPattern(pattern,if(ar)Locale.forLanguageTag("ar-EG")else Locale.UK)) }catch(_:Exception){value}

@Composable
fun WorkHome(m:AppModel,s:AppState,go:(String,String)->Unit){
 var plan by remember {mutableStateOf<JSONObject?>(null)}
 var analytics by remember {mutableStateOf<JSONObject?>(null)}
 // What was finished on this phone. Signed out there is no account to ask, so this is the count;
 // signed in it carries only what the queue has not sent yet, so nothing is counted twice.
 var localProgress by remember {mutableStateOf<JSONObject?>(null)}
 var rec by remember {mutableStateOf<JSONObject?>(null)}
 var catalog by remember {mutableStateOf<org.json.JSONArray?>(null)}
 var mistakes by remember {mutableStateOf<List<Mistake>>(emptyList())}
 var noPlan by remember {mutableStateOf(false)}
 // A refresh still running behind the saved copy is not a failure: cacheGetWaking's second value
 // is true on every healthy open while the server wakes, so these are set only by its onFailed,
 // after the cold-start budget is spent without an answer. The offline sentence below stands on
 // them alone, never on "the saved copy is painted and the refresh has not landed yet".
 var historyFailed by remember {mutableStateOf(false)}
 var recFailed by remember {mutableStateOf(false)}
 var planFailed by remember {mutableStateOf(false)}
 // A failed refresh is not the learner being offline: the server can refuse or never wake while
 // his connection works. Like Learn, the sentence below asks the device's own network state
 // before it says "offline"; online with a failed refresh gets the failure wording instead.
 var online by remember {mutableStateOf(true)}
 var planLoading by remember {mutableStateOf(true)}
 var historyLoading by remember {mutableStateOf(true)}
 var recLoading by remember {mutableStateOf(true)}
 var more by rememberSaveable {mutableStateOf(false)}
 var expanded by rememberSaveable {mutableStateOf(false)}
 var workflows by rememberSaveable {mutableStateOf(false)}
 var evidence by rememberSaveable {mutableStateOf(false)}
 var refresh by remember {mutableIntStateOf(0)}
 LaunchedEffect(refresh,s.signedIn){
  online=m.repo.networkAvailable()
  // The course ships inside the app, so it is read before anything about the account: a learner who
  // is not signed in, or has no connection, still has one lesson waiting and never meets an empty card.
  m.read {catalog=try{org.json.JSONArray(m.repo.bundled("lessons")?:"[]")}catch(_:Exception){null}}
  // The count is read for everyone, not only for a resolved session: the device's saved copy is
  // enough to show him the number he already earned, and a learner who opens the app offline must
  // still see what he did this week.
  m.read {historyFailed=false;try{val result=m.repo.cacheGetWaking("analytics",{m.note(it)},{fresh->analytics=JSONObject(fresh);historyFailed=false},{online=m.repo.networkAvailable();historyFailed=true});analytics=JSONObject(result.first)}catch(e:Exception){
   // Nothing was saved to paint, so the read above only gets here once the cold-start budget is
   // spent without an answer: a fetch that really failed, not a slow first open. Signed out, or a
   // session that ended, is not a figure failure - the screen has its own answer for both.
   if(e !is SignedOut&&e !is SessionExpired){online=m.repo.networkAvailable();historyFailed=true}
  }finally{historyLoading=false}}
  m.read {localProgress=runCatching{m.repo.localProgress()}.getOrNull()}
  if(!s.signedIn){planLoading=false;recLoading=false;return@LaunchedEffect}
  m.read {mistakes=MistakeBook.load(m.repo)}
  m.read {planFailed=false;try{val r=m.repo.cacheGetWaking("today",{m.note(it)},{fresh->plan=JSONObject(fresh);planFailed=false;noPlan=false},{online=m.repo.networkAvailable();planFailed=true});plan=JSONObject(r.first);noPlan=false}catch(e:ApiFailure){if(e.code==404){noPlan=true;plan=null}else throw e}finally{planLoading=false}}
  m.read {recFailed=false;try{val result=m.repo.cacheGetWaking("recommendations",{m.note(it)},{fresh->rec=JSONObject(fresh);recFailed=false},{online=m.repo.networkAvailable();recFailed=true});rec=JSONObject(result.first)}finally{recLoading=false}}
 }
 // No timer here. The old screen waited four seconds and then called a refresh that was still
 // waking the server "offline", on a connection that was working; the sentence now waits for a
 // refresh that really failed, however long the waking takes.
 // Two different truths, so two sentences. With figures from an earlier open on screen he is
 // reading those, and the sentence can point at them. With nothing on screen - the first open on
 // a phone that has never had an answer - there is no last update to point at, and saying there
 // was one would be the same kind of untrue copy this screen just stopped printing. Both wait for
 // a fetch that really failed: with nothing saved the read only returns once the budget is spent,
 // so a slow first open says "loading" until then and never "could not be loaded".
 val figuresOnScreen=analytics!=null
 if(planFailed||historyFailed||recFailed) Text(
  when{
   !figuresOnScreen&&online->tr(s,"Your progress could not be loaded just now. Tap Refresh to try again.","تقدمك مش اتحمّل دلوقتي. دوس تحديث وتحاول تاني.")
   !figuresOnScreen->tr(s,"You are offline. Your progress loads when you are back online.","انت مش متصل بالنت، وتقدمك هيتحمّل لما ترجع تتصل.")
   online->tr(s,"These figures could not be updated just now, so they are from your last update. Tap Refresh to try again.","الأرقام دي ما اتحدثتش دلوقتي، فهي من آخر تحديث. دوس تحديث وتحاول تاني.")
   else->tr(s,"You are offline, so these figures are from your last update.","انت مش متصل، فالأرقام دي من آخر تحديث.")
  },
  color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
 if(noPlan)Panel {Text(tr(s,"Find your starting point","اعرف نقطة بدايتك"),fontWeight=FontWeight.SemiBold);Text(tr(s,"Complete or resume your diagnostic to build your daily plan.","ابدأ أو كمل التقييم عشان تظهر خطتك اليومية."));Action(tr(s,"Start or resume assessment","ابدأ أو كمل التقييم"),!s.busy){go("assessment","")}}
 val planUnavailable=!planLoading&&plan==null&&!noPlan
 val localFinished=localProgress?.a("activity")?.objects()?.sumOf{it.optInt("actions")}?:0
 val decision=TodayBrief.decide(plan,analytics,noPlan,planUnavailable,signedOut=!s.signedIn,localFinished=localFinished)
 // The first five minutes: the one thing is the first thing on the screen, with the count under it,
 // and nothing else competes with it. The eight sections are the app's navigation, so they sit one
 // tap away behind "More for today" rather than in the learner's first view: he opens the app, sees
 // what to do, does it, and sees it counted, without choosing a section first.
 OneThingCard(s,OneThingPicker.pick(rec,analytics,catalog,s.arabic),analytics,go,localProgress)
 TodayDecisionCard(decision,s,planLoading,go)
 if(!s.signedIn&&localFinished>0)GuestDecisionCard(s,localFinished,go)
 MistakeRecallCard(s,mistakes,go)
 WeekStrip(s,analytics)
 TextButton(onClick={more=!more},modifier=Modifier.fillMaxWidth().qeTag("more-for-today")){Text(if(more)tr(s,"Show less","اعرض أقل") else tr(s,"More for today","المزيد النهارده"))}
 if(more){
  Column(verticalArrangement=Arrangement.spacedBy(16.dp)){
   SectionIndex(s,go)
   WorkSessionCard(m,s){go("work-session","")}
   GrowthStrip(s,Growth.from(analytics)){go("progress","")}
  }
 Column(verticalArrangement=Arrangement.spacedBy(16.dp)){
 val nextLessons=rec?.a("lessons")?.objects()?:emptyList()
 if(!noPlan&&rec?.optBoolean("has_assessment")==true&&nextLessons.isNotEmpty()){
  val top=nextLessons.first()
  Panel {
   Text(tr(s,"Your next lesson","درسك الجاي"),style=MaterialTheme.typography.titleMedium)
   Ltr { Text(top.s("title"),fontWeight=FontWeight.SemiBold) }
   val reason=displayReason(top.s("reason"))
   if(reason.isNotEmpty())Text(reason,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
   OutlinedButton(onClick={go("lesson",top.s("id"))},enabled=!s.busy,modifier=Modifier.fillMaxWidth().heightIn(min=44.dp)){Text(tr(s,"Open lesson","افتح الدرس"))}
  }
 }

 Surface(shape=RoundedCornerShape(14.dp),color=MaterialTheme.colorScheme.surface,border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
  Column {
   Column(Modifier.padding(horizontal=16.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
     Text(tr(s,"Today's plan","خطتك النهارده"),style=MaterialTheme.typography.bodySmall)
     Ltr { Text(metric(plan,"actual_minutes")+" / "+metric(plan,"target_minutes")+tr(s," min"," دقيقة"),fontWeight=FontWeight.SemiBold,fontSize=18.sp) }
    }
    val actual=(plan?.opt("actual_minutes") as? Number)?.toDouble();val target=(plan?.opt("target_minutes") as? Number)?.toDouble()
    if(actual!=null&&target!=null)LinearProgressIndicator(progress={(actual/target.coerceAtLeast(1.0)).toFloat().coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth().height(3.dp))
    else HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
    Text(tr(s,"Recorded practice, not time with the app open","دقائق تدريب مسجلة، مش وقت فتح التطبيق"),fontSize=10.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
   }
   HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
   Row(Modifier.fillMaxWidth().padding(vertical=10.dp),horizontalArrangement=Arrangement.SpaceEvenly){
    MiniMetric(metric(analytics?.optJSONObject("cards"),"due"),tr(s,"cards due","كارت للمراجعة"),Modifier.weight(1f))
    MiniMetric(metric(analytics,"streak"),tr(s,"day streak","يوم متواصل"),Modifier.weight(1f))
    MiniMetric(metric(analytics,"completed_lessons")+" / "+metric(analytics,"available_lessons"),tr(s,"units completed","وحدة مكتملة"),Modifier.weight(1f))
   }
  }
 }
 if(planLoading||historyLoading||recLoading)Text(tr(s,"Loading your saved learning…","بحمّل تعلمك المحفوظ…"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
 plan?.let { d ->
  TextButton(onClick={expanded=!expanded}){Text(tr(s,"Your daily plan and activities","خطتك اليومية وأنشطتك"))}
  if(expanded)d.a("activities").objects().forEach { a -> Panel {
   Text(homeSkill(s,a.s("kind")),fontWeight=FontWeight.SemiBold)
   Text(metric(a,"planned_minutes")+tr(s," min · "," دقيقة · ")+a.s("status").human(),style=MaterialTheme.typography.bodySmall)
   Text(a.s("reason"))
   Action(tr(s,"Practise this skill","اتدرّب على المهارة دي"),!s.busy){go(when(a.s("kind")){"writing"->"writing";"speaking"->"conversation";"vocabulary"->"vocab";else->"lessons"},"")}
  }}
 }
 TextButton(onClick={workflows=!workflows}){Text(tr(s,"Workplace learning paths","مسارات الشغل العملية"))}
 if(workflows){
 InspectionPathEntry(m,s,onOpen={go("systems-path","")},path=3)
  InspectionPathEntry(m,s,onOpen={go("handoff-path","")},path=2)
 InspectionPathEntry(m,s,onOpen={go("investigation-path","")},path=1)
 InspectionPathEntry(m,s,onOpen={go("inspection-path","")})
 }
 OutlinedCard(onClick={go("vocab","")},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp),colors=CardDefaults.outlinedCardColors(containerColor=MaterialTheme.colorScheme.surface)){
  Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
   Icon(Icons.Outlined.Bookmarks,null,tint=peachInk(),modifier=Modifier.size(24.dp))
   Column(Modifier.weight(1f)){Text(tr(s,"Keep your words close","كلماتك، محتاجة مراجعة"),fontSize=14.sp,fontWeight=FontWeight.Medium);Text(tr(s,"Due vocabulary cards","كروت المفردات المستحقة"),fontSize=11.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)}
   Text(metric(analytics?.optJSONObject("cards"),"due"),fontSize=23.sp,fontWeight=FontWeight.SemiBold,color=peachInk())
  }
 }
 Text(tr(s,"Try it in a work situation","جرّب في موقف من شغلك"),style=MaterialTheme.typography.titleMedium)
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
  PracticeTile(s,tr(s,"A supplier conversation","محادثة مع مورد"),tr(s,"Explain the issue. Agree the next step.","وضّح المشكلة واطلب الإجراء"),false,Modifier.weight(1f)){go("conversation","")}
  PracticeTile(s,tr(s,"Write a work email","اكتب إيميل شغل"),tr(s,"Start from a template. Make it yours.","ابدأ من قالب، واكتب بطريقتك"),true,Modifier.weight(1f)){go("writing","")}
 }
 analytics?.let { d ->
  Text(tr(s,"A little focus here","شوية تركيز هنا"),style=MaterialTheme.typography.titleMedium)
  Panel {
   val weakest=d.a("weakest").objects().take(2)
   if(weakest.isEmpty()){
    Text(tr(s,"Find your starting point with an assessment.","أول خطوة، نعرف نقطة بدايتك بالتقييم."))
    TextButton(onClick={go("assessment","")}){Text(tr(s,"Start an assessment","ابدأ التقييم"))}
   }
   weakest.forEach { skill ->
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
     Text(homeSkill(s,skill.s("skill")),fontSize=13.sp,modifier=Modifier.weight(1f))
     Ltr{Text(metric(skill,"score")+" / 100",fontSize=13.sp,color=MaterialTheme.colorScheme.primary)}
    }
    val score=(skill.opt("score") as? Number)?.toFloat()
    if(score!=null)LinearProgressIndicator(progress={(score/100f).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth().height(4.dp))
   }
  }
  Text(tr(s,"Learning estimates, not certification. Unassessed skills have no score.","تقديرات للتعلم، مش شهادة مستوى. المهارات اللي ما اتقيمتش مالهاش درجة."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
  val days=d.a("activity").objects().filter{it.s("date")<=d.s("as_of")}.takeLast(7)
  Text(tr(s,"Small steps add up","خطواتك بتتجمع"),style=MaterialTheme.typography.titleMedium)
  Panel {
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(tr(s,"Active days in the last 7 days","أيام نشطة في آخر ٧ أيام"),style=MaterialTheme.typography.bodySmall,modifier=Modifier.weight(1f));Ltr{Text(metric(d.optJSONObject("consistency"),"active_days_7")+" / 7",fontWeight=FontWeight.SemiBold,color=MaterialTheme.colorScheme.primary)}}
   Ltr{Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){days.forEach{day->Column(horizontalAlignment=Alignment.CenterHorizontally){Text(activityDate(day.s("date"),s.arabic,"EEEEE"),fontSize=11.sp,color=MaterialTheme.colorScheme.onSurfaceVariant);Surface(color=if(day.optInt("actions")>0)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background,shape=RoundedCornerShape(20.dp),border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){Text(if(day.optInt("actions")>0)"✓" else "·",modifier=Modifier.padding(horizontal=10.dp,vertical=4.dp),color=MaterialTheme.colorScheme.primary)}}}}}
   if(days.isNotEmpty())Text(activityDate(days.first().s("date"),s.arabic)+" - "+activityDate(days.last().s("date"),s.arabic)+" · "+d.s("timezone"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
  }
 }
 TextButton(onClick={refresh++},enabled=!s.busy){Text(tr(s,"Refresh plan and progress","تحديث الخطة والتقدم"))}
 TextButton(onClick={evidence=!evidence}){Text(tr(s,"All progress, evidence and recommendations","كل تقدمك والأدلة والتوصيات"))}
 if(evidence){
  analytics?.let{InsightsSummary(it,s,historyFailed)}
  rec?.a("lessons")?.objects()?.drop(1)?.forEach { lesson -> Panel{Ltr{Text(lesson.s("title"),fontWeight=FontWeight.SemiBold);Text(displayReason(lesson.s("reason")))};TextButton(onClick={go("lesson",lesson.s("id"))}){Text(tr(s,"Open lesson","افتح الدرس"))}} }
 }
 }
 }
 Text(tr(s,"The catalogue includes lessons and short reviews. Figures come from your saved account data.","المكتبة بتشمل دروس ومراجعات قصيرة. الأرقام من بيانات حسابك المحفوظة."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable private fun MiniMetric(value:String,label:String,modifier:Modifier){Column(modifier,horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)){Ltr{Text(value,fontSize=19.sp,fontWeight=FontWeight.SemiBold,color=MaterialTheme.colorScheme.primary)};Text(label,fontSize=10.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)}}
@Composable private fun PracticeTile(s:AppState,title:String,description:String,writing:Boolean,modifier:Modifier,onClick:()->Unit){
 val light=MaterialTheme.colorScheme.background.red>.5f
 val surface=if(writing)MaterialTheme.colorScheme.primaryContainer else if(light)Color(0xFFEDF0E7)else Color(0xFF313B2E)
 val ink=if(writing)MaterialTheme.colorScheme.onPrimaryContainer else if(light)Color(0xFF526043)else Color(0xFFD4DFC7)
 Card(onClick=onClick,modifier=modifier.heightIn(min=145.dp),shape=RoundedCornerShape(13.dp),colors=CardDefaults.cardColors(containerColor=surface,contentColor=ink),border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){Icon(if(writing)Icons.Outlined.EditNote else Icons.Outlined.Forum,null,Modifier.size(25.dp));Text(title,fontSize=14.sp,fontWeight=FontWeight.Medium,lineHeight=22.sp);Text(description,fontSize=11.sp,lineHeight=18.sp)}}
}
private fun homeSkill(s:AppState,key:String):String=if(!s.arabic)key.human()else when(key){"grammar"->"القواعد";"vocabulary"->"المفردات";"quality_terminology"->"مصطلحات الجودة";"reading"->"القراءة";"writing"->"الكتابة";"listening"->"الاستماع";"speaking"->"النطق";"business_communication"->"محادثة العمل";else->key.human()}

@Composable fun ReportArt(modifier:Modifier=Modifier){
 Canvas(modifier){
  val sx=size.width/200f;val sy=size.height/190f
  fun p(x:Float,y:Float)=Offset(x*sx,y*sy)
  fun rect(x:Float,y:Float,w:Float,h:Float,c:Color,r:Float=10f){drawRoundRect(c,p(x,y),Size(w*sx,h*sy),CornerRadius(r*sx,r*sy))}
  drawOval(Color(0xFFE0CCBA),p(24f,158f),Size(152*sx,24*sy))
  rect(45f,35f,111f,131f,Color(0xFFDFB89A));rect(38f,27f,111f,131f,Color(0xFFFFF9EF))
  rect(55f,46f,34f,20f,Color(0xFFEEE4D8),4f)
  listOf(82f,94f,106f).forEachIndexed{i,y->drawLine(Color(0xFFC2B2AA),p(57f,y),p(129f-i*5f,y),4*sx)}
  rect(55f,122f,27f,18f,Color(0xFFE3E5D7),4f)
  val tick=Path().apply{moveTo(62*sx,130*sy);lineTo(66*sx,134*sy);lineTo(74*sx,125*sy)};drawPath(tick,Color(0xFF6D7F55),style=Stroke(2*sx))
  rect(94f,10f,89f,50f,Color(0xFF9380B5));drawPath(Path().apply{moveTo(118*sx,60*sy);lineTo(118*sx,72*sy);lineTo(136*sx,58*sy);close()},Color(0xFF9380B5))
  drawLine(Color(0xFFE7DDF2),p(110f,29f),p(166f,29f),4*sx);drawLine(Color(0xFFE7DDF2),p(110f,41f),p(147f,41f),4*sx)
 }
}

@Composable
private fun evidenceLine(d:TodayDecision,ar:Boolean):String{
 val parts=mutableListOf<String>()
 if(d.openActivities>0)parts.add(if(ar)"${d.openActivities} من ${d.totalActivities} نشاط مفتوح" else "${d.openActivities} of ${d.totalActivities} activities open")
 if(d.plannedMinutes>0)parts.add(if(ar)"${d.plannedMinutes} دقيقة مخططة" else "${d.plannedMinutes} min planned")
 if(d.dueCards>0)parts.add(if(ar)"${d.dueCards} كارت مستحق" else "${d.dueCards} cards due")
 return parts.joinToString(" · ")
}

/** Arabic letters anywhere in a string: the sentence decides the card's language, not the app's. */
private fun isArabicText(text:String)=text.any{it in '\u0600'..'\u06FF'}

/**
 * The chevron, drawn as a path instead of typed as a character. A text character is at the mercy of
 * bidi mirroring: Arabic ran it through and turned it back, so the row pointed the wrong way
 * whatever character or transform was used. A drawn path is not text and cannot be mirrored.
 */
@Composable
private fun ChevronArrow(pointsLeft: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 9.dp, height = 14.dp)) {
        val stroke = 1.8.dp.toPx()
        val path = Path()
        if (pointsLeft) {
            path.moveTo(size.width - stroke / 2, stroke / 2)
            path.lineTo(stroke / 2, size.height / 2)
            path.lineTo(size.width - stroke / 2, size.height - stroke / 2)
        } else {
            path.moveTo(stroke / 2, stroke / 2)
            path.lineTo(size.width - stroke / 2, size.height / 2)
            path.lineTo(stroke / 2, size.height - stroke / 2)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
fun TodayDecisionCard(d:TodayDecision,s:AppState,loading:Boolean,go:(String,String)->Unit){
 val section=planSection(d.sectionKey)
 Panel(accent=true){
  if(loading){
   Text(tr(s,"TODAY'S DECISION","قرار النهاردة"),fontSize=11.sp,fontWeight=FontWeight.Bold,letterSpacing=1.2.sp)
   Text(tr(s,"Reading today's plan…","بقرا خطة النهاردة…"),style=MaterialTheme.typography.titleMedium)
  }else{
   val sentence=if(!s.signedIn)tr(s,
     "Today's decision: no account needed, so open the section your next shift needs and everything you do stays on this phone.",
     "قرار النهاردة: مفيش حساب مطلوب، افتح القسم اللي شغلك محتاجه وكل حاجة بتعملها بتفضل على الموبايل.")else d.sentence
   // The sentence is the one line of English the learner is here to read, so the card speaks the
   // sentence's language: an English sentence gets an English heading, English figures and an
   // English button, and an Arabic sentence gets an Arabic card. Half-translated chrome around the
   // other language is what made this card look unfinished.
   val english=!isArabicText(sentence)
   // The title and the figures are chrome, so they speak the language the app is set to. The
   // sentence is the English he is practising and keeps its own language.
   Text(tr(s,"TODAY'S DECISION","قرار النهاردة"),fontSize=11.sp,fontWeight=FontWeight.Bold,letterSpacing=1.2.sp)
   if(english)Ltr{Text(sentence,style=MaterialTheme.typography.titleLarge,lineHeight=32.sp,modifier=Modifier.qeTag("today-decision"))}
   else Text(sentence,style=MaterialTheme.typography.titleLarge,lineHeight=32.sp,modifier=Modifier.qeTag("today-decision"))
   val evidence=evidenceLine(d,s.arabic)
   if(evidence.isNotEmpty()){
    // The figures are English in an English card, so the line is laid out left to right; otherwise
    // the first number is carried to the end of the line by the Arabic paragraph direction.
    // The figures follow the app language now, so the layout follows the app language too: an
    // Arabic screen lays the line out right to left even when the sentence above it is English.
    if(s.arabic)Text(evidence,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha=.75f))
    else Ltr{Text(evidence,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha=.75f))}
   }
   // This card is the reason for today, not a second call to action. The one thing at the top of
   // the screen is the action; a filled button here competed with it, and two primary buttons is
   // the same as none. The section stays reachable by tapping the row itself.
   section?.let{sec->
    val open={go(sec.route,if(sec.route=="section")sec.key else "")}
    // It is a button, and it says so: a full 48dp tall, exposed with the button role and a label
    // that names the section it opens, with the underline and the chevron so a sighted learner can
    // see it is tappable too. A row that only responds to a tap is invisible to a screen reader.
    // The sentence is allowed to be English inside an Arabic app, because that sentence is the
    // thing he is practising. This row is not practice and not content: it is navigation, so it
    // speaks the language the app is set to, exactly like the rest of the Arabic screen.
    val rowArabic=s.arabic
    // The section's name follows the app language, the same name the nav bar gives that
    // destination: chrome, not practice. The lesson title and description below stay English,
    // because those are the material he is learning.
    // Western digits stay: the rest of the screen counts in them, so only the name changes
    // language here.
    val secName=if(rowArabic)"${sec.number}. ${sec.titleAr}" else "${sec.number}. ${sec.title}"
    val openLabel=if(rowArabic)"افتح ${sec.titleAr}" else "Open ${sec.title}"
    val row:@Composable () -> Unit={
     Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(onClick=open)
          .semantics(mergeDescendants=true){role=androidx.compose.ui.semantics.Role.Button;contentDescription=openLabel}
          .qeTag("today-decision-open"),
      horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
      Text(if(rowArabic)"القسم اللي بعده" else "Next section",style=MaterialTheme.typography.bodySmall)
      Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
       Ltr{Text(secName,fontWeight=FontWeight.SemiBold,fontSize=15.sp,textDecoration=TextDecoration.Underline)}
        // The direction is decided here, from the row's own language, and drawn as a path: no
        // character for bidi to mirror, no transform for a renderer to drop.
        ChevronArrow(pointsLeft=rowArabic,color=MaterialTheme.colorScheme.primary,
             modifier=Modifier.qeTag(if(rowArabic)"today-decision-arrow-rtl" else "today-decision-arrow-ltr"))
      }
     }
    }
    // No Ltr wrapper in Arabic: the row has to lay itself out right to left so the chevron sits
    // on the side the eye arrives from.
    if(rowArabic)row() else Ltr{row()}
   }
  }
 }
}

@Composable
private fun SectionRow(sec:PlanSection,s:AppState,onClick:()->Unit){
 val badge=when(sec.state){
  SectionState.LIVE->tr(s,"Live","شغال")
  SectionState.NEXT->tr(s,"Next","الجاي")
  SectionState.PLANNED->tr(s,"Later","بعدين")
 }
 val badgeInk=when(sec.state){
  SectionState.LIVE->MaterialTheme.colorScheme.primary
  SectionState.NEXT->MaterialTheme.colorScheme.secondary
  SectionState.PLANNED->MaterialTheme.colorScheme.onSurfaceVariant
 }
 Card(onClick=onClick,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp),
  colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface),
  border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
  Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=12.dp),verticalAlignment=Alignment.Top,horizontalArrangement=Arrangement.spacedBy(12.dp)){
   Ltr{Text("${sec.number}",fontSize=15.sp,fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary,modifier=Modifier.padding(top=1.dp))}
   Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
    Ltr{Text(sec.title,fontWeight=FontWeight.SemiBold,fontSize=16.sp)}
    Text(tr(s,sec.purposeEn,sec.purposeAr),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
   }
   Text(badge,fontSize=11.sp,fontWeight=FontWeight.SemiBold,color=badgeInk,modifier=Modifier.padding(top=2.dp))
  }
 }
}

@Composable
fun SectionIndex(s:AppState,go:(String,String)->Unit){
 Column(verticalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.qeTag("section-index")){
  Text(tr(s,"The eight sections, in the order a work day opens them","التمانية أقسام، بالترتيب اللي بتفتحه في يوم شغل"),style=MaterialTheme.typography.titleMedium)
  PLAN_SECTIONS.forEach{sec->SectionRow(sec,s){go(sec.route,if(sec.route=="section")sec.key else "")}}
 }
}

@Composable
fun SectionPreview(s:AppState,key:String,go:(String,String)->Unit){
 val sec=planSection(key) ?: return
 Title("${sec.number}. ${sec.title}",tr(s,sec.purposeEn,sec.purposeAr))
 Panel{
  Text(tr(s,"Status","الحالة"),style=MaterialTheme.typography.bodySmall)
  Text(when(sec.state){
   SectionState.LIVE->tr(s,"Live in this build.","شغال في النسخة دي.")
   SectionState.NEXT->tr(s,"Next in the plan. Not built yet.","الجاي في الخطة. لسه مش مبني.")
   SectionState.PLANNED->tr(s,"In the plan. Not built yet.","في الخطة. لسه مش مبني.")
  },fontWeight=FontWeight.SemiBold)
  Text(tr(s,"This build ships step one of the plan: Today with one decision line, the eight sections in order, and the English you already had. A section opens when it works, not before.","النسخة دي فيها الخطوة الأولى من الخطة: شاشة اليوم بسطر قرار واحد، والتمانية أقسام بترتيبها، والإنجليزي اللي كان موجود. القسم بيفتح لما يشتغل، مش قبل كده."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
 }
 Action(tr(s,"Back to Today","ارجع لشاشة اليوم")){go("today","")}
}

@Composable
fun OneThingCard(s:AppState,thing:OneThing?,analytics:JSONObject?,go:(String,String)->Unit,local:JSONObject?=null){
 Panel{
  Text(tr(s,"ONE THING WAITING","حاجة واحدة مستنياك"),fontSize=11.sp,fontWeight=FontWeight.Bold,letterSpacing=1.2.sp,color=MaterialTheme.colorScheme.primary)
  if(thing==null){
   Text(tr(s,"Nothing waiting. Your plan is clear for today.","مفيش حاجة مستنية. خطتك النهاردة خلصت."),style=MaterialTheme.typography.titleMedium)
  }else{
   Ltr{Text(thing.title,style=MaterialTheme.typography.titleLarge,lineHeight=30.sp,modifier=Modifier.qeTag("one-thing-title"))}
   // The objective is English even when the app is in Arabic: keep it in one left-to-right run, or
   // the full stop jumps to the front of the second line and the sentence reads backwards.
   if(thing.why.isNotEmpty())Ltr{Text(thing.why,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)}
   Text(tr(s,if(thing.minutes==1) "1 min" else "${thing.minutes} min",
           if(thing.minutes==1) "دقيقة واحدة" else "${thing.minutes} دقيقة"),
        style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
   Button(onClick={go(thing.route,thing.detail)},shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).qeTag("one-thing-start")){
    Text(tr(s,"Start now","ابدأ دلوقتي"))
   }
   TodayCountLine(s,analytics,"one-thing-count",local)
  }
 }
}

@Composable
fun TodayCountLine(s:AppState,analytics:JSONObject?,tag:String,local:JSONObject?=null){
 // One figure, one wording, one place. Today and the lesson's finish screen both draw this, so the
 // number he sees the moment he finishes cannot disagree with the number he sees on opening.
 //
 // Two sources, one number: the account's figures when there is an account, and the days finished
 // on this phone. The days are merged as a set of dates, so a completion that is both in the queue
 // and already in the account's answer cannot be counted twice, and the longer streak wins.
 val serverDays=analytics?.a("activity")?.objects()?.filter{it.optInt("actions")>0}?.map{it.s("date")}?.toSet()?:emptySet()
 val localDays=local?.a("activity")?.objects()?.filter{it.optInt("actions")>0}?.map{it.s("date")}?.toSet()?:emptySet()
 val streak=maxOf((analytics?.opt("streak") as? Number)?.toInt() ?: 0,(local?.opt("streak") as? Number)?.toInt() ?: 0)
 val weekDays=(serverDays+localDays).size
 if(streak<=0&&weekDays<=0)return
 if(s.arabic){
  // An Arabic sentence, not an Arabic frame around English punctuation. Each figure is isolated
  // (U+2066 ... U+2069) so it stays beside its own word instead of drifting to the other end of
  // the line, and the whole line uses the same digit style as the rest of the app.
  fun n(v:Int)="\u2066$v\u2069"
  Text(
   when{
    weekDays>0&&streak>0->"الأسبوع ده ${n(weekDays)} يوم، ومتواصل ${n(streak)} يوم"
    weekDays>0->"الأسبوع ده ${n(weekDays)} يوم"
    else->"متواصل ${n(streak)} يوم"
   },
   fontSize=12.sp,fontWeight=FontWeight.SemiBold,color=MaterialTheme.colorScheme.primary,
   modifier=Modifier.qeTag(tag),
  )
  return
 }
 Ltr{Text(
  when{
   weekDays>0&&streak>0->"$weekDays this week · $streak-day streak"
   weekDays>0->"$weekDays this week"
   else->"$streak-day streak"
  },
  fontSize=12.sp,fontWeight=FontWeight.SemiBold,color=MaterialTheme.colorScheme.primary,
  modifier=Modifier.qeTag(tag),
 )}
}

@Composable
fun WeekStrip(s:AppState,analytics:JSONObject?){
 val days=analytics?.a("activity")?.objects()?.takeLast(7) ?: emptyList()
 val done=(analytics?.opt("completed_lessons") as? Number)?.toInt() ?: 0
 val all=(analytics?.opt("available_lessons") as? Number)?.toInt() ?: 0
 Surface(shape=RoundedCornerShape(14.dp),color=MaterialTheme.colorScheme.surface,border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant),modifier=Modifier.fillMaxWidth().qeTag("week-strip")){
  Column(Modifier.padding(horizontal=14.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
    Text(tr(s,"Your week","أسبوعك"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    Ltr{Text(tr(s,"Last 7 days","آخر ٧ أيام"),fontSize=13.sp,fontWeight=FontWeight.SemiBold,color=MaterialTheme.colorScheme.primary)}
   }
   Ltr{Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){days.forEach{day->Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)){Text(activityDate(day.s("date"),s.arabic,"EEEEE"),fontSize=10.sp,color=MaterialTheme.colorScheme.onSurfaceVariant);Surface(color=if(day.optInt("actions")>0)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background,shape=RoundedCornerShape(20.dp),border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){Text(if(day.optInt("actions")>0)"✓" else "·",modifier=Modifier.padding(horizontal=9.dp,vertical=3.dp),fontSize=12.sp,color=MaterialTheme.colorScheme.primary)}}}}}
   if(all>0)Text(tr(s,"$done / $all units completed","$done / $all وحدة مكتملة"),fontSize=11.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
  }
 }
}


@Composable
fun GuestDecisionCard(s:AppState,localFinished:Int,go:(String,String)->Unit){
 var continued by rememberSaveable {mutableStateOf(false)}
 if(continued)return
 Panel(accent=true){
  Text(tr(s,"SAVE YOUR PROGRESS?","تحفظ تقدمك؟"),fontSize=11.sp,fontWeight=FontWeight.Bold,letterSpacing=1.2.sp)
  Text(
   if(localFinished==1)tr(s,"You finished 1 lesson as a guest. Sign in and it syncs to your account, or keep going and it stays on this phone.","خلصت درس واحد كضيف. سجل دخول وهيتزامن مع حسابك، أو كمل وهيبقى على الموبايل ده.")
   else tr(s,"You finished $localFinished lessons as a guest. Sign in and they sync to your account, or keep going and they stay on this phone.","خلصت $localFinished دروس كضيف. سجل دخول وهيتزامنوا مع حسابك، أو كمل وهيبقوا على الموبايل ده."),
   style=MaterialTheme.typography.bodyMedium)
  Button(onClick={go("sign-in","")},shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).qeTag("guest-decision-sign-in")){
   Text(tr(s,"Sign in to save it","سجل دخول عشان تحفظه"))
  }
  OutlinedButton(onClick={continued=true},shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).qeTag("guest-decision-continue")){
   Text(tr(s,"Keep going as a guest","كمل كضيف"))
  }
 }
}
