/** Local format hints, never a grammar or technical-fact score. No network. */
export function writingChecks(text: string, doc = "supplier_email"): string[] {
  const issues: string[] = [];
  const lines = text.split(/\r?\n/);
  if (!text.trim()) return ["Draft is empty."];
  if (/\[[^\]]+\]/.test(text))
    issues.push("Unfilled bracketed placeholders remain.");
  if (lines.some((x) => /^\s*[^:\n]{1,55}:\s*$/.test(x)))
    issues.push("A labelled section is empty.");
  const email = ["supplier_email", "followup_email"].includes(doc);
  if (email && !/^subject\s*:\s*\S/im.test(text))
    issues.push("Add a nonempty Subject: line.");
  if (
    ["quality_report", "iqc_report", "rma_report", "presentation"].includes(
      doc,
    ) &&
    !/^(title|period|subject)( and reference)?\s*:\s*\S/im.test(text)
  )
    issues.push("Add a title or period heading.");
  const required: Record<string, string[]> = {
    ncr: ["Requirement", "Observed evidence", "Requested action"],
    capa: ["Effectiveness criteria", "Results", "Pending evidence"],
    meeting_minutes: ["Decisions", "Actions"],
    quality_report: ["Scope", "Results", "Limitations"],
    "8d": ["D2", "D3", "D4"],
  };
  for (const section of required[doc] || [])
    if (!new RegExp("^\\s*" + section + "[^:\\n]*:\\s*\\S", "im").test(text))
      issues.push("Check required section: " + section + ".");
  if (/(^|[.!?]\s+)[a-z]/m.test(text.replace(/^Subject:.*$/gim, "")))
    issues.push("Check sentence-start capitalization.");
  if (/\S {2,}\S/.test(text)) issues.push("Repeated spaces inside a line.");
  if (
    /[ ,;:]$/.test(text.trim()) ||
    /[!?.,]{2,}/.test(text) ||
    /\s+[,.!?;]/.test(text)
  )
    issues.push("Check basic punctuation or spacing.");
  if (
    lines.some((x) => /^\s*-\s+/.test(x)) &&
    lines.some((x) => /^\s*[•*]\s+/.test(x))
  )
    issues.push("Use a consistent bullet style.");
  if (lines.some((x) => /\t/.test(x)))
    issues.push("Tabs may misalign; use consistent spacing.");
  return issues;
}
