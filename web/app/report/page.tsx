"use client";
import ToolWorkspace from "@/components/ToolWorkspace";
import { Suspense, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import {
  RadarChart,
  PolarGrid,
  PolarAngleAxis,
  PolarRadiusAxis,
  Radar,
  ResponsiveContainer,
} from "recharts";
import Shell from "@/components/Shell";
import { api } from "@/lib/api";
import { useI18n } from "@/lib/i18n";
function Report() {
  const { t, lang } = useI18n(),
    ar = lang === "ar",
    id = useSearchParams().get("id");
  const [loading, setLoading] = useState(true),
    [hist, setHist] = useState<any[]>([]),
    [rep, setRep] = useState<any>(null),
    [err, setErr] = useState("");
  useEffect(() => {
    (async () => {
      try {
        const h = await api("/assessments");
        setHist(h);
        const pick = id ?? h.find((x: any) => x.status === "completed")?.id;
        if (pick) setRep(await api(`/assessments/${pick}/report`));
      } catch (e: any) {
        setErr(e.message);
      } finally {
        setLoading(false);
      }
    })();
  }, [id]);
  const label = (key: string, short = false) =>
    ar
      ? ((
          {
            grammar: "القواعد",
            vocabulary: "المفردات",
            reading: "القراءة",
            quality_terminology: short ? "المصطلحات" : "مصطلحات الجودة",
            business_communication: short ? "التواصل" : "التواصل في العمل",
            writing: "الكتابة",
          } as Record<string, string>
        )[key] ?? key.replaceAll("_", " "))
      : short
        ? ((
            {
              quality_terminology: "Quality terms",
              business_communication: "Work talk",
            } as Record<string, string>
          )[key] ?? key.replaceAll("_", " "))
        : key.replaceAll("_", " ");
  return (
    <Shell>
      <ToolWorkspace kind="report">
        <p className="eyebrow">
          {ar ? "تقدم، بالدليل" : "PROGRESS, WITH EVIDENCE"}
        </p>
        <h1>{t("report")}</h1>
        {err && (
          <p dir="auto" className="err" role="alert">
            {err}
          </p>
        )}
        {loading && (
          <div className="card" role="status">
            <span className="loading-line" />
            <p>{t("loading")}</p>
          </div>
        )}
        {!rep && !err && !loading && (
          <div className="card">
            <h2>
              {ar ? "كل تقدم بيبدأ بخطوة" : "Every step starts somewhere"}
            </h2>
            <p className="muted">
              {ar
                ? "لسه مفيش تقييم مكتمل. لما تخلص التقييم، هتلاقي هنا مستواك التقريبي ومجالات التدريب."
                : "No completed assessment yet. Finish a diagnostic to see your estimated level and areas to practise."}
            </p>
            <a className="btn" href="/assessment">
              {t("start")}
            </a>
          </div>
        )}
        {rep && (
          <>
            <p className="page-intro" dir="ltr">
              {rep.disclaimer}
            </p>
            <figure className="card report-chart" style={{ marginInline: 0 }}>
              <h2>{ar ? "صورة عن مهاراتك" : "Your skill snapshot"}</h2>
              <div
                dir="ltr"
                role="img"
                aria-label={
                  ar
                    ? "مقارنة درجات المهارات. القيم الدقيقة في الجدول التالي."
                    : "Skill score comparison. Exact values follow in the table."
                }
                style={{ height: 250, width: "100%" }}
              >
                <ResponsiveContainer>
                  <RadarChart
                    outerRadius="63%"
                    data={rep.skills.map((s: any) => ({
                      skill: label(s.skill, true),
                      score: Number(s.score),
                    }))}
                  >
                    <PolarGrid stroke="var(--line)" />
                    <PolarAngleAxis
                      dataKey="skill"
                      tick={{ fontSize: 11, fill: "var(--muted)" }}
                    />
                    <PolarRadiusAxis
                      domain={[0, 100]}
                      tick={false}
                      axisLine={false}
                    />
                    <Radar
                      dataKey="score"
                      stroke="var(--accent)"
                      strokeWidth={2}
                      fill="var(--accent)"
                      fillOpacity={0.22}
                      isAnimationActive={false}
                    />
                  </RadarChart>
                </ResponsiveContainer>
              </div>
              <figcaption className="muted" style={{ fontSize: ".82rem" }}>
                {ar
                  ? "الدرجات من ١٠٠. تقديرات داخلية، مش شهادة معتمدة."
                  : "Scores out of 100. Internal estimates, not certification."}
              </figcaption>
            </figure>
            <div className="card">
              <h2>
                {ar
                  ? "التفاصيل والخطوة الجاية"
                  : "The detail, and what comes next"}
              </h2>
              <table className="report-table">
                <thead>
                  <tr>
                    <th>{ar ? "المهارة" : "Skill"}</th>
                    <th>{ar ? "المستوى" : "Level"}</th>
                    <th>{ar ? "الدرجة" : "Score"}</th>
                    <th>{ar ? "الثقة" : "Confidence"}</th>
                    <th>{ar ? "الأولوية" : "Priority"}</th>
                  </tr>
                </thead>
                <tbody>
                  {rep.skills.map((s: any) => (
                    <tr key={s.skill}>
                      <td data-label={ar ? "المهارة" : "Skill"}>
                        {label(s.skill)}
                      </td>
                      <td data-label={ar ? "المستوى" : "Level"}>
                        <bdi>{s.cefr}</bdi>
                      </td>
                      <td data-label={ar ? "الدرجة من ١٠٠" : "Score / 100"}>
                        <bdi>{Number(s.score).toFixed(0)}</bdi>
                      </td>
                      <td
                        data-label={ar ? "الثقة" : "Confidence"}
                        className={Number(s.confidence) < 0.5 ? "warn" : ""}
                      >
                        <bdi>{Math.round(Number(s.confidence) * 100)}%</bdi>
                        {Number(s.confidence) < 0.5
                          ? ar
                            ? " (أدلة قليلة)"
                            : " (low evidence)"
                          : ""}
                      </td>
                      <td
                        data-label={ar ? "الأولوية" : "Priority"}
                        className="muted"
                        dir="ltr"
                      >
                        {s.priorities?.[0]?.reasons?.[0] ?? ""}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {rep.not_assessed.length > 0 && (
                <p className="muted" style={{ marginTop: 16 }} dir="ltr">
                  Not yet assessed:{" "}
                  {rep.not_assessed.join(", ").replaceAll("_", " ")}
                </p>
              )}
            </div>
          </>
        )}
        {hist.length > 1 && (
          <section className="card">
            <h2>{ar ? "سجل التقييمات" : "Assessment history"}</h2>
            {hist.map((h) => (
              <p key={h.id}>
                <bdi>
                  {new Date(h.started_at).toLocaleDateString(
                    ar ? "ar-EG" : "en-GB",
                  )}
                </bdi>{" "}
                · <bdi>{h.status}</bdi>
              </p>
            ))}
          </section>
        )}
      </ToolWorkspace>
    </Shell>
  );
}
export default function Page() {
  return (
    <Suspense>
      <Report />
    </Suspense>
  );
}
