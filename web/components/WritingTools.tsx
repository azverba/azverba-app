"use client";
import CloudCopy from "./CloudCopy";
import { writingChecks } from "@/lib/writingChecks";
import { useEffect, useState } from "react";
import { api } from "@/lib/api";
import { supabase } from "@/lib/supabase";
import { useI18n } from "@/lib/i18n";
export default function WritingTools({
  text,
  doc,
  onUse,
}: {
  text: string;
  doc: string;
  onUse: (doc: string, text: string) => void;
}) {
  const { lang } = useI18n(),
    ar = lang === "ar";
  const [d, setD] = useState<any>(null),
    [err, setErr] = useState(""),
    [history, setHistory] = useState<any[]>([]),
    [saved, setSaved] = useState<string[]>([]),
    [key, setKey] = useState("");
  useEffect(() => {
    let active = true;
    async function load() {
      try {
        const { data } = await supabase().auth.getSession();
        const k = `qenglish:templates:${data.session?.user.id}`;
        if (!active) return;
        setKey(k);
        try {
          setSaved(JSON.parse(localStorage.getItem(k) || "[]"));
        } catch {}
        const [l, h] = await Promise.all([
          api("/writing/tools/library"),
          api("/writing/submissions"),
        ]);
        if (active) {
          setD(l);
          setHistory(h);
        }
      } catch (e: any) {
        if (active) setErr(e.message);
      }
    }
    load();
    return () => {
      active = false;
    };
  }, []);
  function toggle(id: string) {
    const next = saved.includes(id)
      ? saved.filter((x) => x !== id)
      : [...saved, id];
    setSaved(next);
    try {
      localStorage.setItem(key, JSON.stringify(next));
    } catch {
      setErr("Could not save favourites on this browser.");
    }
  }
  const issues = writingChecks(text, doc);
  return (
    <>
      <CloudCopy
        resource="template-favourites"
        payload={{ ids: saved }}
        disabled={!key || !d}
        onUse={(p) => {
          setSaved(p.ids);
          try {
            localStorage.setItem(key, JSON.stringify(p.ids));
          } catch {
            setErr("Could not save local favourites.");
          }
        }}
      />
      {err && (
        <p dir="auto" role="alert" className="err">
          {err}
        </p>
      )}
      {d && (
        <section className="card">
          <h2>
            {ar ? "مكتبة القوالب والتدريب" : "Templates and writing practice"}
          </h2>
          <p>
            {ar
              ? "قوالب وأمثلة ثابتة بدون استهلاك ذكاء اصطناعي. المفضلة محلية، ونسختها السحابية اختيارية من الأزرار بالأعلى."
              : "Static tools, no AI quota. Favourites stay local unless you choose the cloud-copy controls above."}
          </p>
          {[...d.templates, ...(d.professional_library || [])]
            .sort(
              (a: any, b: any) =>
                Number(saved.includes(b.id)) - Number(saved.includes(a.id)),
            )
            .map((t: any) => (
              <details key={t.id} dir="ltr">
                <summary>
                  {saved.includes(t.id) ? "★ " : ""}
                  {t.title}
                </summary>
                <p>{t.task}</p>
                <p>{t.purpose}</p>
                <p>{t.structure?.join(" → ")}</p>
                <ul>
                  {t.professional_expressions?.map((x: string) => (
                    <li key={x}>{x}</li>
                  ))}
                </ul>
                <p>{t.technical_vocabulary?.join(" · ")}</p>
                {t.grammar_mistakes?.map((x: string) => <p key={x}>{x}</p>)}
                {t.fictional_example && (
                  <details>
                    <summary>Complete fictional example</summary>
                    <pre dir="ltr" style={{ whiteSpace: "pre-wrap" }}>
                      {t.fictional_example}
                    </pre>
                  </details>
                )}
                <pre style={{ whiteSpace: "pre-wrap" }} dir="ltr">
                  {t.text}
                </pre>
                <div className="row">
                  <button
                    type="button"
                    onClick={() => {
                      if (
                        !text.trim() ||
                        confirm(
                          ar
                            ? "استبدال النص الحالي بالقالب؟"
                            : "Replace the current draft with this template?",
                        )
                      )
                        onUse(t.doc_type, t.text);
                    }}
                  >
                    {ar ? "استخدم القالب" : "Use template"}
                  </button>
                  <button
                    type="button"
                    className="ghost"
                    onClick={() => toggle(t.id)}
                  >
                    {saved.includes(t.id) ? "★ Saved" : "☆ Save"}
                  </button>
                </div>
              </details>
            ))}
          <h3>
            {ar ? "أخطاء شائعة: قبل وبعد" : "Common mistakes: before and after"}
          </h3>
          {d.examples.map((e: any, i: number) => (
            <article key={i}>
              <p dir="ltr">
                <mark>{e.before}</mark> → {e.after}
              </p>
              <p>{ar ? e.why_ar : e.why}</p>
            </article>
          ))}
          <details>
            <summary>
              {ar ? "مراجعة محلية بدون AI" : "Local preflight, no AI"}
            </summary>
            <ul dir="ltr">
              {d.checklist.map((c: string) => (
                <li key={c}>{c}</li>
              ))}
            </ul>
            <p role="status" dir="ltr">
              {issues.length
                ? issues.join(" ")
                : "No basic formatting hints. This is not complete grammar correction or fact verification."}
            </p>
          </details>
        </section>
      )}
      <section className="card">
        <h2>{ar ? "سجل الكتابة المحفوظ" : "Saved writing history"}</h2>
        {!history.length && (
          <p>
            {ar
              ? "مفيش تقييمات كتابة محفوظة لسه."
              : "No saved writing evaluations yet."}
          </p>
        )}
        {history.map((h) => (
          <details key={h.id}>
            <summary>
              {h.created_at.slice(0, 10)} · {h.doc_type}
            </summary>
            <p dir="ltr">{h.preview}</p>
            <button
              className="ghost"
              onClick={async () => {
                try {
                  const x = await api(`/writing/submissions/${h.id}`);
                  if (!text.trim() || confirm("Replace the current draft?"))
                    onUse(x.submission.doc_type, x.submission.original_text);
                } catch (e: any) {
                  setErr(e.message);
                }
              }}
            >
              {ar ? "افتح النص الأصلي" : "Open original draft"}
            </button>
          </details>
        ))}
      </section>
    </>
  );
}
