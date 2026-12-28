package com.qenglish.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import org.json.JSONObject

@Composable
fun PersonalPhraseForm(s:AppState,choice:String,choiceId:Int,reset:Int,onSave:(JSONObject,(Boolean,String)->Unit)->Unit) {
    var term by remember { mutableStateOf("") }
    var arabic by remember { mutableStateOf("") }
    var definition by remember { mutableStateOf("") }
    var example by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    LaunchedEffect(choiceId,reset) {term=choice;arabic="";definition="";example="";status=""}
    Text(tr(s,"Add your own checked meaning","ضيف المعنى اللي راجعته بنفسك"),fontWeight=FontWeight.Bold)
    Text(tr(s,"Word-group suggestions are not translations or validated terminology. Write your own meaning and a fictional example.","اقتراحات مجموعات الكلمات مش ترجمة أو مصطلحات معتمدة. اكتب المعنى ومثالا خياليا بنفسك."))
    Ltr {OutlinedTextField(term,{term=it.take(120)},label={Text(tr(s,"English term or phrase","المصطلح أو العبارة بالإنجليزي"))},enabled=!s.busy,modifier=Modifier.fillMaxWidth())}
    OutlinedTextField(arabic,{arabic=it.take(160)},label={Text(tr(s,"Arabic meaning you have checked","المعنى العربي اللي راجعته"))},enabled=!s.busy,modifier=Modifier.fillMaxWidth())
    Ltr {OutlinedTextField(definition,{definition=it.take(500)},label={Text(tr(s,"Your own English definition","شرح المعنى بالإنجليزي من كتابتك"))},minLines=2,enabled=!s.busy,modifier=Modifier.fillMaxWidth())}
    Ltr {OutlinedTextField(example,{example=it.take(600)},label={Text(tr(s,"Fictional example, optional","مثال خيالي، اختياري"))},minLines=2,enabled=!s.busy,modifier=Modifier.fillMaxWidth())}
    Text(tr(s,"Save sends only these four visible fields to your private vocabulary/SRS library, not the source report. No CEFR label is assigned. Remove confidential details.","الحفظ يرسل الحقول الأربعة الظاهرة فقط لمكتبتك والمراجعة المتباعدة، مش التقرير الأصلي. مش بنحدد مستوى CEFR للكلمة. امسح أي تفاصيل سرية."))
    Button(onClick={
        val fields=obj("term" to term,"arabic" to arabic,"definition" to definition,"example" to example)
        onSave(fields){success,message->status=message;if(success){term="";arabic="";definition="";example=""}}
    },enabled=!s.busy&&term.trim().length>=2&&arabic.trim().length>=2&&definition.trim().length>=5) {Text(tr(s,"Save my private phrase for review","احفظ العبارة الخاصة للمراجعة"))}
    if(status.isNotBlank())Text(status)
}
