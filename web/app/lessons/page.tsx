"use client";
import { useEffect, useState } from "react";
import Link from "next/link";
import Shell from "@/components/Shell";
import { api } from "@/lib/api";
import { useI18n } from "@/lib/i18n";
export default function Lessons() {
  const { lang } = useI18n();
  const ar = lang === "ar";
  const [rows, setRows] = useState<any[] | null>(null),
    [err, setErr] = useState(""),
    [path, setPath] = useState("beginner"),
    [paths, setPaths] = useState<any>(null);
  useEffect(() => {
    api("/learning-paths")
      .then(setPaths)
      .catch((e) => setErr(e.message));
    api("/lessons")
      .then(setRows)
      .catch((e) => setErr(e.message));
  }, []);
  return (
    <Shell>
      <div className="az-catalogue">
        <header>
          <p className="eyebrow">
            {ar ? "اتعلّم / مكتبة الدروس" : "LEARN / YOUR LIBRARY"}
          </p>
          <h1>
            {ar ? "كل درس، له مكان واضح." : "Every lesson. A clear next step."}
          </h1>
          <p className="muted">
            {ar
              ? "دروس ومراجعات في ترتيبها الحالي، للإنجليزي اللي تستخدمه في شغلك."
              : "Lessons and reviews in their existing order, for English you use at work."}
          </p>
        </header>
        {err && (
          <p dir="auto" className="err" role="alert">
            {err}
          </p>
        )}
        {!rows && !err && (
          <p role="status">{ar ? "جارٍ تحميل الدروس…" : "Loading lessons…"}</p>
        )}
        <div
          className="az-study-bands"
          role="group"
          aria-label={ar ? "مسار الدراسة" : "Study band"}
        >
          {[
            ["beginner", "A1/A2"],
            ["intermediate", "B1/B2"],
            ["advanced", "C1/C2"],
            ["presentations", ar ? "العروض والتقرير اليومي" : "Presentations"],
            ["", ar ? "الكل" : "All"],
          ].map(([id, label]) => (
            <button
              className={path === id ? "" : "ghost"}
              key={id}
              onClick={() => setPath(id)}
              aria-pressed={path === id}
            >
              {label}
            </button>
          ))}
        </div>
        <details>
          <summary>
            {ar
              ? "عن المسارات والمستويات والأمثلة"
              : "About study bands, levels and examples"}
          </summary>
          <p>
            {ar
              ? "اختار مسار للدراسة، مش نتيجة تقييم. الدروس الأساسية تستهدف A2 وB2 وC1، مش تغطية كاملة لكل A1-C2. كل الأمثلة خيالية. إكمال الدرس لا يرفع مستوى CEFR تلقائيًا."
              : "Choose a study band, not an assessed level. Core units target A2, B2 and C1, not exhaustive A1-C2 coverage. Examples are fictional. Completion does not automatically raise your assessed CEFR."}
          </p>
        </details>
        {paths?.paths
          .filter((p: any) => !path || p.id === path)
          .map((p: any) => (
            <p key={p.id} className="az-section-label" dir="ltr">
              {p.title}: {p.completed_modules}/{p.modules.length} modules
              complete
            </p>
          ))}
        {Array.from(
          new Set(
            (rows || [])
              .filter((l) => !path || l.path === path)
              .map((l) => l.module_title),
          ),
        ).map((m, i) => (
          <section className="az-module" key={m}>
            <h2 dir="auto">
              {i + 1}. {m}
            </h2>
            <p className="muted" dir="auto">
              {(() => {
                const l = rows!.find(
                  (l) =>
                    l.module_title === m &&
                    !l.module_final &&
                    (!path || l.path === path),
                );
                return ar ? l?.objective_ar || l?.objective : l?.objective;
              })()}
            </p>
            <div className="az-module-progress">
              {(() => {
                const units = rows!.filter(
                  (l) => l.module_title === m && (!path || l.path === path),
                );
                const done = units.filter((l) => l.completed).length;
                return (
                  <>
                    <p>
                      {done}/{units.length}{" "}
                      {ar ? "نشاط مكتمل" : "activities complete"} ·{" "}
                      {done === units.length
                        ? ar
                          ? "مكتمل"
                          : "Completed"
                        : done > 0
                          ? ar
                            ? "قيد التعلّم"
                            : "In progress"
                          : ar
                            ? "لم يبدأ بعد"
                            : "Not started"}
                    </p>
                    <progress
                      max={units.length}
                      value={done}
                      aria-label={ar ? "إكمال الوحدة" : "Module completion"}
                    />
                  </>
                );
              })()}
            </div>
            <div className="lesson-grid az-course-list">
              {rows!
                .filter(
                  (l) => l.module_title === m && (!path || l.path === path),
                )
                .map((l) => (
                  <article
                    className={
                      "card lesson-tile az-course-row " +
                      (l.module_final ? "az-review-row" : "")
                    }
                    key={l.id}
                  >
                    <div className="row">
                      <span className="pill">
                        {l.cefr} · {l.minutes} {ar ? "دقيقة" : "min"}
                      </span>
                      {l.completed && (
                        <span className="ok">
                          ✓ {ar ? "مكتمل" : "Completed"}
                        </span>
                      )}
                      {l.recommended && (
                        <span className="pill">
                          {ar ? "مقترح لك" : "For your B2 gap"}
                        </span>
                      )}
                    </div>
                    <h3>{ar ? l.title_ar || l.title : l.title}</h3>
                    {l.module_final && (
                      <p>
                        {ar
                          ? "مراجعة الوحدة بعد الدرس، وليست شهادة"
                          : "Module review after the unit, not certification"}
                      </p>
                    )}
                    <p className="muted">{ar ? l.objective_ar : l.objective}</p>
                    <Link className="btn" href={`/lessons/${l.id}`}>
                      {ar ? "افتح الدرس" : "Open lesson"} →
                    </Link>
                  </article>
                ))}
            </div>
          </section>
        ))}
        <Link href="/conversation">
          {ar ? "تدرّب على محادثة عمل" : "Practise a workplace conversation"} →
        </Link>
      </div>
    </Shell>
  );
}
