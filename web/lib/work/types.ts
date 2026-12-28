// Shared shapes for the workplace sections. The content itself is in content.json, extracted
// from the same data the Android build ships, so both clients say the same thing.

export type SamplingPlan = {
  minLot: number;
  maxLot: number;
  code: string;
  sample: number;
  accept: number;
  reject: number;
};
export type LotDecision = {
  id: string;
  partEn: string;
  partAr: string;
  lot: number;
  found: number;
  contextEn: string;
  contextAr: string;
};

export type SupplierMonth = {
  id: string;
  supplierEn: string;
  supplierAr: string;
  periodEn: string;
  periodAr: string;
  lots: number;
  pieces: number;
  defects: number;
  defectEn: string;
  defectAr: string;
  contextEn: string;
  contextAr: string;
};

export type DefectName = {
  key: string;
  en: string;
  ar: string;
  right?: boolean;
};
export type InspectDecision = "accept" | "reject" | "hold";
export type InspectScenario = {
  id: string;
  familyEn: string;
  familyAr: string;
  partEn: string;
  partAr: string;
  arrivedEn: string;
  arrivedAr: string;
  standardEn: string;
  standardAr: string;
  observedEn: string;
  observedAr: string;
  decision: InspectDecision;
  defects: DefectName[];
  whyEn: string;
  whyAr: string;
  ncrModel: string;
  sourceEn: string;
  sourceAr: string;
  partWords: string[];
  lotWord: string;
  requirementWords: string[];
};

export type MonthRow = {
  supplier: string;
  supplierAr: string;
  material: string;
  materialAr: string;
  inspected: number;
  defects: number;
  topDefect: string;
  topDefectAr: string;
};
export type MonthReport = {
  id: string;
  monthEn: string;
  monthAr: string;
  lineEn: string;
  lineAr: string;
  rows: MonthRow[];
  actionEn: string;
  actionAr: string;
};

export type RefCategory = "sampling" | "defects" | "ncr" | "eight_d";
export type RefRow = {
  a: string;
  aAr: string;
  b: string;
  bAr: string;
  c?: string | null;
  cAr?: string | null;
};
export type RefSheet = {
  id: string;
  category: RefCategory;
  titleEn: string;
  titleAr: string;
  introEn: string;
  introAr: string;
  headA: string;
  headAAr: string;
  headB: string;
  headBAr: string;
  headC?: string | null;
  headCAr?: string | null;
  rows: RefRow[];
  notesEn: string[];
  notesAr: string[];
  compact: boolean;
};

export type RubricPoint = { label: string; words: string[] };
export type InterviewQuestion = {
  id: string;
  track: string;
  question: string;
  points: RubricPoint[];
};

/** What the free-AI writing feedback gives back, read the way every section reads it. */
export type AiIssue = { original: string; corrected: string; why: string };
export type AiFix = { corrected: string; issues: AiIssue[] };
