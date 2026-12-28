"use client";
import ToolWorkspace from "@/components/ToolWorkspace";
import { useState } from "react";
import Shell from "@/components/Shell";
import { api } from "@/lib/api";
import { useI18n } from "@/lib/i18n";
import CloudCopy from "@/components/CloudCopy";
import WritingTools from "@/components/WritingTools";
const DOCS = [
  "supplier_email",
  "followup_email",
  "ncr",
  "8d",
  "capa",
  "iqc_report",
  "quality_report",
  "rma_report",
  "meeting_minutes",
  "problem_statement",
  "presentation",
];
export default function Writing() {
  const { t, lang } = useI18n();
  const [doc, setDoc] = useState("supplier_email");
  const [mode, setMode] = useState("editor");
  const [text, setText] = useState("");
  const [res, setRes] = useState<any>(null);
  const [err, setErr] = useState("");
  const [busy, setBusy] = useState(false);
  async function run() {
    setBusy(true);
    setErr("");
    setRes(null);
    try {
      setRes(
        await api("/writing/evaluate", { body: { doc_type: doc, mode, text } }),
      );
    } catch (e: any) {
      setErr(e.message);
    } finally {
      setBusy(false);
    }
  }
  const fb = res?.feedback;
  return (
    <Shell>
      <ToolWorkspace kind="writing">
        <p className="eyebrow">WRITE / AZVERBA</p>
        <h1>{t("writing")}</h1>
        <section className="card az-writing-editor">
          <h2>{lang === "ar" ? "مسودتك، الأول" : "Your draft comes first"}</h2>
          <p>
            {lang === "ar"
              ? "اختار نوع المستند وطريقة المراجعة، واكتب بوقائع خيالية."
              : "Choose a document and review style. Use fictional details."}
          </p>
          <div className="writing-controls">
            <select
              value={doc}
              dir="ltr"
              onChange={(e) => setDoc(e.target.value)}
              aria-label="Document type"
              style={{ width: "100%" }}
            >
              {DOCS.map((d) => (
                <option key={d} value={d}>
                  {d.replaceAll("_", " ")}
                </option>
              ))}
            </select>
            <button
              className={mode === "teacher" ? "" : "ghost"}
              onClick={() => setMode("teacher")}
              aria-pressed={mode === "teacher"}
            >
              {t("teacher")}
            </button>
            <button
              className={mode === "editor" ? "" : "ghost"}
              onClick={() => setMode("editor")}
              aria-pressed={mode === "editor"}
            >
              {t("editor")}
            </button>
          </div>
          <textarea
            aria-label={
              lang === "ar"
                ? "تقريرك أو إيميلك بالإنجليزية"
                : "Your report or email in English"
            }
            style={{ marginBlockStart: 12 }}
            dir="ltr"
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder="Write or paste your report/email (English)…"
          />
          <p className="muted">
            {lang === "ar"
              ? "راجع الكميات والتواريخ وأكواد الدفعات والالتزامات في أي صياغة بالذكاء الاصطناعي. الفحوصات الآلية مش ضمان لحفظ كل حقيقة أو معنى."
              : "Always verify quantities, dates, lot codes and commitments in AI rewrites. Automated checks cannot guarantee that every fact or meaning is preserved."}
          </p>
          <button onClick={run} disabled={busy || text.trim().length < 10}>
            {busy ? t("loading") : t("evaluate")}
          </button>
        </section>
        {err && (
          <p dir="auto" className="err" role="alert">
            {err}
          </p>
        )}
        {fb && (
          <>
            {res.facts_warning && (
              <div className="card">
                <strong className="warn">⚠ {res.facts_warning.message}</strong>
                <div>{res.facts_warning.missing.join(", ")}</div>
              </div>
            )}
            <div className="card">
              <h2>
                {lang === "ar"
                  ? "ملاحظات المراجعة الآلية"
                  : "AI review indicators"}
              </h2>
              <p className="muted">
                {lang === "ar"
                  ? "تخص النص ده فقط، مش مستواك العام أو اعتماد فني."
                  : "These describe this text, not your overall level or technical approval."}
              </p>
              {Object.entries(fb.scores).map(([k, v]: any) => (
                <div key={k}>
                  <div className="row">
                    <span style={{ width: 110, textTransform: "capitalize" }}>
                      {k}
                    </span>
                    <div className="bar" style={{ flex: 1 }}>
                      <i style={{ width: `${v}%` }} />
                    </div>
                    <span>{v}</span>
                  </div>
                </div>
              ))}
            </div>
            <div className="card">
              <h2>Original</h2>
              <p dir="ltr" style={{ whiteSpace: "pre-wrap" }}>
                {res.submission.original_text}
              </p>
            </div>
            <div className="card">
              <h2>Corrected</h2>
              <p dir="ltr" style={{ whiteSpace: "pre-wrap" }}>
                {fb.corrected_text}
              </p>
            </div>
            <div className="card">
              <h2>Professional version</h2>
              <p dir="ltr" style={{ whiteSpace: "pre-wrap" }}>
                {fb.professional_text}
              </p>
              <button
                className="ghost"
                onClick={() =>
                  navigator.clipboard.writeText(fb.professional_text)
                }
              >
                Copy
              </button>
            </div>
            {fb.errors.length > 0 && (
              <div className="card">
                <h2>Mistakes</h2>
                {fb.errors.map((e: any, i: number) => (
                  <div key={i} style={{ marginBlockEnd: 12 }}>
                    <div dir="ltr">
                      <mark>{e.original}</mark> → <strong>{e.corrected}</strong>{" "}
                      <span className="muted">({e.type})</span>
                    </div>
                    <div className="muted" dir="ltr">
                      {e.rule_en}
                    </div>
                    <div className="muted">{e.explanation_ar}</div>
                  </div>
                ))}
              </div>
            )}
            {res.questions_for_author?.length > 0 && (
              <div className="card">
                <h2>Please confirm</h2>
                <ul>
                  {res.questions_for_author.map((q: string, i: number) => (
                    <li key={i}>{q}</li>
                  ))}
                </ul>
              </div>
            )}
            {fb.followup_exercise && (
              <div className="card">
                <h2>Practice next</h2>
                <p>
                  <strong>{fb.followup_exercise.scenario}</strong>
                </p>
                <p>{fb.followup_exercise.task}</p>
              </div>
            )}
          </>
        )}
        <CloudCopy
          resource="writing-draft"
          payload={{ text, doc_type: doc }}
          disabled={busy}
          onUse={(p) => {
            setText(p.text);
            setDoc(p.doc_type);
            setRes(null);
          }}
        />
        <WritingTools
          doc={doc}
          text={text}
          onUse={(d, x) => {
            setDoc(d);
            setText(x);
            setRes(null);
          }}
        />
      </ToolWorkspace>
    </Shell>
  );
}
