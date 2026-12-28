"use client";
import { useEffect, useState } from "react";
import Link from "next/link";
import { api } from "@/lib/api";
import WorkPathProgress from "./WorkPathProgress";
import { useI18n } from "@/lib/i18n";
export default function LearningInsights({
  supplied,
}: { supplied?: { history: any; rec: any } } = {}) {
  const { lang } = useI18n(),
    ar = lang === "ar";
  const [d, setD] = useState<any>(supplied?.history ?? null),
    [r, setR] = useState<any>(supplied?.rec ?? null),
    [err, setErr] = useState("");
  useEffect(() => {
    if (supplied) {
      setD(supplied.history);
      setR(supplied.rec);
      return;
    }
    Promise.all([
      api("/analytics").then(setD),
      api("/recommendations").then(setR),
    ]).catch((e) => setErr(e.message));
  }, [supplied?.history, supplied?.rec]);
  return (
    <>
      {err && (
        <p dir="auto" role="alert" className="err">
          {err}
        </p>
      )}
      {!d && !err && (
        <p role="status">
          {ar ? "جارٍ تحميل تقدمك…" : "Loading your learning history…"}
        </p>
      )}
      {d && (
        <section className="card">
          <h2>
            {ar
              ? "تقدم مبني على نشاطك الحقيقي"
              : "Your learning, from saved evidence"}
          </h2>
          <div className="row">
            <strong>
              <bdi dir="ltr">
                {d.completed_lessons}/{d.available_lessons}
              </bdi>{" "}
              {ar
                ? "وحدات مكتملة، دروس ومراجعات"
                : "units completed, lessons and reviews"}
            </strong>
            <span>
              {d.streak} {ar ? "أيام متتالية" : "day streak"}
            </span>
            <span>
              {d.cards.due} {ar ? "كروت للمراجعة" : "cards due"}
            </span>
          </div>
          <p>
            {ar ? "آخر ٧ أيام" : "Last 7 days"}: {d.weekly_actions} ·{" "}
            {ar ? "آخر ٣٠ يوم" : "Last 30 days"}: {d.monthly_actions}
          </p>
          <p>
            {ar ? "وقت التدريب المسجل" : "Recorded engaged time"}:{" "}
            {d.recorded_hours === null
              ? ar
                ? "غير متاح"
                : "not recorded"
              : `${d.recorded_hours} h`}
          </p>
          <p>
            {ar ? "استرجاع المفردات" : "Vocabulary recall"}:{" "}
            {d.recall_percent === null ? "—" : `${d.recall_percent}%`} ·{" "}
            {d.reviews.total} {ar ? "مراجعات" : "reviews"}
          </p>
          <p>
            {ar ? "اكتمال أنشطة الخطة" : "Plan activities complete"}:{" "}
            {d.plan.done}/{d.plan.total}
          </p>
          <p>
            {ar
              ? "الهدف اليومي: نشاط تعلّم محفوظ"
              : "Daily goal: one saved learning action"}{" "}
            {d.daily_goal.completed ? "✓" : "○"} ·{" "}
            {ar
              ? "التحدي الأسبوعي: ٣ أيام نشطة"
              : "Weekly challenge: 3 active days"}{" "}
            {d.weekly_challenge.active_days}/3
          </p>
          {d.badges.length > 0 && (
            <ul>
              {d.badges.map((b: string) => (
                <li key={b} dir="ltr">
                  ✓ {b}
                </li>
              ))}
            </ul>
          )}
          <details>
            <summary>{ar ? "المهارات والنشاط" : "Skills and activity"}</summary>
            <p>
              {ar ? "مجالات تحتاج تدريب" : "Areas to practise"}:{" "}
              {d.weakest
                .map(
                  (s: any) => `${s.skill.replaceAll("_", " ")} ${s.score}/100`,
                )
                .join(" · ") || "—"}
            </p>
            <p>
              {ar ? "أقوى المجالات حسب التقييم" : "Strongest assessed areas"}:{" "}
              {d.strongest
                .map(
                  (s: any) => `${s.skill.replaceAll("_", " ")} ${s.score}/100`,
                )
                .join(" · ") || "—"}
            </p>
            <h3>{ar ? "أداء التمارين المحفوظ" : "Saved check performance"}</h3>
            {d.skill_performance?.length === 0 && (
              <p>
                {ar
                  ? "لا توجد إجابات تمارين محفوظة بعد."
                  : "No saved exercise evidence yet."}
              </p>
            )}
            {d.skill_performance?.map((x: any) => (
              <p key={x.skill} dir="ltr">
                {x.skill}: {x.accuracy}% · {x.checks} different checks
              </p>
            ))}
            <p dir="ltr">
              Writing: {d.writing_activity?.submissions ?? "—"} saved
              submissions · Listening:{" "}
              {d.listening_activity?.checked_exercises ?? "—"} saved checks, not
              playback time
            </p>
            <p dir="ltr">
              Active days: {d.consistency?.active_days_7 ?? "—"}/7 ·{" "}
              {d.consistency?.active_days_30 ?? "—"}/30
            </p>
            <h3>Evidence comparisons</h3>
            {!d.comparisons?.length && (
              <p>
                Not enough different checks for comparison yet (six required per
                skill).
              </p>
            )}
            {d.comparisons?.map((x: any) => (
              <p key={x.skill} dir="ltr">
                {x.skill}: {x.previous_percent}% → {x.recent_percent}% (
                {x.change_points} points). {x.basis}
              </p>
            ))}
            <details>
              <summary>Module completion</summary>
              {d.modules?.map((m: any) => (
                <p key={m.id} dir="ltr">
                  {m.title}: {m.completed}/{m.total}
                </p>
              ))}
            </details>
            <p>{d.coverage_note}</p>
            <h3>{ar ? "تاريخ تطور المهارات" : "Skill estimate history"}</h3>
            {d.skill_history.map((s: any, i: number) => (
              <p key={i}>
                {s.created_at.slice(0, 10)} · {s.skill.replaceAll("_", " ")} ·{" "}
                {s.cefr} · {s.score}/100
              </p>
            ))}
            <h3>{ar ? "سجل التقييمات" : "Assessment history"}</h3>
            {d.assessments.map((a: any) => (
              <p key={a.id}>
                {a.started_at.slice(0, 10)} · {a.kind} · {a.status}
              </p>
            ))}
            <h3>{ar ? "نشاط آخر ٣٠ يوم" : "30-day activity"}</h3>
            {d.activity
              .filter((a: any) => a.actions > 0)
              .map((a: any) => (
                <p key={a.date}>
                  {a.date}: {a.actions}
                </p>
              ))}
            <p className="muted">
              {ar
                ? "الأيام حسب المنطقة الزمنية لحسابك. لا نستنتج ساعات من مجرد فتح التطبيق."
                : "Days use your profile timezone. We do not infer hours from opening the app."}
            </p>
          </details>
          <Link href="/vocabulary">
            {ar ? "مراجعة المفردات" : "Review vocabulary"} →
          </Link>
        </section>
      )}
      <WorkPathProgress />
      {r && (
        <section className="card">
          <h2>{ar ? "دروس مقترحة ليك" : "Recommended next lessons"}</h2>
          {!r.has_assessment && (
            <p>
              {ar
                ? "اقتراحات مبدئية، كمل التقييم لتخصيص أدق."
                : "Starter suggestions. Complete an assessment for more specific recommendations."}
            </p>
          )}
          {r.lessons.map((l: any) => (
            <article key={l.id} dir="ltr">
              <h3>
                <Link href={`/lessons/${l.id}`}>{l.title}</Link>
              </h3>
              <p>{l.objective}</p>
              <p className="muted">{l.reason}</p>
              <details>
                <summary>Supporting evidence</summary>
                <pre
                  style={{ whiteSpace: "pre-wrap", overflowWrap: "anywhere" }}
                >
                  {JSON.stringify(l.evidence, null, 2)}
                </pre>
              </details>
            </article>
          ))}
          {r.lessons.length === 0 && (
            <p>
              {ar
                ? "مفيش دروس غير مكتملة دلوقتي."
                : "No incomplete lessons to recommend right now."}
            </p>
          )}
        </section>
      )}
    </>
  );
}
