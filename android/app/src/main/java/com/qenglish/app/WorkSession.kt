package com.qenglish.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

@Composable
fun WorkSessionCard(m:AppModel,s:AppState,go:()->Unit){
 Panel(accent=true){
  Text(tr(s,"TODAY'S STEP","خطوة النهارده"),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
  Text(tr(s,"One next step. Your own work.","خطوة واحدة تكمل بيها شغلك."),style=MaterialTheme.typography.headlineSmall)
  Text(tr(s,"We pick up your saved workplace task where you stopped.","هنكمل موقف الشغل المحفوظ من حيث وقفت."),color=MaterialTheme.colorScheme.onSurfaceVariant)
  Button(onClick=go,enabled=!s.busy&&m.repo.owner.isNotBlank(),modifier=Modifier.fillMaxWidth().heightIn(min=58.dp),shape=RoundedCornerShape(16.dp)){Text(tr(s,"Begin","ابدأ"),style=MaterialTheme.typography.titleMedium)}
  Text(tr(s,"No automatic cloud upload. Not an AI writing grade.","من غير رفع تلقائي للسحابة، ومن غير درجة كتابة AI."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
 }
}

@Composable
fun WorkSession(m:AppModel,s:AppState,onExit:()->Unit){
 val context=LocalContext.current;val owner=m.repo.owner
 var generation by remember(owner){mutableIntStateOf(0)}
 var records by remember(owner,generation){mutableStateOf<List<WorkSessionPlan.Record>?>(null)}
 var error by remember(owner,generation){mutableStateOf(false)}
 LaunchedEffect(owner,generation){
  if(owner.isBlank())return@LaunchedEffect
  try{
   val loaded=WorkPaths.all.mapIndexed{p,def->
    val pack=JSONObject(context.assets.open(def.asset).bufferedReader().use{it.readText()})
    val raw=m.repo.draft("${def.storagePrefix}:${pack.s("version")}")
    val state=if(raw.isBlank())null else InspectionPathState.parse(raw,pack)
    WorkSessionPlan.Record(p,pack,state,raw.isNotBlank()&&state==null)
   }
   if(m.repo.owner==owner)records=loaded
  }catch(e:Exception){if(e is CancellationException)throw e;error=true}
 }
 if(owner.isBlank()){Text(tr(s,"Sign in to resume your own local work.","سجّل دخولك عشان تكمّل سجلك المحلي."));return}
 if(error){Panel{Text(tr(s,"Cannot read the local records. Nothing was replaced.","مش قادر أقرأ السجل المحلي. مفيش حاجة اتبدلت."));Button(onClick={generation++}){Text(tr(s,"Retry","حاول تاني"))}};return}
 val loaded=records
 if(loaded==null){Text(tr(s,"Reading your local work…","جارٍ قراءة شغلك المحلي…"));return}
 val pick=remember(owner,generation,loaded){WorkSessionPlan.pick(loaded,System.currentTimeMillis())}
 if(loaded.any{it.invalid})Text(tr(s,"An unreadable path record was kept unchanged. Open that path from Practice for recovery.","في سجل مسار مش مقروء، واتحفظ زي ما هو. افتح المسار من التدريب لاسترجاعه."),style=MaterialTheme.typography.bodySmall)
 if(pick.recovery){InspectionPath(m,s,path=pick.path);return}
 if(pick.allDone&&pick.reviewCard==null){Panel{Text(tr(s,"All available work steps have first and revised records.","كل خطوات الشغل المتاحة ليها نسخة أولى ومراجعة."));Text(tr(s,"No previously reviewed card is due now. You can revisit any path from Practice. This is not a mastery result.","مفيش كارت اتراجع قبل كده ومستحق دلوقتي. تقدر ترجع لأي مسار من التدريب. ده مش إثبات إتقان."));Button(onClick=onExit){Text(tr(s,"Finish","إنهاء"))}};return}
 key(owner,generation){InspectionPath(m,s,path=pick.path,sessionMode=true,entryIndex=pick.index,sessionReviewCard=pick.reviewCard,reviewOnly=pick.allDone,onSessionNext={generation++},onSessionExit=onExit)}
}
