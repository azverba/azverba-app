import content from "./sentence_coach07.json";
export const sentenceCoach = content;
export type CoachModule = (typeof content.modules)[number];
export type CoachCase = CoachModule["cases"][number];
export type CoachCaseState = {
  choice: string;
  first: string;
  checked: boolean;
  rewrite: string;
  compared: boolean;
};
export type CoachState = {
  version: string;
  index: number;
  cases: CoachCaseState[];
};
export const freshCoach = (m: CoachModule): CoachState => ({
  version: content.version,
  index: 0,
  cases: m.cases.map(() => ({
    choice: "",
    first: "",
    checked: false,
    rewrite: "",
    compared: false,
  })),
});
export const coachStorageKey = (owner: string, module: string) =>
  owner ? `sentencecoach07:${owner}:${module}:${content.version}` : "";
export function parseCoach(raw: string, m: CoachModule): CoachState | null {
  try {
    const v = JSON.parse(raw);
    if (
      v.version !== content.version ||
      !Number.isInteger(v.index) ||
      v.index < 0 ||
      v.index >= m.cases.length ||
      !Array.isArray(v.cases) ||
      v.cases.length !== m.cases.length
    )
      return null;
    const cases = v.cases.map((x: unknown, i: number) => {
      if (!x || typeof x !== "object") throw Error("state");
      const a = x as CoachCaseState;
      const ids = ["", ...m.cases[i].options.map((o) => o.id)];
      if (
        !ids.includes(a.choice) ||
        !ids.includes(a.first) ||
        typeof a.checked !== "boolean" ||
        typeof a.compared !== "boolean" ||
        typeof a.rewrite !== "string" ||
        a.rewrite.length > 1000
      )
        throw Error("state");
      const correct =
        m.cases[i].options.find((o) => o.id === a.choice)?.correct === true;
      return {
        choice: a.choice,
        first: a.first,
        checked: a.checked && !!a.choice,
        rewrite: a.rewrite,
        compared:
          a.compared && a.checked && correct && a.rewrite.trim().length >= 10,
      };
    });
    return { version: content.version, index: v.index, cases };
  } catch {
    return null;
  }
}
export const choiceFits = (c: CoachCase, s: CoachCaseState) =>
  s.checked && c.options.find((x) => x.id === s.choice)?.correct === true;
export function updateCoach(
  s: CoachState,
  change: Partial<CoachCaseState>,
): CoachState {
  return {
    ...s,
    cases: s.cases.map((x, i) => (i === s.index ? { ...x, ...change } : x)),
  };
}
