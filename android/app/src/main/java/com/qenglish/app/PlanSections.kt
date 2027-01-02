package com.qenglish.app

import org.json.JSONObject

/**
 * The eight sections of Azverba as a quality engineer's office, in the order a working day
 * opens them (plan: /Azverba_Restructure_Plan). Today is first because it is the screen he
 * opens first; Reference is reached from anywhere rather than browsed.
 */
enum class SectionState { LIVE, NEXT, PLANNED }

data class PlanSection(
    val key: String,
    val number: Int,
    val title: String,
    /** The same name in Arabic, word for word what the nav bar calls this destination. */
    val titleAr: String,
    val purposeEn: String,
    val purposeAr: String,
    val state: SectionState,
    val route: String,
)

val PLAN_SECTIONS =
    listOf(
        PlanSection(
            "today", 1, "Today",
            "اليوم",
            "One English line: today's decision, and the section to open next.",
            "سطر إنجليزي واحد: قرار النهاردة، والقسم اللي تفتحه بعده.",
            SectionState.LIVE, "today",
        ),
        PlanSection(
            "decide", 2, "Decide",
            "قرّر",
            "A lot on the bench: size the sample from the lot and the AQL, read the accept and reject numbers, then decide on what the sample found.",
            "لوط على الترابيزة: حدد العينة من حجم اللوط والـAQL، اقرا أرقام القبول والرفض، وبعدين قرر على اللي العينة لقيته.",
            SectionState.LIVE, "decide-lot",
        ),
        PlanSection(
            "supplier", 3, "Supplier",
            "المورد",
            "A supplier's bad month: containment, root cause, corrective action, verification and a date, written in English and checked against their numbers.",
            "شهر وحش لمورد: احتواء، سبب جذري، إجراء تصحيحي، تحقق وميعاد، مكتوب بالإنجليزي ومتراجع على أرقامهم.",
            SectionState.LIVE, "supplier-talk",
        ),
        PlanSection(
            "inspect", 4, "Inspect",
            "افحص",
            "A lot on your bench: what arrived, what the standard says, what you see. Decide, name the defect, and write the NCR line in English.",
            "لوط على ترابيزتك: إيه اللي وصل، المواصفة بتقول إيه، وإنت شايف إيه. قرر، سمّي العيب، واكتب سطر الـNCR بالإنجليزي.",
            SectionState.LIVE, "inspect",
        ),
        PlanSection(
            "report", 5, "Report",
            "التقرير",
            "A month of numbers: rank by defect rate, name the supplier, the material and the defect, then say the action in two or three sentences.",
            "شهر أرقام: رتّب بالمعدل، سمّي المورد والمادة والعيب، وقول الإجراء في جملتين أو تلاتة.",
            SectionState.LIVE, "monthly-report",
        ),
        PlanSection(
            "reference", 6, "Reference",
            "المرجع",
            "Your own sheets for the desk: the AQL table, the defect classes and their names, the NCR flow, and the 8D with its evidence.",
            "أوراقك على الترابيزة: جدول الـAQL، فئات العيوب وأسماؤها، مسار الـNCR، والـ8D بدليله.",
            SectionState.LIVE, "reference",
        ),
        PlanSection(
            "learn", 7, "Learn",
            "تعلّم",
            "The English path you already have, folded into one place, ten minutes a day.",
            "مسار الإنجليزي اللي موجود، مطوي جوه مكان واحد، عشر دقايق في اليوم.",
            SectionState.LIVE, "learn",
        ),
        PlanSection(
            "progress", 8, "Progress",
            "تقدّمك",
            "Small: the streak, what moved, and the next step.",
            "صغير: الستريك، وإيه اللي اتحرك، والخطوة الجاية.",
            SectionState.LIVE, "progress",
        ),
    )

fun planSection(key: String): PlanSection? = PLAN_SECTIONS.firstOrNull { it.key == key }

/** Today's decision: one English sentence, plus the section it belongs to. */
data class TodayDecision(
    val sentence: String,
    val sectionKey: String,
    val openActivities: Int = 0,
    val totalActivities: Int = 0,
    val plannedMinutes: Int = 0,
    val dueCards: Int = 0,
    val sentenceAr: String = "",
)

/**
 * Turns the data the app really has (today's plan, due cards, the assessment state) into the
 * single decision the Today screen opens on. Pure, so the wording is testable without a server.
 */
object TodayBrief {
    fun decide(
        plan: JSONObject?,
        analytics: JSONObject?,
        planMissing: Boolean,
        planUnavailable: Boolean,
        signedOut: Boolean = false,
        localFinished: Int = 0,
    ): TodayDecision {
        if (signedOut && localFinished > 0)
            return TodayDecision(
                if (localFinished == 1)
                    "Today's decision: you finished 1 lesson on this phone, so sign in to save it or keep going as a guest."
                else
                    "Today's decision: you finished $localFinished lessons on this phone, so sign in to save them or keep going as a guest.",
                "learn", 0, 0, 0, 0,
                sentenceAr = if (localFinished == 1)
                    "قرار النهاردة: خلصت درس واحد على الموبايل ده، سجل دخول عشان تحفظه أو كمل كضيف."
                else
                    "قرار النهاردة: خلصت $localFinished دروس على الموبايل ده، سجل دخول عشان تحفظهم أو كمل كضيف.",
            )
        if (signedOut)
            return TodayDecision(
                "Today's decision: no account needed, so open the section your next shift needs and everything you do stays on this phone.",
                "learn", 0, 0, 0, 0,
                sentenceAr = "قرار النهاردة: مفيش حساب مطلوب، افتح القسم اللي شغلك محتاجه وكل حاجة بتعملها بتفضل على الموبايل.",
            )
        val activities = plan?.a("activities")?.objects() ?: emptyList()
        val due =
            (plan?.opt("due_cards") as? Number)?.toInt()
                ?: (analytics?.optJSONObject("cards")?.opt("due") as? Number)?.toInt()
                ?: 0
        val planned =
            (plan?.opt("target_minutes") as? Number)?.toInt()
                ?: activities.sumOf { (it.opt("planned_minutes") as? Number)?.toInt() ?: 0 }

        if (planUnavailable)
            return TodayDecision(
                "Today's decision is on hold until the plan loads: reconnect, and this line fills in from your saved copy.",
                "today", 0, 0, planned, due,
            )
        if (planMissing || plan == null)
            return TodayDecision(
                "Today's decision: finish the assessment, so tomorrow's line knows what to tell you.",
                "progress", 0, 0, planned, due,
            )

        val open = activities.filter { it.s("status") != "done" && it.s("status") != "skipped" }
        if (open.isNotEmpty()) {
            val top =
                open.sortedWith(
                    compareByDescending<JSONObject> { (it.opt("planned_minutes") as? Number)?.toInt() ?: 0 }
                        .thenBy { it.s("kind") }
                ).first()
            val skill = skillWord(top.s("kind"))
            val minutes = (top.opt("planned_minutes") as? Number)?.toInt() ?: 0
            val rest = open.size - 1
            val sentence =
                when {
                    rest <= 0 ->
                        "Today's decision: start with $skill for ${minutesText(minutes)}, the last thing your plan asks for today."
                    rest == 1 ->
                        "Today's decision: start with $skill for ${minutesText(minutes)}, then clear the 1 activity still open."
                    else ->
                        "Today's decision: start with $skill for ${minutesText(minutes)}, then clear the $rest activities still open."
                }
            return TodayDecision(sentence, "learn", open.size, activities.size, planned, due)
        }
        if (due > 0)
            return TodayDecision(
                "Today's decision: close the day on $due due cards, since the plan itself is already done.",
                "learn", 0, activities.size, planned, due,
            )
        return TodayDecision(
            "Today's decision: stop here, nothing is due and the plan is complete.",
            "progress", 0, activities.size, planned, due,
        )
    }

    private fun minutesText(minutes: Int) = if (minutes == 1) "1 minute" else "$minutes minutes"

    private fun skillWord(kind: String) =
        when (kind) {
            "business_communication" -> "business communication"
            "quality_terminology" -> "quality vocabulary"
            "" -> "your plan"
            else -> kind.replace('_', ' ')
        }
}
