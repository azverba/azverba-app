import inspectionPack from "./inspection_path09.json";
export type WorkPathPack = typeof inspectionPack;
export type Help = {
  audioRequested: boolean;
  transcript: boolean;
  feedback: boolean;
  model: boolean;
  review: boolean;
  language: boolean;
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
export type Work = Help & {
  choices: Record<string, string>;
  firstChoices: Record<string, string>;
  checked: boolean;
  text: string;
  reflection: string;
  snapshots: Snapshot[];
};
export type Card = {
  due: number;
  last: number;
  reviews: number;
  again: number;
  streak: number;
};
export type PathState = {
  version: string;
  index: number;
  steps: Work[];
  cards: Record<string, Card>;
};
export function createWorkPath(pack: WorkPathPack, storagePrefix: string) {
  const pathPack = pack;
  const pathSteps = pack.steps;
  const allTerms = pack.modules.flatMap((m, i) =>
    m.vocabulary.map((v, j) => ({ ...v, id: `${i}:${j}`, module: i })),
  );
  const freshWork = (): Work => ({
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
    language: false,
  });
  const freshPath = (): PathState => ({
    version: pack.version,
    index: 0,
    steps: pathSteps.map(freshWork),
    cards: {},
  });
  const pathKey = (owner: string) =>
    owner ? `${storagePrefix}:${owner}:${pack.version}` : "";
  const words = (s: string) => (s.trim() ? s.trim().split(/\s+/).length : 0);
  const correct = (w: Pick<Work, "choices">, i: number) =>
    pathSteps[i].questions.every((q) => w.choices[q.id] === q.correct_option);
  const done = (w: Work, i: number) =>
    w.snapshots.length >= 2 && correct(w.snapshots[w.snapshots.length - 1], i);
  const canOpen = (s: PathState, i: number) =>
    i >= 0 &&
    i < pathSteps.length &&
    (i === 0 ||
      !!s.steps[i].text ||
      s.steps[i].snapshots.length > 0 ||
      s.steps.slice(0, i).every(done));
  const canKeep = (w: Work, i: number) =>
    words(w.text) >= 60 &&
    words(w.text) <= 160 &&
    w.checked &&
    pathSteps[i].questions.every((q) => !!w.choices[q.id]) &&
    w.snapshots.length < 6 &&
    (!w.snapshots.length ||
      (correct(w, i) &&
        words(w.reflection) >= 5 &&
        w.text.trim() !== w.snapshots[w.snapshots.length - 1].text.trim()));
  const helpKeys = [
    "audioRequested",
    "transcript",
    "feedback",
    "model",
    "review",
    "language",
  ] as const;
  function keep(w: Work, i: number, id: string, at: number): Work {
    return !canKeep(w, i)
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
              help: Object.fromEntries(helpKeys.map((k) => [k, w[k]])) as Help,
            },
          ],
        };
  }
  function rate(
    s: PathState,
    id: string,
    again: boolean,
    at: number,
  ): PathState {
    if (!allTerms.some((t) => t.id === id) || !Number.isFinite(at) || at <= 0)
      return s;
    const c = s.cards[id],
      reviews = (c?.reviews || 0) + 1;
    if (reviews > 10000) return s;
    const streak = again ? 0 : Math.min(5, (c?.streak || 0) + 1);
    return {
      ...s,
      cards: {
        ...s.cards,
        [id]: {
          reviews,
          streak,
          again: (c?.again || 0) + (again ? 1 : 0),
          last: at,
          due:
            at + (again ? 60000 : 86400000 * Math.min(14, 2 ** (streak - 1))),
        },
      },
    };
  }
  function summary(s: PathState, at: number) {
    const completed = s.steps.filter(done).length;
    const due = allTerms.filter(
      (t) => !s.cards[t.id] || s.cards[t.id].due <= at,
    ).length;
    return {
      completed,
      due,
      reviewed: Object.values(s.cards).filter((c) => c.reviews > 0).length,
      next: s.steps.findIndex((w, i) => !done(w, i)),
      firstCorrect: s.steps.reduce(
        (n, w, i) =>
          n +
          pathSteps[i].questions.filter(
            (q) => w.firstChoices[q.id] === q.correct_option,
          ).length,
        0,
      ),
      firstAnswered: s.steps.reduce(
        (n, w) => n + Object.keys(w.firstChoices).length,
        0,
      ),
    };
  }
  function parsePath(raw: string): PathState | null {
    try {
      if (raw.length > 400000) return null;
      const v = JSON.parse(raw);
      if (
        v.version !== pack.version ||
        !Number.isInteger(v.index) ||
        v.index < 0 ||
        v.index >= pathSteps.length ||
        !Array.isArray(v.steps) ||
        v.steps.length !== pathSteps.length
      )
        return null;
      const text = (x: unknown, n: number) => {
        if (typeof x !== "string" || x.length > n) throw Error("text");
        return x;
      };
      const bool = (x: unknown) => {
        if (typeof x !== "boolean") throw Error("boolean");
        return x;
      };
      const object = (x: any) => {
        if (!x || typeof x !== "object" || Array.isArray(x))
          throw Error("object");
        return x;
      };
      const help = (x: any) =>
        Object.fromEntries(
          helpKeys.map((k) => [k, bool(object(x)[k])]),
        ) as Help;
      const choices = (x: any, i: number) => {
        object(x);
        for (const [k, value] of Object.entries(x)) {
          const q = pathSteps[i].questions.find((q) => q.id === k);
          if (!q || !q.options.some((o) => o.id === value))
            throw Error("choice");
        }
        return { ...x } as Record<string, string>;
      };
      const seen = new Set<string>();
      const steps = v.steps.map((w: any, i: number): Work => {
        object(w);
        if (!Array.isArray(w.snapshots) || w.snapshots.length > 6)
          throw Error("snapshots");
        return {
          ...help(w),
          choices: choices(w.choices, i),
          firstChoices: choices(w.firstChoices, i),
          checked: bool(w.checked),
          text: text(w.text, 3000),
          reflection: text(w.reflection, 1000),
          snapshots: w.snapshots.map((snap: any, n: number): Snapshot => {
            object(snap);
            const id = text(snap.id, 100);
            if (
              !id ||
              seen.has(id) ||
              !Number.isFinite(snap.at) ||
              snap.at <= 0 ||
              snap.kind !== (n ? "revision" : "first")
            )
              throw Error("snapshot");
            seen.add(id);
            return {
              id,
              at: snap.at,
              kind: snap.kind,
              text: text(snap.text, 3000),
              reflection: text(snap.reflection, 1000),
              choices: choices(snap.choices, i),
              help: help(snap.help),
            };
          }),
        };
      });
      const cards: Record<string, Card> = {};
      for (const [id, c] of Object.entries(object(v.cards))) {
        const x: any = c;
        if (
          !allTerms.some((t) => t.id === id) ||
          !Number.isInteger(x.reviews) ||
          x.reviews < 1 ||
          x.reviews > 10000 ||
          !Number.isInteger(x.streak) ||
          x.streak < 0 ||
          x.streak > 5 ||
          x.streak > x.reviews ||
          !Number.isInteger(x.again) ||
          x.again < 0 ||
          x.again > x.reviews ||
          !Number.isFinite(x.last) ||
          x.last <= 0 ||
          !Number.isFinite(x.due) ||
          x.due <= x.last ||
          x.due > x.last + 30 * 86400000
        )
          throw Error("card");
        cards[id] = {
          due: x.due,
          last: x.last,
          reviews: x.reviews,
          again: x.again,
          streak: x.streak,
        };
      }
      return { version: v.version, index: v.index, steps, cards };
    } catch {
      return null;
    }
  }
  return {
    pathPack,
    pathSteps,
    allTerms,
    freshWork,
    freshPath,
    pathKey,
    words,
    correct,
    done,
    canOpen,
    canKeep,
    helpKeys,
    keep,
    rate,
    summary,
    parsePath,
  };
}
export const inspectionEngine = createWorkPath(inspectionPack, "inspection09");
export const {
  pathPack,
  pathSteps,
  allTerms,
  freshWork,
  freshPath,
  pathKey,
  words,
  correct,
  done,
  canOpen,
  canKeep,
  helpKeys,
  keep,
  rate,
  summary,
  parsePath,
} = inspectionEngine;
