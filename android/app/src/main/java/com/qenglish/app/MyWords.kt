package com.qenglish.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.qenglish.app.store.Legacy
import com.qenglish.app.store.Store
import org.json.JSONObject

/**
 * My own words: he pastes a line he actually wrote at work, and gets three things back — the
 * corrected English, the version his work needs (short, factual, not a complaint), and what was
 * wrong with the original.
 *
 * Privacy is part of the feature, not a footnote: the text lives in this phone's local cache, it
 * leaves only in the correction request he sends by pressing the button, and the history is his to
 * clear.
 */
data class MyWordsEntry(
    val id: String,
    val at: Long,
    val original: String,
    val corrected: String,
    val professional: String,
    val issues: List<String>,
)

/** The phone's own reading of the text, so the screen still says something when the AI is asleep. */
data class MyWordsCheck(
    val words: Int,
    val sentences: Int,
    val flags: List<String>,
    val notes: List<String>,
)

object MyWordsCoach {
    private val combative =
        listOf(
            "you didn't", "you did not", "you failed", "your fault", "again", "always", "never",
            "obviously", "as i said", "unacceptable", "poor quality", "bad quality", "not acceptable",
        )
    private val vague = listOf("issue", "problem", "bad", "stuff", "things")
    private val asks = listOf("please", "confirm", "send", "provide", "reply", "let us know", "by ", "request")

    fun read(text: String): MyWordsCheck {
        val lower = " " + text.lowercase().replace("\n", " ") + " "
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val sentences = Regex("[.!?]+").split(text.trim().replace(Regex("(\\d)\\.(\\d)"), "$1,$2")).count { it.trim().split(Regex("\\s+")).size >= 2 }
        val flags = mutableListOf<String>()
        val notes = mutableListOf<String>()

        // Whole words only: "against" must not read as the combative "again".
        val hit = combative.firstOrNull { Regex("\\b" + Regex.escape(it) + "\\b").containsMatchIn(lower) }
        if (hit != null) {
            flags.add(hit.trim())
            notes.add("This reads as a complaint about them. Say what you found, the requirement, and what you need.")
        }
        val vagueHit = vague.firstOrNull { Regex("\\b" + Regex.escape(it) + "\\b").containsMatchIn(lower) }
        if (vagueHit != null) {
            flags.add(vagueHit)
            notes.add("Name it exactly: the defect, the count, the requirement. \"$vagueHit\" is not a finding.")
        }
        if (text.none { it.isDigit() }) notes.add("No number anywhere. A work line needs the lot, the count or the date.")
        if (asks.none { lower.contains(it) }) notes.add("There is no ask. End with what you need and by when.")
        if (sentences > 0 && words.size / sentences > 32) notes.add("About ${words.size / sentences} words per sentence. Cut it in two.")
        if (text.any { it.code in 0x0600..0x06FF }) notes.add("Write this line in English; the Arabic can stay in your own notes.")
        if (notes.isEmpty()) notes.add("Short, factual, with an ask. Read it once as the supplier will read it.")
        return MyWordsCheck(words.size, sentences, flags, notes)
    }

    /** The backend's own fields: the minimal fix and the version that belongs in a work message. */
    fun read(raw: JSONObject): MyWordsEntry? {
        val fb = raw.optJSONObject("feedback") ?: return null
        val corrected = fb.optString("corrected_text", "").trim()
        val professional = fb.optString("professional_text", "").trim()
        val issues = mutableListOf<String>()
        val errors = fb.optJSONArray("errors")
        if (errors != null)
            for (i in 0 until errors.length()) {
                val e = errors.optJSONObject(i) ?: continue
                val original = e.optString("original", "").trim()
                val fix = e.optString("corrected", "").trim()
                val why = e.optString("rule_en", "").trim().ifEmpty { e.optString("category", "").trim() }
                if (original.isNotEmpty() || fix.isNotEmpty())
                    issues.add(if (why.isEmpty()) "$original → $fix" else "$original → $fix ($why)")
            }
        if (corrected.isEmpty() && professional.isEmpty() && issues.isEmpty()) return null
        return MyWordsEntry("", System.currentTimeMillis(), "", corrected, professional, issues.take(8))
    }
}

object MyWordsStore {
    const val PATH = "mywords/v1"
    const val MAX = 20
    /** The document's schema this code writes. Version 1 was the pre-envelope 0.30-0.32 shape. */
    const val VERSION = 2

    private val codec = Legacy.codec(PATH, VERSION, ::parseRaw, ::encodeRaw)

    /** The whole document, upgraded from an older one on the way. */
    fun parse(raw: String): List<MyWordsEntry> = Legacy.valueOf(Store.decode(codec, raw), emptyList())

    /** Reads the document through the store layer and writes back an upgraded one. */
    suspend fun load(repo: Repository): List<MyWordsEntry> =
        Store.load(codec, { repo.draft(PATH) }, { repo.draft(PATH, it) }) ?: emptyList()

    fun encode(value: List<MyWordsEntry>): String = Store.encode(codec, value)


    private fun parseRaw(raw: String): List<MyWordsEntry> =
        runCatching {
            val arr = JSONObject(raw).optJSONArray("entries") ?: return emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val original = o.optString("original", "")
                if (original.isBlank()) null
                else
                    MyWordsEntry(
                        id = o.optString("id", i.toString()),
                        at = o.optLong("at", 0L),
                        original = original,
                        corrected = o.optString("corrected", ""),
                        professional = o.optString("professional", ""),
                        issues = o.optJSONArray("issues")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList(),
                    )
            }
        }.getOrDefault(emptyList())

    private fun encodeRaw(entries: List<MyWordsEntry>): String {
        val arr = org.json.JSONArray()
        entries.take(MAX).forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("at", e.at)
                    .put("original", e.original)
                    .put("corrected", e.corrected)
                    .put("professional", e.professional)
                    .put("issues", org.json.JSONArray(e.issues)),
            )
        }
        return JSONObject().put("version", 1).put("entries", arr).toString()
    }

    /** Newest first, capped: his history, nothing more. */
    fun add(entries: List<MyWordsEntry>, entry: MyWordsEntry): List<MyWordsEntry> =
        (listOf(entry) + entries.filterNot { it.id == entry.id }).take(MAX)
}

@Composable
fun MyOwnWords(m: AppModel, s: AppState, onExit: () -> Unit) {
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var history by remember { mutableStateOf<List<MyWordsEntry>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var check by remember { mutableStateOf<MyWordsCheck?>(null) }
    var ai by remember { mutableStateOf<MyWordsEntry?>(null) }
    var aiState by remember { mutableStateOf("idle") }
    var clearDialog by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }

    LaunchedEffect(m.repo.owner) {
        history = MyWordsStore.load(m.repo)
        val draft = m.repo.draft("mywords/draft")
        if (draft.isNotEmpty() && text.isEmpty()) text = draft
        loaded = true
    }

    fun persist(next: List<MyWordsEntry>) {
        history = next
        scope.launch { runCatching { m.repo.draft(MyWordsStore.PATH, MyWordsStore.encode(next)) } }
    }

    Title(
        tr(s, "My own words", "كلماتي أنا"),
        tr(
            s,
            "Paste a line you actually wrote at work: an NCR line, a supplier email, a sentence from a report. Get the corrected English, the version your work needs, and what was wrong.",
            "الصق سطر كتبته فعلًا في شغلك: سطر NCR، إيميل لمورد، جملة من تقرير. هتاخد الإنجليزي المصحح، والنسخة اللي شغلك محتاجها، وإيه اللي كان غلط.",
        ),
    )

    Panel(accent = true) {
        Text(tr(s, "STAYS ON YOUR PHONE", "بيفضل على موبايلك"), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, modifier = Modifier.qeTag("mywords-privacy"))
        Text(
            tr(
                s,
                "What you paste is kept in this phone's local storage. It leaves the phone only in the correction request you send by pressing Correct it, and the answer comes back here. Nothing is stored anywhere else, and you can clear this phone's history whenever you want.",
                "اللي بتلصقه بيتخزن في ذاكرة الموبايل. بيخرج من الموبايل بس في طلب التصحيح اللي بتبعته لما تضغط صحّح، والرد بيرجع هنا. مفيش حاجة بتتخزن في أي مكان تاني، وتقدر تمسح السجل في أي وقت.",
            ),
            fontSize = 12.sp,
        )
    }

    Text(tr(s, "The line you wrote", "السطر اللي كتبته"), style = MaterialTheme.typography.titleMedium)
    Ltr {
        OutlinedTextField(
            text,
            { text = it; check = null },
            label = { Text(tr(s, "Paste it here, in English", "الصقه هنا بالإنجليزي")) },
            minLines = 6,
            modifier = Modifier.fillMaxWidth().qeTag("mywords-field"),
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                val local = MyWordsCoach.read(text)
                check = local
                ai = null
                aiState = "loading"
                notice = ""
                val body = text
                scope.launch {
                    runCatching { m.repo.draft("mywords/draft", body) }
                    try {
                        val raw =
                            JSONObject(
                                m.repo.post(
                                    "writing/evaluate",
                                    JSONObject()
                                        .put("doc_type", "problem_statement")
                                        .put("mode", "teacher")
                                        .put("text", body)
                                        .put("context", JSONObject().put("source", "my_own_words")),
                                )
                            )
                        val result = MyWordsCoach.read(raw)
                        ai = result
                        aiState = if (result == null) "failed" else "ok"
                        if (result != null) {
                            MistakeBook.capture(m.repo, raw, body)
                            val entry = result.copy(id = "w" + System.currentTimeMillis(), original = body)
                            persist(MyWordsStore.add(history, entry))
                        }
                    } catch (e: Exception) {
                        ai = null
                        aiState = "failed"
                    }
                }
            },
            enabled = text.trim().length >= 8,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("mywords-check"),
            shape = RoundedCornerShape(14.dp),
        ) { Text(tr(s, "Correct it", "صحّح")) }
        OutlinedButton(
            onClick = {
                scope.launch { runCatching { m.repo.draft("mywords/draft", text) } }
                notice = tr(s, "Saved on this phone as a draft.", "اتحفظ على الموبايل كمسودة.")
            },
            enabled = text.isNotBlank(),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).qeTag("mywords-save"),
            shape = RoundedCornerShape(14.dp),
        ) { Text(tr(s, "Keep the draft", "احفظ المسودة")) }
    }
    if (notice.isNotEmpty()) Text(notice, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)

    check?.let { c ->
        Panel {
            Text(tr(s, "What the phone can see", "اللي الموبايل شايفه"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.qeTag("mywords-phone"))
            val counted = "${c.words} " + (if (c.words == 1) "word" else "words") + " \u00b7 ${c.sentences} " + (if (c.sentences == 1) "sentence" else "sentences")
            Text(tr(s, counted, "${c.words} كلمة · ${c.sentences} جملة"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            c.notes.forEach { Text("• $it", fontSize = 12.sp, lineHeight = 18.sp) }
        }
    }

    when (aiState) {
        "loading" -> Text(tr(s, "Correcting with the free AI…", "بصحح بالذكاء الاصطناعي المجاني…"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.qeTag("mywords-ai-loading"))
        "failed" -> Text(
            tr(s, "The AI correction is unavailable right now. What the phone saw above still stands, and your line is saved here.", "تصحيح الذكاء الاصطناعي مش متاح دلوقتي. اللي الموبايل شافه فوق لسه شغال، وسطرك محفوظ هنا."),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.qeTag("mywords-ai-failed"),
        )
        "ok" -> ai?.let { r ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.qeTag("mywords-result")) {
                if (r.corrected.isNotEmpty())
                    Panel {
                        Text(tr(s, "The corrected English", "الإنجليزي المصحح"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.qeTag("mywords-corrected"))
                        Ltr { Text(r.corrected, fontSize = 14.sp, lineHeight = 22.sp) }
                    }
                if (r.professional.isNotEmpty())
                    Panel(accent = true) {
                        Text(tr(s, "The version your work needs", "النسخة اللي شغلك محتاجها"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.qeTag("mywords-professional"))
                        Ltr { Text(r.professional, fontSize = 14.sp, lineHeight = 22.sp) }
                        Text(
                            tr(s, "Short, factual, and not a complaint: the finding, the requirement, the ask.", "قصير، وقائعي، ومش شكوى: الملاحظة، المواصفة، والطلب."),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                if (r.issues.isNotEmpty())
                    Panel {
                        Text(tr(s, "What was wrong", "إيه اللي كان غلط"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.qeTag("mywords-issues"))
                        r.issues.forEach { Ltr { Text("• $it", fontSize = 12.sp, lineHeight = 18.sp) } }
                    }
            }
        }
    }

    if (history.isNotEmpty()) {
        Text(tr(s, "Your history on this phone", "سجلك على الموبايل"), style = MaterialTheme.typography.titleMedium)
        Panel {
            history.take(5).forEach { entry ->
                Column(Modifier.fillMaxWidth().qeTag("mywords-history"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Ltr { Text(entry.original.lineSequence().first().take(90), fontSize = 12.sp, fontWeight = FontWeight.Medium) }
                    if (entry.corrected.isNotEmpty())
                        Ltr { Text(entry.corrected.lineSequence().first().take(90), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                TextButton(onClick = { text = entry.original; check = null; ai = null; aiState = "idle" }, modifier = Modifier.qeTag("mywords-load")) {
                    Text(tr(s, "Open it again", "افتحه تاني"), fontSize = 12.sp)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            TextButton(onClick = { clearDialog = true }, modifier = Modifier.qeTag("mywords-clear")) {
                Text(tr(s, "Clear this phone's history", "امسح سجل الموبايل"), fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            }
        }
    }

    Text(
        tr(
            s,
            "Nothing here is uploaded to a server of ours, and nothing is kept on one. The only network call is the correction you ask for.",
            "مفيش حاجة هنا بتترفع على سيرفر بتاعنا، ومفيش حاجة بتتخزن عليه. الاتصال الوحيد هو التصحيح اللي بتطلبه.",
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextButton(onClick = onExit) { Text(tr(s, "Back to Practice", "ارجع لـPractice")) }

    if (clearDialog)
        AlertDialog(
            onDismissRequest = { clearDialog = false },
            title = { Text(tr(s, "Clear this phone's history?", "تمسح سجل الموبايل؟")) },
            text = { Text(tr(s, "Every line you kept here is deleted from this phone. Nothing was stored anywhere else, so nothing else is affected.", "كل سطر حفظته هنا هيتمسح من الموبايل. مفيش حاجة اتخزنت في أي مكان تاني، فمفيش حاجة تانية هتتأثر.")) },
            confirmButton = {
                TextButton(onClick = { clearDialog = false; persist(emptyList()); text = ""; check = null; ai = null; aiState = "idle"; notice = tr(s, "History cleared on this phone.", "اتمسح السجل من الموبايل.") }) {
                    Text(tr(s, "Clear", "امسح"))
                }
            },
            dismissButton = { TextButton(onClick = { clearDialog = false }) { Text(tr(s, "Keep it", "سيبه")) } },
        )
}
