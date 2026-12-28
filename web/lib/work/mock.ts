import mock from "./mock.json";
import { INTERVIEW_QUESTIONS } from "./data";
import { checkAnswer, type AnswerCheck } from "./coach";
import type { RubricPoint } from "./types";

export type MockRole = { id: string; en: string; ar: string; sub: string };
export type MockQuestion = {
  id: string;
  text: string;
  points: RubricPoint[];
  kind: "opening" | "question" | "follow-up";
};

export const MOCK_ROLES = mock.roles as MockRole[];
const OPENINGS = mock.openings as Record<string, MockQuestion>;
const FOLLOW_UPS = mock.follow_ups as MockQuestion[];

export const MOCK_SIZE = 6;

export type MockTurn = {
  qid: string;
  question: string;
  answer: string;
  points: number;
  covered: string[];
  missing: string[];
  notes: string[];
  words: number;
  seconds: number;
};
export type MockSession = {
  id: string;
  role: string;
  at: number;
  seconds: number;
  score: number;
  turns: MockTurn[];
};

export const trackOf = (role: string) =>
  role === "iqc"
    ? "IQC"
    : role === "sqe"
      ? "SQE"
      : role === "8d"
        ? "8D"
        : "Gulf";

export const opening = (role: string): MockQuestion =>
  OPENINGS[role] ?? OPENINGS.iqc;

export const allMockQuestions = (): MockQuestion[] => [
  ...Object.values(OPENINGS),
  ...FOLLOW_UPS,
];

export function followUp(
  answer: string,
  asked: Set<string>,
): MockQuestion | null {
  const lower = ` ${answer.toLowerCase().replace(/\n/g, " ")} `;
  const count = answer.trim().split(/\s+/).filter(Boolean).length;
  const digits = /\d/.test(answer);
  const any = (...list: string[]) => list.some((w) => lower.includes(w));
  const order: [string, boolean][] = [
    ["fu-short", count < 8],
    ["fu-8d-step", any("8d", "d3", "d4", "d5", "corrective action", "capa")],
    [
      "fu-sampling-number",
      any("aql", "sampling", "sample size", "iso 2859", "inspection level"),
    ],
    ["fu-audit-finding", any("audit")],
    [
      "fu-containment",
      any(
        "containment",
        "contain",
        "quarantine",
        " on hold",
        "stop the line",
        "sorted",
      ),
    ],
    [
      "fu-root-cause",
      any(
        "root cause",
        "5 why",
        "five why",
        "fishbone",
        "ishikawa",
        "why it happened",
      ),
    ],
    ["fu-team", any(" we ", "my team", "with the team", "our team")],
    ["fu-number", digits],
    ["fu-no-number", !digits],
    ["fu-short", count < 30],
  ];
  const id = order.find(([key, holds]) => holds && !asked.has(key))?.[0];
  if (!id) return null;
  return FOLLOW_UPS.find((q) => q.id === id) ?? null;
}

/** The next fresh question from his bank for this role, skipping what the session already asked. */
export function standard(
  role: string,
  asked: Set<string>,
): MockQuestion | null {
  const q = INTERVIEW_QUESTIONS.find(
    (item) => item.track === trackOf(role) && !asked.has(item.id),
  );
  return q
    ? { id: q.id, text: q.question, points: q.points, kind: "question" }
    : null;
}

export function nextQuestion(
  role: string,
  answer: string,
  asked: Set<string>,
  lastKind: string,
): MockQuestion | null {
  return lastKind === "follow-up"
    ? standard(role, asked)
    : (followUp(answer, asked) ?? standard(role, asked));
}

export function scoreSession(turns: MockTurn[]): number {
  if (!turns.length) return 0;
  const points = Math.max(
    1,
    turns.reduce((sum, t) => sum + t.points, 0),
  );
  const coverage = turns.reduce((sum, t) => sum + t.covered.length, 0) / points;
  const lengthOk = turns.filter((t) => t.words >= 45).length / turns.length;
  const numbers =
    turns.filter((t) => /\d/.test(t.answer)).length / turns.length;
  const english =
    1 -
    turns.filter((t) =>
      t.notes.some(
        (n) => n.startsWith("Drop the filler") || n.includes('"we"'),
      ),
    ).length /
      turns.length;
  return Math.min(
    100,
    Math.max(
      0,
      Math.trunc(coverage * 55 + lengthOk * 15 + numbers * 15 + english * 15),
    ),
  );
}

export const band = (score: number) =>
  score >= 80
    ? "Strong for a first pass"
    : score >= 65
      ? "Getting there"
      : "Needs work";
export const bandAr = (score: number) =>
  score >= 80 ? "قوي كبداية" : score >= 65 ? "في الطريق" : "محتاج شغل";

const THIRD_PERSON: Record<string, string> = {
  names: "name",
  checks: "check",
  says: "say",
  separates: "separate",
  puts: "put",
  records: "record",
  contains: "contain",
  proves: "prove",
  gives: "give",
  shows: "show",
  mentions: "mention",
  owns: "own",
  explains: "explain",
  compares: "compare",
  ties: "tie",
  keeps: "keep",
  writes: "write",
  states: "state",
  walks: "walk",
  quantifies: "quantify",
};

/** A rubric label turned into something he can act on. */
export function advice(label: string): string {
  const t = label.trim();
  if (!t) return t;
  if (/[.!?]$/.test(t)) return t;
  const [first, ...rest] = t.split(" ");
  const verb = THIRD_PERSON[first];
  return verb
    ? `Make sure you ${verb}${rest.length ? ` ${rest.join(" ")}` : ""}.`
    : `Cover ${t}.`;
}

export function topThree(turns: MockTurn[]): string[] {
  const out: string[] = [];
  const count = (list: string[]) => {
    const totals = new Map<string, number>();
    list.forEach((item) => totals.set(item, (totals.get(item) ?? 0) + 1));
    return [...totals.entries()]
      .sort((a, b) => b[1] - a[1])
      .map(([key]) => key);
  };
  count(turns.flatMap((t) => t.missing)).forEach((key) => {
    if (out.length < 3) out.push(key);
  });
  count(turns.flatMap((t) => t.notes)).forEach((key) => {
    if (out.length < 3 && !out.includes(key)) out.push(key);
  });
  [
    "Put one number in every answer: a rate, a lot size, or a date.",
    "Keep an answer between 60 and 120 words. Two minutes is the ceiling.",
    'Say "I" when the action was yours; the interviewer is hiring you.',
  ].forEach((line) => {
    if (out.length < 3 && !out.includes(line)) out.push(line);
  });
  return out.slice(0, 3);
}

/** One answered question, checked the same way the interview page checks a single answer. */
export function turnFor(
  q: MockQuestion,
  answer: string,
  seconds: number,
): MockTurn {
  const check: AnswerCheck = checkAnswer(
    { id: q.id, track: "", question: q.text, points: q.points },
    answer,
  );
  return {
    qid: q.id,
    question: q.text,
    answer,
    points: q.points.length,
    covered: check.covered,
    missing: check.missing,
    notes: check.notes,
    words: check.words,
    seconds,
  };
}

export const clock = (seconds: number) =>
  `${String(Math.floor(seconds / 60)).padStart(2, "0")}:${String(seconds % 60).padStart(2, "0")}`;
