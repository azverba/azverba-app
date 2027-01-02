package com.qenglish.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID
import kotlin.math.*
import org.json.JSONArray
import org.json.JSONObject

/** Strip per-item boilerplate; the section shows it once. Meaning unchanged. */
fun displayReason(raw: String): String =
    raw.replace("No assessment evidence for this skill yet. ", "")
        .replace("Suggested difficulty only; assessed CEFR is unchanged.", "")
        .trim()

/**
 * One sentence for the whole screen when the app is showing a copy it could not fetch.
 *
 * Being online with a server that did not answer is not the learner being offline: the old text
 * said "offline" for both, and said it again on every band and every lesson card. The wording is
 * chosen from the device's own network state, and the screen prints it once.
 *
 * The sentence is about the lessons, so only a failed lessons read may name their copy, and it names
 * the copy that is on screen: a copy saved on this phone is not the copy built into the app. When the
 * learning paths are what failed, the lessons below may be fresh from the account, so the sentence
 * says only that the progress could not be loaded and nothing about the copy.
 */
private fun progressNotice(s: AppState, online: Boolean, lessons: Repository.ReadSource): String {
    val copy =
        when (lessons) {
            Repository.ReadSource.SAVED_COPY ->
                tr(s, " The lessons below are the copy saved on this phone;", " الدروس اللي تحت دي النسخة المحفوظة على الموبايل؛")
            Repository.ReadSource.BUNDLED_COPY ->
                tr(s, " The lessons below are the copy built into the app;", " الدروس اللي تحت دي النسخة المرفقة مع التطبيق؛")
            else -> ""
        }
    return when {
        copy.isEmpty() && online ->
            tr(s, "Your progress could not be loaded just now. Tap Refresh to try again.", "تقدمك مش اتحمّل دلوقتي. دوس تحديث وتحاول تاني.")
        copy.isEmpty() ->
            tr(s, "You are offline. Your progress loads when you are back online.", "انت مش متصل بالنت. تقدمك هيتحمّل لما ترجع تتصل.")
        online ->
            tr(s, "Your progress could not be loaded just now.$copy tap Refresh to try again.", "تقدمك مش اتحمّل دلوقتي.$copy دوس تحديث وتحاول تاني.")
        else ->
            tr(s, "You are offline.$copy your progress loads when you are back online.", "انت مش متصل بالنت.$copy تقدمك هيتحمّل لما ترجع تتصل.")
    }
}

private fun bandOf(cefr: String): String =
    when (cefr) {
        "A1", "A2" -> "beginner"
        "B1", "B2" -> "intermediate"
        "C1", "C2" -> "advanced"
        else -> ""
    }

/**
 * The retry queue: lessons the account closed as needs-review, in library order.
 *
 * A lesson whose progress could not be read is left out rather than guessed at, and a row with no
 * id cannot be opened, so it cannot be offered as a retry either.
 */
object NeedsReviewQueue {
    fun from(items: JSONArray): List<JSONObject> = from(items.objects())

    fun from(items: List<JSONObject>): List<JSONObject> =
        items.filter {
            it.s("completion_state") == "needs_review" &&
                !it.optBoolean("progress_unavailable") &&
                it.s("id").isNotEmpty()
        }
}

/**
 * The lessons the screen is showing under the chosen study band. The retry panel and the module
 * list both read this one list, so a path filter cannot leave the panel offering lessons from a
 * band the learner filtered out. Before a band is chosen nothing is filtered out.
 */
fun visibleLessons(items: JSONArray, pathPicked: Boolean, path: String): List<JSONObject> =
    if (!pathPicked || path.isEmpty()) items.objects()
    else items.objects().filter { it.s("path") == path }

/**
 * The one level line every lesson row prints. A module-final review has no CEFR level or minutes
 * of its own, so it says so in both places instead of printing an empty level and zero minutes in
 * the retry panel while the module list says MODULE REVIEW.
 */
fun lessonLevelLine(arabic: Boolean, lesson: JSONObject): String =
    if (lesson.optBoolean("module_final")) {
        if (arabic) "مراجعة الوحدة" else "MODULE REVIEW"
    } else {
        "${lesson.s("cefr")} · ${lesson.optInt("minutes")} " + if (arabic) "دقيقة" else "min"
    }

/**
 * The retry offer lives in the needs-review panel only. A module row for such a lesson neither
 * marks the state nor offers to open it, so the same lesson is never offered twice on one screen.
 */
fun moduleRowOffersOpen(lesson: JSONObject): Boolean =
    lesson.s("completion_state") != "needs_review"

/**
 * What a module row says about a lesson's state. A needs-review row points at the panel above,
 * where the retry offer lives, instead of sitting dead among rows that all carry a button.
 */
fun moduleRowStateLabel(arabic: Boolean, lesson: JSONObject): String? =
    when {
        lesson.optBoolean("progress_unavailable") -> null
        lesson.s("completion_state") == "needs_review" ->
            if (arabic) "محتاج مراجعة — عيدها من فوق" else "Needs review — retry it above"
        lesson.optBoolean("completed") -> if (arabic) "مكتمل ومحفوظ" else "Completed and saved"
        lesson.optBoolean("module_final") -> if (arabic) "مراجعة مش شهادة" else "Review, not certification"
        else -> if (arabic) "لسه ما اكتملش" else "Not completed yet"
    }

/** One lesson row inside a module. The retry offer itself lives in the panel, not here. */
@Composable
fun ModuleLessonRow(s: AppState, l: JSONObject, go: (String, String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(lessonLevelLine(s.arabic, l), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        val title = if (s.arabic) l.s("title_ar").ifEmpty { l.s("title") } else l.s("title")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                if (s.arabic && l.s("title_ar").isNotEmpty())
                    Text(title, style = MaterialTheme.typography.titleMedium)
                else Ltr { Text(title, style = MaterialTheme.typography.titleMedium) }
            }
            moduleRowStateLabel(s.arabic, l)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (moduleRowOffersOpen(l))
            OutlinedButton(
                onClick = { go("lesson", l.s("id")) },
                enabled = !s.busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            ) { Text(tr(s, "Open lesson", "افتح الدرس")) }
    }
}

/** The needs-review panel: the single place a retry is offered. */
@Composable
fun NeedsReviewPanel(s: AppState, queue: List<JSONObject>, go: (String, String) -> Unit) {
    if (queue.isEmpty()) return
    Panel {
        Text(
            tr(s, "Needs review — retry these", "محتاج مراجعة — عيد دول"),
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
        )
        Text(
            tr(
                s,
                "These lessons closed as needs-review, not mastery. Open one and try it again.",
                "الدروس دي اتقفلت «محتاج مراجعة»، مش إتقان. افتح واحد وحاول فيه تاني.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        queue.forEach { l ->
            val title = if (s.arabic) l.s("title_ar").ifEmpty { l.s("title") } else l.s("title")
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    if (s.arabic && l.s("title_ar").isNotEmpty())
                        Text(title, style = MaterialTheme.typography.titleMedium)
                    else Ltr { Text(title, style = MaterialTheme.typography.titleMedium) }
                    Text(
                        lessonLevelLine(s.arabic, l),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                OutlinedButton(
                    onClick = { go("lesson", l.s("id")) },
                    enabled = !s.busy,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) { Text(tr(s, "Retry", "عيد المحاولة")) }
            }
        }
    }
}

@Composable
fun Today(m:AppModel,s:AppState,go:(String,String)->Unit){WorkHome(m,s,go)}

@Composable
fun Lessons(m: AppModel, s: AppState, go: (String, String) -> Unit, showVocabulary: Boolean = false) {
    var items by remember { mutableStateOf(JSONArray()) }
    var path by rememberSaveable { mutableStateOf("") }
    var pathPicked by rememberSaveable { mutableStateOf(false) }
    var paths by remember { mutableStateOf<JSONObject?>(null) }
    var rec by remember { mutableStateOf<JSONObject?>(null) }
    var lessonsCopy by remember { mutableStateOf(Repository.ReadSource.SERVER) }
    var pathsFailed by remember { mutableStateOf(false) }
    var online by remember { mutableStateOf(true) }
    var seeded by remember { mutableStateOf(false) }
    fun load() {
        m.read {
            online = m.repo.networkAvailable()
            val (lessonBody, lessonSource) = m.repo.cacheRead("lessons")
            items = JSONArray(lessonBody)
            val (pathsBody, pathsSource) = m.repo.cacheRead("learning-paths")
            paths = JSONObject(pathsBody)
            // Only a read that was actually attempted and failed while signed in is a failure worth
            // telling the learner about. Before the session is restored the screen draws the copy
            // inside the app and nothing was asked, so there is nothing to report: that frame used
            // to set a flag and print "your progress could not be loaded" over a library that had
            // not failed, whenever the account's answer was slower than the screen.
            //
            // The two failures stay apart. The notice names a copy only when the lessons are the
            // fallback, so it keeps the lessons' own source; a failed learning-path read can leave
            // lessons that came fresh from the account, and then the sentence must not describe
            // them as a copy at all.
            lessonsCopy = lessonSource
            pathsFailed = pathsSource.failed
            // Recommendations are an account feature; the lessons themselves are not. Wake them
            // when Learn is the first screen opened, so the next step is here on a cold start into
            // Learn instead of only after Today has already fetched them.
            runCatching {
                val recResult =
                    m.repo.cacheGetWaking(
                        "recommendations",
                        { m.note(it) },
                        { fresh -> rec = runCatching { JSONObject(fresh) }.getOrNull() },
                    )
                if (rec == null) rec = JSONObject(recResult.first)
                // cacheGetWaking's second value says "this is the saved copy and a refresh is
                // running", not "this failed": with a saved recommendation it is true on the
                // healthy path, every time the screen is opened or refreshed. Folding it into
                // `offline` recorded a progress failure for a refresh that was working, and the
                // learner got "your progress could not be loaded" over a library that had loaded.
                // A recommendation that really cannot be fetched still shows up the honest way:
                // the lessons and learning-path reads report their own failures below, and the
                // device's network state decides the offline wording.
            }
            if (!seeded) {
                seeded = true
                val band = bandOf(rec?.a("lessons")?.objects()?.firstOrNull()?.s("cefr") ?: "")
                if (band.isNotEmpty()) {
                    path = band
                    pathPicked = true
                }
            }
        }
    }
    // Load again when the learner signs in. The screen can be composed before the session is
    // restored, and on a first run it then shows the copy built into the app; without this it
    // kept that copy until someone pressed Refresh, even though the account was right there.
    LaunchedEffect(s.signedIn) { load() }
    Title(
        tr(s, "Your learning library", "مكتبة التعلّم"),
        tr(
            s,
            "Original quality-work lessons with saved checks.",
            "دروس أصلية عن الجودة وأسئلة محفوظة في حسابك.",
        ),
    )
    val hasAssessment = rec?.optBoolean("has_assessment") ?: false
    val recLessons = rec?.a("lessons")?.objects() ?: emptyList()
    if (rec != null && !hasAssessment)
        Panel {
            Text(tr(s, "Start with your diagnostic", "ابدأ بالتقييم"), fontWeight = FontWeight.Bold)
            Text(
                tr(
                    s,
                    "One assessment, then the app picks your next step instead of leaving you between courses.",
                    "تقييم واحد، وبعده التطبيق يحدد لك خطوتك الجاية بدل ما يسيبك تختار من مليون حاجة.",
                )
            )
            Action(tr(s, "Start or resume assessment", "ابدأ أو كمّل التقييم"), !s.busy) {
                go("assessment", "")
            }
        }
    if (rec != null && hasAssessment && recLessons.isNotEmpty()) {
        val top = recLessons.first()
        Panel(accent = true) {
            Text(tr(s, "Your next step", "خطوتك الجاية"), fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Ltr { Text(top.s("title"), style = MaterialTheme.typography.titleMedium) }
            Text(
                "${top.s("cefr")} · ${top.optInt("minutes")} " + tr(s, "min", "دقيقة"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            val reason = displayReason(top.s("reason"))
            if (reason.isNotEmpty()) Text(reason, style = MaterialTheme.typography.bodySmall)
            Action(tr(s, "Start here", "ابدأ هنا"), !s.busy) { go("lesson", top.s("id")) }
        }
        if (recLessons.size > 1) {
            Text(tr(s, "After it", "وبعدها"), style = MaterialTheme.typography.titleMedium)
            recLessons.drop(1).forEach { l ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Ltr { Text(l.s("title"), modifier = Modifier.weight(1f)) }
                    TextButton(onClick = { go("lesson", l.s("id")) }, enabled = !s.busy) {
                        Text(tr(s, "Open", "افتح"))
                    }
                }
            }
        }
        Text(
            tr(
                s,
                "Suggested from your saved assessment and checks. Suggested difficulty only; assessed CEFR is unchanged.",
                "مقترح من تقييمك وإجاباتك المحفوظة. الصعوبة مقترحة فقط؛ مستواك المقيّم لا يتغير.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (rec != null && hasAssessment && recLessons.isEmpty())
        Text(
            tr(s, "No incomplete lessons right now.", "مفيش دروس لسه مفتوحة دلوقتي."),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    val visible = visibleLessons(items, pathPicked, path)
    NeedsReviewPanel(s, NeedsReviewQueue.from(visible), go)
    if (showVocabulary) OutlinedButton(onClick = { go("vocab", "") }, enabled = !s.busy, modifier = Modifier.fillMaxWidth().heightIn(min=48.dp)) {
        Text(tr(s, "Vocabulary & spaced review", "المفردات والمراجعة المتباعدة"))
    }
    // One sentence for the whole screen, and only when a fetch really failed: offline, or online
    // with a server that did not answer. The copy inside the app on its own is not a failure - a
    // signed-out learner browsing the library sees it, and so does the first frame of a signed-in
    // one before the account answers.
    if (lessonsCopy.failed || pathsFailed) Empty(progressNotice(s, online, lessonsCopy))
    TextButton(onClick = { load() }, enabled = !s.busy) { Text("Refresh") }
    Text(tr(s, "Browse the library", "تصفّح المكتبة"), style = MaterialTheme.typography.titleMedium)
    // pathPicked travels with the path: until the learner chooses, no chip is selected, including
    // the "All lessons" chip whose id is the empty string.
    PathSelector(path, s, pathPicked) { path = it; pathPicked = true }
    if (!pathPicked)
        Empty(
            tr(
                s,
                "Choose a study band to browse its modules, or use your next step above.",
                "اختر نطاق دراسة لتصفح وحداته، أو استخدم خطوتك الجاية اللي فوق.",
            )
        )
    if (pathPicked) {
    val bandPaths = paths?.a("paths")?.objects()?.filter { path.isEmpty() || it.s("id")==path } ?: emptyList()
    bandPaths.forEach { p ->
        Ltr { Text(if (p.optBoolean("progress_unavailable")) p.s("title") else "${p.s("title")}: ${p.optInt("completed_modules")}/${p.a("modules").length()} modules completed") }
    }
    visible.map { it.s("module_title") }.distinct().forEachIndexed { index, module ->
        val lessons = visible.filter { it.s("module_title")==module }
        val done = lessons.count { it.optBoolean("completed") }
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
        Ltr { Text("${index+1}. $module",style=MaterialTheme.typography.titleLarge) }
        val description=lessons.firstOrNull { !it.optBoolean("module_final") }
        description?.let { Text(if(s.arabic)it.s("objective_ar").ifEmpty{it.s("objective")}else it.s("objective"),color=MaterialTheme.colorScheme.onSurfaceVariant) }
        val unknown = lessons.any { it.optBoolean("progress_unavailable") }
        Text(tr(s,"${lessons.size} activities","${lessons.size} نشاط")+if (unknown) "" else " · "+when {done==lessons.size->tr(s,"Completed","مكتمل");done>0->tr(s,"In progress","قيد التعلّم");else->tr(s,"Not started","لسه ما بدأش")},style=MaterialTheme.typography.labelLarge)
        if(lessons.none { it.optBoolean("progress_unavailable") }) {
            Text(tr(s,"$done / ${lessons.size} complete","$done / ${lessons.size} مكتمل"),style=MaterialTheme.typography.bodySmall)
            LinearProgressIndicator(progress={done.toFloat()/lessons.size.coerceAtLeast(1)},modifier=Modifier.fillMaxWidth())
        }
        lessons.forEach { l -> ModuleLessonRow(s, l, go) }
    }
    }
}

@Composable
fun Lesson(m: AppModel, s: AppState, id: String) {
    var lesson by remember(id) { mutableStateOf<JSONObject?>(null) }
    var failed by remember(id) { mutableStateOf(false) }
    var offline by remember { mutableStateOf(false) }
    var online by remember { mutableStateOf(true) }
    var transcript by rememberSaveable { mutableStateOf(false) }
    val answers = remember(id) { mutableStateMapOf<String, JSONObject>() }
    // The count he came for. Loaded once the lesson is finished, so the finish screen lands on a
    // number instead of only "saved"; Today draws the same line from the same figure.
    var analytics by remember { mutableStateOf<JSONObject?>(null) }
    // What was finished on this phone. Signed out this is the count; signed in it carries only what
    // the queue has not sent yet, so the figure cannot count the same lesson twice.
    var localProgress by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(id) {
        // The copy that ships inside the app is drawn first, so the lesson is on screen at once. The
        // server copy then replaces it and brings his progress with it. Waiting for the network first
        // is what left the screen empty while it fetched, which on a phone in dark mode is a black
        // screen with nothing on it.
        m.read {
            lesson = runCatching { m.repo.bundled("lessons/$id")?.let { JSONObject(it) } }.getOrNull()
        }
        m.read {
            try {
                online = m.repo.networkAvailable()
                val r = m.repo.cacheGet("lessons/$id")
                lesson = runCatching { JSONObject(r.first) }.getOrNull() ?: lesson
                offline = r.second
                if (lesson == null) failed = true
            } catch (e: Exception) {
                if (lesson == null) failed = true
            }
        }
    }
    val l = lesson
    if (l == null) {
        // Never nothing: while it loads there is a spinner, and if it cannot open it says so.
        if (failed)
            Empty(
                tr(
                    s,
                    "This lesson could not be opened. Check the connection and try again.",
                    "الدرس ده ما اتفتحش. راجع الاتصال وحاول تاني.",
                )
            )
        else LoadingPanel(s)
        return
    }
    LaunchedEffect(id) {
        m.read { localProgress = runCatching { m.repo.localProgress() }.getOrNull() }
    }
    LaunchedEffect(id, l.optBoolean("completed")) {
        if (!l.optBoolean("completed") || analytics != null) return@LaunchedEffect
        m.read {
            analytics = try {
                JSONObject(m.repo.cacheGetWaking("analytics", { m.note(it) }, { fresh -> analytics = JSONObject(fresh) }).first)
            } catch (e: Exception) { null }
        }
    }
    val b = l.o("body")
    Title(
        if (s.arabic) b.s("title_ar") else l.s("title"),
        "${l.s("cefr")} · ${l.optInt("minutes")} min",
    )
    // What the learner needs to know, and nothing about how the app is built. That the text is
    // the copy inside the app is worth one plain sentence; the fallback chain is not his problem.
    if (offline)
        Empty(
            tr(
                s,
                "This lesson is the copy stored in the app. Your answers are saved on this phone and sent when the connection allows.",
                "الدرس ده النسخة المحفوظة جوه التطبيق. إجاباتك بتتحفظ على الموبايل وبتتبعت لما الاتصال يسمح.",
            )
        )
    if(!l.optBoolean("progress_unavailable")&&l.a("exercises").length()>0){
        val total=l.a("exercises").length()
        val saved=l.a("passed_exercise_ids").strings().toSet()
        val passed=l.a("exercises").objects().count{it.s("id") in saved||answers[it.s("id")]?.optBoolean("correct")==true}
        Text(tr(s,"$passed / $total checks passed","$passed / $total أسئلة مجتازة"),style=MaterialTheme.typography.labelLarge)
        LinearProgressIndicator(progress={passed.toFloat()/total},modifier=Modifier.fillMaxWidth())
    }
    if (l.optBoolean("progress_unavailable"))
        Text(
            if (online) tr(s,"Your progress could not be loaded just now.","تقدمك مش اتحمّل دلوقتي.")
            else tr(s,"Your progress is unavailable offline.","تقدمك غير متاح بدون نت."),
            color = MaterialTheme.colorScheme.primary,
        )
    Text(if (s.arabic) b.s("objective_ar") else b.s("objective"))
    if (b.has("listening")) {
        val script = b.o("listening").a("script").objects()
        Panel {
            Text(
                tr(s, "Listen first, then answer", "اسمع الأول وبعدين جاوب"),
                fontWeight = FontWeight.Bold,
            )
            SpeakButton(script.joinToString("\n") { it.s("text") }, s, m.repo)
            TextButton(onClick = { transcript = !transcript }) {
                Text(
                    tr(
                        s,
                        if (transcript) "Hide transcript" else "Show transcript",
                        if (transcript) "إخفاء النص" else "إظهار النص",
                    )
                )
            }
            if (transcript)
                Ltr { Column { script.forEach { Text("${it.s("speaker")}: ${it.s("text")}") } } }
            Ltr { Text(b.o("listening").s("tip"), fontSize = 12.sp) }
        }
    }
    Text(tr(s,"Understand and practise","افهم وجرّب"),style=MaterialTheme.typography.titleLarge)
    b.a("blocks").objects().forEach { block ->
        Panel {
            LessonTextBlock(block,s)
            SpeakButton(
                block.s("en") + ". " + block.a("examples").strings().joinToString(". "),
                s,
                m.repo,
            )
        }
    }
    l.a("resources").objects().forEach { r ->
        Panel {
            Ltr { Text(r.s("title"), fontWeight = FontWeight.Bold) }
            Ltr { Text(r.s("provider")) }
            External(r.s("url"), tr(s, "Watch at source", "شاهد عند المصدر"))
            Text(
                tr(
                    s,
                    "External free-access resource. Content stays with its publisher.",
                    "مصدر خارجي مجاني وقت التحقق. المحتوى عند صاحبه.",
                ),
                fontSize = 12.sp,
            )
        }
    }
    if(l.a("exercises").length()>0)Text(tr(s,"Check your understanding","اختبر اللي فهمته"),style=MaterialTheme.typography.titleLarge)
    l.a("exercises").objects().forEach { e ->
        Panel {
            val p = e.o("prompt")
            if (e.s("id") in l.a("passed_exercise_ids").strings())
                Text(tr(s, "Previously passed and saved", "تم اجتياز السؤال وحفظه"))
            Ltr { Text(p.s("question"), fontWeight = FontWeight.Bold) }
            p.a("options").strings().forEachIndexed { i, text ->
                OutlinedButton(
                    onClick = {
                        m.launch {
                            answers[e.s("id")] =
                                JSONObject(
                                    m.repo.lessonAnswer(
                                        "lessons/$id/exercises/${e.s("id")}/answer",
                                        i,
                                    )
                                )
                        }
                    },
                    enabled = !s.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Ltr { Text(text) }
                }
            }
            answers[e.s("id")]?.let { a ->
                if (a.optBoolean("queued"))
                    Ltr { Text(tr(s, "Saved on this phone. It will be checked once you are back online.", "اتحفظت على الموبايل. هتتصحح لما ترجع تتصل.")) }
                else {
                    Ltr { Text(
                        if (a.optBoolean("correct")) "✓ Correct" else "Try again",
                        color = MaterialTheme.colorScheme.primary,
                    ) }
                    Ltr { Text(a.s("explanation_en")) }
                    if (s.arabic) Text(a.s("explanation_ar"))
                }
            }
        }
    }
    val task = b.s("transfer")
    var transferText by remember(id) { mutableStateOf(l.s("transfer_text")) }
    var needsReview by remember(id) { mutableStateOf(l.s("transfer_state") == "needs_review") }
    var feedback by remember(id) { mutableStateOf<JSONObject?>(null) }
    var failure by remember(id) { mutableStateOf("") }
    var sending by remember(id) { mutableStateOf(false) }
    var edited by remember(id) { mutableStateOf(false) }
    var modelShown by remember(id) { mutableStateOf(false) }
    var understood by remember(id) { mutableStateOf(false) }
    // The sentence as it was when it was graded, kept here rather than read back out of the
    // feedback: a rewrite is only a rewrite against this, and if the feedback does not echo
    // the graded text, comparing against an empty string would call the untouched sentence
    // a rewrite and open the needs-review close on merely seeing the model answer.
    var gradedText by remember(id) { mutableStateOf("") }
    // Draft, his answer and the lesson context are restored before any new judgement: the local
    // draft wins, then the answer the server stored, and the last correction comes back with the
    // lesson. The server copy arrives after the packaged one, so this keys on what it brings and
    // never overwrites typing he has already started.
    val serverText = l.s("transfer_text")
    val serverState = l.s("transfer_state")
    val serverFeedback = l.optJSONObject("transfer_feedback")?.toString() ?: ""
    LaunchedEffect(id, serverText, serverState, serverFeedback) {
        // `edited` is checked again after the draft read, not only before it: the read suspends,
        // and typing that starts while it is in flight is his newest words. Checking only before
        // the read let the restore land afterwards and wipe what he had just written, leaving the
        // box empty and the check button dead.
        val saved = if (!edited) m.repo.draft("lesson-transfer:$id") else ""
        if (!edited) transferText = if (saved.isNotEmpty()) saved else serverText
        if (serverState.isNotEmpty()) needsReview = serverState == "needs_review"
        if (feedback == null && serverFeedback.isNotEmpty()) {
            feedback = runCatching { JSONObject(serverFeedback) }.getOrNull()
            if (gradedText.isEmpty())
                gradedText = feedback?.s("text")?.ifEmpty { serverText } ?: serverText
        }
    }
    fun submitTransfer() {
        val text = transferText.trim()
        if (text.isEmpty() || sending) return
        gradedText = text
        sending = true
        failure = ""
        // m.read, not m.launch: this answers a button, and it must not be dropped because something
        // else on the screen happens to be busy.
        m.read {
            try {
                feedback = JSONObject(m.repo.post("lessons/$id/transfer", JSONObject().put("text", text)))
                needsReview = false
                modelShown = false
                understood = false
            } catch (e: ApiFailure) {
                // A provider/network failure is neither right nor wrong and never traps him: with
                // no grade yet it defers as needs-review. After a wrong grade it changes nothing,
                // so an outage cannot be used to slip past a correction.
                if (feedback == null) needsReview = true
                failure = runCatching { JSONObject(e.body).optString("code") }.getOrDefault("").ifEmpty { "request" }
            } catch (e: Exception) {
                if (feedback == null) needsReview = true
                failure = if (offline) "network" else "request"
            } finally {
                sending = false
            }
        }
    }
    if (task.isNotEmpty())
        Panel {
            Ltr { Text("Make it yours", fontWeight = FontWeight.Bold) }
            Ltr { Text(task) }
            OutlinedTextField(
                transferText,
                { transferText = it; edited = true; m.read { m.repo.draft("lesson-transfer:$id", it) } },
                enabled = !sending,
                minLines = 3,
                label = { Text(tr(s, "Write it here", "اكتبها هنا")) },
                modifier = Modifier.fillMaxWidth().qeTag("transfer-field"),
            )
            Button(
                onClick = { submitTransfer() },
                enabled = transferText.isNotBlank() && !sending,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).qeTag("transfer-submit"),
            ) {
                Text(
                    if (sending) tr(s, "Reading your sentence…", "بقرا جملتك…")
                    else if (feedback != null) tr(s, "Check it again", "راجعها تاني")
                    else tr(s, "Check my sentence", "راجع جملتي"),
                )
            }
            feedback?.let { fb ->
                val verdict = fb.optString("verdict")
                Text(
                    when (verdict) {
                        "meets" -> tr(s, "✓ You did the task.", "✓ عملت المطلوب.")
                        "partly" -> tr(s, "Partly there. One fix below.", "قربت. في تصحيح تحت.")
                        else -> tr(s, "Not yet. One fix below.", "لسه. في تصحيح تحت.")
                    },
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.qeTag("transfer-verdict"),
                )
                val right = fb.optJSONArray("right")?.strings() ?: emptyList()
                if (right.isNotEmpty()) {
                    Text(tr(s, "What you did well", "اللي عملته صح"), style = MaterialTheme.typography.bodySmall)
                    right.forEach { Ltr { Text("• $it") } }
                }
                val wrong = fb.optJSONArray("wrong")?.objects() ?: emptyList()
                if (wrong.isNotEmpty()) {
                    Text(tr(s, "What to fix", "اللي محتاج تصليح"), style = MaterialTheme.typography.bodySmall)
                    wrong.forEach { w ->
                        Ltr { Text("• " + w.s("what")) }
                        Ltr { Text(w.s("why"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                fb.optJSONObject("correction")?.let { corr ->
                    if (corr.s("corrected").isNotEmpty()) {
                        Text(tr(s, "The one change to make now", "التصحيح المهم دلوقتي"), style = MaterialTheme.typography.bodySmall)
                        if (corr.s("original").isNotEmpty())
                            Ltr { Text(corr.s("original"), textDecoration = TextDecoration.LineThrough, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.qeTag("transfer-original")) }
                        Ltr { Text(corr.s("corrected"), fontWeight = FontWeight.SemiBold, modifier = Modifier.qeTag("transfer-corrected")) }
                        if (corr.s("why").isNotEmpty()) Ltr { Text(corr.s("why"), style = MaterialTheme.typography.bodySmall) }
                        TextButton(
                            onClick = {
                                // He edits the sentence he wrote and checks it again; the fix is a
                                // starting point, not a replacement for his own wording.
                                transferText = if (corr.s("original").isNotEmpty()) transferText.replace(corr.s("original"), corr.s("corrected")) else transferText
                                edited = true
                                m.read { m.repo.draft("lesson-transfer:$id", transferText) }
                            },
                            modifier = Modifier.qeTag("transfer-apply"),
                        ) { Text(tr(s, "Use this fix and edit my sentence", "طبّق التصحيح وعدّل جملتي")) }
                    }
                }
            }
            // A wrong or partial answer does not finish the lesson: the correction above is the
            // next step and he checks again. The model answer is not shown as a shortcut at the
            // first failure; if he chooses it, he must rewrite it in his own words or explicitly
            // confirm he understands the difference before the lesson can close as needs-review.
            val verdictNow = feedback?.optString("verdict") ?: ""
            if (feedback != null && verdictNow != "meets" && !needsReview) {
                Text(
                    tr(s, "Fix it above and check again — the lesson is not finished yet.", "صلّحها فوق وراجعها تاني — الدرس لسه ما خلصش."),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.qeTag("transfer-retry-hint"),
                )
                if (!modelShown) {
                    TextButton(onClick = { modelShown = true }, modifier = Modifier.qeTag("transfer-model-show")) {
                        Text(tr(s, "Show me a model answer", "ورّيني إجابة نموذجية"))
                    }
                } else {
                    val model = feedback?.s("model_answer")?.ifEmpty { b.s("transfer_model") } ?: b.s("transfer_model")
                    Text(tr(s, "Compare with a model answer", "قارن بإجابة نموذجية"), fontWeight = FontWeight.SemiBold)
                    if (model.isNotEmpty()) Ltr { Text(model, modifier = Modifier.qeTag("transfer-model")) }
                    else b.a("blocks").objects().flatMap { it.a("examples").strings() }.take(2)
                        .forEach { Ltr { Text("• $it", modifier = Modifier.qeTag("transfer-model")) } }
                    Text(
                        tr(s, "Rewrite it in your own words in the box above, or confirm you understand the difference. Either way the lesson closes as needs-review, not mastery.", "عيد كتابتها بكلماتك في الخانة فوق، أو أكّد إنك فهمت الفرق. في الحالتين الدرس هيتقفل «محتاج مراجعة»، مش إتقان."),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(understood, { understood = it }, modifier = Modifier.qeTag("transfer-understood"))
                        Text(tr(s, "I understand the difference", "فهمت الفرق"))
                    }
                    val rewritten = transferText.trim()
                    val hasRewrite = gradedText.isNotEmpty() && rewritten.isNotEmpty() &&
                        rewritten != gradedText.trim() && rewritten != model.trim()
                    Button(
                        onClick = {
                            sending = true
                            m.read {
                                try {
                                    m.repo.post(
                                        "lessons/$id/transfer/model-confirm",
                                        JSONObject().put("understood", understood)
                                            .put("rewritten", if (hasRewrite) rewritten else ""),
                                    )
                                    needsReview = true
                                    failure = ""
                                } catch (e: Exception) {
                                    failure = "request"
                                } finally {
                                    sending = false
                                }
                            }
                        },
                        enabled = !sending && (understood || hasRewrite),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).qeTag("transfer-model-confirm"),
                    ) { Text(tr(s, "Close as needs-review", "اقفل كمحتاج مراجعة")) }
                }
            }
            if (needsReview) {
                Text(
                    tr(s, "Needs review — not mastery and not a full completion. Your draft is saved; it will be read later.", "محتاج مراجعة — دي مش إتقان ولا إكمال كامل. مسودتك محفوظة، وهتتراجع بعدين."),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.qeTag("transfer-needs-review"),
                )
            }
            if (failure.isNotEmpty()) {
                val reason = when (failure) {
                    "network" -> tr(s, "You are offline, so the check could not run. Your sentence is saved on this phone.", "انت مش متصل، فالمـراجعة ما اشتغلتش. جملتك محفوظة على الموبايل.")
                    "budget_day", "budget_month" -> tr(s, "Today's free AI allowance is used up. Your sentence is safe and saved as needs-review; try again tomorrow.", "حد الذكاء الاصطناعي المجاني النهاردة خلص. جملتك محفوظة كمحتاج مراجعة؛ جرّب بكرة.")
                    "provider" -> tr(s, "The AI service refused this one. Your sentence is safe; try again in a minute.", "خدمة الذكاء الاصطناعي رفضت الطلب. جملتك محفوظة؛ جرّب بعد دقيقة.")
                    "unreadable" -> tr(s, "The AI's answer could not be read. Your sentence is safe; try again in a minute.", "رد الذكاء الاصطناعي ما اتقريش. جملتك محفوظة؛ جرّب بعد دقيقة.")
                    // The provider failed without a more specific reason: a 5xx, a dead key, a timeout.
                    // This used to fall through to "The check did not finish", which said nothing about
                    // his sentence and read like his fault. The wording is chosen to be true in both
                    // cases: a first attempt is also stored as needs-review, but an answer that was
                    // already graded keeps its grade, so this promises only what is always true - the
                    // sentence is still in the box and the check can be tried again.
                    "ai_failed" -> tr(s, "The AI could not finish this check. Your sentence is still in the box; try again in a minute.", "الذكاء الاصطناعي ما خلّصش المراجعة. جملتك لسه في الخانة؛ جرّب بعد دقيقة.")
                    else -> tr(s, "The check did not finish. Your sentence is safe; try again.", "المراجعة ما كملتش. جملتك محفوظة؛ جرّب تاني.")
                }
                Text(reason, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.qeTag("transfer-failure"))
                Button(
                    onClick = { submitTransfer() },
                    enabled = !sending && transferText.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp).qeTag("transfer-retry"),
                ) { Text(tr(s, "Try the check again", "جرّب المراجعة تاني")) }
                // No model answer here: a failed check defers as needs-review, it does not hand
                // him the answer to copy, and it is counted neither wrong nor right.
            }
        }
    // The writing check is an account call: it asks the server's AI to read the sentence. Signed
    // out there is no account to ask, so the sentence he wrote is kept on this phone and the lesson
    // can still be finished - a finish button that cannot be reached is the dead end this slice
    // exists to remove. Signed in, the check is exactly what it was.
    // The state the network path actually uses, and only that one: cacheGet asks the server when the
    // repository is signed in, so the finish button decides from the same flag. If the screen's copy
    // of the flag ever disagrees, the cautious side wins - it says "saved on this phone" while the
    // save went to the account, which understates. Claiming the account when there is none would be
    // the one lie this screen exists to avoid.
    val signedInNow = m.repo.signedIn
    val canFinishWithoutTheCheck = !signedInNow && transferText.isNotBlank()
    val transferDone =
        task.isEmpty() || feedback?.optString("verdict") == "meets" || needsReview ||
            l.optBoolean("completed") || canFinishWithoutTheCheck
    val closedNeedsReview = needsReview || l.s("completion_state") == "needs_review"
    val savedOnThisPhone = l.optBoolean("completed") && l.optLong("completed_local_at", 0L) > 0L
    if (task.isNotEmpty() && !transferDone)
        Text(
            tr(s, "Write the task above and have it read to finish the lesson.", "اكتب المطلوب فوق وخليه يتـراجع عشان تخلص الدرس."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    if (!signedInNow && task.isNotEmpty() && !l.optBoolean("completed"))
        Text(
            tr(
                s,
                "The writing check needs an account. Your sentence is kept on this phone, and the check runs when you sign in.",
                "مراجعة الكتابة محتاجة حساب. جملتك محفوظة على الموبايل، والمراجعة بتشتغل لما تدخل.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.qeTag("transfer-account-note"),
        )
    Action(
        if (l.optBoolean("completed") && closedNeedsReview) tr(s, "Needs review — not mastery", "محتاج مراجعة — مش إتقان")
        else if (savedOnThisPhone) tr(s, "✓ Saved on this phone — syncs when you sign in", "✓ اتحفظ على الموبايل — هيتزامن لما تدخل")
        else if (l.optBoolean("completed")) tr(s, "✓ Completion saved", "✓ تم حفظ إكمال الدرس")
        else if (needsReview) tr(s, "Finish as needs-review", "اقفل كمحتاج مراجعة")
        else if (!signedInNow) tr(s, "Finish — saved on this phone", "اقفل — هيتحفظ على الموبايل")
        else if (offline) tr(s, "Finish — saved on this phone", "اقفل — هيتحفظ على الموبايل")
        else tr(s, "Complete lesson", "حفظ إكمال الدرس"),
        !s.busy && !l.optBoolean("completed") && transferDone,
    ) {
        m.launch {
            // Saved to the account when the account is there and the server answers; otherwise
            // saved on the phone and queued. The screen says which one happened - a button that
            // looks like it worked and did nothing is the failure this replaces.
            var onTheServer = false
            if (signedInNow && !offline) {
                onTheServer = runCatching {
                    m.repo.sync()
                    m.repo.post("lessons/$id/complete")
                }.isSuccess
            }
            if (onTheServer) {
                lesson = runCatching { JSONObject(m.repo.cacheGet("lessons/$id").first) }.getOrNull() ?: lesson
                m.note("Completion saved to your shared account. Assessed CEFR is unchanged.")
            } else {
                lesson =
                    runCatching {
                        m.repo.completeLessonLocally(
                            id,
                            if (closedNeedsReview) "needs_review" else "complete",
                        )
                    }.getOrNull() ?: lesson
                m.note(tr(s, "Saved on this phone. It syncs to your account when you sign in.", "اتحفظ على الموبايل. هيتزامن مع حسابك لما تدخل."))
            }
            // The count is the point of finishing, so it is read right here rather than left to the
            // next visit to Today: the day the completion just moved is the one he should see.
            analytics = try {
                JSONObject(m.repo.cacheGetWaking("analytics", { m.note(it) }, { fresh -> analytics = JSONObject(fresh) }).first)
            } catch (e: Exception) { analytics }
            localProgress = runCatching { m.repo.localProgress() }.getOrNull()
        }
    }
    if (l.optBoolean("completed")) TodayCountLine(s, analytics, "lesson-count", localProgress)
}

@Composable
fun Assessment(m: AppModel, s: AppState, go: (String, String) -> Unit) {
    var aid by rememberSaveable { mutableStateOf("") }
    var question by remember { mutableStateOf<JSONObject?>(null) }
    var answered by remember { mutableIntStateOf(0) }
    var choice by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var started by remember { mutableLongStateOf(0L) }
    suspend fun next() {
        val r = JSONObject(m.repo.get("assessments/$aid/next"))
        if (r.optBoolean("done")) {
            m.repo.post("assessments/$aid/complete")
            go("report", aid)
        } else {
            question = r.o("item")
            answered = r.optInt("answered")
            choice = ""
            text = m.repo.draft("assessment:${question!!.s("id")}")
            started = System.currentTimeMillis()
        }
    }
    Title(
        tr(s, "Find your starting point", "اعرف نقطة بدايتك"),
        tr(
            s,
            "Internal AI-assisted estimate, not an official CEFR certificate.",
            "تقدير داخلي بمساعدة الذكاء الاصطناعي، مش شهادة CEFR رسمية.",
        ),
    )
    if (question == null)
        Panel {
            Text(
                tr(s, "Adaptive, not a fixed-length test", "تقييم متكيف، مش عدد أسئلة ثابت"),
                fontWeight = FontWeight.Bold,
            )
            Text(
                tr(
                    s,
                    "Questions adjust to your answers. Progress is saved after each submitted answer. Pause any time, then use this button to resume.",
                    "الأسئلة بتتغير حسب إجاباتك. كل إجابة بتتبعت بتتحفظ. تقدر توقف وتكمّل من نفس الزر.",
                )
            )
            Action(tr(s, "Start / resume diagnostic", "ابدأ / كمّل التقييم"), !s.busy) {
                m.launch {
                    aid =
                        JSONObject(
                                m.repo.post(
                                    "assessments",
                                    obj(
                                        "kind" to "diagnostic",
                                        "client_id" to UUID.randomUUID().toString(),
                                    ),
                                )
                            )
                            .s("id")
                    next()
                }
            }
        }
    question?.let { q ->
        val p = q.o("prompt")
        Panel {
            Text(
                "${answered+1} · ${q.s("skill").human()}",
                color = MaterialTheme.colorScheme.primary,
            )
            if (p.has("passage")) Ltr { Text(p.s("passage")) }
            Ltr { Text(
                p.s("stem").ifEmpty { p.s("task") },
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            ) }
            if (p.has("facts")) Text("Facts: ${p.s("facts")}")
            if (p.has("options")) {
                p.a("options").objects().forEach { o ->
                    OutlinedButton(
                        onClick = { choice = o.s("id") },
                        enabled = !s.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Ltr { Text((if (choice == o.s("id")) "● " else "○ ") + o.s("text")) }
                    }
                }
            } else
                Ltr {
                    OutlinedTextField(
                        text,
                        { text = it },
                        label = { Text("Your answer") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            Action(
                tr(s, "Save answer & continue", "احفظ الإجابة وكمّل"),
                !s.busy && (choice.isNotEmpty() || text.trim().isNotEmpty()),
            ) {
                m.launch {
                    m.repo.draft("assessment:${q.s("id")}", text)
                    m.repo.post(
                        "assessments/$aid/answers",
                        obj(
                            "item_id" to q.s("id"),
                            "response" to
                                if (p.has("options")) obj("choice" to choice)
                                else obj("text" to text),
                            "time_spent_ms" to
                                (System.currentTimeMillis() - started).coerceAtMost(
                                    Int.MAX_VALUE.toLong()
                                ),
                            "client_id" to UUID.randomUUID().toString(),
                        ),
                    )
                    m.repo.draft("assessment:${q.s("id")}", "")
                    next()
                }
            }
            TextButton(
                onClick = {
                    m.launch {
                        m.repo.draft("assessment:${q.s("id")}", text)
                        m.note(
                            "Draft saved on this phone. Submitted answers are already on your account."
                        )
                    }
                },
                enabled = !s.busy,
            ) {
                Text("Save draft for later")
            }
        }
    }
}

@Composable
fun Report(m: AppModel, s: AppState, id: String) {
    var hist by remember { mutableStateOf(JSONArray()) }
    var report by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(id) {
        m.read {
            hist = JSONArray(m.repo.get("assessments"))
            val pick =
                id.ifEmpty {
                    hist.objects().firstOrNull { it.s("status") == "completed" }?.s("id") ?: ""
                }
            if (pick.isNotEmpty()) report = JSONObject(m.repo.get("assessments/$pick/report"))
        }
    }
    Title(tr(s, "Your skill profile", "مستواك في المهارات"))
    report?.let { r ->
        Ltr { Column(Modifier.fillMaxWidth(), verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Text(r.s("disclaimer"), fontSize = 12.sp)
        val skills = r.a("skills").objects()
        if (skills.size >= 3) Panel { Radar(skills) }
        skills.forEach { sk ->
            Panel {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(sk.s("skill").human(), fontWeight = FontWeight.Bold)
                    Text(
                        sk.s("cefr"),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    "${sk.optDouble("score").roundToInt()}/100 · Confidence ${(sk.optDouble("confidence")*100).roundToInt()}%${if(sk.optDouble("confidence")<0.5)" (limited evidence)" else ""}"
                )
                LinearProgressIndicator(
                    progress = { sk.optDouble("score").toFloat().coerceIn(0f, 100f) / 100 },
                    modifier = Modifier.fillMaxWidth(),
                )
                val weaknesses = sk.a("weaknesses")
                if (weaknesses.length() > 0) Text("Areas to practise", fontWeight=FontWeight.SemiBold)
                for (i in 0 until weaknesses.length()) Text(weaknessText(weaknesses.opt(i)), fontSize=13.sp)
                sk.a("priorities").objects().firstOrNull()?.a("reasons")?.strings()?.forEach {
                    Text(it, fontSize = 13.sp)
                }
            }
        }
        if (r.a("not_assessed").length() > 0)
            Empty("Not yet assessed: " + r.a("not_assessed").strings().joinToString { it.human() })
        } }
    }
    if (report == null && !s.busy)
        Empty(tr(s, "No completed assessment yet.", "مفيش تقييم مكتمل لسه."))
    if (hist.length() > 0)
        Panel {
            Text("Assessment history", fontWeight = FontWeight.Bold)
            hist.objects().forEach { h ->
                TextButton(
                    enabled = !s.busy && h.s("status") == "completed",
                    onClick = {
                        m.launch {
                            report = JSONObject(m.repo.get("assessments/${h.s("id")}/report"))
                        }
                    },
                ) {
                    Ltr { Text("${h.s("started_at").take(10)} · ${h.s("status").human()}") }
                }
            }
        }
}

@Composable
fun Radar(skills: List<JSONObject>) {
    val color = MaterialTheme.colorScheme.primary
    Column {
        Text("Skill scores / 100", fontWeight = FontWeight.Bold)
        Canvas(Modifier.fillMaxWidth().height(230.dp)) {
            val c = Offset(size.width / 2, size.height / 2)
            val radius = min(size.width, size.height) * .41f
            fun point(i: Int, scale: Float): Offset {
                val a = 2 * PI * i / skills.size - PI / 2
                return Offset(
                    c.x + cos(a).toFloat() * radius * scale,
                    c.y + sin(a).toFloat() * radius * scale,
                )
            }
            for (level in 1..4) {
                val path = Path()
                skills.indices.forEach { i ->
                    val p = point(i, level / 4f)
                    if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                }
                path.close()
                drawPath(path, color.copy(alpha = .17f), style = Stroke(1.dp.toPx()))
            }
            skills.indices.forEach { i -> drawLine(color.copy(alpha = .2f), c, point(i, 1f)) }
            val p = Path()
            skills.forEachIndexed { i, s ->
                val q = point(i, s.optDouble("score").toFloat().coerceIn(0f, 100f) / 100)
                if (i == 0) p.moveTo(q.x, q.y) else p.lineTo(q.x, q.y)
            }
            p.close()
            drawPath(p, color.copy(alpha = .18f))
            drawPath(p, color, style = Stroke(2.dp.toPx()))
        }
        Text(
            "Clockwise from top: " + skills.joinToString { it.s("skill").human() },
            fontSize = 11.sp,
        )
    }
}

@Composable
fun Roadmap(m: AppModel, s: AppState) {
    var plan by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(Unit) { m.read { plan = JSONObject(m.repo.cacheGetWaking("plan/current",{m.note(it)},{fresh->plan=JSONObject(fresh)}).first) } }
    Title(tr(s, "Your learning roadmap", "خطة تعلمك"))
    plan?.let { p ->
        Ltr { Column(Modifier.fillMaxWidth(), verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Panel {
            Text(p.s("rationale"))
            p.a("long_term_objectives").strings().forEach { Text(it) }
        }
        p.a("milestones").objects().forEach { mi ->
            Panel {
                Text(
                    "${mi.s("period").human()} ${mi.optInt("seq")}",
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(mi.s("title"), fontWeight = FontWeight.Bold)
                Text("Due ${mi.s("due_date")}")
                JsonText(mi.opt("objectives"))
            }
        }
        } }
    }
}


@Composable
fun LessonTextBlock(block:JSONObject,s:AppState){
    Ltr { Text(block.s("heading"), fontSize = 20.sp, fontWeight = FontWeight.Bold) }
    Ltr { Text(block.s("en")) }
    if (s.arabic) Text(block.s("ar"))
    block.a("examples").strings().forEach { Ltr { Text("• $it") } }
}

/** Friendly display of the existing assessment evidence, without changing its meaning. */
fun weaknessText(value: Any?): String {
    if (value !is JSONObject) return value?.toString().orEmpty()
    val parts = mutableListOf<String>()
    value.s("tag").takeIf { it.isNotBlank() }?.let { parts.add(it.human()) }
    if (value.has("items")) {
        val n = value.optInt("items")
        parts.add("$n ${if (n == 1) "check" else "checks"}")
    }
    val accuracy = value.optDouble("accuracy", Double.NaN)
    if (accuracy.isFinite()) parts.add("${(accuracy * 100).roundToInt()}% accuracy")
    if (value.optBoolean("below_own_level")) parts.add("Includes checks at or below your estimated level")
    return parts.joinToString(" · ").ifBlank { "Review this focus area" }
}
