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

@Composable
fun QEnglish(m: AppModel) {
    val s by m.state.collectAsStateWithLifecycle()
    val dark =
        when (s.theme) {
            "dark" -> true
            "light" -> false
            // "system" means the phone's own setting, which is what the setting's own label says.
            // Falling back to dark here made the app dark on a phone set to light, and made the
            // green buttons he knows look amber for no reason he could see.
            else -> isSystemInDarkTheme()
        }
    val context = LocalContext.current
    var welcomeSeen by rememberSaveable { mutableStateOf(WelcomePrefs.seen(context)) }
    var replayWelcome by rememberSaveable { mutableStateOf(false) }
    val launchHold = rememberLaunchHoldState()
    val notifyPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(s.ready) {
        if (!s.ready) return@LaunchedEffect
        val firstRun = DailyReminder.ensureDefault(context)
        if (firstRun &&
            Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        )
            notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    val launchVisible = !s.ready || launchHold.remainingMs > 0
    QEnglishTheme(dark = dark, arabic = s.arabic) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when {
                launchVisible ->
                    Launch(s, onFirstLayout = { launchHold.laidOut = true })
                else -> Home(m, s, onWelcome = { replayWelcome = true })
            }
            if (!launchVisible && (replayWelcome || !welcomeSeen)) {
                WelcomeTour(s, onLanguage = { m.language(!s.arabic) }, onDone = {
                    WelcomePrefs.finish(context)
                    welcomeSeen = true
                    replayWelcome = false
                })
            }
        }
    }
}

/** The icon on the bottom bar for one section. */
private fun sectionIcon(section: Section): androidx.compose.ui.graphics.vector.ImageVector =
    when (section) {
        Section.TODAY -> Icons.Outlined.Home
        Section.LEARN -> Icons.Outlined.MenuBook
        Section.PRACTICE -> Icons.Outlined.Forum
        Section.PROGRESS -> Icons.Outlined.Insights
        Section.SETTINGS -> Icons.Outlined.AccountCircle
    }

@Composable
private fun sectionLabel(s: AppState, section: Section): String =
    when (section) {
        Section.TODAY -> tr(s, "Today", "اليوم")
        Section.LEARN -> tr(s, "Learn", "تعلّم")
        Section.PRACTICE -> tr(s, "Practice", "تدرّب")
        Section.PROGRESS -> tr(s, "Progress", "تقدّمك")
        Section.SETTINGS -> tr(s, "Settings", "إعدادات")
    }

@Composable
fun Home(m: AppModel, s: AppState, initialRoute: String = "today", initialDetail: String = "", onWelcome: () -> Unit = {}) {
    var route by rememberSaveable { mutableStateOf(initialRoute) }
    var detail by rememberSaveable { mutableStateOf(initialDetail) }
    val screen = Screen.of(route)
    fun go(r: String, id: String = "") {
        route = r
        detail = id
    }
    // Back goes to the screen's own parent, which the route table names. Nothing falls through.
    fun back() { go(screen?.parent?.slug ?: Screen.TODAY.slug) }
    BackHandler(screen != Screen.TODAY) { back() }
    val section = screen?.section ?: Section.TODAY
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                Section.bar.map { it to sectionIcon(it) }
                    .forEach { (r, icon) ->

                        NavigationBarItem(
                            selected = section == r,
                            onClick = { go(r.slug) },
                            icon = { Icon(icon, r.slug) },
                            label = {
                                Text(sectionLabel(s, r), fontSize = 11.sp)
                            },
                        )
                    }
            }
        },
    ) { inset ->
        Column(Modifier.padding(inset).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (screen != Screen.TODAY)
                    IconButton(onClick = { back() }) {
                        Icon(Icons.Outlined.ArrowBack, tr(s, "Back to section", "ارجع للقسم"), Modifier.scale(scaleX = if(s.arabic) -1f else 1f, scaleY = 1f))
                    }
                Image(
                    painterResource(R.drawable.abdelaziz),
                    tr(s, "Abdelaziz Amr, creator of Azverba", "عبدالعزيز عمرو، صاحب Azverba"),
                    Modifier.padding(end = 12.dp)
                        .size(if (screen == Screen.TODAY) 76.dp else 40.dp)
                        .clip(CircleShape)
                        .border(if (screen == Screen.TODAY) 3.dp else 2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                        .qeTag(if (screen == Screen.TODAY) "home-portrait" else "nav-portrait"),
                    contentScale = ContentScale.Crop,
                )
                if (screen == Screen.TODAY) Column {
                    Brand(compact = true)
                    Text(tr(s, "Your step for today", "خطوتك النهارده"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else Brand(compact = true)
                Spacer(Modifier.weight(1f))
                IconButton(onClick={if(!s.busy)go("settings")},enabled=!s.busy){Icon(Icons.Outlined.AccountCircle,tr(s,"Account and settings","حسابك والإعدادات"))}
            }
            if (s.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            // Until the session is resolved nothing on a screen may describe the learner's account:
            // a wrong "no account needed" is worse than a moment of waiting. One gate here covers
            // every route, instead of each screen guessing for itself.
            if (s.session == Session.Restoring) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(tr(s, "Opening your account…", "بفتح حسابك…"), style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(Modifier.fillMaxWidth().qeTag("session-restoring"))
                }
                return@Column
            }
            key(screen, detail) {
            Column(
                Modifier.weight(1f).widthIn(max=1000.dp).align(Alignment.CenterHorizontally).qeTag("page-scroll")
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Status(s)
                when (screen) {
                    null ->
                        Panel {
                            Text(
                                tr(s, "This screen does not exist", "الشاشة دي مش موجودة"),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.qeTag("unknown-screen"),
                            )
                            Text("\"$route\"", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Action(tr(s, "Back to Today", "ارجع لليوم")) { go(Screen.TODAY.slug) }
                        }

                    Screen.TODAY -> Today(m, s, ::go)
                    Screen.WORK_SESSION -> key(m.repo.owner) { WorkSession(m,s,onExit={go("today")}) }
                    Screen.LEARN -> Lessons(m, s, ::go, showVocabulary = true)
                    Screen.PRACTICE -> {
                        Title(
                            tr(s, "Make English work", "استخدم الإنجليزي"),
                            tr(
                                s,
                                "Use fictional details, never confidential work data.",
                                "استخدم بيانات خيالية، مش أسرار شغلك.",
                            ),
                        )
                        Text(tr(s,"Write","اكتب"),style=MaterialTheme.typography.titleLarge)
                        MenuCard("Writing Lab","مختبر الكتابة","Supplier emails, NCR, 8D and CAPA",s,Icons.Outlined.EditNote){go("writing")}
                        MenuCard("My own words","كلماتي من شغلي","Paste a line you wrote at work: corrected English, the version work needs, what was wrong",s,Icons.Outlined.ContentPaste){go("my-words")}
                        MenuCard("Practice Studio","تدريب عملي","Bridge lessons, original writing and sentence workshop",s,Icons.Outlined.Assignment){go("practice-studio")}
                        Text(tr(s,"Speak","اتكلم"),style=MaterialTheme.typography.titleLarge)
                        MenuCard("Business conversation","محادثة العمل","Text or voice with an AI workplace partner",s,Icons.Outlined.Forum){go("conversation")}
                        MenuCard("Recognized-word check","فحص الكلمات المنطوقة","Recognized words, not accent or phoneme scoring",s,Icons.Outlined.Mic){go("speaking")}
                        MenuCard("Interview answers","إجابات المقابلة","Real IQC, supplier quality and 8D questions, checked and kept",s,Icons.Outlined.RecordVoiceOver){go("interview")}
                        MenuCard("Mock interview","مقابلة تجريبية","A full session: six questions, follow-ups from your answers, a timer and a report card",s,Icons.Outlined.Groups){go("mock-interview")}
                        MenuCard("Your mistakes","أخطاءك","The English you keep getting wrong, drilled again from your own corrections",s,Icons.Outlined.Replay){go("mistakes")}
                        Text(tr(s,"Listen","اسمع"),style=MaterialTheme.typography.titleLarge)
                        MenuCard("Lesson listening","استماع الدروس","Existing lessons, dialogue and transcripts",s,Icons.Outlined.Headphones){go("lessons")}
                        Text(tr(s,"Investigate","حلّل"),style=MaterialTheme.typography.titleLarge)
                        MenuCard("Failure analysis: listen and report","تحليل الأعطال: استماع وتقرير","Reconcile evidence and retain local drafts",s,Icons.Outlined.Search){go("failure-analysis")}
                        Text(tr(s,"Apply in a work path","طبّق في مسار شغل"),style=MaterialTheme.typography.titleLarge)
                        MenuCard("Inspection to supplier follow-up","من الفحص لمتابعة المورد","Inspection, NCR, supplier and email",s,Icons.Outlined.FactCheck){go("inspection-path")}
                        MenuCard("Investigation & corrective-action review","التحقيق ومراجعة الإجراء التصحيحي","Compare evidence, action and effectiveness",s,Icons.Outlined.Search){go("investigation-path")}
                        MenuCard("Outgoing inspection to handoff","من فحص الشحن لتسليم العميل","Report, meeting and customer handoff",s,Icons.Outlined.LocalShipping){go("handoff-path")}
                        MenuCard("Audit to improvement review","من التدقيق لمراجعة التحسين","Audit response, improvement and review",s,Icons.Outlined.AssignmentTurnedIn){go("systems-path")}
                    }
                    Screen.PROGRESS -> {
                        Title(tr(s, "Your learning, with evidence", "تقدمك بالدليل"))
                        GrowthCard(m, s)
                        LearningInsights(m,s,::go)
                        MenuCard(
                            "Assessment",
                            "تقييم المستوى",
                            "Start or resume your adaptive diagnostic",
                            s,
                            Icons.Outlined.Assignment,
                        ) {
                            go("assessment")
                        }
                        MenuCard(
                            "Results & history",
                            "النتائج والسجل",
                            "Your real stored skill estimates",
                            s,
                            Icons.Outlined.Insights,
                        ) {
                            go("report")
                        }
                        MenuCard(
                            "Learning roadmap",
                            "خطة التعلم",
                            "Priorities and milestones from your assessment",
                            s,
                            Icons.Outlined.Route,
                        ) {
                            go("roadmap")
                        }
                    }
                    Screen.LESSONS -> Lessons(m, s, ::go)
                    Screen.LESSON -> key(detail) { Lesson(m, s, detail) }
                    Screen.INSPECTION_PATH -> key(m.repo.owner) { InspectionPath(m, s) }
                    Screen.INVESTIGATION_PATH -> key(m.repo.owner) { InspectionPath(m, s,path=1) }
                    Screen.HANDOFF_PATH -> key(m.repo.owner) { InspectionPath(m, s,path=2) }
                    Screen.SYSTEMS_PATH -> key(m.repo.owner) { InspectionPath(m, s,path=3) }
                    Screen.FAILURE_ANALYSIS -> key(m.repo.owner) { FailureAnalysis(m, s) }
                    Screen.PRACTICE_STUDIO -> PracticeStudio(m, s,onInspection={go("inspection-path")},onInvestigation={go("investigation-path")},onHandoff={go("handoff-path")},onSystems={go("systems-path")})
                    Screen.WRITING -> Writing(m, s)
                    Screen.MY_WORDS -> MyOwnWords(m, s, onExit = { go("practice") })
                    Screen.MOCK_INTERVIEW -> MockInterview(m, s, onExit = { go("practice") })
                    Screen.ASSESSMENT -> Assessment(m, s, ::go)
                    Screen.REPORT -> Report(m, s, detail)
                    Screen.ROADMAP -> Roadmap(m, s)
                    Screen.CONVERSATION -> Conversation(m, s)
                    Screen.SPEAKING -> Speaking(m, s)
                    Screen.VOCAB -> Vocabulary(m, s)
                    Screen.INTERVIEW -> Interview(m, s)
                    Screen.MISTAKES -> MistakeDrill(m, s, ::go)
                    Screen.INSPECT -> Inspect(m, s, onExit = { go("today") })
                    Screen.MONTHLY_REPORT -> MonthlyReport(m, s, onExit = { go("today") })
                    Screen.DECIDE_LOT -> DecideAtBench(m, s, onExit = { go("today") })
                    Screen.SUPPLIER_TALK -> SupplierTalk(m, s, onExit = { go("today") })
                    Screen.REFERENCE -> ReferenceSheets(s, onExit = { go("today") })
                    Screen.SECTION -> SectionPreview(s, detail, ::go)
                    Screen.SETTINGS -> Settings(m, s, onWelcome, onSignIn = { go("sign-in") })
                    Screen.SIGN_IN -> {
                        // A sign in that works has to look like it worked. The screen has no
                        // signed-in state of its own, so the moment the app becomes signed in we
                        // leave the form for Settings, where the account panel says so plainly.
                        LaunchedEffect(s.signedIn) {
                            if (s.signedIn) go(Screen.SETTINGS.slug)
                        }
                        Login(m, s)
                    }
                }
            }
            }
        }
    }
}

