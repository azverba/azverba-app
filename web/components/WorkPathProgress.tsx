"use client";
import { useEffect, useState } from "react";
import Link from "next/link";
import { api } from "@/lib/api";
import { useI18n } from "@/lib/i18n";
const HREF: Record<string, string> = {
  "inspection-path": "/practice/inspection",
  "investigation-path": "/practice/investigation",
  "handoff-path": "/practice/handoff",
  "systems-path": "/practice/systems",
};
export default function WorkPathProgress() {
  const { lang } = useI18n(),
    ar = lang === "ar";
  const [d, setD] = useState<any>(null),
    [err, setErr] = useState("");
  useEffect(() => {
    let live = true;
    api("/learning-paths/work-progress")
      .then((x) => {
        if (live) setD(x);
      })
      .catch((e) => {
        if (live) setErr(e.message);
      });
    return () => {
      live = false;
    };
  }, []);
  if (err)
    return (
      <section className="card">
        <h2>{ar ? "تقدم مسارات الشغل" : "Work path progress"}</h2>
        <p role="status">
          {ar
            ? "تقدم المسارات غير متاح حاليا، مش صفر."
            : "Path progress unavailable right now, not zero."}
        </p>
      </section>
    );
  if (!d)
    return (
      <section className="card">
        <h2>{ar ? "تقدم مسارات الشغل" : "Work path progress"}</h2>
        <p role="status">{ar ? "جارٍ التحميل" : "Loading"}</p>
      </section>
    );
  return (
    <section className="card">
      <h2>
        {ar
          ? "تقدم مسارات الشغل من النسخ السحابية"
          : "Work path progress from your cloud copies"}
      </h2>
      {d.paths.map((p: any) => (
        <article
          key={p.key}
          style={{
            borderTop: "1px solid var(--line,#ddd)",
            paddingTop: 8,
            marginTop: 8,
          }}
        >
          <h3>
            <Link href={HREF[p.key]}>{ar ? p.title.ar : p.title.en}</Link>
          </h3>
          {p.saved && p.cloud ? (
            <div>
              <p>
                {ar ? "خطوات بسجل ومراجعة" : "Recorded-and-revised steps"}:{" "}
                <bdi dir="ltr">
                  {p.cloud.completed}/{p.cloud.total_steps}
                </bdi>
                {p.cloud.next_step && (
                  <>
                    {" "}
                    · {ar ? "التالي" : "Next"}:{" "}
                    {ar
                      ? p.cloud.next_step.title.ar
                      : p.cloud.next_step.title.en}
                  </>
                )}
              </p>
              <p>
                {ar ? "كروت مراجعة ذاتية مستحقة" : "Self-review cards due"}:{" "}
                <bdi dir="ltr">
                  {p.cloud.cards.due}/{p.cloud.cards.total}
                </bdi>{" "}
                · {ar ? "أول مراجعة للبدائل" : "First checked choices"}:{" "}
                {p.cloud.first_checks.answered > 0 ? (
                  <bdi dir="ltr">
                    {p.cloud.first_checks.correct}/
                    {p.cloud.first_checks.answered}
                  </bdi>
                ) : ar ? (
                  "لسه"
                ) : (
                  "not yet"
                )}
              </p>
              <p className="muted">
                {ar ? "آخر حفظ سحابي" : "Last cloud save"}:{" "}
                {String(p.cloud.updated_at).slice(0, 16).replace("T", " ")} · v
                {p.cloud.version}
              </p>
            </div>
          ) : (
            <p className="muted">
              {ar
                ? "مفيش نسخة سحابية محفوظة للمسار ده. شغل جهازك محلي ولا يظهر هنا؛ احفظ نسخة سحابية من شاشة المسار لو عايز تتبع من أي جهاز."
                : "No saved cloud copy for this path. Local device work does not appear here; save a cloud copy from the path screen to track it from any device."}
            </p>
          )}
        </article>
      ))}
      {d.suggestions.length > 0 && (
        <>
          <h3>
            {ar
              ? "اقتراحات مبنية على نسخك السحابية"
              : "Suggestions from your saved copies"}
          </h3>
          <ul>
            {d.suggestions.map((s: any, i: number) => (
              <li key={i}>
                <Link href={HREF[s.path]}>{ar ? s.text.ar : s.text.en}</Link>
              </li>
            ))}
          </ul>
        </>
      )}
      <p className="muted">
        {ar
          ? "بتقرا النسخ السحابية المحفوظة بإيدك فقط. جهازك ممكن يكون فيه شغل محلي أحدث. الخطوات المكتملة سجل تدريب، وجدول الكروت ذاتي التقييم، ومفيش درجة مستوى أو CEFR."
          : "Reads only your explicitly saved cloud copies. A device may hold newer local work. Completed steps are practice records; card schedules are self-rated; no proficiency or CEFR score."}
      </p>
    </section>
  );
}
