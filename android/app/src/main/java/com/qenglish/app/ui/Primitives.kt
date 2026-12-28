package com.qenglish.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import org.json.JSONArray
import org.json.JSONObject

import com.qenglish.app.content.Question
import com.qenglish.app.store.StoreHealth

/** The shared pieces every screen draws with: one title, one panel, one button, one status line. */
val Indigo = Color(0xFF153E40)

fun tr(s: AppState, en: String, ar: String) = if (s.arabic) ar else en

@Composable
fun Brand(compact: Boolean = false) {
    Ltr {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(R.drawable.ic_qenglish),null,Modifier.size(40.dp),tint=Color.Unspecified)
        Column {
            Text("Azverba", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            if (!compact) Text(
                "ENGLISH, PUT TO WORK.",
                fontSize = 9.sp,
                letterSpacing = 1.3.sp,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
    }
}

@Composable
fun Launch(s: AppState, onFirstLayout: () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding()
            .onGloballyPositioned { onFirstLayout() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painterResource(R.drawable.abdelaziz),
            tr(s, "Abdelaziz Amr, creator of Azverba", "عبدالعزيز عمرو، صاحب Azverba"),
            Modifier.size(120.dp).clip(CircleShape)
                .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                .qeTag("launch-portrait"),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.height(18.dp))
        // Same approved creator-introduction copy as the welcome tour, kept in sync on purpose.
        Text(
            tr(s, "Welcome, I'm Abdelaziz Amr.", "أهلاً بيك، أنا عبدالعزيز عمرو."),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            tr(
                s,
                "I built this space to help you put English to work.",
                "عملت المساحة دي عشان الإنجليزي يبقى جزء من شغلك.",
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp)
                .qeTag("launch-intro"),
        )
        Spacer(Modifier.height(18.dp))
        Brand(compact = true)
        Spacer(Modifier.height(24.dp))
        CircularProgressIndicator(Modifier.qeTag("launch-progress"))
    }
}

@Composable
fun Login(m: AppModel, s: AppState) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    // This screen is shown inside the shell's page column, which already scrolls and already
    // handles the keyboard inset. A second vertical scroll here was measured with an infinite
    // height, which Compose refuses: it closed the whole app the moment the screen opened.
    Column(
        Modifier.fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Image(
                painterResource(R.drawable.abdelaziz),
                tr(s, "Abdelaziz Amr, creator of Azverba", "عبدالعزيز عمرو، صاحب Azverba"),
                Modifier.size(96.dp).clip(CircleShape)
                    .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    .qeTag("login-portrait"),
                contentScale = ContentScale.Crop,
            )
        }
        Brand()
        Spacer(Modifier.height(16.dp))
        Text(
            tr(s, "Your next step,\nin better English.", "خطوتك الجاية،\nبإنجليزي أقوى."),
            fontSize = 34.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            tr(
                s,
                "Quality reports. Supplier calls. Real confidence at work.",
                "تقارير الجودة، مكالمات الموردين، وثقة أكتر في الشغل.",
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Panel {
            Text(tr(s, "Sign in to sync (optional)", "دخول للمزامنة (اختياري)"), fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                tr(
                    s,
                    "Azverba works on this phone without an account. Sign in only if you want your QEnglish account's history here and your work synced with the web.",
                    "Azverba شغال على الموبايل من غير حساب. ادخل بس لو عايز تاريخ حساب QEnglish هنا وشغلك يتزامن مع الموقع.",
                )
            )
            Ltr {
                OutlinedTextField(
                    email,
                    { email = it },
                    label = { Text(tr(s, "Email", "البريد الإلكتروني")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    password,
                    { password = it },
                    label = { Text(tr(s, "Password", "كلمة المرور")) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Action(
                tr(s, "Sign in", "دخول"),
                !s.busy && email.contains('@') && password.isNotEmpty(),
            ) {
                m.login(email, password)
                password = ""
            }
            Text(
                tr(
                    s,
                    "First sign-in may take a minute while the free server wakes up.",
                    "أول دخول ممكن ياخد دقيقة عشان السيرفر المجاني يصحى.",
                ),
                fontSize = 12.sp,
            )
        }
        External("https://qenglish-web.vercel.app/", tr(s, "New account? Open the web app", "حساب جديد؟ افتح الموقع"))
        DeveloperCredit()
        Status(s)
        TextButton(onClick = { m.language(!s.arabic) }, enabled = !s.busy) {
            Text(if (s.arabic) "English" else "العربية")
        }
        Text(
            "Azverba ${BuildConfig.VERSION_NAME}",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun Panel(accent: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = if(accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface, contentColor = if(accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface),
        border = BorderStroke(1.dp, if(accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
fun Title(text: String, sub: String = "") {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text, style = MaterialTheme.typography.headlineMedium, lineHeight = 40.sp)
        if (sub.isNotEmpty())
            Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
    }
}

@Composable
fun Action(text: String, enabled: Boolean = true, click: () -> Unit) {
    Button(
        onClick = click,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
    ) {
        Text(text, textAlign = TextAlign.Center)
    }
}

@Composable
fun Ltr(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
}

@Composable
fun Status(s: AppState) {
    if (s.error.isNotEmpty())
        Surface(
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.errorContainer,
            shape = RoundedCornerShape(12.dp),
        ) {
            Text(
                s.error,
                Modifier.padding(14.dp),
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    if (s.note.isNotEmpty())
        Surface(
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(12.dp),
        ) {
            Text(s.note, Modifier.padding(14.dp))
        }
}

@Composable
fun MenuCard(
    en: String,
    ar: String,
    sub: String,
    s: AppState,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    click: () -> Unit,
) {
    Card(
        onClick = click,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(shape = RoundedCornerShape(15.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(8.dp).size(24.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(tr(s, en, ar), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(menuDescription(s, en, sub), fontSize = 13.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp).scale(scaleX = if(s.arabic) -1f else 1f, scaleY = 1f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun Empty(text: String) {
    Panel { Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
fun External(url: String, label: String) {
    val c = LocalContext.current
    TextButton(
        onClick = {
            val u = Uri.parse(url)
            if (u.scheme in listOf("https", "http"))
                runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, u)) }
        }
    ) {
        Text("$label ↗")
    }
}

@Composable
fun JsonText(value: Any?, depth: Int = 0) {
    if (depth > 5 || value == null || value == JSONObject.NULL) return
    when (value) {
        is JSONObject ->
            value.keys().forEach { k ->
                if (!k.endsWith("_id") && k != "id")
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            k.human(),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        JsonText(value.opt(k), depth + 1)
                    }
            }
        is JSONArray -> for (i in 0 until value.length()) JsonText(value.opt(i), depth + 1)
        else -> Text(value.toString(), fontSize = 15.sp)
    }
}

@Composable
fun DeveloperCredit() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Developed by Abdelaziz Amr",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "تطوير عبدالعزيز عمرو",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
