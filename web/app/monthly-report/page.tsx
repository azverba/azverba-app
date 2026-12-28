"use client";
import { useState } from "react";
import Shell from "@/components/Shell";
import { useI18n } from "@/lib/i18n";
import { api } from "@/lib/api";
import { MONTH_REPORTS } from "@/lib/work/data";
import {
  checkAction,
  checkSummary,
  judgeReport,
  modelSummary,
  monthFacts,
  readAi,
  rowRateText,
  type ActionCheck,
  type SummaryCheck,
} from "@/lib/work/coach";
import { captureMistakes, useDraft, useOwner } from "@/lib/work/store";
import type { AiFix } from "@/lib/work/types";
import {
  AiState,
  Bar,
  Marks,
  Notes,
  Panel,
  Pick,
  Verdict,
} from "@/components/WorkUI";

type Answer = {
  supplier: string;
  material: string;
  defect: string;
  action: string;
  summary: string;
  checked: boolean;
  right: boolean;
  at: number;
};
const KEY = "report/v1";

export default function MonthlyReport() {
  const { lang } = useI18n();
  const ar = lang === "ar";
  const uid = useOwner();
  const [answers, setAnswers] = useDraft<Record<string, Answer>>(uid, KEY, {});
  const [open, setOpen] = useState("");

  const written = Object.values(answers).filter((a) => a.checked).length;
  const correct = Object.values(answers).filter(
    (a) => a.checked && a.right,
  ).length;
  const next = MONTH_REPORTS.find((m) => !answers[m.id]?.checked);
  const month = MONTH_REPORTS.find((m) => m.id === open);

  if (month) {
    return (
      <Shell>
        <Sheet
          key={month.id}
          month={month}
          saved={answers[month.id]}
          ar={ar}
          uid={uid}
          onSaved={(answer) => setAnswers({ ...answers, [month.id]: answer })}
          onClose={() => setOpen("")}
          onNext={() =>
            setOpen(
              MONTH_REPORTS.find((m) => !answers[m.id]?.checked)?.id ?? "",
            )
          }
        />
      </Shell>
    );
  }

  return (
    <Shell>
      <p className="eyebrow">{ar ? "٥ · التقرير" : "5 · REPORT"}</p>
      <h1>{ar ? "التقرير الشهري" : "Report"}</h1>
      <p className="page-intro">
        {ar
          ? "شهر أرقام: رتّب بالمعدل، سمّي المورد والمادة والعيب، وقول الإجراء في جملتين أو تلاتة."
          : "A month of numbers: rank by defect rate, name the supplier, the material and the defect, then say the action in two or three sentences."}
      </p>

      <Panel>
        <div className="w-count">
          <span className="muted">
            {ar ? "تقارير اتكتبت" : "Reports written"}
          </span>
          <strong>
            <bdi>
              {written} / {MONTH_REPORTS.length}
            </bdi>
          </strong>
        </div>
        <Bar done={written} total={MONTH_REPORTS.length} />
        {written > 0 && (
          <p className="muted">
            {ar
              ? `${correct} صح في المورد والمادة والعيب.`
              : `${correct} right on the supplier, the material and the defect.`}
          </p>
        )}
        {next && (
          <div className="w-actions">
            <button className="btn" onClick={() => setOpen(next.id)}>
              {ar ? `افتح ${next.monthAr}` : `Open ${next.monthEn}`}
            </button>
          </div>
        )}
        {!next && (
          <p className="muted">
            {ar
              ? "كل الشهور اتكتبت. افتح أي شهر تاني وراجعه."
              : "Every month is written. Open any one again and check it."}
          </p>
        )}
      </Panel>

      <div className="w-list">
        {MONTH_REPORTS.map((m) => {
          const a = answers[m.id];
          const state =
            !a || !a.checked ? "waiting" : a.right ? "right" : "review";
          const worst = monthFacts(m).worst;
          return (
            <button key={m.id} className="w-item" onClick={() => setOpen(m.id)}>
              <span className="w-item-main">
                <span className="w-item-title">
                  {ar ? m.monthAr : m.monthEn}
                </span>
                <span className="w-item-meta" dir="ltr">
                  {m.rows.length} suppliers · worst {rowRateText(worst)}
                </span>
              </span>
              <span className={`w-badge ${state}`}>
                {ar
                  ? state === "waiting"
                    ? "مستني"
                    : state === "right"
                      ? "صح"
                      : "راجع"
                  : state === "waiting"
                    ? "Waiting"
                    : state === "right"
                      ? "Right"
                      : "Review"}
              </span>
            </button>
          );
        })}
      </div>

      <p className="evidence-note">
        {ar
          ? "الأرقام خام بالقصد: مفيش عمود معدل. احسبه من العدد والمفحوص، ورتّب بالمعدل مش بالعدد."
          : "The numbers are raw on purpose: no rate column. Work it out from the count and the inspected quantity, and rank by the rate, not the count."}
      </p>
    </Shell>
  );
}

function Sheet({
  month,
  saved,
  ar,
  uid,
  onSaved,
  onClose,
  onNext,
}: {
  month: (typeof MONTH_REPORTS)[number];
  saved?: Answer;
  ar: boolean;
  uid: string;
  onSaved: (answer: Answer) => void;
  onClose: () => void;
  onNext: () => void;
}) {
  const [supplier, setSupplier] = useState(saved?.supplier ?? "");
  const [material, setMaterial] = useState(saved?.material ?? "");
  const [defect, setDefect] = useState(saved?.defect ?? "");
  const [action, setAction] = useState(saved?.action ?? "");
  const [summary, setSummary] = useState(saved?.summary ?? "");
  const [judged, setJudged] = useState<ReturnType<typeof judgeReport> | null>(
    null,
  );
  const [actionCheck, setActionCheck] = useState<ActionCheck | null>(null);
  const [summaryCheck, setSummaryCheck] = useState<SummaryCheck | null>(null);
  const [aiState, setAiState] = useState<"idle" | "loading" | "failed" | "ok">(
    "idle",
  );
  const [aiFix, setAiFix] = useState<AiFix | null>(null);
  const [note, setNote] = useState("");

  const facts = monthFacts(month);
  const materials = month.rows
    .map((r) => [r.material, r.materialAr] as const)
    .filter(([en], i, all) => all.findIndex(([other]) => other === en) === i);
  const defects = month.rows
    .map((r) => [r.topDefect, r.topDefectAr] as const)
    .filter(([en], i, all) => all.findIndex(([other]) => other === en) === i);

  function persist(checked: boolean | null) {
    onSaved({
      supplier,
      material,
      defect,
      action,
      summary,
      checked: checked ?? saved?.checked ?? false,
      right:
        checked === null ? (saved?.right ?? false) : (judged?.right ?? false),
      at: Date.now(),
    });
  }

  async function run() {
    const result = judgeReport(month, supplier, material, defect);
    setJudged(result);
    setActionCheck(checkAction(action));
    setSummaryCheck(checkSummary(month, summary));
    persist(true);
    setAiFix(null);
    setAiState("loading");
    try {
      const raw = await api("/writing/evaluate", {
        body: {
          doc_type: "quality_report",
          mode: "teacher",
          text: summary,
          context: { source: "monthly_report", month: month.id },
        },
      });
      const fix = readAi(raw);
      setAiFix(fix);
      setAiState(fix ? "ok" : "failed");
      if (fix) captureMistakes(uid, raw, summary);
    } catch {
      setAiFix(null);
      setAiState("failed");
    }
  }

  return (
    <>
      <button className="ghost" onClick={onClose}>
        ← {ar ? "كل الشهور" : "All months"}
      </button>
      <h1 style={{ marginTop: 12 }}>{ar ? month.monthAr : month.monthEn}</h1>
      <p className="muted">{ar ? month.lineAr : month.lineEn}</p>

      <Panel title={ar ? "الأرقام" : "The numbers"}>
        <table className="w-table" dir="ltr">
          <thead>
            <tr>
              <th>Supplier</th>
              <th>Material</th>
              <th className="num">Inspected</th>
              <th className="num">Defects</th>
            </tr>
          </thead>
          <tbody>
            {month.rows.map((r) => (
              <tr key={r.supplier}>
                <td>{r.supplier}</td>
                <td>{r.material}</td>
                <td className="num">{r.inspected.toLocaleString("en-US")}</td>
                <td className="num">{r.defects}</td>
              </tr>
            ))}
          </tbody>
        </table>
        <p className="muted">
          {ar
            ? "مفيش عمود معدل بالقصد. احسبه من العدد والكمية المفحوصة."
            : "No rate column on purpose. Work it out from the count and the inspected quantity."}
        </p>
      </Panel>

      <h2>{ar ? "١. أعلى معدل عيوب" : "1. Worst defect rate"}</h2>
      <Pick
        ar={ar}
        value={supplier}
        onChange={(value) => {
          setSupplier(value);
          setJudged(null);
        }}
        options={month.rows.map((r) => ({
          value: r.supplier,
          label: ar ? r.supplierAr : r.supplier,
        }))}
      />

      <h2>{ar ? "٢. المادة بتاعته" : "2. Its material"}</h2>
      <Pick
        ar={ar}
        value={material}
        onChange={(value) => {
          setMaterial(value);
          setJudged(null);
        }}
        options={materials.map(([en, arabic]) => ({
          value: en,
          label: ar ? arabic : en,
        }))}
      />

      <h2>{ar ? "٣. العيب اللي وراه" : "3. The defect behind it"}</h2>
      <Pick
        ar={ar}
        value={defect}
        onChange={(value) => {
          setDefect(value);
          setJudged(null);
        }}
        options={defects.map(([en, arabic]) => ({
          value: en,
          label: ar ? arabic : en,
        }))}
      />

      <h2>{ar ? "٤. الإجراء" : "4. The action"}</h2>
      <label className="w-field">
        <span>
          {ar
            ? "إيه اللي يحصل للوط أو للمورد، وإمتى"
            : "What happens to the lot or the supplier, and by when"}
        </span>
        <textarea
          dir="ltr"
          rows={2}
          value={action}
          onChange={(e) => {
            setAction(e.target.value);
            setJudged(null);
          }}
        />
      </label>

      <h2>
        {ar
          ? "٥. جملتين أو تلاتة للاجتماع"
          : "5. Two or three sentences for the meeting"}
      </h2>
      <label className="w-field">
        <span>
          {ar
            ? "قولها زي ما هتقولها للإدارة"
            : "Say it the way you would say it to management"}
        </span>
        <textarea
          dir="ltr"
          rows={3}
          value={summary}
          onChange={(e) => {
            setSummary(e.target.value);
            setJudged(null);
          }}
        />
      </label>

      <div className="w-actions">
        <button
          className="btn"
          onClick={run}
          disabled={!supplier || !material || !defect || !summary.trim()}
        >
          {ar ? "راجع" : "Check"}
        </button>
        <button
          className="ghost"
          onClick={() => {
            persist(null);
            setNote(ar ? "اتحفظ في المتصفح." : "Saved in this browser.");
          }}
        >
          {ar ? "احفظ للبعدين" : "Save for later"}
        </button>
      </div>
      {note && <p className="ok">{note}</p>}

      {judged && (
        <>
          <Verdict
            good={judged.right}
            title={
              judged.right
                ? ar
                  ? "المورد والمادة والعيب صح"
                  : "Supplier, material and defect are right"
                : ar
                  ? "لسه"
                  : "Not yet"
            }
          >
            <Marks
              items={[
                {
                  ok: judged.supplierRight,
                  label: `${ar ? "أعلى معدل" : "Worst rate"}: ${ar ? judged.facts.worst.supplierAr : judged.facts.worst.supplier} (${rowRateText(judged.facts.worst)})`,
                },
                {
                  ok: judged.materialRight,
                  label: `${ar ? "المادة" : "Material"}: ${ar ? judged.facts.worst.materialAr : judged.facts.worst.material}`,
                },
                {
                  ok: judged.defectRight,
                  label: `${ar ? "العيب" : "Defect"}: ${ar ? judged.facts.worst.topDefectAr : judged.facts.worst.topDefect}`,
                },
              ]}
            />
            <table className="w-table" dir="ltr" style={{ marginTop: 10 }}>
              <thead>
                <tr>
                  <th>Ranked by rate</th>
                  <th className="num">Defects / inspected</th>
                  <th className="num">Rate</th>
                </tr>
              </thead>
              <tbody>
                {judged.facts.ranked.map((r) => (
                  <tr key={r.supplier}>
                    <td>{r.supplier}</td>
                    <td className="num">
                      {r.defects} / {r.inspected.toLocaleString("en-US")}
                    </td>
                    <td className="num">{rowRateText(r)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            {judged.facts.countIsNotWorst && (
              <p className="muted">
                {ar
                  ? `${judged.facts.most.supplierAr} عنده أكتر عدد عيوب (${judged.facts.most.defects}) بس معدله أقل (${rowRateText(judged.facts.most)})، فالمعدل هو اللي يحدد الأولوية.`
                  : `${judged.facts.most.supplier} had more defects in total (${judged.facts.most.defects}) but a lower rate (${rowRateText(judged.facts.most)}), so the rate decides the priority.`}
              </p>
            )}
          </Verdict>

          {actionCheck && (
            <Panel title={ar ? "سطر الإجراء" : "The action line"}>
              <Marks
                items={[
                  ...actionCheck.found.map((f) => ({ ok: true, label: f })),
                  ...actionCheck.missing.map((m) => ({ ok: false, label: m })),
                ]}
              />
              <Notes notes={actionCheck.notes} />
            </Panel>
          )}

          {summaryCheck && (
            <Panel title={ar ? "جمل الاجتماع" : "The meeting sentences"}>
              <Marks
                items={[
                  {
                    ok:
                      summaryCheck.sentences >= 2 &&
                      summaryCheck.sentences <= 3,
                    label: `${ar ? "عدد الجمل" : "Sentences"}: ${summaryCheck.sentences}`,
                  },
                  {
                    ok: summaryCheck.namedWorst,
                    label: ar
                      ? "المورد الأسوأ مذكور"
                      : "Names the worst supplier",
                  },
                  {
                    ok: summaryCheck.hasRate,
                    label: ar
                      ? "المعدل مكتوب كنسبة"
                      : "The rate is a percentage",
                  },
                  {
                    ok: summaryCheck.hasAction,
                    label: ar ? "فيه إجراء في الآخر" : "Ends with an action",
                  },
                ]}
              />
              <Notes notes={summaryCheck.notes} />
            </Panel>
          )}

          <AiState state={aiState} fix={aiFix} ar={ar} id="report" />

          <Panel
            title={
              ar
                ? "نفس الوقائع، بالطريقة اللي تتقال للإدارة"
                : "The same facts, said to management"
            }
          >
            <p dir="ltr" className="w-quote">
              {modelSummary(month)}
            </p>
          </Panel>

          <div className="w-actions">
            <button className="btn" onClick={onNext} disabled={!onNext}>
              {ar ? "الشهر اللي بعده" : "Next month"}
            </button>
            <button
              className="ghost"
              onClick={() => {
                setJudged(null);
                setActionCheck(null);
                setSummaryCheck(null);
                setAiState("idle");
                setAiFix(null);
              }}
            >
              {ar ? "جرّب تاني" : "Try again"}
            </button>
          </div>
        </>
      )}
    </>
  );
}
