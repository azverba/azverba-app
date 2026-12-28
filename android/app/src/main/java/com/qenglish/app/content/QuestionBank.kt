package com.qenglish.app.content

/**
 * The one question bank.
 *
 * Every question the app asks lives here and nowhere else: the typed interview, the six-question
 * mock and the fifteen-minute spoken interview all read from this table, so a role is added or a
 * question is fixed in one place. Nothing here touches Android, the screen or the store: it is a
 * table plus a few lookups.
 */

/** One element a quality interviewer listens for, and the words that show he said it. */
data class RubricPoint(val label: String, val words: List<String>)

/** The three ways a question is used, so a consumer can pick only the rows it needs. */
object QuestionKind {
    const val OPENING = "opening"
    const val QUESTION = "question"
    const val FOLLOW_UP = "follow-up"
}

/**
 * One question, wherever it is asked. [role] is the job track (iqc, sqe, qm, 8d, gulf), [thread] the
 * theme the fifteen-minute interview can circle back to, and [kind] how it is used.
 */
data class Question(
    val id: String,
    val role: String,
    val thread: String,
    val text: String,
    val points: List<RubricPoint>,
    val kind: String = QuestionKind.QUESTION,
    val minutes: Int = 2,
) {
    /** The label the typed interview shows on the chip, for example IQC or SQE. */
    val track: String get() = QuestionBank.track(role)
}

object QuestionBank {

    private fun q(
        id: String,
        role: String,
        thread: String,
        text: String,
        vararg points: Pair<String, List<String>>,
        kind: String = QuestionKind.QUESTION,
    ): Question = Question(id, role, thread, text, points.map { RubricPoint(it.first, it.second) }, kind)

    private val iqc =
        listOf(
            q(
                "iqc-open", "iqc", "docs",
                "It is 7:40 in the morning and a truck is at your gate. Walk me through your first ten minutes.",
                "checks the documents first" to listOf("invoice", "packing list", "certificate", "coa", "documents", "paperwork"),
                "names the sampling plan" to listOf("aql", "sampling", "sample", "iso 2859", "inspection level"),
                "separates the defect classes" to listOf("critical", "major", "minor", "class"),
                "records the result" to listOf("record", "log", "report", "system", "form"),
            ),
            q(
                "iqc-sample", "iqc", "sampling",
                "How do you decide how many units to inspect when a lot arrives?",
                "names the sampling plan" to listOf("aql", "sampling plan", "iso 2859", "sample size", "inspection level"),
                "says what the lot size does to the sample" to listOf("lot size", "batch", "quantity", "units"),
                "separates critical from major and minor" to listOf("critical", "major", "minor", "class"),
                "says the lot status while he inspects" to listOf("hold", "quarantine", "pending", "not released"),
            ),
            q(
                "iqc-repeat", "iqc", "supplier",
                "The same scratch comes back three lots in a row from one supplier. What do you do?",
                "contains the lot first" to listOf("contain", "hold", "quarantine", "sort", "stop"),
                "asks for the root cause" to listOf("root cause", "8d", "why", "corrective", "action plan"),
                "puts a number on the rate" to listOf("ppm", "%", "pieces", "lots", "rate"),
                "verifies the fix" to listOf("verify", "effectiveness", "re-inspect", "three lots", "trend"),
            ),
            q(
                "iqc-cost", "iqc", "cost",
                "Your manager says stopping the line costs money. What do you tell him?",
                "puts a cost or a number on it" to listOf("cost", "money", "egp", "usd", "per hour", "%", "ppm"),
                "compares the risk" to listOf("escape", "customer", "risk", "warranty", "recall"),
                "offers a decision, not a complaint" to listOf("i recommend", "i propose", "we can", "sort", "rework", "deviation"),
                "says who decides" to listOf("manager", "quality manager", "plant", "customer", "approved"),
            ),
            q(
                "iqc-ncr", "iqc", "docs",
                "Write me the NCR for that lot, out loud. What goes in it?",
                "identifies the lot and the part" to listOf("lot", "part", "model", "supplier", "date"),
                "states the defect against the standard" to listOf("against", "spec", "limit", "drawing", "wi", "standard"),
                "says the disposition" to listOf("reject", "return", "sort", "rework", "use as is", "deviation"),
                "says who signs it" to listOf("sign", "approve", "manager", "engineer"),
            ),
            q(
                "iqc-data", "iqc", "data",
                "How do you know your inspection is actually catching anything?",
                "names a measure" to listOf("escape", "ppm", "defect rate", "first pass", "trend", "data"),
                "says where the data comes from" to listOf("report", "system", "excel", "power bi", "record"),
                "compares over time" to listOf("month", "week", "trend", "before", "after"),
                "acts on it" to listOf("change", "increase the sample", "audit", "training", "supplier"),
            ),
            q(
                "iqc-audit", "iqc", "audit",
                "An auditor asks you to prove your measurement is trustworthy. What do you show?",
                "names calibration" to listOf("calibration", "calibrated", "certificate", "due date"),
                "names the method" to listOf("wi", "procedure", "work instruction", "method", "standard"),
                "names the record" to listOf("record", "log", "sheet", "system"),
                "says what happens when it is out" to listOf("quarantine", "re-measure", "re-inspect", "recall", "hold"),
            ),
            q(
                "iqc-shift", "iqc", "team",
                "You have seven technicians and three lines. How do you run the shift?",
                "plans the work" to listOf("plan", "priority", "schedule", "start of shift", "briefing"),
                "says how he checks them" to listOf("check", "audit", "verify", "spot check", "review"),
                "says what he does about a mistake" to listOf("retrain", "correct", "coach", "escalate", "re-inspect"),
                "puts a number on the load" to listOf("lots", "pieces", "per day", "per shift", "%"),
            ),
            q(
                "iqc-newmodel", "iqc", "docs",
                "A new model arrives with no approved first sample. What do you do?",
                "stops it" to listOf("stop", "hold", "not accept", "quarantine"),
                "names what is missing" to listOf("first sample", "approval", "drawing", "spec", "ppap", "sample"),
                "escalates" to listOf("escalate", "tell", "manager", "engineering", "project"),
                "records the decision" to listOf("record", "ncr", "email", "report", "deviation"),
            ),
            q(
                "iqc-why", "iqc", "why",
                "Why this plant, and why incoming inspection, out of everything you could do?",
                "a reason about the work" to listOf("inspection", "supplier", "quality", "line", "product"),
                "what he brings" to listOf("experience", "years", "i can", "i bring", "my strength"),
                "where he wants to go" to listOf("senior", "engineer", "manager", "two years", "grow"),
                "says it with a number" to listOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9"),
            ),
        )

    private val sqe =
        listOf(
            q(
                "sqe-open", "sqe", "supplier",
                "Tell me about the supplier you had to push hardest. What was the problem and what did you do?",
                "names the defect and the part" to listOf("defect", "scratch", "dent", "label", "pcba", "cover", "frame"),
                "puts a number on it" to listOf("%", "ppm", "rate", "per lot", "pieces", "lots"),
                "says what he asked for" to listOf("root cause", "8d", "corrective", "containment", "action plan"),
                "says how he verified it" to listOf("verify", "check", "audit", "re-inspect", "follow up", "effectiveness"),
            ),
            q(
                "sqe-audit", "sqe", "audit",
                "You are auditing a supplier on Monday. What do you prepare, and what makes you refuse to sign?",
                "prepares before he goes" to listOf("checklist", "last audit", "findings", "history", "plan"),
                "names the finding" to listOf("finding", "nonconformity", "ncr", "observation", "clause"),
                "asks for evidence" to listOf("evidence", "photo", "record", "certificate", "calibration", "training"),
                "sets a deadline" to listOf("date", "days", "week", "deadline"),
            ),
            q(
                "sqe-8d", "sqe", "rootcause",
                "The supplier sends you an 8D that says human error. What do you do with it?",
                "rejects the cause" to listOf("reject", "not accept", "send it back", "not enough", "again"),
                "asks for the why chain" to listOf("5 why", "five why", "why", "fishbone", "ishikawa"),
                "separates occurrence from escape" to listOf("occurrence", "escape", "detection", "why it escaped"),
                "asks for proof of the fix" to listOf("verify", "effectiveness", "trial", "three lots", "data"),
            ),
            q(
                "sqe-cost", "sqe", "cost",
                "Purchasing wants to move the part to a cheaper supplier. What is your answer?",
                "puts numbers on the risk" to listOf("cost", "ppm", "scrap", "sort", "rework", "egp", "usd", "%"),
                "says what he would check first" to listOf("capability", "audit", "sample", "trial", "first sample", "process"),
                "offers a condition" to listOf("if", "only if", "condition", "trial run", "approval"),
                "says who decides" to listOf("purchasing", "manager", "committee", "plant", "customer"),
            ),
            q(
                "sqe-capability", "sqe", "data",
                "How do you tell whether a supplier's process is capable, not just lucky?",
                "names a capability measure" to listOf("cpk", "ppk", "cp", "sigma", "capability"),
                "says what data he wants" to listOf("data", "measurements", "30 pieces", "sample", "control chart"),
                "says what he does with a low number" to listOf("improve", "action", "reject", "100%", "sort"),
                "says how he follows up" to listOf("month", "trend", "audit", "review", "next lots"),
            ),
            q(
                "sqe-repeat", "sqe", "containment",
                "A defect escapes to the customer from a supplier part. What is the first hour?",
                "contains at the customer" to listOf("customer", "stock", "transit", "sort", "100%", "screen"),
                "contains in house" to listOf("line", "warehouse", "wip", "hold", "quarantine"),
                "names who he tells" to listOf("tell", "inform", "manager", "customer", "purchasing", "supplier"),
                "says how he knows it worked" to listOf("no more", "zero", "verified", "next lots", "checked"),
            ),
            q(
                "sqe-team", "sqe", "team",
                "You said \"we\" a lot. What did you do yourself in the last supplier problem?",
                "his own action" to listOf("i checked", "i asked", "i stopped", "i wrote", "i measured", "i decided"),
                "the decision he made" to listOf("i decided", "i rejected", "i approved", "i signed", "i chose"),
                "who he moved" to listOf("i told", "i asked the", "i convinced", "i escalated"),
                "the result he owns" to listOf("result", "closed", "reduced", "zero", "no repeat"),
            ),
            q(
                "sqe-data", "sqe", "data",
                "Give me the numbers: what was the defect rate before, what is it now, and over what period?",
                "the before" to listOf("before", "was", "%", "ppm", "pieces", "per lot"),
                "the after" to listOf("after", "now", "went to", "down to", "reduced to", "zero"),
                "the period" to listOf("month", "week", "year", "lots", "days", "quarter"),
                "how it was measured" to listOf("measured", "counted", "report", "system", "inspection", "data"),
            ),
            q(
                "sqe-development", "sqe", "supplier",
                "What does a good supplier look like in a year, and what do you do to get them there?",
                "a concrete target" to listOf("ppm", "%", "zero", "on time", "audit score", "capability"),
                "a plan" to listOf("plan", "training", "audit", "review", "meeting", "improvement"),
                "his role in it" to listOf("i run", "i lead", "i review", "i train", "i follow"),
                "how he measures it" to listOf("measure", "kpi", "monthly", "score", "data"),
            ),
            q(
                "sqe-why", "sqe", "why",
                "Why supplier quality, and why in an electronics plant?",
                "a reason about the work" to listOf("supplier", "quality", "electronics", "pcba", "plant", "line"),
                "what he brings" to listOf("experience", "years", "i can", "i bring", "audit", "iqc"),
                "where he wants to go" to listOf("manager", "lead", "senior", "two years", "grow"),
                "a number" to listOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9"),
            ),
        )

    private val qm =
        listOf(
            q(
                "qm-open", "qm", "team",
                "You are the quality manager of this plant. What are the first three things you change?",
                "names three concrete things" to listOf("first", "second", "third", "1", "2", "3"),
                "says why each one" to listOf("because", "why", "the reason", "cost", "escape", "repeat"),
                "puts a number on the problem" to listOf("ppm", "%", "cost", "pieces", "per month", "lots"),
                "says how he would know it worked" to listOf("measure", "kpi", "trend", "month", "data"),
            ),
            q(
                "qm-capa", "qm", "corrective",
                "A CAPA has been open for three months. What do you do?",
                "asks for the real cause" to listOf("root cause", "why", "occurrence", "escape"),
                "sets a deadline and an owner" to listOf("owner", "date", "deadline", "responsible", "week"),
                "checks effectiveness" to listOf("effectiveness", "verify", "trend", "no repeat", "audit"),
                "escalates or closes" to listOf("escalate", "close", "review", "meeting", "decision"),
            ),
            q(
                "qm-cost", "qm", "cost",
                "The plant manager asks you to cut the quality budget by twenty percent. What do you say?",
                "puts quality in money" to listOf("cost of quality", "scrap", "rework", "warranty", "recall", "egp", "usd"),
                "protects what matters" to listOf("inspection", "calibration", "audit", "training", "customer"),
                "offers a trade" to listOf("if we", "instead", "risk", "i propose", "we can"),
                "says who owns the risk" to listOf("manager", "plant", "customer", "approved", "decision"),
            ),
            q(
                "qm-escape", "qm", "containment",
                "A customer complaint lands on your desk this morning. Take me through your day.",
                "contains immediately" to listOf("contain", "sort", "customer", "stock", "stop"),
                "investigates the escape" to listOf("escape", "detection", "why we did not catch", "inspection"),
                "communicates" to listOf("tell", "customer", "8d", "report", "update"),
                "closes with proof" to listOf("verify", "effectiveness", "trend", "audit", "no repeat"),
            ),
            q(
                "qm-audit", "qm", "audit",
                "An ISO auditor is coming in two weeks. What do you fix first?",
                "names the weak clause" to listOf("clause", "finding", "nonconformity", "last audit", "open"),
                "prepares the records" to listOf("record", "evidence", "document", "log", "file"),
                "checks the floor" to listOf("floor", "line", "audit", "walk", "check"),
                "says what he will not fake" to listOf("not fake", "honest", "we fix", "real", "cannot"),
            ),
            q(
                "qm-team", "qm", "team",
                "One of your engineers keeps missing deadlines. How do you handle it?",
                "talks to him first" to listOf("talk", "meeting", "one to one", "ask", "understand"),
                "names the standard" to listOf("expect", "deadline", "standard", "clear", "plan"),
                "supports or escalates" to listOf("train", "support", "help", "escalate", "hr"),
                "follows up" to listOf("follow", "check", "week", "review"),
            ),
            q(
                "qm-data", "qm", "data",
                "Show me how you would report quality to the plant manager in one page.",
                "names the measures" to listOf("ppm", "scrap", "cost", "complaints", "first pass", "on time"),
                "compares to target" to listOf("target", "against", "vs", "before", "trend"),
                "names the top problem" to listOf("top", "biggest", "main", "priority"),
                "names the action" to listOf("action", "plan", "owner", "date", "next step"),
            ),
            q(
                "qm-decision", "qm", "pressure",
                "Production wants to ship a lot you are not sure about. The truck is waiting. What do you do?",
                "makes a decision" to listOf("i decide", "i stop", "i hold", "i release", "i sign"),
                "names the evidence he needs" to listOf("data", "test", "sample", "record", "measure"),
                "manages the pressure" to listOf("explain", "risk", "manager", "document", "deviation"),
                "owns the consequence" to listOf("responsible", "i own", "accountable", "customer"),
            ),
            q(
                "qm-why", "qm", "why",
                "Why should this plant make you its quality manager?",
                "his experience" to listOf("years", "experience", "i led", "i ran", "supplier", "audit"),
                "a result with a number" to listOf("ppm", "%", "reduced", "zero", "cost"),
                "how he leads" to listOf("team", "technicians", "train", "coach", "lead"),
                "what he would do first" to listOf("first", "start", "week", "plan"),
            ),
        )

    private val gulf =
        listOf(
            q(
                "gulf-open", "gulf", "why",
                "Why do you want to move to the Gulf, and why now?",
                "a reason about the work" to listOf("plant", "factory", "quality", "line", "industry", "career"),
                "what he brings" to listOf("experience", "years", "i can", "i bring", "my strength"),
                "shows the move is thought through" to listOf("visa", "notice", "relocate", "family", "plan", "ready"),
                "where he wants to be in a few years" to listOf("two years", "three years", "senior", "lead", "grow"),
            ),
            q(
                "gulf-plant", "gulf", "why",
                "What do you know about how we run quality here, and what would you do in your first month?",
                "knows something real" to listOf("iso", "iatf", "customer", "audit", "line", "product"),
                "a first-month plan" to listOf("first week", "first month", "learn", "walk the line", "meet"),
                "asks a good question" to listOf("how do you", "what is your", "which", "tell me"),
                "a number or a target" to listOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9"),
            ),
            q(
                "gulf-notice", "gulf", "pressure",
                "You have one month of notice. What do you finish before you leave?",
                "hands over properly" to listOf("handover", "document", "train", "write", "close"),
                "closes open actions" to listOf("capa", "ncr", "8d", "open", "close"),
                "leaves records" to listOf("record", "file", "system", "data"),
                "says it plainly" to listOf("i will", "i finish", "before i leave", "last day"),
            ),
            q(
                "gulf-language", "gulf", "language",
                "Your English is not perfect. What do you say when an interviewer raises it?",
                "owns it" to listOf("i am improving", "i practice", "every day", "course", "learn"),
                "shows evidence" to listOf("i write", "i speak", "i present", "report", "meeting"),
                "turns it to work" to listOf("my work", "technical", "quality", "documents", "supplier"),
                "stays confident" to listOf("i can", "i will", "confident", "ready"),
            ),
            q(
                "gulf-relocate", "gulf", "why",
                "Relocating is hard on a family. How have you planned it?",
                "names the practical steps" to listOf("visa", "housing", "school", "family", "ticket"),
                "names the timeline" to listOf("month", "week", "when", "after", "start"),
                "names the support" to listOf("family", "wife", "parents", "support", "agree"),
                "names the risk" to listOf("risk", "if", "backup", "plan b", "save"),
            ),
            q(
                "gulf-salary", "gulf", "cost",
                "What salary are you expecting, and what do you bring for it?",
                "a number" to listOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9"),
                "the currency and the basis" to listOf("sar", "aed", "qar", "per month", "package", "total"),
                "what he brings" to listOf("experience", "supplier", "audit", "ppm", "team", "iqc"),
                "stays flexible" to listOf("negotiable", "depends", "package", "open", "discuss"),
            ),
            q(
                "gulf-team", "gulf", "team",
                "You will work with people from four countries. Tell me how you handle a disagreement.",
                "names a real situation" to listOf("when", "once", "lot", "line", "supplier", "meeting"),
                "listens first" to listOf("listen", "understand", "ask", "first"),
                "uses data" to listOf("data", "evidence", "record", "measure", "standard"),
                "keeps the relationship" to listOf("respect", "calm", "explain", "agree", "together"),
            ),
            q(
                "gulf-gap", "gulf", "growth",
                "Where are you weak as an engineer, and what are you doing about it this month?",
                "names a real weakness" to listOf("english", "data", "power bi", "presentation", "writing", "speaking"),
                "says what he is doing" to listOf("practice", "course", "every day", "app", "study"),
                "puts a date on it" to listOf("month", "week", "by", "this year"),
                "does not hide" to listOf("i am", "i need", "i want", "honest"),
            ),
            q(
                "gulf-question", "gulf", "why",
                "What questions do you have for me?",
                "asks about the work" to listOf("team", "line", "product", "customer", "audit", "quality"),
                "asks about success" to listOf("success", "first six months", "expect", "kpi", "target"),
                "asks about the process" to listOf("next step", "process", "when", "visa", "start"),
                "asks something specific" to listOf("how do you", "what is", "which", "why"),
            ),
        )

    // ------------------------------------------ the questions only the typed list shows

    private val extra =
        listOf(
        q(
            "ncr-write", "iqc", "docs",
            "Tell me how you write an NCR that nobody can argue with.",
            "states part, lot and quantity" to listOf("part", "lot", "quantity", "serial"),
            "describes the defect in measurable terms" to listOf("mm", "measure", "spec", "tolerance", "dimension", "visual"),
            "names the requirement it breaks" to listOf("spec", "requirement", "drawing", "standard", "wi", "work instruction"),
            "separates fact from suspicion" to listOf("fact", "evidence", "not verified", "suspect", "hypothesis"),
        ),
        q(
            "sqe-supplier-day", "sqe", "supplier",
            "Walk me through a normal week as a supplier quality engineer.",
            "incoming and line issues" to listOf("incoming", "iqc", "line", "reject", "defect"),
            "supplier follow-up" to listOf("supplier", "vendor", "follow up", "call", "audit"),
            "data and reports" to listOf("report", "data", "rate", "pareto", "ppm", "trend"),
            "something with a deadline" to listOf("deadline", "weekly", "monthly", "review", "meeting"),
        ),
        q(
            "sqe-mixed-stock", "sqe", "audit",
            "You find a supplier storing conforming and rejected material together. How do you handle it?",
            "stops the mix-up on the spot" to listOf("segregate", "separate", "identify", "label", "stop"),
            "raises it as a finding" to listOf("finding", "ncr", "audit report", "nonconformity", "observation"),
            "asks for a containment and a date" to listOf("contain", "corrective", "date", "deadline", "action"),
            "checks the stock already shipped" to listOf("shipped", "traceab", "affected", "customer", "stock"),
        ),
        q(
            "sqe-ppap", "sqe", "firstsample",
            "What do you check before you approve a PPAP?",
            "the dimensional report" to listOf("dimensional", "layout", "measurement", "report"),
            "the material and performance results" to listOf("material", "performance", "test", "certificate"),
            "the process controls" to listOf("control plan", "pfmea", "fmea", "process flow", "msa"),
            "the sample comes from a real run" to listOf("production run", "actual", "real", "significant", "same process"),
        ),
        q(
            "8d-close", "8d", "corrective",
            "Tell me about an 8D you closed. What was hard about it?",
            "names the defect and where it was found" to listOf("defect", "found", "incoming", "line", "customer"),
            "says what contained it" to listOf("contain", "sort", "100%", "hold", "segregate"),
            "gives a root cause you verified" to listOf("root cause", "verified", "test", "confirmed", "cause"),
            "says how you proved the fix worked" to listOf("effectiveness", "verify", "next lots", "monitor", "closed"),
            "names the hard part honestly" to listOf("hard", "difficult", "delay", "push back", "argument", "took"),
        ),
        q(
            "capa-argue", "8d", "pressure",
            "A supplier disagrees with your NCR. What do you say to them?",
            "goes back to the evidence" to listOf("evidence", "photo", "measure", "sample", "data", "record"),
            "restates the requirement" to listOf("spec", "drawing", "standard", "requirement", "agreed"),
            "offers a joint check" to listOf("joint", "together", "visit", "review", "re-measure", "recheck"),
            "keeps the decision rule" to listOf("still", "hold", "reject", "decision", "escalat", "manager"),
        ),
        q(
            "gulf-family", "gulf", "why",
            "Why do you want to work in the Gulf, and when could you start?",
            "gives a work reason, not only money" to listOf("manufacturing", "plant", "factory", "industry", "quality", "standards"),
            "says something concrete about the move" to listOf("relocat", "visa", "sponsor", "notice period", "ready to move", "start"),
            "states his notice period honestly" to listOf("notice", "weeks", "month", "immediately", "days"),
        ),
        q(
            "gulf-english", "gulf", "language",
            "Your English is not your first language. How do you handle a supplier call in English?",
            "says what he does in practice" to listOf("prepare", "notes", "agenda", "email first", "written"),
            "names a real habit" to listOf("before the call", "confirm", "summar", "minutes", "follow up"),
            "is honest about the gap" to listOf("still learning", "improve", "practice", "working on"),
        ),
        q(
            "iqc-report-rate", "iqc", "data",
            "Show me how you would report defect rate for a supplier over a month.",
            "defines the denominator" to listOf("inspected", "received", "quantity", "total", "lot"),
            "gives the rate in ppm or percent" to listOf("ppm", "percent", "%", "rate"),
            "separates defect types" to listOf("pareto", "type", "category", "top", "defect"),
            "ends with an action" to listOf("action", "improve", "target", "next step", "plan"),
        ),
        q(
            "iqc-pressure", "iqc", "pressure",
            "Production needs the lot released today and inspection is not finished. What do you do?",
            "does not release unchecked material" to listOf("cannot release", "not release", "hold", "until", "no"),
            "offers a way forward" to listOf("partial", "priority", "extra inspector", "overtime", "sample faster", "plan"),
            "gets the decision recorded" to listOf("record", "email", "approval", "sign", "document", "manager"),
        ),
        q(
            "iqc-record", "iqc", "docs",
            "What do you write on the inspection record, and why does it matter a year later?",
            "part, lot and quantity" to listOf("part", "lot", "quantity", "date"),
            "the plan and the sample" to listOf("aql", "sample", "level", "plan"),
            "the result and the disposition" to listOf("result", "accept", "reject", "hold", "disposition"),
            "who signed and when" to listOf("sign", "name", "date", "who"),
            "the evidence behind it" to listOf("photo", "measurement", "data", "evidence", "record"),
        ),
        q(
            "iqc-new-supplier", "iqc", "supplier",
            "A new supplier sends its first lot. What is different about how you inspect it?",
            "checks the documents" to listOf("certificate", "coc", "rohs", "ppap", "document"),
            "first article, not only the sample" to listOf("first article", "full dimensional", "layout", "all dimensions"),
            "keeps the same plan for the rest" to listOf("aql", "same plan", "sample", "level"),
            "watches the next lots" to listOf("next lots", "monitor", "trend", "following"),
            "raises findings early" to listOf("escalat", "early", "report", "meeting", "ncr"),
        ),
        q(
            "sqe-rate-doubles", "sqe", "data",
            "A supplier's defect rate doubles in one month. What do you check first?",
            "checks the data before the supplier" to listOf("data", "denominator", "same defect", "count", "verify"),
            "looks for a process change" to listOf("change", "material", "staff", "tool", "shift", "new"),
            "confirms containment is in place" to listOf("contain", "sort", "hold", "segregat"),
            "separates incoming from line defects" to listOf("incoming", "line", "iqc", "where"),
            "agrees a plan with a date" to listOf("plan", "date", "owner", "deadline"),
        ),
        q(
            "sqe-first-audit", "sqe", "audit",
            "How do you plan an audit of a supplier you have never visited?",
            "sets the scope and the criteria" to listOf("scope", "criteria", "standard", "iso 9001", "checklist"),
            "reads their history first" to listOf("ncr", "history", "defects", "data", "previous"),
            "sends the agenda and the document list" to listOf("agenda", "documents", "request", "before"),
            "names the team and the roles" to listOf("team", "auditor", "who", "roles"),
            "closes with findings and dates" to listOf("finding", "closing", "date", "action"),
        ),
        q(
            "8d-escape", "8d", "containment",
            "Your 8D fixed the cause, but the same defect still reached the customer. What went wrong?",
            "the escape point was not fixed" to listOf("escape", "detection", "inspection", "not caught"),
            "containment was not verified" to listOf("contain", "verify", "sort", "scope"),
            "the control plan did not change" to listOf("control plan", "pfmea", "wi", "document"),
            "effectiveness was never proven" to listOf("effectiveness", "evidence", "data", "lots"),
            "nobody told the customer in time" to listOf("customer", "inform", "notify", "communicat"),
        ),
        q(
            "8d-repeat", "8d", "corrective",
            "A defect you closed comes back six months later. What do you do?",
            "reopens it with the data" to listOf("reopen", "data", "compare", "record"),
            "checks whether the system change held" to listOf("d7", "system", "document", "control plan", "held"),
            "confirms it is the same cause" to listOf("same cause", "root cause", "verify", "test"),
            "re-audits the process" to listOf("audit", "process", "check", "walk"),
            "escalates the repeat" to listOf("escalat", "manager", "review", "meeting"),
        ),
        q(
            "gulf-line-language", "gulf", "language",
            "You join a Gulf plant and the line speaks a different Arabic from yours. How do you work with them?",
            "English is the work language" to listOf("english", "work language", "documented"),
            "keeps instructions simple" to listOf("simple", "short", "clear", "one step"),
            "checks understanding" to listOf("confirm", "repeat back", "ask", "understand"),
            "learns their words" to listOf("learn", "their terms", "listen", "respect"),
        ),
        q(
            "gulf-why-you", "gulf", "why",
            "Why should we hire you over someone with more years?",
            "gives evidence, not adjectives" to listOf("closed", "data", "reduced", "rate", "example"),
            "names what he does well" to listOf("iqc", "supplier", "inspection", "ncr", "8d"),
            "says English is for the supplier calls" to listOf("english", "email", "call", "meeting"),
            "is honest about the gap" to listOf("learning", "still", "working on", "improve"),
        ),
        )


    // ------------------------------------------------------------- mock openings

    private val openings =
        listOf(
        q(
            "open-iqc", "iqc", "story",
            "Let us start with your day. A lot arrives at your station. What do you do in the first ten minutes?",
            "checks the documents first" to listOf("invoice", "packing list", "certificate", "coa", "documents", "paperwork"),
            "names the sampling plan" to listOf("aql", "sampling", "sample", "iso 2859", "inspection level"),
            "separates the defect classes" to listOf("critical", "major", "minor", "class"),
            "records the result" to listOf("record", "log", "report", "system", "form", "wi-qa"),
            kind = QuestionKind.OPENING,
        ),
        q(
            "open-sqe", "sqe", "story",
            "Tell me about the supplier you had to push hardest. What was the problem, and what did you do?",
            "names the defect and the part" to listOf("defect", "scratch", "dent", "label", "pcba", "cover", "frame"),
            "puts a number on it" to listOf("%", "ppm", "rate", "per lot", "pieces", "lots"),
            "says what he asked them for" to listOf("root cause", "8d", "corrective", "containment", "action plan"),
            "says how he verified it" to listOf("verify", "check", "audit", "re-inspect", "follow up", "effectiveness"),
            kind = QuestionKind.OPENING,
        ),
        q(
            "open-8d", "8d", "story",
            "You have an 8D open on a scratch on the painted cover. Walk me through it, from containment to closure.",
            "contains before anything else" to listOf("contain", "quarantine", "hold", "sort", "stop"),
            "separates the causes" to listOf("root cause", "why", "occurrence", "escape", "detection"),
            "names the corrective action" to listOf("corrective", "change the process", "fixture", "parameter", "training"),
            "proves closure" to listOf("verify", "effectiveness", "trend", "three lots", "no repeat", "audit"),
            kind = QuestionKind.OPENING,
        ),
        q(
            "open-gulf", "gulf", "story",
            "Why do you want to move to the Gulf, and why now?",
            "gives a reason about the work" to listOf("plant", "factory", "quality", "line", "industry", "career"),
            "says what he brings" to listOf("experience", "years", "i can", "i bring", "my strength"),
            "shows the move is thought through" to listOf("visa", "notice", "relocate", "family", "plan", "ready"),
            "says where he wants to be in a few years" to listOf("two years", "three years", "senior", "lead", "grow", "develop"),
            kind = QuestionKind.OPENING,
        ),
        )


    // ------------------------------------------------ follow-ups, asked inside a session

    private val followUps =
        listOf(
        q(
            "fu-short", "*", "story",
            "That is thin for an interview. Give me the situation, what you did, and the result.",
            "the situation" to listOf("lot", "line", "supplier", "customer", "audit", "when"),
            "what he did" to listOf("i checked", "i asked", "i stopped", "i wrote", "i called", "i measured", "i held"),
            "the result" to listOf("result", "so we", "after that", "closed", "reduced", "zero", "no repeat"),
            kind = QuestionKind.FOLLOW_UP,
        ),
        q(
            "fu-8d-step", "*", "corrective",
            "You said 8D. Which step did you own yourself, and what evidence did you keep for it?",
            "names the step he owned" to listOf("d3", "d4", "d5", "d6", "d7", "step", "containment step", "root cause step"),
            "names the evidence" to listOf("photo", "record", "report", "data", "measurement", "checklist", "evidence"),
            "says who did the rest" to listOf("team", "owner", "responsible", "process engineer", "production", "supplier"),
            "says how closure was checked" to listOf("verify", "effectiveness", "audit", "three lots", "trend", "no repeat"),
            kind = QuestionKind.FOLLOW_UP,
        ),
        q(
            "fu-sampling-number", "*", "sampling",
            "What sample size did that plan give you for that lot, and what was the lot doing while you inspected it?",
            "a sample size or a level" to listOf("pieces", "units", "sample size", "level ii", "level 2", "letters", "code"),
            "the AQL behind it" to listOf("aql", "0.65", "1.0", "2.5"),
            "the lot status" to listOf("hold", "quarantine", "pending", "not released", "on hold"),
            "the decision rule" to listOf("accept", "reject", "ac", "re", "zero defects", "critical"),
            kind = QuestionKind.FOLLOW_UP,
        ),
        q(
            "fu-audit-finding", "*", "audit",
            "What was the one finding you would not sign off, and what did they have to show you before you closed it?",
            "names the finding" to listOf("finding", "nonconformity", "ncr", "observation", "clause"),
            "what they had to show" to listOf("evidence", "photo", "record", "certificate", "calibration", "training record"),
            "a deadline" to listOf("date", "days", "week", "deadline", "by "),
            "how he verified the fix" to listOf("verify", "follow up", "re-audit", "checked again", "closed after"),
            kind = QuestionKind.FOLLOW_UP,
        ),
        q(
            "fu-containment", "*", "containment",
            "What did containment look like on the line, hour by hour?",
            "what was stopped or sorted" to listOf("stopped", "sorted", "100%", "screened", "segregated", "pulled"),
            "where it was done" to listOf("line", "stock", "warehouse", "wip", "customer", "in transit"),
            "who did it" to listOf("inspector", "operator", "team", "i did", "we did"),
            "how he knew it worked" to listOf("no more", "zero", "checked", "verified", "next lots", "no repeat"),
            kind = QuestionKind.FOLLOW_UP,
        ),
        q(
            "fu-root-cause", "*", "rootcause",
            "What was the root cause, and what made you sure it was the root cause and not the first explanation?",
            "names the cause" to listOf("because", "caused by", "the reason", "root cause was", "parameter", "fixture", "handling"),
            "the evidence for it" to listOf("data", "measured", "compared", "photo", "test", "trial", "experiment"),
            "how he tested it" to listOf("changed", "tried", "ran again", "before and after", "verified", "reproduced"),
            "what would have disproved it" to listOf("if it was not", "we checked the other", "ruled out", "other causes"),
            kind = QuestionKind.FOLLOW_UP,
        ),
        q(
            "fu-team", "*", "team",
            "You said \"we\". What did you do yourself in that?",
            "his own action" to listOf("i checked", "i asked", "i stopped", "i wrote", "i measured", "i decided", "i called"),
            "the decision he made" to listOf("i decided", "i rejected", "i approved", "i signed", "i chose"),
            "who he moved" to listOf("i told", "i asked the", "i convinced", "i escalated", "production", "purchasing"),
            "the result he owns" to listOf("result", "closed", "reduced", "zero", "no repeat", "on time"),
            kind = QuestionKind.FOLLOW_UP,
        ),
        q(
            "fu-number", "*", "data",
            "You gave me a number. What was it before, what did it go to, and over what period?",
            "the before" to listOf("before", "was", "%", "ppm", "pieces", "per lot"),
            "the after" to listOf("after", "now", "went to", "down to", "reduced to", "zero"),
            "the period" to listOf("month", "week", "year", "lots", "days", "quarter"),
            "how it was measured" to listOf("measured", "counted", "report", "system", "per lot inspection", "data"),
            kind = QuestionKind.FOLLOW_UP,
        ),
        q(
            "fu-no-number", "*", "data",
            "Put a number on that for me: a rate, a lot size, or a date.",
            "a number" to listOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9"),
            "what it measures" to listOf("rate", "ppm", "pieces", "lots", "days", "percent", "%"),
            "the period" to listOf("month", "week", "year", "quarter", "per lot"),
            kind = QuestionKind.FOLLOW_UP,
        ),
        )

    /** Every question in the app, in the order a session would walk it. */
    val all: List<Question> = iqc + sqe + qm + gulf + extra + openings + followUps

    /** The bank without the session-only rows: what the typed interview lists. */
    val questions: List<Question> = all.filter { it.kind != QuestionKind.FOLLOW_UP }

    /** The roles a screen can offer, in the order the screens show them. */
    val roles: List<String> = listOf("iqc", "sqe", "qm", "8d", "gulf")

    /** 8D has no bank of its own: it is the corrective-action and containment threads. */
    private fun rolesFor(role: String): List<String> = if (role == "8d") listOf("8d", "qm") else listOf(role)

    fun forRole(role: String): List<Question> {
        val roles = rolesFor(role)
        return all.filter { it.role in roles && it.kind != QuestionKind.FOLLOW_UP }
    }

    fun byId(id: String): Question? = all.firstOrNull { it.id == id }

    fun byId(role: String, id: String): Question? = forRole(role).firstOrNull { it.id == id }

    fun opening(role: String): Question =
        all.firstOrNull { it.role == role && it.kind == QuestionKind.OPENING }
            ?: forRole(role).first()

    fun followUp(id: String): Question? = all.firstOrNull { it.id == id && it.kind == QuestionKind.FOLLOW_UP }

    val followUpQuestions: List<Question> = all.filter { it.kind == QuestionKind.FOLLOW_UP }

    fun track(role: String): String =
        when (role) {
            "iqc" -> "IQC"
            "sqe" -> "SQE"
            "qm" -> "QM"
            "8d" -> "8D"
            "gulf" -> "Gulf"
            else -> role.uppercase()
        }

    /** The thread said the way he would say it, so a screen can show it inside a sentence. */
    fun threadLabel(thread: String): String =
        when (thread) {
            "docs" -> "the documents and the NCR record"
            "sampling" -> "the sampling plan"
            "supplier" -> "the supplier and the repeat defect"
            "cost" -> "cost and the decision"
            "audit" -> "the audit and the findings"
            "data" -> "the numbers"
            "team" -> "the team and the shift"
            "why" -> "why this plant"
            "pressure" -> "the pressure and the decision"
            "language" -> "English on the line"
            "corrective" -> "the corrective action"
            "containment" -> "containment and the escape"
            "rootcause" -> "the root cause"
            "firstsample" -> "the first sample"
            "story" -> "your own example"
            else -> thread
        }

    fun threadLabelAr(thread: String): String =
        when (thread) {
            "docs" -> "المستندات وسجل الـ NCR"
            "sampling" -> "خطة العينات"
            "supplier" -> "المورد والعيب المتكرر"
            "cost" -> "التكلفة والقرار"
            "audit" -> "التدقيق والملاحظات"
            "data" -> "الأرقام"
            "team" -> "الفريق والوردية"
            "why" -> "ليه المصنع ده"
            "pressure" -> "الضغط والقرار"
            "language" -> "الإنجليزي على الخط"
            "corrective" -> "الإجراء التصحيحي"
            "containment" -> "الحجز والهروب"
            "rootcause" -> "السبب الجذري"
            "firstsample" -> "العينة الأولى"
            "story" -> "مثالك من شغلك"
            else -> thread
        }

    fun roleLabel(role: String): Pair<String, String> =
        when (role) {
            "sqe" -> "Supplier quality engineer · electronics plant" to "مهندس جودة موردين · مصنع إلكترونيات"
            "8d" -> "8D and corrective action" to "8D والإجراء التصحيحي"
            "qm" -> "Quality manager" to "مدير جودة"
            "gulf" -> "Gulf relocation interview" to "مقابلة الانتقال للخليج"
            else -> "IQC engineer" to "مهندس فحص استلام"
        }

    fun roleSub(role: String): String =
        when (role) {
            "sqe" -> "Audits, repeat defects, capability, and the rate that will not move"
            "8d" -> "Containment, root cause, evidence, closure that holds"
            "qm" -> "CAPA, cost, escapes, the team, and the decision you own"
            "gulf" -> "The move, the language, the plant, and why you"
            else -> "Sampling, lot decisions, NCRs, and the record that survives an audit"
        }
}
