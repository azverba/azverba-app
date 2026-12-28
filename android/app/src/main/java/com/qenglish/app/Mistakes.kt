package com.qenglish.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qenglish.app.store.Legacy
import com.qenglish.app.store.Store
import org.json.JSONArray
import org.json.JSONObject

/**
 * His own mistakes, kept on the phone.
 *
 * Every AI correction the app already asks for returns per-error fragments (what he wrote, what
 * it should be, the rule). Those fragments are stored here, grouped by type and counted, so the
 * same mistake can come back to him as a short drill. The store is a JSON list in the app's
 * existing local cache, keyed to the signed-in account: no server, no cost, works offline, and
 * nothing leaves the phone.
 */
enum class MistakeKind(val key: String, val en: String, val ar: String) {
    ARTICLES("articles", "Articles", "أدوات التعريف"),
    AGREEMENT("agreement", "Subject-verb agreement", "مطابقة الفعل للفاعل"),
    TENSE("tense", "Tense", "الزمن"),
    PLURAL("plural", "Plural", "الجمع"),
    PREPOSITION("preposition", "Preposition", "حروف الجر"),
    WORD_ORDER("word_order", "Word order", "ترتيب الكلمات"),
    OTHER("other", "Other", "حاجات تانية");

    companion object {
        fun of(key: String): MistakeKind = values().firstOrNull { it.key == key } ?: OTHER
    }
}

/** One corrected fragment: what he wrote, what it should be, and how often it has come back. */
data class Mistake(
    val original: String,
    val corrected: String,
    val rule: String,
    val kind: MistakeKind,
    val sentence: String,
    val times: Int = 1,
    val correct: Int = 0,
    val lastSeen: Long = 0L,
) {
    /** How far ahead of him this mistake still is: each clean reproduction brings it down by one. */
    val weight: Int get() = (times - correct).coerceAtLeast(0)
}

object MistakeClassifier {
    /** Maps the backend's own category and rule wording onto the six types he asked to see. */
    fun kind(category: String, rule: String): MistakeKind {
        val text = (category + " " + rule).lowercase()
        return when {
            listOf("article", "a/an", "determiner").any { text.contains(it) } -> MistakeKind.ARTICLES
            listOf("agreement", "subject-verb", "third person", "singular verb", "concord").any { text.contains(it) } ->
                MistakeKind.AGREEMENT
            listOf("tense", "present simple", "past simple", "present perfect", "verb form", "aspect").any { text.contains(it) } ->
                MistakeKind.TENSE
            listOf("plural", "singular noun", "countable", "uncountable").any { text.contains(it) } -> MistakeKind.PLURAL
            listOf("preposition", "prep.").any { text.contains(it) } -> MistakeKind.PREPOSITION
            listOf("word order", "order of words", "placement").any { text.contains(it) } -> MistakeKind.WORD_ORDER
            else -> MistakeKind.OTHER
        }
    }
}

object MistakeBook {
    /** The cache path the list lives under, beside the app's other local drafts. */
    const val PATH = "mistakes/v1"

    /** Newest and heaviest are kept; the list never grows past this. */
    const val MAX = 60

    /** A short drill, not a test. */
    const val DRILL = 5

    fun norm(text: String): String =
        text.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    fun keyOf(original: String, corrected: String) = norm(original) + "->" + norm(corrected)

    fun answersMatch(typed: String, expected: String): Boolean {
        val a = norm(typed)
        return a.isNotEmpty() && a == norm(expected)
    }

    private fun parseRaw(raw: String): List<Mistake> =
        runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val original = o.optString("original", "").trim()
                val corrected = o.optString("corrected", "").trim()
                if (original.isEmpty() || corrected.isEmpty()) null
                else
                    Mistake(
                        original = original,
                        corrected = corrected,
                        rule = o.optString("rule", "").trim(),
                        kind = MistakeKind.of(o.optString("kind", "")),
                        sentence = o.optString("sentence", "").trim(),
                        times = o.optInt("times", 1).coerceAtLeast(1),
                        correct = o.optInt("correct", 0).coerceAtLeast(0),
                        lastSeen = o.optLong("last_seen", 0L),
                    )
            }
        }.getOrDefault(emptyList())

    private fun encodeRaw(list: List<Mistake>): String {
        val arr = JSONArray()
        list.forEach { m ->
            arr.put(
                JSONObject()
                    .put("original", m.original)
                    .put("corrected", m.corrected)
                    .put("rule", m.rule)
                    .put("kind", m.kind.key)
                    .put("sentence", m.sentence)
                    .put("times", m.times)
                    .put("correct", m.correct)
                    .put("last_seen", m.lastSeen)
            )
        }
        return arr.toString()
    }

    /** The document's schema this code writes. Version 1 was the bare array 0.30-0.32 wrote. */
    const val VERSION = 2

    private val codec = Legacy.codec(PATH, VERSION, ::parseRaw, ::encodeRaw)

    /** The list, upgraded from the bare array an older version wrote. */
    fun parse(raw: String): List<Mistake> = Legacy.valueOf(Store.decode(codec, raw), emptyList())

    fun encode(list: List<Mistake>): String = Store.encode(codec, list)

    /** Repeats of the same correction add up instead of piling up as duplicates. */
    fun merge(existing: List<Mistake>, incoming: List<Mistake>, now: Long): List<Mistake> {
        val byKey = LinkedHashMap<String, Mistake>()
        existing.forEach { byKey[keyOf(it.original, it.corrected)] = it }
        incoming.forEach { fresh ->
            val key = keyOf(fresh.original, fresh.corrected)
            val old = byKey[key]
            byKey[key] =
                if (old == null) fresh.copy(times = fresh.times.coerceAtLeast(1), lastSeen = now)
                else
                    old.copy(
                        times = old.times + 1,
                        rule = fresh.rule.ifEmpty { old.rule },
                        sentence = fresh.sentence.ifEmpty { old.sentence },
                        kind = fresh.kind,
                        lastSeen = now,
                    )
        }
        return byKey.values
            .sortedWith(compareByDescending<Mistake> { it.weight }.thenByDescending { it.lastSeen })
            .take(MAX)
    }

    /** Reads the errors the backend already returns into mistakes; never invents any. */
    fun fromAi(raw: JSONObject, sentence: String): List<Mistake> {
        val errors = raw.optJSONObject("feedback")?.optJSONArray("errors") ?: return emptyList()
        val out = mutableListOf<Mistake>()
        for (i in 0 until errors.length()) {
            val e = errors.optJSONObject(i) ?: continue
            val original = e.optString("original", "").trim()
            val corrected = e.optString("corrected", "").trim()
            if (original.isEmpty() || corrected.isEmpty() || original == corrected) continue
            val rule = e.optString("rule_en", "").trim()
            out.add(
                Mistake(
                    original = original,
                    corrected = corrected,
                    rule = rule,
                    kind = MistakeClassifier.kind(e.optString("category", ""), rule),
                    sentence = sentence.trim(),
                )
            )
        }
        return out
    }

    suspend fun load(repo: Repository): List<Mistake> =
        Store.load(codec, { repo.draft(PATH) }, { repo.draft(PATH, it) }) ?: emptyList()

    /** Stores the corrections of one checked answer. Returns how many fragments were new or repeated. */
    suspend fun capture(
        repo: Repository,
        raw: JSONObject,
        sentence: String,
        now: Long = System.currentTimeMillis(),
    ): Int {
        val fresh = fromAi(raw, sentence)
        if (fresh.isEmpty()) return 0
        val merged = merge(parse(repo.draft(PATH)), fresh, now)
        repo.draft(PATH, encode(merged))
        return fresh.size
    }

    /** A clean reproduction brings the mistake closer to leaving; a miss pushes it back up. */
    suspend fun answered(
        repo: Repository,
        item: Mistake,
        right: Boolean,
        now: Long = System.currentTimeMillis(),
    ) {
        val key = keyOf(item.original, item.corrected)
        val list =
            parse(repo.draft(PATH)).map { m ->
                if (keyOf(m.original, m.corrected) != key) m
                else if (right) m.copy(correct = m.correct + 1, lastSeen = now)
                else m.copy(times = m.times + 1, lastSeen = now)
            }
        repo.draft(PATH, encode(list))
    }

    fun open(list: List<Mistake>): List<Mistake> = list.filter { it.weight > 0 }

    /**
     * The drill: heaviest first, one per type so a session is not five versions of the same
     * mistake, then filled up to [limit]. A mistake he has reproduced as often as he made it
     * stays in the store but drops out of the drill.
     */
    fun drill(list: List<Mistake>, limit: Int = DRILL): List<Mistake> {
        val open =
            list.filter { it.weight > 0 }
                .sortedWith(compareByDescending<Mistake> { it.weight }.thenByDescending { it.lastSeen })
        val picked = mutableListOf<Mistake>()
        val kinds = mutableSetOf<MistakeKind>()
        open.forEach { if (picked.size < limit && kinds.add(it.kind)) picked.add(it) }
        open.forEach { if (picked.size < limit && !picked.contains(it)) picked.add(it) }
        return picked.sortedWith(compareByDescending<Mistake> { it.weight }.thenByDescending { it.lastSeen })
    }

    /** Weighted count per type, heaviest first: what the drill is made of. */
    fun counts(list: List<Mistake>): List<Pair<MistakeKind, Int>> =
        open(list)
            .groupBy { it.kind }
            .map { entry -> entry.key to entry.value.sumOf { it.weight } }
            .sortedByDescending { it.second }

    fun summary(list: List<Mistake>): String =
        counts(list).take(3).joinToString(" · ") { "${it.first.en} ${it.second}" }
}

/** The Today entry point: his own mistakes, waiting, with one button to fix them. */
@Composable
fun MistakeRecallCard(s: AppState, mistakes: List<Mistake>, go: (String, String) -> Unit) {
    val open = MistakeBook.open(mistakes)
    if (open.isEmpty()) return
    val take = minOf(open.size, MistakeBook.DRILL)
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                tr(s, "YOUR OWN MISTAKES", "أخطاءك انت"),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = MaterialTheme.colorScheme.secondary,
            )
            Ltr {
                Text(
                    tr(
                        s,
                        if (take == 1) "1 mistake of yours is still open." else "$take mistakes of yours are still open.",
                        if (take == 1) "في غلطة واحدة من غلطاتك لسه مفتوحة." else "في $take غلطات من غلطاتك لسه مفتوحة.",
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.qeTag("mistakes-line"),
                )
            }
            Text(
                MistakeBook.summary(mistakes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                tr(
                    s,
                    "These are sentences you wrote and the app already corrected. Say them right once more.",
                    "دي جمل انت كتبتها والتطبيق صححها. قولها صح تاني مرة.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // A text button, not a filled one: today has one primary action and it is the one
            // thing at the top. This card keeps its function and stops competing with it.
            TextButton(
                onClick = { go("mistakes", "") },
                // 48dp tall in every language, and a button to a screen reader, not only to a finger.
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .semantics { role = androidx.compose.ui.semantics.Role.Button }
                    .qeTag("mistakes-open"),
            ) {
                Text(tr(s, if (take == 1) "Fix it now" else "Fix $take now", if (take == 1) "صلّحها دلوقتي" else "صلّح $take دلوقتي"))
            }
        }
    }
}

/**
 * The drill itself: one mistake at a time, his own sentence, what he wrote, what it should be,
 * and a field to produce it again. Checked on the phone by comparing the words, so it works
 * with no server and no AI call.
 */
@Composable
fun MistakeDrill(m: AppModel, s: AppState, go: (String, String) -> Unit) {
    var all by remember { mutableStateOf<List<Mistake>>(emptyList()) }
    var queue by remember { mutableStateOf<List<Mistake>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var index by remember { mutableIntStateOf(0) }
    var typed by remember { mutableStateOf("") }
    var verdict by remember { mutableStateOf("") }
    var fixed by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        m.read {
            val list = MistakeBook.load(m.repo)
            all = list
            queue = MistakeBook.drill(list)
            loaded = true
        }
    }

    Title(
        tr(s, "Your own mistakes", "أخطاءك انت"),
        tr(
            s,
            "Sentences you wrote, corrected by the app. Type each one right and it stops coming back.",
            "جمل انت كتبتها والتطبيق صححها. اكتبها صح وبتختفي.",
        ),
    )

    if (!loaded) {
        LoadingPanel(s)
        return
    }

    if (queue.isEmpty()) {
        Panel {
            Text(tr(s, "Nothing waiting", "مفيش حاجة مستنية"), style = MaterialTheme.typography.titleMedium)
            Text(
                tr(
                    s,
                    "No saved mistake is open right now. Answer an interview question or check a piece of writing, and the English the app corrects lands here.",
                    "مفيش غلطة محفوظة مفتوحة دلوقتي. جاوب على سؤال مقابلة أو راجع كتابة، والإنجليزي اللي التطبيق يصححه بيتحفظ هنا.",
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                MistakeBook.summary(all).ifEmpty { tr(s, "Nothing saved yet.", "لسه مفيش حاجة محفوظة.") },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Action(tr(s, "Practise an interview answer", "اتدرب على إجابة مقابلة")) { go("interview", "") }
        }
        return
    }

    if (index >= queue.size) {
        Panel {
            Text(tr(s, "Done for today", "خلصت النهاردة"), style = MaterialTheme.typography.titleMedium)
            Ltr {
                Text(
                    tr(
                        s,
                        "$fixed of ${queue.size} produced right.",
                        "$fixed من ${queue.size} اتكتبوا صح.",
                    ),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.qeTag("drill-done"),
                )
            }
            Text(
                tr(
                    s,
                    "What you got right moves back; what you missed stays in the drill. The rest of your mistakes wait here.",
                    "اللي جبته صح بيتأخر، واللي غلطت فيه بيفضل في التدريب. باقي غلطاتك مستنياك هنا.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Action(tr(s, "Back to Today", "ارجع لشاشة اليوم")) { go("today", "") }
        }
        return
    }

    val item = queue[index]
    Text(
        tr(s, "Mistake ${index + 1} of ${queue.size}", "غلطة ${index + 1} من ${queue.size}"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.qeTag("drill-progress"),
    )
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(item.kind.en, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(
                if (item.times > 1) tr(s, "seen ${item.times} times", "اتكررت ${item.times} مرات") else tr(s, "first time", "أول مرة"),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (item.sentence.isNotEmpty() && MistakeBook.norm(item.sentence) != MistakeBook.norm(item.original)) {
            Text(tr(s, "Your sentence", "جملتك"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Ltr {
                Text(
                    item.sentence,
                    fontSize = 13.sp,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.qeTag("drill-sentence"),
                )
            }
        }
        Text(tr(s, "You wrote", "انت كتبت"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Ltr {
            Text(
                item.original,
                fontSize = 15.sp,
                textDecoration = TextDecoration.LineThrough,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.qeTag("drill-original"),
            )
        }
        Text(tr(s, "It should be", "والصح"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Ltr {
            Text(
                item.corrected,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.qeTag("drill-corrected"),
            )
        }
        if (item.rule.isNotEmpty()) Ltr { Text(item.rule, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        OutlinedTextField(
            typed,
            {
                typed = it
                verdict = ""
            },
            label = { Text(tr(s, "Type it again, correctly", "اكتبها تاني صح")) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth().qeTag("drill-field"),
        )
        when (verdict) {
            "right" ->
                Ltr {
                    Text(
                        tr(s, "✓ Right. That one moves back.", "✓ صح. دي اتأخرت."),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.qeTag("drill-right"),
                    )
                }
            "wrong" ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.qeTag("drill-wrong")) {
                    Text(tr(s, "Not yet. Type it once more.", "لسه. اكتبها كمان مرة."), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.secondary)
                    Ltr { Text(item.corrected, fontSize = 13.sp) }
                }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val right = MistakeBook.answersMatch(typed, item.corrected)
                    verdict = if (right) "right" else "wrong"
                    if (right) fixed++
                    m.read { MistakeBook.answered(m.repo, item, right) }
                },
                enabled = typed.isNotBlank(),
                modifier = Modifier.weight(1f).heightIn(min = 46.dp).qeTag("drill-check"),
            ) { Text(tr(s, "Check", "صحّح")) }
            OutlinedButton(
                onClick = {
                    typed = ""
                    verdict = ""
                    index++
                },
                modifier = Modifier.weight(1f).heightIn(min = 46.dp).qeTag(if (verdict.isEmpty()) "drill-skip" else "drill-next"),
            ) { Text(if (verdict.isEmpty()) tr(s, "Skip", "تخطي") else tr(s, "Next mistake", "الغلطة اللي بعدها")) }
        }
    }
    Text(
        tr(
            s,
            "Kept on this phone from the corrections you already asked for. No AI call is made here, so the drill works with the server asleep.",
            "محفوظة على الموبايل من التصحيحات اللي انت طلبتها. مفيش استدعاء ذكاء اصطناعي هنا، فالتدريب بيشتغل والسيرفر نايم.",
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
