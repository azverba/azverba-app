import content from "./content.json";
import type {
  InterviewQuestion,
  LotDecision,
  MonthReport,
  RefSheet,
  SamplingPlan,
  SupplierMonth,
  InspectScenario,
} from "./types";

/** ISO 2859-1, general level II, AQL 0.65, single sampling, normal inspection. */
export const AQL_LADDER = content.aql_ladder as SamplingPlan[];
export const LOT_DECISIONS = content.lots as LotDecision[];
export const SUPPLIER_MONTHS = content.supplier_months as SupplierMonth[];
export const INSPECT_SCENARIOS = content.inspect as InspectScenario[];
export const MONTH_REPORTS = content.months as MonthReport[];
export const REF_SHEETS = content.sheets as RefSheet[];
export const INTERVIEW_QUESTIONS = content.interview as InterviewQuestion[];

export const INSPECT_FAMILIES: [string, string][] = INSPECT_SCENARIOS.map(
  (s): [string, string] => [s.familyEn, s.familyAr],
).filter(([en], i, all) => all.findIndex(([other]) => other === en) === i);

export const MONTH_SUPPLIERS: [string, string][] = MONTH_REPORTS.flatMap((m) =>
  m.rows.map((r): [string, string] => [r.supplier, r.supplierAr]),
).filter(([en], i, all) => all.findIndex(([other]) => other === en) === i);
