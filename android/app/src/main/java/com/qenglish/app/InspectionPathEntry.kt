package com.qenglish.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import org.json.JSONObject
import kotlinx.coroutines.CancellationException

@Composable
fun InspectionPathEntry(m:AppModel,s:AppState,onOpen:()->Unit,path:Int=0){
 val context=LocalContext.current
 val def=WorkPaths.all[path]
 val pack=remember(path){JSONObject(context.assets.open(def.asset).bufferedReader().use{it.readText()})}
 var saved by remember(m.repo.owner){mutableStateOf<JSONObject?>(null)}
 var invalid by remember(m.repo.owner){mutableStateOf(false)}
 LaunchedEffect(m.repo.owner){try{val raw=m.repo.draft("${def.storagePrefix}:${pack.s("version")}");if(raw.isNotBlank()){saved=InspectionPathState.parse(raw,pack);invalid=saved==null}}catch(e:Exception){if(e is CancellationException)throw e;invalid=true}}
 Panel{
  Text(def.eyebrow,style=MaterialTheme.typography.labelSmall)
  Text(pack.getJSONObject("title").s(if(s.arabic)"ar" else "en"),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
  Text(if(invalid)tr(s,"Your local record needs recovery. No silent replacement.","سجلك المحلي محتاج استرجاع. مفيش استبدال صامت.")else if(saved!=null){val p=saved!!;val n=InspectionPathState.completed(p,pack);"$n / 12 "+tr(s,"steps with first/revised records","خطوة بسجل أول ومراجعة")}else tr(s,"A guided chain, a different situation and a later revisit.","سلسلة موجهة وموقف مختلف ورجوع لاحق."))
  Text(tr(s,"Path records are local or from your chosen cloud copy. Not proficiency or automatic cloud activity credit.","سجل المسار محلي أو من نسختك السحابية المختارة. مش درجة مستوى ولا رصيد نشاط تلقائي."),style=MaterialTheme.typography.bodySmall)
  Button(enabled=!s.busy,onClick=onOpen){Text(tr(s,"Open the work path","افتح مسار الشغل"))}
 }
}
