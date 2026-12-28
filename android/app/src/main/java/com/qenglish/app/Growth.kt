package com.qenglish.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

/** Growth is derived only from figures the app already stores (completed units, streak, active days). No new data is written. */
data class Growth(val units:Int,val streak:Int,val activeDays:Int){
    val points get()=units+streak
    val stage get()=when{points>=16->5;points>=10->4;points>=6->3;points>=3->2;points>=1->1;else->0}
    val nextAt get()=when(stage){0->1;1->3;2->6;3->10;4->16;else->0}
    companion object{
        fun from(d:JSONObject?)=Growth(
            (d?.opt("completed_lessons") as? Number)?.toInt()?:0,
            (d?.opt("streak") as? Number)?.toInt()?:0,
            (d?.optJSONObject("consistency")?.opt("active_days_7") as? Number)?.toInt()?:0)
    }
}

fun stageName(s:AppState,stage:Int):String=when(stage){
    0->tr(s,"Seed","بذرة");1->tr(s,"Sprout","برعم");2->tr(s,"Sapling","شتلة");3->tr(s,"Young tree","شجرة صغيرة");4->tr(s,"Fruiting tree","شجرة بتثمر");else->tr(s,"Grown tree","شجرة كبيرة")
}

@Composable
fun GrowthTree(stage:Int,modifier:Modifier=Modifier){
    val trunk=Color(0xFF8A5A3B);val soil=Color(0xFF6B4A33)
    val leafA=Color(0xFF6FAE78);val leafB=Color(0xFF8CC58F);val leafC=Color(0xFF4F9262);val fruit=Color(0xFFF08A3C);val gold=Color(0xFFF4C95D)
    Canvas(modifier){
        val w=size.width;val h=size.height
        fun o(x:Float,y:Float)=Offset(x*w,y*h)
        drawOval(soil.copy(alpha=.55f),o(.18f,.88f),Size(.64f*w,.1f*h))
        if(stage==0){
            drawOval(Color(0xFFC9A36B),o(.42f,.78f),Size(.16f*w,.12f*h))
            return@Canvas
        }
        val trunkH=when(stage){1->.2f;2->.3f;3->.4f;else->.46f}
        val tw=when(stage){1->.04f;2->.06f;3->.08f;else->.1f}
        drawRoundRect(trunk,o(.5f-tw/2,.9f-trunkH),Size(tw*w,trunkH*h),CornerRadius(.02f*w))
        val top=.9f-trunkH
        when(stage){
            1->{drawCircle(leafB,.08f*w,o(.42f,top));drawCircle(leafA,.08f*w,o(.58f,top-.02f))}
            2->{drawCircle(leafA,.15f*w,o(.5f,top-.05f));drawCircle(leafB,.11f*w,o(.38f,top+.02f));drawCircle(leafB,.11f*w,o(.62f,top+.02f))}
            else->{
                val r=if(stage==3).2f else .25f
                drawCircle(leafC,r*w,o(.5f,top-.05f))
                drawCircle(leafA,(r*.8f)*w,o(.3f,top+.05f));drawCircle(leafA,(r*.8f)*w,o(.7f,top+.05f))
                drawCircle(leafB,(r*.7f)*w,o(.5f,top-.2f))
            }
        }
        if(stage>=4){
            listOf(Offset(.32f,top+.02f),Offset(.66f,top+.08f),Offset(.5f,top-.12f),Offset(.42f,top+.14f),Offset(.74f,top-.02f)).take(if(stage==4)3 else 5).forEach{drawCircle(fruit,.03f*w,o(it.x,it.y))}
        }
        if(stage==5){drawCircle(gold,.025f*w,o(.18f,.18f));drawCircle(gold,.02f*w,o(.84f,.26f));drawCircle(gold,.015f*w,o(.12f,.42f))}
    }
}

@Composable
fun GrowthStrip(s:AppState,g:Growth,onClick:()->Unit){
    Surface(Modifier.fillMaxWidth().clickable(onClick=onClick),shape=RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.surface,border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
        Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
            GrowthTree(g.stage,Modifier.size(72.dp))
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                Text(tr(s,"YOUR TREE","شجرتك"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.secondary,fontWeight=FontWeight.Bold)
                Text(stageName(s,g.stage),style=MaterialTheme.typography.titleMedium)
                Ltr{Text(g.streak.toString()+tr(s,"-day streak · "+g.units+" units done","  يوم متواصل · "+g.units+" وحدة"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
            }
        }
    }
}

@Composable
fun GrowthCard(m:AppModel,s:AppState){
    var data by remember{mutableStateOf<JSONObject?>(null)}
    LaunchedEffect(Unit){m.read{
        // Same rule as Progress: the saved copy draws first, the network only refreshes it.
        val a=m.repo.cacheGetWaking("analytics",{m.note(it)},{fresh->data=runCatching{JSONObject(fresh)}.getOrNull()})
        if(data==null)data=runCatching{JSONObject(a.first)}.getOrNull()
    }}
    val g=Growth.from(data)
    Panel(accent=true){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)){
            GrowthTree(g.stage,Modifier.size(132.dp).qeTag("growth-tree"))
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Text(tr(s,"YOUR TREE GROWS WITH EACH STEP","شجرتك بتكبر مع كل خطوة"),style=MaterialTheme.typography.bodySmall,fontWeight=FontWeight.Bold)
                Text(stageName(s,g.stage),style=MaterialTheme.typography.headlineMedium)
                Text(if(g.nextAt>0)tr(s,"${g.nextAt-g.points} more steps to the next stage.","فاضل ${g.nextAt-g.points} خطوة للمرحلة الجاية.") else tr(s,"Fully grown. Keep it healthy.","كبرت خلاص. حافظ عليها."),style=MaterialTheme.typography.bodyMedium)
            }
        }
        Text(tr(s,"Steps = completed units + current streak days. Based on your saved progress.","الخطوات = وحدات مكتملة + أيام الاستمرار الحالية. من تقدمك المحفوظ."),style=MaterialTheme.typography.bodySmall)
    }
    Text(tr(s,"Badges","أوسمتك"),style=MaterialTheme.typography.titleLarge)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Badge(s,"1",tr(s,"First unit","أول وحدة"),g.units>=1,Modifier.weight(1f))
        Badge(s,"3",tr(s,"3-day streak","٣ أيام متواصلة"),g.streak>=3,Modifier.weight(1f))
        Badge(s,"5",tr(s,"5 active days","٥ أيام نشطة"),g.activeDays>=5,Modifier.weight(1f))
    }
}

@Composable
private fun Badge(s:AppState,mark:String,label:String,earned:Boolean,modifier:Modifier){
    val bg=if(earned)Color(0xFFF08A3C) else MaterialTheme.colorScheme.surfaceVariant
    val ink=if(earned)Color(0xFF2A1708) else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(modifier,shape=RoundedCornerShape(16.dp),color=if(earned)bg.copy(alpha=.95f) else bg.copy(alpha=.6f)){
        Column(Modifier.padding(vertical=12.dp,horizontal=6.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)){
            Ltr{Text(mark,fontSize=24.sp,fontWeight=FontWeight.Bold,color=ink)}
            Text(label,fontSize=11.sp,color=ink,lineHeight=15.sp)
            Text(if(earned)tr(s,"Earned","اتحقق") else tr(s,"Not yet","لسه"),fontSize=10.sp,color=ink.copy(alpha=.8f))
        }
    }
}
