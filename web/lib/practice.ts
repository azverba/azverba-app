import legacy from "./practice05.json";
import strand from "./practice06.json";
type StrandUnit = (typeof strand.units)[number];
export type PracticeUnit = (typeof legacy.units)[number] &
  Partial<
    Pick<
      StrandUnit,
      | "module_id"
      | "module_title"
      | "module_title_ar"
      | "module_order"
      | "step"
      | "step_label"
      | "step_label_ar"
      | "requires_unit_id"
      | "requires_stage"
      | "content_version"
      | "rubric_version"
      | "concept"
      | "concept_ar"
      | "vocabulary"
      | "listening_script"
    >
  >;
const data: { version: string; note: string; units: PracticeUnit[] } = {
  ...strand,
  units: [...legacy.units, ...strand.units],
};
export const practiceCatalog = data;
export const normalise = (s: string) =>
  s.toLowerCase().replaceAll("’", "'").replace(/\s+/g, " ").trim();
const escape = (s: string) => s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
export function contains(text: string, token: string) {
  return new RegExp(
    "(^|[^a-z0-9])" + escape(normalise(token)) + "(?![a-z0-9])",
  ).test(normalise(text));
}
export function checkPractice(
  u: PracticeUnit,
  text: string,
  answers: Record<string, string> = {},
) {
  const word_count = (text.match(/[A-Za-z0-9]+(?:[':-][A-Za-z0-9]+)*/g) || [])
    .length;
  return {
    word_count,
    checks: u.criteria.map((r) => {
      const values = ("values" in r ? r.values : []) || [];
      const found = values.filter((v) => contains(text, v));
      const detected =
        r.kind === "word_range"
          ? word_count >= ("minimum" in r ? r.minimum || 0 : 0) &&
            word_count <= ("maximum" in r ? r.maximum || 0 : 0)
          : r.kind === "all_tokens"
            ? found.length === values.length
            : found.length > 0;
      return {
        id: r.id,
        label: r.label,
        detected,
        detail:
          r.kind === "word_range"
            ? `${word_count} words`
            : "Detected: " + (found.join(", ") || "none"),
      };
    }),
    retrieval: u.questions.map((q, i) => ({
      index: i,
      answered: !!answers[i]?.trim(),
      detected: (q[1] as string[]).some(
        (v) => normalise(answers[i] || "") === normalise(v),
      ),
      explanation: q[2] as string,
      explanation_ar: q[3] as string,
    })),
    note: data.note,
  };
}
