package com.qenglish.app

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val LightColors = lightColorScheme(
        primary=Color(0xFF3F7D4E),
        onPrimary=Color(0xFFFFFFFF),
        primaryContainer=Color(0xFFDCEBD3),
        onPrimaryContainer=Color(0xFF1F3324),
        secondary=Color(0xFFC9601C),
        onSecondary=Color(0xFFFFFFFF),
        secondaryContainer=Color(0xFFFBE0C8),
        onSecondaryContainer=Color(0xFF3A1D08),
        background=Color(0xFFFBF5E8),
        onBackground=Color(0xFF2A2A22),
        surface=Color(0xFFFFFCF4),
        onSurface=Color(0xFF2A2A22),
        surfaceVariant=Color(0xFFEFE6CF),
        onSurfaceVariant=Color(0xFF5E5B4C),
        outline=Color(0xFF8A8570),
        outlineVariant=Color(0xFFE6DCC6),
        error=Color(0xFFA52A37),
        surfaceTint=Color(0xFF3F7D4E)
    )
private val DarkColors = darkColorScheme(
        primary=Color(0xFFF4C95D),
        onPrimary=Color(0xFF14213A),
        primaryContainer=Color(0xFF223457),
        onPrimaryContainer=Color(0xFFFBE9B8),
        secondary=Color(0xFF9CCFA4),
        onSecondary=Color(0xFF10261A),
        secondaryContainer=Color(0xFF1F3A33),
        onSecondaryContainer=Color(0xFFD7EEDB),
        background=Color(0xFF0B1426),
        onBackground=Color(0xFFF3F1EA),
        surface=Color(0xFF14213A),
        onSurface=Color(0xFFF3F1EA),
        surfaceVariant=Color(0xFF1D2E4D),
        onSurfaceVariant=Color(0xFFB6C2D9),
        outline=Color(0xFF7084A3),
        outlineVariant=Color(0xFF27395C),
        error=Color(0xFFFFADB3),
        surfaceTint=Color(0xFFF4C95D)
    )
private val ProductFont = FontFamily(Font(R.font.plex_regular,FontWeight.Normal),Font(R.font.plex_medium,FontWeight.Medium),Font(R.font.plex_semibold,FontWeight.SemiBold),Font(R.font.plex_bold,FontWeight.Bold))
private val ProductTypography = Typography(
    headlineLarge=TextStyle(fontFamily=ProductFont,fontWeight=FontWeight.Bold,fontSize=32.sp,lineHeight=42.sp,letterSpacing=(-.5).sp),
    headlineMedium=TextStyle(fontFamily=ProductFont,fontWeight=FontWeight.Bold,fontSize=28.sp,lineHeight=38.sp),
    titleLarge=TextStyle(fontFamily=ProductFont,fontWeight=FontWeight.Bold,fontSize=22.sp,lineHeight=32.sp),
    titleMedium=TextStyle(fontFamily=ProductFont,fontWeight=FontWeight.SemiBold,fontSize=17.sp,lineHeight=27.sp),
    bodyLarge=TextStyle(fontFamily=ProductFont,fontSize=16.sp,lineHeight=26.sp),
    bodyMedium=TextStyle(fontFamily=ProductFont,fontSize=14.sp,lineHeight=23.sp),
    bodySmall=TextStyle(fontFamily=ProductFont,fontSize=12.sp,lineHeight=20.sp),
    labelLarge=TextStyle(fontFamily=ProductFont,fontWeight=FontWeight.SemiBold,fontSize=14.sp,lineHeight=22.sp),
)

@Composable
fun QEnglishTheme(dark:Boolean=false,arabic:Boolean=false,content:@Composable ()->Unit){
    MaterialTheme(colorScheme=if(dark)DarkColors else LightColors,typography=ProductTypography,
        shapes=Shapes(extraSmall=RoundedCornerShape(8.dp),small=RoundedCornerShape(12.dp),medium=RoundedCornerShape(16.dp),large=RoundedCornerShape(20.dp))){
        CompositionLocalProvider(LocalLayoutDirection provides if(arabic) LayoutDirection.Rtl else LayoutDirection.Ltr,content=content)
    }
}

object WelcomePrefs {
    private fun prefs(context:Context)=context.getSharedPreferences("qenglish-welcome",Context.MODE_PRIVATE)
    fun seen(context:Context)=prefs(context).getBoolean("azverba_creator_introduction_v1",false)
    fun finish(context:Context){prefs(context).edit().putBoolean("azverba_creator_introduction_v1",true).apply()}
}

@Composable
fun WelcomeTour(s:AppState,onLanguage:()->Unit,onDone:()->Unit,initialStep:Int=0){
    var step by rememberSaveable {mutableIntStateOf(initialStep)}
    Dialog(onDismissRequest=onDone,properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal=24.dp)){
                Row(Modifier.fillMaxWidth().padding(top=18.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                    Brand(compact=true)
                    TextButton(onClick=onLanguage,enabled=!s.busy){Text(if(s.arabic)"English" else "العربية")}
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.Center){
                    Column(Modifier.fillMaxWidth().padding(vertical=24.dp),horizontalAlignment=Alignment.CenterHorizontally){
                        Image(painterResource(R.drawable.abdelaziz),tr(s,"Abdelaziz Amr","عبدالعزيز عمرو"),Modifier.size(128.dp).clip(CircleShape),contentScale=ContentScale.Crop)
                        Text(tr(s,"Welcome, I'm Abdelaziz Amr.","أهلاً بيك، أنا عبدالعزيز عمرو."),style=MaterialTheme.typography.titleMedium,modifier=Modifier.padding(top=16.dp))
                        Text(tr(s,"I built this space to help you put English to work.","عملت المساحة دي عشان الإنجليزي يبقى جزء من شغلك."),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(tr(s,"WELCOME TO AZVERBA","أهلاً بيك في Azverba")+" · ${step+1} / 3",fontSize=12.sp,fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary,modifier=Modifier.padding(top=14.dp,bottom=12.dp))
                    Text(when(step){0->tr(s,"English you can put to work.","إنجليزي ينفعك في شغلك.");1->tr(s,"Small steps. Real practice.","خطوات صغيرة. ممارسة حقيقية.");else->tr(s,"Your level. Your pace.","ابدأ من مستواك، وكمل براحتك.")},style=MaterialTheme.typography.headlineLarge)
                    Text(when(step){0->tr(s,"From a supplier email to a clear quality report. Learn the language, then use it in familiar work situations.","من رسالة للمورد لتقرير جودة واضح. اتعلم اللغة، وبعدين استخدمها في مواقف قريبة من شغلك.");1->tr(s,"A focused lesson, a practical example, a short check. Choose writing, conversation or speaking for the skill you need.","درس مفهوم، مثال عملي، وتمرين قصير. اختار الكتابة أو المحادثة أو النطق، حسب اللي محتاجه.");else->tr(s,"Sign in with your Azverba account. Start with an estimated-level diagnostic, or explore the lessons first. AI and audio run only when you ask.","ادخل بحساب Azverba. ابدأ بتقييم تقريبي، أو تصفح الدروس الأول. أدوات الذكاء الاصطناعي والصوت بتشتغل لما تطلبها، مش لوحدها.")},color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=16.dp,bottom=18.dp))
                    if(step==2) Text(tr(s,"Learning support, not a certification. Use fictional details, never confidential work information.","النتيجة للتعلّم، مش شهادة معتمدة. استخدم بيانات خيالية، مش أسرار شغلك."),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth().padding(vertical=18.dp),horizontalArrangement=Arrangement.Center){repeat(3){i->Box(Modifier.padding(horizontal=4.dp).width(if(i==step)24.dp else 7.dp).height(7.dp).background(if(i==step)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,RoundedCornerShape(5.dp)))}}
                Row(Modifier.fillMaxWidth().padding(bottom=20.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    OutlinedButton(onClick={if(step==0)onDone() else step--},enabled=!s.busy,modifier=Modifier.weight(1f).heightIn(min=50.dp),shape=RoundedCornerShape(14.dp)){Text(if(step==0)tr(s,"Skip tour","تخطي المقدمة")else tr(s,"Back","السابق"))}
                    Button(onClick={if(step==2)onDone()else step++},enabled=!s.busy,modifier=Modifier.weight(1.2f).heightIn(min=50.dp),shape=RoundedCornerShape(14.dp)){Text(if(step==2)tr(s,"Get started","يلا نبدأ")else tr(s,"Continue","التالي"))}
                }
            }
        }
    }
}

@Composable
fun LoadingPanel(s:AppState){Panel {Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){CircularProgressIndicator(Modifier.size(24.dp),strokeWidth=2.dp);Text(tr(s,"Loading your practice…","بنجهّز تدريبك…"),color=MaterialTheme.colorScheme.onSurfaceVariant)}}}

fun menuDescription(s:AppState,en:String,fallback:String):String=if(!s.arabic)fallback else when(en){
    "Lessons & listening"->"دروس للشغل، استماع، وتمارين قصيرة"
    "Vocabulary"->"افتكر المصطلحات مع مراجعة على فترات"
    "Writing Lab"->"رسائل موردين، وتقارير NCR و8D وCAPA"
    "Business conversation"->"نص أو صوت مع شريك تدريب بالذكاء الاصطناعي"
    "Speaking check"->"اقرأ بصوتك، وراجع الكلمات اللي النظام سمعها"
    "Your mistakes"->"الإنجليزي اللي بتتكرر فيه الغلط، من تصحيحك انت"
    "Mock interview"->"مقابلة كاملة: ست أسئلة، أسئلة متابعة، تايمر، وتقرير"
    "Assessment"->"ابدأ أو كمّل تقييم مستواك التقريبي"
    "Results & history"->"تقديرات مهاراتك المحفوظة، من غير مبالغة"
    "Learning roadmap"->"أولويات وخطوات مبنية على تقييمك"
    else->fallback
}
