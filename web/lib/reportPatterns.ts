import data from "../../backend/app/content/report_patterns.json";
export type ReportEntry = {
  id: string;
  kind: string;
  term: string;
  arabic: string;
  definition: string;
  example: string;
  matches: number;
};
export type ReportResult = {
  entries: ReportEntry[];
  numbers: { value: string; context: string }[];
  truncatedNumbers: boolean;
};
export const SAMPLE_REPORT =
  "Fictional Line 2 day shift: We inspected 1,200 units. Eighteen units were nonconforming (1.5%). Lot D17 remains on hold. The root cause is not yet verified. The next update needs an action owner and a dated checkpoint.";
function normalize(text: string) {
  return text
    .toLowerCase()
    .replace(/[\u064B-\u065F\u0670\u0640]/g, "")
    .replace(/[أإآ]/g, "ا")
    .replace(/ى/g, "ي")
    .replace(/\s+/g, " ")
    .trim();
}
function escape(text: string) {
  return text.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}
export function extractReport(input: string): ReportResult {
  if (input.length > data.limit)
    throw new Error("Report exceeds 12,000 characters.");
  const text = normalize(input);
  const entries: ReportEntry[] = data.entries.flatMap((entry) => {
    // Count token/phrase aliases once per starting position, including overlapping aliases.
    const positions = new Set<number>();
    for (const alias of new Set(entry.aliases.map(normalize))) {
      const re = new RegExp(
        `(^|[^\\p{L}\\p{N}_])(${escape(alias)})(?=$|[^\\p{L}\\p{N}_])`,
        "gu",
      );
      for (const m of text.matchAll(re)) positions.add(m.index! + m[1].length);
    }
    return positions.size
      ? [
          {
            id: entry.id,
            kind: entry.kind,
            term: entry.term,
            arabic: entry.arabic,
            definition: entry.definition,
            example: entry.example,
            matches: positions.size,
          },
        ]
      : [];
  });
  const numbers: { value: string; context: string }[] = [];
  const re =
    /(?<![\p{L}\p{N}_])[-+]?\p{Nd}+(?:[.,\u066B\u066C]\p{Nd}+)*(?:\s?[%٪])?(?![\p{L}\p{N}_])/gu;
  let truncatedNumbers = false;
  for (const match of input.matchAll(re)) {
    if (numbers.length === 20) {
      truncatedNumbers = true;
      break;
    }
    const at = match.index!;
    const start = Math.max(0, input.lastIndexOf("\n", at) + 1, at - 55);
    const next = input.indexOf("\n", at);
    const end = Math.min(
      input.length,
      next < 0 ? input.length : next,
      at + match[0].length + 75,
    );
    numbers.push({ value: match[0], context: input.slice(start, end).trim() });
  }
  return { entries, numbers, truncatedNumbers };
}
