import { AQL_LADDER } from "./data";
import type {
  AiFix,
  AiIssue,
  InterviewQuestion,
  InspectDecision,
  InspectScenario,
  LotDecision,
  MonthReport,
  MonthRow,
  SamplingPlan,
  SupplierMonth,
} from "./types";

const n = (x: number) => x.toLocaleString("en-US");
const ARABIC = /[\u0600-\u06FF]/;
const words = (text: string) => text.trim().split(/\s+/).filter(Boolean);
const pct = (x: number) => `${x.toFixed(2)}%`;

/* ---------------------------------------------------------------- Decide */

export function planFor(lot: number): SamplingPlan | null {
  return AQL_LADDER.find((p) => lot >= p.minLot && lot <= p.maxLot) ?? null;
}

export const acReOf = (p: SamplingPlan) => `${p.accept}/${p.reject}`;

export type DecideVerdict = {
  plan: SamplingPlan;
  sampleRight: boolean;
  acReRight: boolean;
  decisionRight: boolean;
  right: boolean;
  shouldAccept: boolean;
  explanationEn: string;
  explanationAr: string;
};

export function judgeLot(
  lot: LotDecision,
  sample: number,
  acRe: string,
  accept: boolean,
): DecideVerdict | null {
  const plan = planFor(lot.lot);
  if (!plan) return null;
  const shouldAccept = lot.found <= plan.accept;
  return {
    plan,
    sampleRight: sample === plan.sample,
    acReRight: acRe === acReOf(plan),
    decisionRight: accept === shouldAccept,
    right:
      sample === plan.sample &&
      acRe === acReOf(plan) &&
      accept === shouldAccept,
    shouldAccept,
    explanationEn:
      `A lot of ${n(lot.lot)} pieces falls in the ${n(plan.minLot)}–${n(plan.maxLot)} range: code ${plan.code}, sample ${plan.sample}, accept ${plan.accept}, reject ${plan.reject}. ` +
      `You found ${lot.found} defect${lot.found === 1 ? "" : "s"}, which ` +
      (shouldAccept
        ? "is at or under the accept number, so the lot is accepted."
        : "reaches the reject number, so the lot is rejected."),
    explanationAr:
      `${n(lot.lot)} قطعة في مدى ${n(plan.minLot)}–${n(plan.maxLot)}: حرف ${plan.code}، عينة ${plan.sample}، اقبل ${plan.accept}، ارفض ${plan.reject}. ` +
      `لقيت ${lot.found} عيب، وده ` +
      (shouldAccept
        ? "في حدود رقم القبول، فاللوط مقبول."
        : "وصل لرقم الرفض، فاللوط مرفوض."),
  };
}

export function sampleOptions(plan: SamplingPlan): number[] {
  const all = AQL_LADDER.map((p) => p.sample);
  const i = all.indexOf(plan.sample);
  const window = all.slice(Math.max(0, i - 1), Math.min(all.length, i + 2));
  const extra = all.find((s) => !window.includes(s));
  return Array.from(
    new Set([...window, ...(extra === undefined ? [] : [extra])]),
  ).sort((a, b) => a - b);
}

export const AC_RE_OPTIONS = ["0/1", "1/2", "2/3", "3/4"];

/* -------------------------------------------------------------- Supplier */

export type SupplierCheck = {
  containment: boolean;
  rootCause: boolean;
  corrective: boolean;
  verification: boolean;
  deadline: boolean;
  rateRight: boolean;
  rateFound: string;
  notes: string[];
  words: number;
  concrete: boolean;
};

const CONTAINMENT = [
  "contain",
  "sort",
  "hold",
  "quarantine",
  "segregat",
  "100%",
  "stop shipment",
  "block",
];
const ROOT_CAUSE = [
  "root cause",
  "5 why",
  "five why",
  "why",
  "cause",
  "fishbone",
  "analysis",
  "investigat",
];
const CORRECTIVE = [
  "corrective action",
  "corrective",
  "action plan",
  "8d",
  "capa",
  "fix",
  "change the",
  "modify",
  "adjust",
  "rework",
];
const VERIFY = [
  "verify",
  "verification",
  "effectiveness",
  "evidence",
  "report",
  "data",
  "next lots",
  "re-measure",
  "remeasure",
  "audit",
  "check the next",
];

export const rateOf = (m: SupplierMonth) =>
  m.pieces <= 0 ? 0 : (m.defects * 100) / m.pieces;

export function checkSupplier(
  month: SupplierMonth,
  text: string,
): SupplierCheck {
  const lower = ` ${text.toLowerCase().replace(/\n/g, " ")} `;
  const containment = CONTAINMENT.some((w) => lower.includes(w));
  const rootCause = ROOT_CAUSE.some((w) => lower.includes(w));
  const corrective = CORRECTIVE.some((w) => lower.includes(w));
  const verification = VERIFY.some((w) => lower.includes(w));
  const deadline =
    ["by ", "before", "within", "deadline", "due", "date"].some((w) =>
      lower.includes(w),
    ) || /\d+\s*(day|days|week|weeks|month|months)/.test(lower);
  const rates = Array.from(lower.matchAll(/(\d+(?:[.,]\d+)?)\s*%/g)).map((m) =>
    Number(m[1].replace(",", ".")),
  );
  const rate = rateOf(month);
  const rateRight = rates.some((p) => Math.abs(p - rate) < 0.005);
  const rateFound = rates.join(", ");
  const count = words(text).length;

  const notes: string[] = [];
  if (!containment)
    notes.push(
      "No containment. What happens to the lots they already shipped, and the stock here?",
    );
  if (!rootCause)
    notes.push(
      "No root cause ask. They will send a fix without saying why it happened.",
    );
  if (!corrective)
    notes.push(
      "No corrective action. Name what changes in their process, not only the defect.",
    );
  if (!verification)
    notes.push(
      "No verification. Say what evidence proves it worked, and over how many lots.",
    );
  if (!deadline) notes.push("No deadline. Ask for a date for each answer.");
  if (!rateRight) {
    if (rates.length === 0)
      notes.push(
        `State the rate: ${month.defects} of ${n(month.pieces)} is ${pct(rate)}.`,
      );
    else
      notes.push(
        `Your rate does not match the numbers: ${month.defects} of ${n(month.pieces)} is ${pct(rate)}, not ${rateFound}%.`,
      );
  }
  if (count < 40)
    notes.push(
      "Short for a supplier message. Four asks and a date need a few lines each.",
    );
  if (ARABIC.test(text)) notes.push("The message is written in English.");
  if (notes.length === 0)
    notes.push(
      "All five asks are there and the rate is right. Read it once as the supplier will read it.",
    );

  return {
    containment,
    rootCause,
    corrective,
    verification,
    deadline,
    rateRight,
    rateFound,
    notes,
    words: count,
    concrete:
      containment &&
      rootCause &&
      corrective &&
      verification &&
      deadline &&
      rateRight,
  };
}

export function modelSupplier(month: SupplierMonth): string {
  return (
    `Dear ${month.supplierEn},\n\n` +
    `In ${month.periodEn} we inspected ${n(month.pieces)} pieces from ${month.lots} lots and found ${month.defects} defects, a rate of ${pct(rateOf(month))}. ` +
    `The ${month.defectEn.toLowerCase()} repeats across the lots, so the issue is in your process, not in one batch.\n\n` +
    "Please confirm today what you will do with the lots already shipped and the stock at our end, and hold any further shipment until the containment is agreed. " +
    "Send the root cause with the evidence behind it, the corrective action you will apply to the process, and how you will verify it worked over the next two lots. " +
    "Give us a date for each answer and the data that shows the fix held.\n\n" +
    "Best regards,\nAbdelaziz Amr"
  );
}

/* --------------------------------------------------------------- Inspect */

const DISPOSITIONS = [
  "reject",
  "rejected",
  "hold",
  "on hold",
  "accepted",
  "accept",
  "quarantine",
  "return",
  "release",
  "pending",
];

export type InspectVerdict = {
  decisionRight: boolean;
  defectRight: boolean;
  right: boolean;
  correctDecision: InspectDecision;
  correctDefect: string;
};

export function judgeInspect(
  scenario: InspectScenario,
  decision: string,
  defect: string,
): InspectVerdict {
  const rightDefect = scenario.defects.find((d) => d.right)!;
  return {
    decisionRight: decision === scenario.decision,
    defectRight: defect === rightDefect.key,
    right: decision === scenario.decision && defect === rightDefect.key,
    correctDecision: scenario.decision,
    correctDefect: rightDefect.key,
  };
}

export type NcrCheck = {
  found: string[];
  missing: string[];
  notes: string[];
  words: number;
};

export function checkNcr(scenario: InspectScenario, text: string): NcrCheck {
  const lower = ` ${text.toLowerCase().replace(/\n/g, " ")} `;
  const found: string[] = [];
  const missing: string[] = [];
  const has = (list: string[]) => list.some((w) => lower.includes(w));

  if (has(scenario.partWords)) found.push("the part");
  else missing.push("the part");
  if (lower.includes(scenario.lotWord.toLowerCase()))
    found.push("the lot number");
  else missing.push("the lot number");
  if (/\d/.test(text)) found.push("a quantity or a count");
  else missing.push("a quantity or a count");
  if (has(scenario.requirementWords)) found.push("the requirement it breaks");
  else missing.push("the requirement it breaks");
  if (has(DISPOSITIONS)) found.push("the disposition");
  else missing.push("the disposition");

  const count = words(text).length;
  const notes: string[] = [];
  if (count < 20)
    notes.push(
      "Too short for an NCR line. Name the lot, the sample, the defect count, the requirement and the disposition.",
    );
  if (count > 110)
    notes.push(
      "Long for an NCR line. An inspector reads the first three lines; keep the facts and cut the rest.",
    );
  if (ARABIC.test(text))
    notes.push(
      "The NCR line is written in English only. Keep the Arabic for your own notes.",
    );
  if (missing.length === 0 && count >= 20)
    notes.push(
      "Every fact is there. Read it once as the supplier will read it.",
    );
  return { found, missing, notes, words: count };
}

/* ---------------------------------------------------------------- Report */

const ACTION_VERBS = [
  "hold",
  "quarantine",
  "contain",
  "sort",
  "100%",
  "reject",
  "return",
  "rework",
  "replace",
  "corrective",
  "8d",
  "audit",
  "visit",
  "verify",
  "re-measure",
  "remeasure",
  "monitor",
  "stop",
  "block",
  "escalat",
  "train",
  "ask",
  "require",
  "request",
];
const VAGUE = [
  "improve",
  "better",
  "be careful",
  "pay attention",
  "more focus",
  "should",
  "must",
];

export type MonthFacts = {
  worst: MonthRow;
  most: MonthRow;
  ranked: MonthRow[];
  countIsNotWorst: boolean;
};

export function monthFacts(month: MonthReport): MonthFacts {
  const ranked = [...month.rows].sort((a, b) => rowRate(b) - rowRate(a));
  const most =
    [...month.rows].sort((a, b) => b.defects - a.defects)[0] ?? ranked[0];
  return {
    worst: ranked[0],
    most,
    ranked,
    countIsNotWorst: most.supplier !== ranked[0].supplier,
  };
}

export const rowRate = (r: MonthRow) =>
  r.inspected <= 0 ? 0 : (r.defects * 100) / r.inspected;
export const rowRateText = (r: MonthRow) => pct(rowRate(r));

export function judgeReport(
  month: MonthReport,
  supplier: string,
  material: string,
  defect: string,
) {
  const facts = monthFacts(month);
  return {
    supplierRight: supplier === facts.worst.supplier,
    materialRight: material === facts.worst.material,
    defectRight: defect === facts.worst.topDefect,
    right:
      supplier === facts.worst.supplier &&
      material === facts.worst.material &&
      defect === facts.worst.topDefect,
    facts,
  };
}

export type ActionCheck = {
  concrete: boolean;
  found: string[];
  missing: string[];
  notes: string[];
  words: number;
};

export function checkAction(text: string): ActionCheck {
  const lower = ` ${text.toLowerCase().replace(/\n/g, " ")} `;
  const found: string[] = [];
  const missing: string[] = [];
  if (ACTION_VERBS.some((w) => lower.includes(w)))
    found.push("an action on the lot or the supplier");
  else missing.push("an action on the lot or the supplier");
  if (
    /\d/.test(text) ||
    [
      "by ",
      "before",
      "date",
      "week",
      "month",
      "day",
      "today",
      "tomorrow",
      "next",
    ].some((w) => lower.includes(w))
  )
    found.push("a scope or a date");
  else missing.push("a scope or a date");
  if (
    [
      "supplier",
      "they",
      "we ",
      "owner",
      "manager",
      "team",
      "al-nour",
      "epg",
      "delta",
      "labeltech",
      "connectco",
      "nile",
    ].some((w) => lower.includes(w))
  )
    found.push("who does it");
  else missing.push("who does it");

  const count = words(text).length;
  const notes: string[] = [];
  if (count < 6)
    notes.push("Too short. Name the action, the scope and who does it.");
  if (missing.length > 0 && VAGUE.some((w) => lower.includes(w)))
    notes.push(
      "That is a wish, not an action. Management asks what happens to the next lot.",
    );
  if (ARABIC.test(text)) notes.push("The action line is written in English.");
  if (missing.length === 0 && count >= 6)
    notes.push(
      "The action is concrete: something happens to the lot, to a named scope, by someone.",
    );
  return {
    concrete: missing.length === 0 && count >= 6,
    found,
    missing,
    notes,
    words: count,
  };
}

export type SummaryCheck = {
  sentences: number;
  namedWorst: boolean;
  hasRate: boolean;
  hasAction: boolean;
  notes: string[];
  words: number;
  complete: boolean;
};

export function checkSummary(month: MonthReport, text: string): SummaryCheck {
  const f = monthFacts(month);
  const lower = ` ${text.toLowerCase().replace(/\n/g, " ")} `;
  const guarded = text.trim().replace(/(\d)\.(\d)/g, "$1,$2");
  const sentences = guarded
    .split(/[.!?]+/)
    .filter((part) => words(part).length >= 3).length;
  const named =
    lower.includes(f.worst.supplier.toLowerCase()) ||
    (!!f.worst.supplierAr && text.includes(f.worst.supplierAr));
  const hasRate = /\d+([.,]\d+)?\s*(%|percent)/.test(lower);
  const hasAction = ACTION_VERBS.some((w) => lower.includes(w));
  const count = words(text).length;
  const notes: string[] = [];
  if (sentences < 2)
    notes.push(
      "One sentence is not a report. Say the finding, then the action.",
    );
  if (sentences > 3)
    notes.push("Three sentences at most. Management stops reading after that.");
  if (!named) notes.push("Name the supplier with the worst rate.");
  if (!hasRate)
    notes.push('Give the rate as a number with a percent sign, not "high".');
  if (!hasAction)
    notes.push("End with what will be done, not with the finding alone.");
  if (ARABIC.test(text)) notes.push("The report line is written in English.");
  return {
    sentences,
    namedWorst: named,
    hasRate,
    hasAction,
    notes,
    words: count,
    complete: sentences >= 2 && sentences <= 3 && named && hasRate && hasAction,
  };
}

export function modelSummary(month: MonthReport): string {
  const f = monthFacts(month);
  const worst = f.worst;
  const countLine = f.countIsNotWorst
    ? `${f.most.supplier} had more defects in total (${f.most.defects}) but a lower rate of ${rowRateText(f.most)}, so the rate decides the priority.`
    : `${worst.supplier} also had the highest number of defects (${worst.defects}), so the count and the rate agree this month.`;
  const action =
    month.actionEn.charAt(0).toUpperCase() + month.actionEn.slice(1);
  return (
    `${worst.supplier} had the worst defect rate in ${month.monthEn} at ${rowRateText(worst)} on ${worst.material}, with ${worst.defects} defects in ${worst.inspected} pieces, mostly ${worst.topDefect.toLowerCase()}. ` +
    `${countLine} ${action}.`
  );
}

/* ------------------------------------------------------------- Interview */

const FILLERS = ["um", "uh", "you know", "basically"];

export type AnswerCheck = {
  covered: string[];
  missing: string[];
  notes: string[];
  words: number;
};

export function checkAnswer(
  question: InterviewQuestion,
  answer: string,
): AnswerCheck {
  const text = ` ${answer.toLowerCase().replace(/\n/g, " ")} `;
  const covered: string[] = [];
  const missing: string[] = [];
  question.points.forEach((p) =>
    (p.words.some((w) => text.includes(w)) ? covered : missing).push(p.label),
  );
  const count = words(answer).length;
  const notes: string[] = [];
  if (count < 35)
    notes.push("Too short for an interview answer. Aim for 60 to 120 words.");
  if (count > 200)
    notes.push(
      "Long. An interviewer stops listening after about two minutes; cut it down.",
    );
  if (!/\d/.test(answer))
    notes.push("No number anywhere. Name a rate, a lot size or a date.");
  const filler = FILLERS.find((f) => new RegExp(`\\b${f}\\b`).test(text));
  if (filler) notes.push(`Drop the filler word "${filler}".`);
  const i = (answer.match(/\bI\b/g) ?? []).length;
  const we = (answer.match(/\bwe\b/gi) ?? []).length;
  if (we > i)
    notes.push(
      'You say "we" more than "I". Interviewers are hiring you, not the team.',
    );
  if (covered.length === question.points.length)
    notes.push(
      "Every element is there. Say it out loud once before the interview.",
    );
  return { covered, missing, notes, words: count };
}

/* ------------------------------------------------------- AI feedback */

/** Reads the writing feedback the backend already returns. Never invents an error. */
export function readAi(raw: any): AiFix | null {
  const feedback = raw?.feedback;
  if (!feedback) return null;
  const corrected = String(feedback.corrected_text ?? "").trim();
  const issues: AiIssue[] = [];
  for (const e of Array.isArray(feedback.errors) ? feedback.errors : []) {
    const original = String(e?.original ?? "").trim();
    const fix = String(e?.corrected ?? "").trim();
    const why =
      String(e?.rule_en ?? "").trim() || String(e?.category ?? "").trim();
    if (original || fix) issues.push({ original, corrected: fix, why });
  }
  if (!corrected && issues.length === 0) return null;
  return { corrected, issues: issues.slice(0, 6) };
}

/* -------------------------------------------------------------- My words */

export type WordsCheck = {
  words: number;
  sentences: number;
  flags: string[];
  notes: string[];
};

const COMBATIVE = [
  "you didn't",
  "you did not",
  "you failed",
  "your fault",
  "again",
  "always",
  "never",
  "obviously",
  "as i said",
  "unacceptable",
  "poor quality",
  "bad quality",
  "not acceptable",
];
const VAGUE_WORDS = ["issue", "problem", "bad", "stuff", "things"];
const ASKS = [
  "please",
  "confirm",
  "send",
  "provide",
  "reply",
  "let us know",
  "by ",
  "request",
];

export function readWords(text: string): WordsCheck {
  const lower = ` ${text.toLowerCase().replace(/\n/g, " ")} `;
  const count = words(text).length;
  const guarded = text.trim().replace(/(\d)\.(\d)/g, "$1,$2");
  const sentences = guarded
    .split(/[.!?]+/)
    .filter((part) => words(part).length >= 2).length;
  const flags: string[] = [];
  const notes: string[] = [];

  const hit = COMBATIVE.find((w) =>
    new RegExp(`\\b${w.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}\\b`).test(lower),
  );
  if (hit) {
    flags.push(hit.trim());
    notes.push(
      "This reads as a complaint about them. Say what you found, the requirement, and what you need.",
    );
  }
  const vagueHit = VAGUE_WORDS.find((w) =>
    new RegExp(`\\b${w}\\b`).test(lower),
  );
  if (vagueHit) {
    flags.push(vagueHit);
    notes.push(
      `Name it exactly: the defect, the count, the requirement. "${vagueHit}" is not a finding.`,
    );
  }
  if (!/\d/.test(text))
    notes.push(
      "No number anywhere. A work line needs the lot, the count or the date.",
    );
  if (!ASKS.some((w) => lower.includes(w)))
    notes.push("There is no ask. End with what you need and by when.");
  if (sentences > 0 && count / sentences > 32)
    notes.push(
      `About ${Math.floor(count / sentences)} words per sentence. Cut it in two.`,
    );
  if (ARABIC.test(text))
    notes.push(
      "Write this line in English; the Arabic can stay in your own notes.",
    );
  if (notes.length === 0)
    notes.push(
      "Short, factual, with an ask. Read it once as the supplier will read it.",
    );
  return { words: count, sentences, flags, notes };
}

export type WordsResult = {
  corrected: string;
  professional: string;
  issues: string[];
};

export function readWordsAi(raw: any): WordsResult | null {
  const feedback = raw?.feedback;
  if (!feedback) return null;
  const corrected = String(feedback.corrected_text ?? "").trim();
  const professional = String(feedback.professional_text ?? "").trim();
  const issues: string[] = [];
  for (const e of Array.isArray(feedback.errors) ? feedback.errors : []) {
    const original = String(e?.original ?? "").trim();
    const fix = String(e?.corrected ?? "").trim();
    const why =
      String(e?.rule_en ?? "").trim() || String(e?.category ?? "").trim();
    if (original || fix)
      issues.push(
        why ? `${original} → ${fix} (${why})` : `${original} → ${fix}`,
      );
  }
  if (!corrected && !professional && issues.length === 0) return null;
  return { corrected, professional, issues: issues.slice(0, 8) };
}

/* ------------------------------------------------------------- Mistakes */

export type MistakeKind =
  | "articles"
  | "agreement"
  | "tense"
  | "plural"
  | "preposition"
  | "word_order"
  | "other";

export const MISTAKE_KINDS: { key: MistakeKind; en: string; ar: string }[] = [
  { key: "articles", en: "Articles", ar: "أدوات التعريف" },
  { key: "agreement", en: "Subject-verb agreement", ar: "مطابقة الفعل للفاعل" },
  { key: "tense", en: "Tense", ar: "الزمن" },
  { key: "plural", en: "Plural", ar: "الجمع" },
  { key: "preposition", en: "Preposition", ar: "حروف الجر" },
  { key: "word_order", en: "Word order", ar: "ترتيب الكلمات" },
  { key: "other", en: "Other", ar: "حاجات تانية" },
];

export const kindName = (kind: MistakeKind, ar: boolean) =>
  MISTAKE_KINDS.find((k) => k.key === kind)?.[ar ? "ar" : "en"] ?? kind;

export function classify(category: string, rule: string): MistakeKind {
  const text = `${category} ${rule}`.toLowerCase();
  if (["article", "a/an", "determiner"].some((w) => text.includes(w)))
    return "articles";
  if (
    [
      "agreement",
      "subject-verb",
      "third person",
      "singular verb",
      "concord",
    ].some((w) => text.includes(w))
  )
    return "agreement";
  if (
    [
      "tense",
      "present simple",
      "past simple",
      "present perfect",
      "verb form",
      "aspect",
    ].some((w) => text.includes(w))
  )
    return "tense";
  if (
    ["plural", "singular noun", "countable", "uncountable"].some((w) =>
      text.includes(w),
    )
  )
    return "plural";
  if (["preposition", "prep."].some((w) => text.includes(w)))
    return "preposition";
  if (
    ["word order", "order of words", "placement"].some((w) => text.includes(w))
  )
    return "word_order";
  return "other";
}

export type Mistake = {
  original: string;
  corrected: string;
  rule: string;
  kind: MistakeKind;
  sentence: string;
  times: number;
  correct: number;
  lastSeen: number;
};

export const MISTAKE_MAX = 60;
export const DRILL_SIZE = 5;

export const norm = (text: string) =>
  text
    .toLowerCase()
    .replace(/[^a-z0-9 ]/g, " ")
    .replace(/\s+/g, " ")
    .trim();
export const mistakeKey = (original: string, corrected: string) =>
  `${norm(original)}->${norm(corrected)}`;
export const answersMatch = (typed: string, expected: string) =>
  norm(typed).length > 0 && norm(typed) === norm(expected);
export const weightOf = (m: Mistake) => Math.max(0, m.times - m.correct);

export function fromAi(raw: any, sentence: string): Mistake[] {
  const errors = raw?.feedback?.errors;
  if (!Array.isArray(errors)) return [];
  const out: Mistake[] = [];
  for (const e of errors) {
    const original = String(e?.original ?? "").trim();
    const corrected = String(e?.corrected ?? "").trim();
    if (!original || !corrected || original === corrected) continue;
    const rule = String(e?.rule_en ?? "").trim();
    out.push({
      original,
      corrected,
      rule,
      kind: classify(String(e?.category ?? ""), rule),
      sentence: sentence.trim(),
      times: 1,
      correct: 0,
      lastSeen: 0,
    });
  }
  return out;
}

export function mergeMistakes(
  existing: Mistake[],
  incoming: Mistake[],
  now: number,
): Mistake[] {
  const byKey = new Map<string, Mistake>();
  existing.forEach((m) => byKey.set(mistakeKey(m.original, m.corrected), m));
  incoming.forEach((fresh) => {
    const key = mistakeKey(fresh.original, fresh.corrected);
    const old = byKey.get(key);
    byKey.set(
      key,
      old
        ? {
            ...old,
            times: old.times + 1,
            rule: fresh.rule || old.rule,
            sentence: fresh.sentence || old.sentence,
            kind: fresh.kind,
            lastSeen: now,
          }
        : { ...fresh, times: Math.max(1, fresh.times), lastSeen: now },
    );
  });
  return Array.from(byKey.values())
    .sort((a, b) => weightOf(b) - weightOf(a) || b.lastSeen - a.lastSeen)
    .slice(0, MISTAKE_MAX);
}

export const openMistakes = (list: Mistake[]) =>
  list.filter((m) => weightOf(m) > 0);

export function drillList(list: Mistake[], limit = DRILL_SIZE): Mistake[] {
  const open = [...openMistakes(list)].sort(
    (a, b) => weightOf(b) - weightOf(a) || b.lastSeen - a.lastSeen,
  );
  const picked: Mistake[] = [];
  const kinds = new Set<MistakeKind>();
  open.forEach((m) => {
    if (picked.length < limit && !kinds.has(m.kind)) {
      kinds.add(m.kind);
      picked.push(m);
    }
  });
  open.forEach((m) => {
    if (picked.length < limit && !picked.includes(m)) picked.push(m);
  });
  return picked.sort(
    (a, b) => weightOf(b) - weightOf(a) || b.lastSeen - a.lastSeen,
  );
}

export function mistakeCounts(list: Mistake[]): [MistakeKind, number][] {
  const totals = new Map<MistakeKind, number>();
  openMistakes(list).forEach((m) =>
    totals.set(m.kind, (totals.get(m.kind) ?? 0) + weightOf(m)),
  );
  return Array.from(totals.entries()).sort((a, b) => b[1] - a[1]);
}

export const mistakeSummary = (list: Mistake[]) =>
  mistakeCounts(list)
    .slice(0, 3)
    .map(([kind, count]) => `${kindName(kind, false)} ${count}`)
    .join(" · ");
