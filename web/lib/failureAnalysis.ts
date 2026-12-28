import pack from "./failure_analysis08.json";
export const failureUnit = pack;
export type Question = {
  id: string;
  question: string;
  question_ar: string;
  options: { id: string; text: string }[];
  correct_option: string;
  feedback: string;
  feedback_ar: string;
};
export type FailureCase = {
  id: string;
  reading: string;
  audio: { speaker: string; text: string }[];
  questions?: Question[];
  writing_prompt: string;
  writing_prompt_ar: string;
  model?: string | null;
  review_facts?: string[];
  review_facts_ar?: string[];
};
export const failureCases = [
  pack.worked_case,
  pack.transfer_case,
  pack.delayed_case,
] as FailureCase[];
export type Help = {
  audioRequested: boolean;
  transcript: boolean;
  feedback: boolean;
  model: boolean;
  review: boolean;
};
export type Snapshot = {
  id: string;
  at: number;
  kind: "first" | "revision";
  text: string;
  reflection: string;
  choices: Record<string, string>;
  help: Help;
};
export type CaseWork = Help & {
  choices: Record<string, string>;
  firstChoices: Record<string, string>;
  checked: boolean;
  text: string;
  reflection: string;
  snapshots: Snapshot[];
};
export type FailureState = {
  version: string;
  index: number;
  cases: CaseWork[];
};
export const freshWork = (): CaseWork => ({
  choices: {},
  firstChoices: {},
  checked: false,
  text: "",
  reflection: "",
  snapshots: [],
  audioRequested: false,
  transcript: false,
  feedback: false,
  model: false,
  review: false,
});
export const freshFailure = (): FailureState => ({
  version: pack.version,
  index: 0,
  cases: failureCases.map(freshWork),
});
export const wordCount = (text: string) =>
  text.trim() ? text.trim().split(/\s+/).length : 0;
export const failureKey = (owner: string) =>
  owner ? `failure08:${owner}:${pack.version}` : "";
export const canOpenCase = (state: FailureState, i: number) =>
  i === 0 || state.cases[i - 1].snapshots.length >= 2;
export const canSnapshot = (w: CaseWork, c: FailureCase) =>
  wordCount(w.text) >= 80 &&
  wordCount(w.text) <= 140 &&
  (c.questions || []).every((q) => !!w.choices[q.id]) &&
  (w.snapshots.length === 0 ||
    (wordCount(w.reflection) >= 5 &&
      w.text.trim() !== w.snapshots[w.snapshots.length - 1].text.trim())) &&
  w.snapshots.length < 12;
const help = (w: Help): Help => ({
  audioRequested: w.audioRequested,
  transcript: w.transcript,
  feedback: w.feedback,
  model: w.model,
  review: w.review,
});
export const addSnapshot = (
  w: CaseWork,
  c: FailureCase,
  id: string,
  at: number,
): CaseWork =>
  !canSnapshot(w, c)
    ? w
    : {
        ...w,
        snapshots: [
          ...w.snapshots,
          {
            id,
            at,
            kind: w.snapshots.length ? "revision" : "first",
            text: w.text,
            reflection: w.reflection,
            choices: { ...w.choices },
            help: help(w),
          },
        ],
      };
export function parseFailure(raw: string): FailureState | null {
  try {
    const v = JSON.parse(raw);
    if (
      v.version !== pack.version ||
      !Number.isInteger(v.index) ||
      v.index < 0 ||
      v.index > 2 ||
      !Array.isArray(v.cases) ||
      v.cases.length !== 3
    )
      return null;
    const text = (x: unknown, max: number) => {
      if (typeof x !== "string" || x.length > max) throw Error("text");
      return x;
    };
    const bool = (x: unknown) => {
      if (typeof x !== "boolean") throw Error("boolean");
      return x;
    };
    const getHelp = (x: any): Help => ({
      audioRequested: bool(x.audioRequested),
      transcript: bool(x.transcript),
      feedback: bool(x.feedback),
      model: bool(x.model),
      review: bool(x.review),
    });
    const choices = (x: any, c: FailureCase): Record<string, string> => {
      if (!x || Array.isArray(x) || typeof x !== "object")
        throw Error("choices");
      for (const [k, value] of Object.entries(x)) {
        const q = c.questions?.find((q) => q.id === k);
        if (!q || !q.options.some((o) => o.id === value)) throw Error("choice");
      }
      return { ...x };
    };
    const cases = v.cases.map((w: any, i: number): CaseWork => {
      const c = failureCases[i];
      if (!w || !Array.isArray(w.snapshots) || w.snapshots.length > 12)
        throw Error("snapshots");
      const seen = new Set<string>();
      const snapshots = w.snapshots.map((s: any, n: number): Snapshot => {
        const id = text(s.id, 100);
        if (
          !id ||
          seen.has(id) ||
          !Number.isFinite(s.at) ||
          s.at <= 0 ||
          s.kind !== (n === 0 ? "first" : "revision")
        )
          throw Error("snapshot");
        seen.add(id);
        return {
          id,
          at: s.at,
          kind: s.kind,
          text: text(s.text, 6000),
          reflection: text(s.reflection, 1000),
          choices: choices(s.choices, c),
          help: getHelp(s.help),
        };
      });
      return {
        ...getHelp(w),
        choices: choices(w.choices, c),
        firstChoices: choices(w.firstChoices, c),
        checked: bool(w.checked),
        text: text(w.text, 6000),
        reflection: text(w.reflection, 1000),
        snapshots,
      };
    });
    return { version: v.version, index: v.index, cases };
  } catch {
    return null;
  }
}
