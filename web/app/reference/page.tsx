"use client";
import { useState } from "react";
import Shell from "@/components/Shell";
import { useI18n } from "@/lib/i18n";
import { REF_SHEETS } from "@/lib/work/data";
import type { RefCategory, RefSheet } from "@/lib/work/types";
import { Panel } from "@/components/WorkUI";

const CATEGORIES: { key: RefCategory; en: string; ar: string }[] = [
  { key: "sampling", en: "Sampling", ar: "العينات" },
  { key: "defects", en: "Defects", ar: "العيوب" },
  { key: "ncr", en: "NCR", ar: "الـNCR" },
  { key: "eight_d", en: "8D", ar: "8D" },
];

const haystack = (sheet: RefSheet) =>
  [
    sheet.titleEn,
    sheet.titleAr,
    sheet.introEn,
    sheet.introAr,
    ...sheet.rows.flatMap((r) => [
      r.a,
      r.aAr,
      r.b,
      r.bAr,
      r.c ?? "",
      r.cAr ?? "",
    ]),
    ...sheet.notesEn,
    ...sheet.notesAr,
  ]
    .join(" ")
    .toLowerCase();

export default function Reference() {
  const { lang } = useI18n();
  const ar = lang === "ar";
  const [query, setQuery] = useState("");
  const [category, setCategory] = useState<RefCategory | "">("");
  const [open, setOpen] = useState("");

  const q = query.trim().toLowerCase();
  const sheets = REF_SHEETS.filter(
    (s) =>
      (category === "" || s.category === category) &&
      (!q || haystack(s).includes(q)),
  );

  return (
    <Shell>
      <p className="eyebrow">{ar ? "٦ · المراجع" : "6 · REFERENCE"}</p>
      <h1>{ar ? "المراجع" : "Reference"}</h1>
      <p className="page-intro">
        {ar
          ? "أوراقك على الترابيزة: جدول الـAQL، فئات العيوب وأسماؤها، مسار الـNCR، والـ8D بالدليل اللي كل خطوة بتحمله."
          : "Your own sheets for the desk: the AQL table, the defect classes and their names, the NCR flow, and the 8D with the evidence each step carries."}
      </p>

      <label className="w-field">
        <span>{ar ? "ابحث في الأوراق" : "Search the sheets"}</span>
        <input
          dir="ltr"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder={
            ar ? "خدش، containment، 8D…" : "scratch, containment, 8D…"
          }
        />
      </label>

      <div className="w-chips" style={{ marginTop: 12 }}>
        <button
          className="w-chip"
          aria-pressed={category === ""}
          onClick={() => setCategory("")}
        >
          {ar ? "الكل" : "All"}
        </button>
        {CATEGORIES.map((c) => (
          <button
            key={c.key}
            className="w-chip"
            aria-pressed={category === c.key}
            onClick={() => setCategory(category === c.key ? "" : c.key)}
          >
            {ar ? c.ar : c.en}
          </button>
        ))}
      </div>

      {sheets.length === 0 && (
        <Panel>
          <p>
            {ar
              ? `مفيش حاجة بتطابق "${query}". جرّب اسم العيب بالإنجليزي أو العربي، أو اسم خطوة زي الاحتواء.`
              : `Nothing matches "${query}". Try the English or the Arabic word for the defect, or a step name like containment.`}
          </p>
        </Panel>
      )}

      {sheets.map((sheet) => {
        const expanded = open === sheet.id;
        const categoryLabel = CATEGORIES.find((c) => c.key === sheet.category);
        return (
          <section key={sheet.id} className="card w-panel">
            <button
              className="ghost"
              style={{
                width: "100%",
                textAlign: "start",
                border: 0,
                background: "none",
                padding: 0,
              }}
              onClick={() => setOpen(expanded ? "" : sheet.id)}
              aria-expanded={expanded}
            >
              <span className="eyebrow">
                {ar ? categoryLabel?.ar : categoryLabel?.en}
              </span>
              <span
                style={{
                  display: "block",
                  fontWeight: 700,
                  fontSize: "1rem",
                  margin: "4px 0",
                }}
                dir={ar ? "rtl" : "ltr"}
              >
                {ar ? sheet.titleAr : sheet.titleEn}
              </span>
              <span
                className="muted"
                style={{ display: "block", fontSize: ".86rem" }}
              >
                {ar ? sheet.introAr : sheet.introEn}
              </span>
              <span
                aria-hidden="true"
                style={{
                  float: ar ? "left" : "right",
                  fontWeight: 700,
                  color: "var(--accent)",
                }}
              >
                {expanded ? "−" : "+"}
              </span>
            </button>

            {expanded && (
              <div style={{ marginTop: 12 }}>
                <table className="w-table">
                  <thead>
                    <tr>
                      <th>{ar ? sheet.headAAr : sheet.headA}</th>
                      <th>{ar ? sheet.headBAr : sheet.headB}</th>
                      {sheet.headC ? (
                        <th>{ar ? sheet.headCAr : sheet.headC}</th>
                      ) : null}
                    </tr>
                  </thead>
                  <tbody>
                    {sheet.rows.map((row, i) => (
                      <tr key={i}>
                        <td>
                          <strong
                            dir={/[\u0600-\u06FF]/.test(row.a) ? "rtl" : "ltr"}
                          >
                            {ar ? row.aAr : row.a}
                          </strong>
                        </td>
                        <td>{ar ? row.bAr : row.b}</td>
                        {row.c ? (
                          <td className="muted">{ar ? row.cAr : row.c}</td>
                        ) : sheet.headC ? (
                          <td />
                        ) : null}
                      </tr>
                    ))}
                  </tbody>
                </table>
                {sheet.notesEn.length > 0 && (
                  <ul className="w-notes">
                    {sheet.notesEn.map((note, i) => (
                      <li key={i} className="ok">
                        {ar ? (sheet.notesAr[i] ?? note) : note}
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            )}
          </section>
        );
      })}

      <p className="evidence-note">
        {ar
          ? "دي أوراقنا، مكتوبة من القواعد اللي المصنع شغال بيها. المواصفة نفسها مش منقولة هنا: اشتريها من الناشر لو محتاج النص الرسمي."
          : "These are our own sheets, written from the rules the plant works to. The standard itself is not reproduced here: buy it from the publisher when you need the normative text."}
      </p>
    </Shell>
  );
}
