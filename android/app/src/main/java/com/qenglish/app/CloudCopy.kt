package com.qenglish.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import java.util.UUID
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/** Explicit cloud copies. A preview never replaces local state without a user choice. */
@Composable
fun CloudCopy(m:AppModel,s:AppState,resource:String,payload:JSONObject,disabled:Boolean=false,canUse:(JSONObject)->Boolean={true},preview:(@Composable (JSONObject)->Unit)?=null,onUse:suspend(JSONObject)->Unit) {
    val identity=m.repo.owner+":"+resource
    var base by remember(resource) { mutableStateOf(0L) }
    var loaded by remember { mutableStateOf("") }
    var remote by remember(resource) { mutableStateOf<JSONObject?>(null) }
    var backup by remember(resource) { mutableStateOf<JSONObject?>(null) }
    var pendingSignature by remember(resource) { mutableStateOf("") }
    var pendingId by remember(resource) { mutableStateOf("") }
    var notice by remember(resource) { mutableStateOf("") }
    var removeDialog by remember { mutableStateOf(false) }
    var restoreDialog by remember { mutableStateOf(false) }
    var forgetDialog by remember { mutableStateOf(false) }
    var error by remember(resource) { mutableStateOf("") }
    fun command(block:suspend()->Unit) {
        m.launch {
            error=""
            try {block()} catch(e:Exception) {
                if(e is CancellationException) throw e
                error=if(e is ApiFailure && e.code==409) tr(s,"A newer cloud copy exists. Your local copy is unchanged. Inspect and compare before choosing.","في نسخة سحابية أحدث. المحلي لم يتغير. اعرض النسخة وقارن قبل الاختيار.") else e.message?:"Could not sync. Your local copy is unchanged."
            }
        }
    }

    suspend fun store() {
        m.repo.draft("cloudbase:$resource",obj("version" to base,"backup" to (backup?:JSONObject.NULL),
            "pendingSignature" to pendingSignature,"pendingId" to pendingId).toString())
    }
    LaunchedEffect(identity) {
        loaded=""
        val d=runCatching { JSONObject(m.repo.draft("cloudbase:$resource").ifBlank { "{}" }) }.getOrDefault(JSONObject())
        base=d.optLong("version");backup=d.optJSONObject("backup");pendingSignature=d.s("pendingSignature");pendingId=d.s("pendingId")
        loaded=identity
    }
    Panel {
        Text(tr(s,"Optional copy across your devices","نسخة اختيارية بين أجهزتك"),fontWeight=FontWeight.Bold)
        Text(tr(s,"No automatic upload. Inspect the other device's cloud copy before replacing local work. Conflicting saves are rejected.","مفيش رفع تلقائي. اعرض النسخة السحابية قبل استبدال شغلك المحلي. الحفظ المتعارض بيترفض."))
        OutlinedButton(onClick={command {
            val d=JSONObject(m.repo.get("workspace/$resource"));remote=d
            if(d.optJSONObject("payload")==null) {base=d.optLong("version");store();notice=tr(s,"No cloud copy. Your local data is unchanged.","مفيش نسخة سحابية. بياناتك المحلية لم تتغير.")}
        }},enabled=!disabled&&!s.busy&&loaded==identity) {Text(tr(s,"Inspect cloud copy","اعرض النسخة السحابية"))}
        OutlinedButton(onClick={command {
            val signature=obj("base_version" to base,"payload" to payload).toString()
            if(signature!=pendingSignature||pendingId.isBlank()) {pendingSignature=signature;pendingId=UUID.randomUUID().toString()}
            store()
            val d=JSONObject(m.repo.put("workspace/$resource",obj("base_version" to base,"request_id" to pendingId,"payload" to payload)))
            base=d.optLong("version");pendingId="";pendingSignature="";store();remote=null
            notice=tr(s,"Selected copy saved. Later edits will not upload automatically.","النسخة المختارة اتحفظت. أي تعديلات بعدها مش هتترفع تلقائيا.")
        }},enabled=!disabled&&!s.busy&&loaded==identity) {Text(tr(s,"Save this copy online","احفظ النسخة دي أونلاين"))}
        remote?.optJSONObject("payload")?.let { copy ->
            Text(tr(s,"Preview only. Your local copy is unchanged.","للمقارنة فقط، نسختك المحلية لم تتغير."),fontWeight=FontWeight.Bold)
            Ltr {Text("Version ${remote!!.optLong("version")} / ${remote!!.s("updated_at")}")}
            if(preview!=null)preview(copy)else{if(copy.has("text")) Ltr {Text(copy.s("text"))} else copy.a("ids").strings().forEach {Ltr {Text(it)}}}
            if(copy.s("reflection").isNotBlank()) Text(copy.s("reflection"))
            OutlinedButton(onClick={command {
                check(canUse(copy)){"Unsupported copy. Local data unchanged."};backup=JSONObject(payload.toString());base=remote!!.optLong("version");store();onUse(copy);remote=null
                notice=tr(s,"Cloud copy opened. Your previous local copy is retained as a backup.","اتفتحت النسخة السحابية واحتفظنا بالنسخة المحلية السابقة للاسترجاع.")
            }},enabled=!disabled&&!s.busy) {Text(tr(s,"Use cloud copy, keep local backup","استخدم النسخة السحابية واحتفظ باحتياطية محلية"))}
            TextButton(onClick={remote=null},enabled=!disabled&&!s.busy) {Text(tr(s,"Keep local copy","احتفظ بالمحلي"))}
            TextButton(onClick={removeDialog=true},enabled=!disabled&&!s.busy) {Text(tr(s,"Remove cloud copy","امسح النسخة السحابية"))}
        }
        if(backup!=null) {
            TextButton(onClick={restoreDialog=true},enabled=!disabled&&!s.busy) {Text(tr(s,"Restore local backup","استرجع النسخة المحلية السابقة"))}
            TextButton(onClick={forgetDialog=true},enabled=!disabled&&!s.busy) {Text(tr(s,"Forget local backup","امسح الاحتياطية المحلية"))}
        }
        if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
        if(notice.isNotBlank()) Text(notice)
    }
    if(removeDialog) AlertDialog(onDismissRequest={removeDialog=false},title={Text(tr(s,"Remove cloud copy?","تمسح النسخة السحابية؟"))},
        text={Text(tr(s,"Local data and saved practice attempts will remain.","البيانات المحلية وسجل محاولات التدريب هيفضلوا موجودين."))},
        confirmButton={TextButton(onClick={removeDialog=false;command {
            m.repo.post("workspace/$resource/remove",obj("base_version" to remote!!.optLong("version")))
            val d=JSONObject(m.repo.get("workspace/$resource"));base=d.optLong("version");store();remote=null;notice=tr(s,"Cloud copy removed. Local data is unchanged.","اتمسحت النسخة السحابية. المحلي لم يتغير.")
        }}) {Text(tr(s,"Remove","امسح"))}},dismissButton={TextButton(onClick={removeDialog=false}) {Text(tr(s,"Keep","احتفظ"))}})
    if(forgetDialog) AlertDialog(onDismissRequest={forgetDialog=false},title={Text(tr(s,"Forget this local backup?","تمسح النسخة الاحتياطية المحلية؟"))},
        text={Text(tr(s,"Only the previous local backup is removed. Your current text, cloud copy and saved attempts stay unchanged.","بيتم مسح الاحتياطية المحلية السابقة فقط. نصك الحالي والنسخة السحابية والمحاولات المحفوظة مش هيتغيروا."))},
        confirmButton={TextButton(onClick={forgetDialog=false;command {backup=null;pendingId="";pendingSignature="";store();notice=tr(s,"Local backup forgotten. Current text is unchanged.","اتمسحت الاحتياطية المحلية. نصك الحالي لم يتغير.")}}) {Text(tr(s,"Forget backup","امسح الاحتياطية"))}},dismissButton={TextButton(onClick={forgetDialog=false}) {Text(tr(s,"Keep","احتفظ"))}})
    if(restoreDialog) AlertDialog(onDismissRequest={restoreDialog=false},title={Text(tr(s,"Restore the previous local copy?","تسترجع النسخة المحلية السابقة؟"))},
        text={Text(tr(s,"This replaces the current local copy only. The cloud will not change unless you save it.","ده بيستبدل النسخة المحلية فقط. السحابة مش هتتغير إلا لو اخترت الحفظ."))},
        confirmButton={TextButton(onClick={restoreDialog=false;command {backup?.let {check(canUse(it)){"Unsupported backup. Local data unchanged."};onUse(it)}}}) {Text(tr(s,"Restore","استرجع"))}},dismissButton={TextButton(onClick={restoreDialog=false}) {Text(tr(s,"Cancel","إلغاء"))}})
}
