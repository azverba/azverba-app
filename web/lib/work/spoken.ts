import pool from "./interview_pool.json";
import { checkAnswer } from "./coach";
import type { RubricPoint } from "./types";

export type ThreadQuestion = {
  id: string;
  role: string;
  thread: string;
  text: string;
  points: RubricPoint[];
  minutes: number;
};
export type SpeechSample = { atMs: number; text: string };
export type Pause = { beforeWord: string; afterWord: string; ms: number };

export type SpokenAttempt = {
  index: number;
  transcript: string;
  seconds: number;
  words: number;
  wpm: number;
  fillers: Record<string, number>;
  pauses: Pause[];
  longestPauseMs: number;
  thinkMs: number;
  covered: string[];
  missing: string[];
  notes: string[];
  points: number;
  clean: number;
  score: number;
};
export type SpokenTurn = {
  qid: string;
  question: string;
  kind: string;
  attempts: SpokenAttempt[];
};
export type SpokenSession = {
  id: string;
  role: string;
  at: number;
  seconds: number;
  turns: SpokenTurn[];
};

export const POOL = pool as Record<string, ThreadQuestion[]>;
export const poolFor = (role: string) => POOL[role] ?? POOL.iqc;
export const openingOf = (role: string) => poolFor(role)[0];
export const byId = (role: string, id: string) =>
  poolFor(role).find((q) => q.id === id) ?? null;

export const ROLE_LABELS: Record<string, { en: string; ar: string }> = {
  iqc: {
    en: "IQC / incoming inspection · TV plant",
    ar: "فحص الاستلام · مصنع تلفزيونات",
  },
  sqe: {
    en: "Supplier quality engineer · electronics plant",
    ar: "مهندس جودة موردين · مصنع إلكترونيات",
  },
  qm: { en: "Quality manager", ar: "مدير جودة" },
  gulf: { en: "Gulf relocation interview", ar: "مقابلة الانتقال للخليج" },
};

export const PAUSE_MS = 800;
export const LONG_PAUSE_MS = 1200;
export const SESSION_MS = 15 * 60 * 1000;

/** Filler sounds and phrases an interviewer notices. "mm" is left out: in his work it is millimetres. */
export const FILLERS = [
  "you know",
  "i mean",
  "sort of",
  "kind of",
  "um",
  "uh",
  "erm",
  "er",
  "ah",
  "hmm",
  "basically",
  "يعني",
  "امم",
  "أمم",
];

const wordPattern = (text: string) =>
  new RegExp(
    `(?<![\\p{L}\\p{N}])${text.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}(?![\\p{L}\\p{N}])`,
    "gu",
  );

export const words = (text: string) =>
  text.trim().split(/\s+/).filter(Boolean).length;

export function countFillers(transcript: string): Record<string, number> {
  const out: Record<string, number> = {};
  let rest = transcript.toLowerCase();
  FILLERS.filter((f) => f.includes(" ")).forEach((f) => {
    const n = (rest.match(wordPattern(f)) ?? []).length;
    if (n) {
      out[f] = n;
      rest = rest.replace(wordPattern(f), " ");
    }
  });
  FILLERS.filter((f) => !f.includes(" ")).forEach((f) => {
    const n = (rest.match(wordPattern(f)) ?? []).length;
    if (n) out[f] = n;
  });
  return out;
}

export const stripFillers = (transcript: string) =>
  FILLERS.reduce((text, f) => text.replace(wordPattern(f), " "), transcript)
    .replace(/[ \t]+/g, " ")
    .trim();

/** Pauses are the gaps between the moments the recogniser heard something new. */
export function pausesOf(samples: SpeechSample[]): Pause[] {
  if (samples.length < 2) return [];
  const out: Pause[] = [];
  const norm = (w: string) =>
    w
      .trim()
      .replace(/[.,،;:?!"']/g, "")
      .toLowerCase();
  let previous = samples[0];
  for (let i = 1; i < samples.length; i++) {
    const current = samples[i];
    const gap = Math.trunc(current.atMs - previous.atMs);
    if (gap >= PAUSE_MS) {
      const before =
        previous.text.trim().split(/\s+/).filter(Boolean).pop() ?? "";
      const seen = new Set(previous.text.trim().split(/\s+/).map(norm));
      const after =
        current.text
          .trim()
          .split(/\s+/)
          .find((w) => !seen.has(norm(w))) ?? "";
      out.push({ beforeWord: before, afterWord: after, ms: gap });
    }
    previous = current;
  }
  return out;
}

export const wpmOf = (count: number, seconds: number) =>
  seconds <= 0 ? 0 : Math.trunc((count * 60) / seconds);

export function cleanScore(
  count: number,
  seconds: number,
  fillers: number,
  pauses: Pause[],
): number {
  if (count < 3 || seconds <= 0) return 0;
  const speed = wpmOf(count, seconds);
  const speedScore =
    speed < 70
      ? 45
      : speed < 105
        ? 45 + (speed - 70) * (55 / 35)
        : speed <= 150
          ? 100
          : speed <= 190
            ? 100 - (speed - 150) * (30 / 40)
            : 60;
  const fillerPenalty = Math.min(40, ((fillers * 100) / count) * 7);
  const minutes = seconds / 60;
  const longPauses = pauses.filter((p) => p.ms >= LONG_PAUSE_MS).length;
  const perMinute = minutes < 0.25 ? longPauses : longPauses / minutes;
  const pausePenalty = Math.min(30, perMinute * 6);
  return Math.min(
    100,
    Math.max(0, Math.trunc(speedScore - fillerPenalty - pausePenalty)),
  );
}

export const attemptScore = (
  covered: number,
  points: number,
  clean: number,
  count: number,
  hasNumber: boolean,
) => {
  if (points <= 0) return 0;
  const coverage = covered / points;
  const length = Math.min(1, count / 45);
  return Math.min(
    100,
    Math.max(
      0,
      Math.trunc(
        coverage * 45 + clean * 0.35 + (hasNumber ? 10 : 0) + length * 10,
      ),
    ),
  );
};

export const band = (score: number) =>
  score >= 80
    ? "Strong for a first pass"
    : score >= 65
      ? "Getting there"
      : "Needs work";
export const bandAr = (score: number) =>
  score >= 80 ? "قوي كبداية" : score >= 65 ? "في الطريق" : "محتاج شغل";

/** One answer, measured on the device: delivery from the recording, coverage from the rubric. */
export function attemptFor(
  q: ThreadQuestion,
  transcript: string,
  samples: SpeechSample[],
  seconds: number,
  index = 1,
): SpokenAttempt {
  const check = checkAnswer(
    { id: q.id, track: q.role, question: q.text, points: q.points },
    transcript,
  );
  const fillers = countFillers(transcript);
  const pauses = pausesOf(samples);
  const count = words(transcript);
  const clean = cleanScore(
    count,
    seconds,
    Object.values(fillers).reduce((a, b) => a + b, 0),
    pauses,
  );
  return {
    index,
    transcript,
    seconds,
    words: count,
    wpm: wpmOf(count, seconds),
    fillers,
    pauses,
    longestPauseMs: pauses.reduce((max, p) => Math.max(max, p.ms), 0),
    thinkMs: 0,
    covered: check.covered,
    missing: check.missing,
    notes: check.notes,
    points: q.points.length,
    clean,
    score: attemptScore(
      check.covered.length,
      q.points.length,
      clean,
      count,
      /\d/.test(transcript),
    ),
  };
}

export const sessionScore = (turns: SpokenTurn[]) =>
  turns.length
    ? Math.trunc(
        turns.reduce((sum, t) => sum + (t.attempts.at(-1)?.score ?? 0), 0) /
          turns.length,
      )
    : 0;

/* ------------------------------------------------------------- the call */

export function plannerNext(
  role: string,
  turns: SpokenTurn[],
  asked: Set<string>,
): ThreadQuestion | null {
  const open = poolFor(role).filter((q) => !asked.has(q.id));
  if (!open.length) return null;
  const thin = [...turns]
    .reverse()
    .filter((t) => (t.attempts.at(-1)?.missing.length ?? 0) > 0)
    .map((t) => byId(role, t.qid)?.thread)
    .filter((thread): thread is string => !!thread)
    .filter((thread, i, all) => all.indexOf(thread) === i);
  for (const thread of thin) {
    const candidate = open.find((q) => q.thread === thread);
    if (candidate) return candidate;
  }
  return open[0];
}

export function plannerReason(
  role: string,
  turns: SpokenTurn[],
  next: ThreadQuestion,
): string {
  const earlier = turns.find((t) => byId(role, t.qid)?.thread === next.thread);
  return earlier ? `back to what you left thin: ${next.thread}` : next.thread;
}

/* --------------------------------------------------------- weaknesses */

export type Weakness = {
  kind: string;
  label: string;
  labelAr: string;
  count: number;
  evidence: string;
  questionIds: string[];
};

const firstSentence = (text: string) => {
  const clean = text.trim();
  if (!clean) return "";
  const cut = clean.search(/[.?!#]/);
  const s = cut > 0 ? clean.slice(0, cut + 1) : clean;
  return s.length > 140 ? `${s.slice(0, 137)}…` : s;
};

export function analyseWeaknesses(turns: SpokenTurn[]): Weakness[] {
  const answers = turns
    .map((t) => t.attempts.at(-1))
    .filter((a): a is SpokenAttempt => !!a);
  if (!answers.length) return [];
  const out: Weakness[] = [];
  const add = (
    kind: string,
    en: string,
    ar: string,
    hits: SpokenAttempt[],
    pick: (a: SpokenAttempt) => string = (a) => firstSentence(a.transcript),
  ) => {
    if (!hits.length) return;
    out.push({
      kind,
      label: en,
      labelAr: ar,
      count: hits.length,
      evidence: pick(hits[0]),
      questionIds: turns
        .filter((t) => hits.includes(t.attempts.at(-1)!))
        .map((t) => t.qid),
    });
  };

  add(
    "numbers",
    "No number anywhere in the answer",
    "مفيش أي رقم في الإجابة",
    answers.filter((a) => !/\d/.test(a.transcript)),
  );
  add(
    "sampling",
    "Never names the sampling plan (AQL, ISO 2859, sample size)",
    "مبيذكرش خطة العينات (AQL أو ISO 2859 أو حجم العينة)",
    answers.filter((a) => a.missing.some((m) => /sampling/i.test(m))),
  );
  add(
    "we",
    'Says "we" where the action was his',
    'بيقول "we" والمقصود إنه هو اللي عملها',
    answers.filter((a) => a.notes.some((n) => n.includes('"we"'))),
  );
  add(
    "short",
    "Answers too short to convince anyone",
    "إجابات قصيرة مش مقنعة",
    answers.filter((a) => a.words < 35),
  );
  add(
    "long",
    "Rambles past two minutes",
    "بيطول أكتر من دقيقتين",
    answers.filter((a) => a.seconds > 120 || a.words > 200),
  );
  add(
    "fillers",
    "Filler sounds instead of a pause",
    "كلام حشو بدل السكوت",
    answers.filter(
      (a) => Object.values(a.fillers).reduce((x, y) => x + y, 0) >= 3,
    ),
    (a) =>
      `${Object.values(a.fillers).reduce((x, y) => x + y, 0)} filler sounds in one answer: ${Object.keys(a.fillers).join(", ")}`,
  );
  add(
    "pauses",
    "Long stops in the middle of an answer",
    "وقفات طويلة في نص الإجابة",
    answers.filter(
      (a) =>
        a.pauses.filter((p) => p.ms >= LONG_PAUSE_MS).length >= 2 ||
        a.longestPauseMs >= 4000,
    ),
    (a) => `stopped ${(a.longestPauseMs / 1000).toFixed(1)}s in one answer`,
  );
  add(
    "slow",
    "Speaks too slowly to sound sure",
    "بيتكلم ببطء يخلي شكله مش واثق",
    answers.filter((a) => a.wpm >= 1 && a.wpm <= 85),
  );
  add(
    "missed",
    "Leaves rubric points out that the interviewer is listening for",
    "بيسيب نقاط المحاور مستني يسمعها",
    answers.filter((a) => a.missing.length >= 2),
    (a) => `missed: ${a.missing.slice(0, 2).join(", ")}`,
  );

  return out.sort((a, b) => b.count - a.count).slice(0, 6);
}

/* --------------------------------------------------------------- fixes */

export type SentenceFix = { original: string; better: string; why: string };

export function sentenceFixes(transcript: string, limit = 3): SentenceFix[] {
  const sentences = transcript
    .split(/(?<=[.!?])\s+/)
    .map((s) => s.trim())
    .filter(Boolean);
  const fixed: SentenceFix[] = [];
  sentences.forEach((original) => {
    let better = original.trim();
    const why: string[] = [];
    if (Object.keys(countFillers(better)).length) {
      better = stripFillers(better);
      why.push("Drop the filler sounds");
    }
    const deduped = better.replace(/\b([\p{L}]+)( \1\b)+/giu, "$1");
    if (deduped !== better) {
      better = deduped;
      why.push("You repeated the same word");
    }
    const parts = better.split(/\s+/).filter(Boolean);
    if (parts.length > 34) {
      const middle = Math.floor(parts.length / 2);
      const candidates = parts
        .map((w, i) => i)
        .filter(
          (i) =>
            i >= 5 &&
            i < parts.length - 2 &&
            [
              "and",
              "so",
              "because",
              "but",
              "then",
              "which",
              "whereas",
            ].includes(parts[i].toLowerCase().replace(/[,;]/g, "")),
        );
      const cut = candidates.sort(
        (a, b) => Math.abs(a - middle) - Math.abs(b - middle),
      )[0];
      if (cut !== undefined && cut >= 6 && cut < parts.length - 3) {
        const head = parts
          .slice(0, cut)
          .join(" ")
          .replace(/[,،;\s]+$/, "");
        const tail = parts.slice(cut).join(" ");
        better = `${head}. ${tail.charAt(0).toUpperCase()}${tail.slice(1)}`;
        why.push("One long sentence became two");
      }
    }
    if (
      /(?<![\p{L}])we(?![\p{L}])/iu.test(better) &&
      !/(?<![\p{L}])I(?![\p{L}])/u.test(better)
    ) {
      better = better.replace(/(?<![\p{L}])we(?![\p{L}])/iu, "I");
      why.push('Say "I" when the action was yours');
    }
    better = better.replace(/\s+/g, " ").trim();
    if (better) better = better.charAt(0).toUpperCase() + better.slice(1);
    if (better && !/[.!?]$/.test(better)) better += ".";
    if (better.trim() !== original.trim())
      fixed.push({ original: original.trim(), better, why: why.join(". ") });
  });
  return fixed
    .sort((a, b) => {
      const weight = (f: SentenceFix) =>
        Object.values(countFillers(f.original)).reduce((x, y) => x + y, 0) *
          10 +
        (words(f.original) > 34 ? 6 : 0);
      return weight(b) - weight(a);
    })
    .slice(0, limit);
}

/* ---------------------------------------------------------------- plan */

export type PlanDay = {
  day: number;
  focus: string;
  focusAr: string;
  questions: string[];
  drill: string;
  done: boolean;
};
export type TwoWeekPlan = { at: number; role: string; days: PlanDay[] };

const FOCUS: Record<string, [string, string]> = {
  numbers: ["Put a number in every answer", "حط رقم في كل إجابة"],
  sampling: ["Say the sampling plan out loud", "قول خطة العينات بصوت عالي"],
  we: ['Say "I" when the action was yours', 'قول "I" لما الفعل يكون فعلك'],
  short: ["Answer for 60 to 90 seconds", "جاوب من 60 لـ 90 ثانية"],
  long: [
    "Land the answer inside two minutes",
    "اقفل الإجابة في أقل من دقيقتين",
  ],
  fillers: ["Cut the filler sounds", "شيل كلام الحشو"],
  pauses: ["Hold the pause instead of the sound", "اسكت بدل ما تقول حشو"],
  slow: [
    "Lift the speed to a normal interview pace",
    "ارفع السرعة لمعدل مقابلة طبيعي",
  ],
  missed: ["Cover every rubric point", "غطي كل نقاط التقييم"],
};

const DRILL: Record<string, string> = {
  numbers:
    "Redo the question and put one rate, one lot size and one date in it.",
  sampling:
    'Say "AQL 1.0, level II, 80 pieces from a 1,200 lot" until it is automatic.',
  we: "Redo it in the first person: what you decided, who you told, what changed.",
  short: "Situation, what you did, the result. Nothing else.",
  long: "Three sentences: the problem, the action, the number.",
  fillers: 'Redo it with a silent two-second pause instead of "um".',
  pauses:
    "Replay the answer and hold the stop for two seconds without a sound.",
  slow: "Redo it at 120 words a minute, timed here.",
  missed: "Answer again and tick each rubric point as you say it.",
};

export function buildPlan(
  role: string,
  turns: SpokenTurn[],
  weaknesses: Weakness[],
  now: number,
): TwoWeekPlan {
  const weak = weaknesses.length
    ? weaknesses
    : [
        {
          kind: "numbers",
          label: "No number anywhere",
          labelAr: "مفيش أرقام",
          count: 1,
          evidence: "",
          questionIds: [],
        },
      ];
  const weakest = turns
    .filter((t) => t.attempts.length)
    .sort((a, b) => a.attempts.at(-1)!.score - b.attempts.at(-1)!.score)
    .map((t) => t.qid);
  const days: PlanDay[] = [];
  for (let d = 1; d <= 14; d++) {
    const w = weak[(d - 1) % weak.length];
    const [focus, focusAr] = FOCUS[w.kind] ?? [w.label, w.labelAr];
    const pool = weakest.length ? weakest : [openingOf(role).id];
    const questions = Array.from(
      new Set([pool[(d - 1) % pool.length], pool[d % pool.length]]),
    );
    days.push({
      day: d,
      focus,
      focusAr,
      questions,
      drill: DRILL[w.kind] ?? "Redo the question with the fix in mind.",
      done: false,
    });
  }
  return { at: now, role, days };
}
