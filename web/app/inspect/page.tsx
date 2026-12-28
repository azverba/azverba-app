"use client";
import { useState } from "react";
import Shell from "@/components/Shell";
import { useI18n } from "@/lib/i18n";
import { api } from "@/lib/api";
import { INSPECT_FAMILIES, INSPECT_SCENARIOS } from "@/lib/work/data";
import {
  checkNcr,
  judgeInspect,
  readAi,
  type InspectVerdict,
  type NcrCheck,
} from "@/lib/work/coach";
import { captureMistakes, useDraft, useOwner } from "@/lib/work/store";
import type { AiFix, InspectDecision } from "@/lib/work/types";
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
  decision: string;
  defect: string;
  ncr: string;
  checked: boolean;
  right: boolean;
  at: number;
};
const KEY = "inspect/v1";

const DECISIONS: { value: InspectDecision; en: string; ar: string }[] = [
  { value: "accept", en: "Accept", ar: "اقبل" },
  { value: "reject", en: "Reject", ar: "ارفض" },
  { value: "hold", en: "Hold", ar: "علّق" },
];

export default function Inspect() {
  const { lang } = useI18n();
  const ar = lang === "ar";
  const uid = useOwner();
  const [answers, setAnswers] = useDraft<Record<string, Answer>>(uid, KEY, {});
  const [open, setOpen] = useState("");

  const inspected = Object.values(answers).filter((a) => a.checked).length;
  const correct = Object.values(answers).filter(
    (a) => a.checked && a.right,
  ).length;
  const next = INSPECT_SCENARIOS.find((s) => !answers[s.id]?.checked);
  const scenario = INSPECT_SCENARIOS.find((s) => s.id === open);

  if (scenario) {
    return (
      <Shell>
        <LotSheet
          key={scenario.id}
          scenario={scenario}
          saved={answers[scenario.id]}
          ar={ar}
          uid={uid}
          onSaved={(answer) =>
            setAnswers({ ...answers, [scenario.id]: answer })
          }
          onClose={() => setOpen("")}
          onNext={() =>
            setOpen(
              INSPECT_SCENARIOS.find((s) => !answers[s.id]?.checked)?.id ?? "",
            )
          }
        />
      </Shell>
    );
  }

  return (
    <Shell>
      <p className="eyebrow">{ar ? "٤ · افحص" : "4 · INSPECT"}</p>
      <h1>{ar ? "افحص" : "Inspect"}</h1>
      <p className="page-intro">
        {ar
          ? "لوط على ترابيزتك: إيه اللي وصل، المواصفة بتقول إيه، وإنت شايف إيه. قرر، سمّي العيب، واكتب سطر الـNCR."
          : "A lot on your bench: what arrived, what the standard says, what you see. Decide, name the defect, write the NCR line."}
      </p>

      <Panel>
        <div className="w-count">
          <span className="muted">{ar ? "اتفحص" : "Inspected"}</span>
          <strong>
            <bdi>
              {inspected} / {INSPECT_SCENARIOS.length}
            </bdi>
          </strong>
        </div>
        <Bar done={inspected} total={INSPECT_SCENARIOS.length} />
        {inspected > 0 && (
          <p className="muted">
            {ar
              ? `${correct} من ${inspected} صح في القرار واسم العيب.`
              : `${correct} of ${inspected} right on the decision and the defect.`}
          </p>
        )}
        {next ? (
          <div className="w-actions">
            <button className="btn" onClick={() => setOpen(next.id)}>
              {ar ? `افحص: ${next.partAr}` : `Inspect this lot: ${next.partEn}`}
            </button>
          </div>
        ) : (
          <p className="muted">
            {ar
              ? "كل اللوطات اتقررت. افتح أي واحد تاني وراجع القرار على المواصفة."
              : "Every lot is decided. Open any one again and check the answer against the standard."}
          </p>
        )}
      </Panel>

      {INSPECT_FAMILIES.map(([familyEn, familyAr]) => (
        <section key={familyEn}>
          <h2>{ar ? familyAr : familyEn}</h2>
          <div className="w-list">
            {INSPECT_SCENARIOS.filter((s) => s.familyEn === familyEn).map(
              (s) => {
                const a = answers[s.id];
                const state =
                  !a || !a.checked ? "waiting" : a.right ? "right" : "review";
                return (
                  <button
                    key={s.id}
                    className="w-item"
                    onClick={() => setOpen(s.id)}
                  >
                    <span className="w-item-main">
                      <span className="w-item-title" dir="ltr">
                        {s.partEn}
                      </span>
                      <span className="w-item-meta" dir="ltr">
                        {s.arrivedEn.split(" · ")[0]}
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
              },
            )}
          </div>
        </section>
      ))}

      <p className="evidence-note">
        {ar
          ? "القرارات بتتراجع هنا حسب المواصفة المكتوبة في كل لوط. سطر الـNCR بيروح للتصحيح بس لما تضغط راجع."
          : "The decisions are checked here against the standard written into each lot. Your NCR line goes to the free AI only when you press Check, exactly like the interview answers."}
      </p>
    </Shell>
  );
}

function LotSheet({
  scenario,
  saved,
  ar,
  uid,
  onSaved,
  onClose,
  onNext,
}: {
  scenario: (typeof INSPECT_SCENARIOS)[number];
  saved?: Answer;
  ar: boolean;
  uid: string;
  onSaved: (answer: Answer) => void;
  onClose: () => void;
  onNext: () => void;
}) {
  const [decision, setDecision] = useState(saved?.decision ?? "");
  const [defect, setDefect] = useState(saved?.defect ?? "");
  const [ncr, setNcr] = useState(saved?.ncr ?? "");
  const [verdict, setVerdict] = useState<InspectVerdict | null>(null);
  const [check, setCheck] = useState<NcrCheck | null>(null);
  const [aiState, setAiState] = useState<"idle" | "loading" | "failed" | "ok">(
    "idle",
  );
  const [aiFix, setAiFix] = useState<AiFix | null>(null);
  const [note, setNote] = useState("");

  function persist(checked: boolean | null, right: boolean) {
    onSaved({
      decision,
      defect,
      ncr,
      checked: checked ?? saved?.checked ?? false,
      right: checked === null ? (saved?.right ?? false) : right,
      at: Date.now(),
    });
  }

  async function run() {
    const judged = judgeInspect(scenario, decision, defect);
    setVerdict(judged);
    setCheck(checkNcr(scenario, ncr));
    persist(true, judged.right);
    setAiFix(null);
    setAiState("loading");
    try {
      const raw = await api("/writing/evaluate", {
        body: {
          doc_type: "ncr",
          mode: "teacher",
          text: ncr,
          context: {
            source: "inspection_scenario",
            scenario: scenario.id,
            part: scenario.partEn,
          },
        },
      });
      const fix = readAi(raw);
      setAiFix(fix);
      setAiState(fix ? "ok" : "failed");
      if (fix) captureMistakes(uid, raw, ncr);
    } catch {
      setAiFix(null);
      setAiState("failed");
    }
  }

  const rightDefect = scenario.defects.find((d) => d.right)!;

  return (
    <>
      <button className="ghost" onClick={onClose}>
        ← {ar ? "كل اللوطات" : "All lots"}
      </button>
      <p className="eyebrow" style={{ marginTop: 12 }}>
        {ar ? scenario.familyAr : scenario.familyEn}
      </p>
      <h1 dir="ltr">{scenario.partEn}</h1>

      <Panel title={ar ? "إيه اللي وصل" : "What arrived"}>
        <p dir="ltr">{ar ? scenario.arrivedAr : scenario.arrivedEn}</p>
      </Panel>
      <Panel title={ar ? "المواصفة بتقول إيه" : "What the standard says"}>
        <p dir="ltr">{ar ? scenario.standardAr : scenario.standardEn}</p>
        <p className="muted" dir="ltr">
          {ar ? scenario.sourceAr : scenario.sourceEn}
        </p>
      </Panel>
      <Panel accent title={ar ? "إنت شايف إيه" : "What you see"}>
        <p dir="ltr">{ar ? scenario.observedAr : scenario.observedEn}</p>
      </Panel>

      <h2>{ar ? "قرارك" : "Your decision"}</h2>
      <Pick
        ar={ar}
        value={decision}
        onChange={(value) => {
          setDecision(value);
          setVerdict(null);
        }}
        options={DECISIONS.map((d) => ({
          value: d.value,
          label: ar ? d.ar : d.en,
        }))}
      />

      <h2>{ar ? "اسم العيب" : "The name of the defect"}</h2>
      <Pick
        ar={ar}
        value={defect}
        onChange={(value) => {
          setDefect(value);
          setVerdict(null);
        }}
        options={scenario.defects.map((d) => ({
          value: d.key,
          label: ar ? d.ar : d.en,
        }))}
      />

      <h2>{ar ? "سطر الـNCR بالإنجليزي" : "The NCR line, in English"}</h2>
      <label className="w-field">
        <span>
          {ar
            ? "اكتب السطر زي ما هيتسجل"
            : "Write the line as it would be recorded"}
        </span>
        <textarea
          dir="ltr"
          rows={6}
          value={ncr}
          onChange={(e) => {
            setNcr(e.target.value);
            setVerdict(null);
          }}
        />
      </label>

      <div className="w-actions">
        <button
          className="btn"
          onClick={run}
          disabled={!decision || !defect || !ncr.trim()}
        >
          {ar ? "راجع" : "Check"}
        </button>
        <button
          className="ghost"
          onClick={() => {
            persist(null, false);
            setNote(ar ? "اتحفظ في المتصفح." : "Saved in this browser.");
          }}
          disabled={!ncr.trim()}
        >
          {ar ? "احفظ للبعدين" : "Save for later"}
        </button>
      </div>
      {note && <p className="ok">{note}</p>}

      {verdict && (
        <>
          <Verdict
            good={verdict.right}
            title={
              verdict.right
                ? ar
                  ? "القرار والاسم صح"
                  : "Decision and name are right"
                : ar
                  ? "راجع التاني"
                  : "Check the other one"
            }
          >
            <Marks
              items={[
                {
                  ok: verdict.decisionRight,
                  label: `${ar ? "القرار" : "Decision"}: ${ar ? DECISIONS.find((d) => d.value === verdict.correctDecision)?.ar : verdict.correctDecision}`,
                },
                {
                  ok: verdict.defectRight,
                  label: `${ar ? "العيب" : "Defect"}: ${ar ? rightDefect.ar : rightDefect.en}`,
                },
              ]}
            />
            <p style={{ marginTop: 10 }}>
              {ar ? scenario.whyAr : scenario.whyEn}
            </p>
          </Verdict>
          {check && (
            <Panel
              title={
                ar
                  ? "سطر الـNCR: اللي فيه واللي ناقص"
                  : "The NCR line: what it has, what it misses"
              }
            >
              <Marks
                items={[
                  ...check.found.map((f) => ({ ok: true, label: f })),
                  ...check.missing.map((m) => ({ ok: false, label: m })),
                ]}
              />
              <Notes notes={check.notes} />
            </Panel>
          )}
          <AiState state={aiState} fix={aiFix} ar={ar} id="inspect" />
          <Panel title={ar ? "سطر جاهز" : "One way to write it"}>
            <p dir="ltr" className="w-quote">
              {scenario.ncrModel}
            </p>
          </Panel>
          <div className="w-actions">
            <button className="btn" onClick={onNext} disabled={!onNext}>
              {ar ? "اللوط اللي بعده" : "Next lot"}
            </button>
            <button
              className="ghost"
              onClick={() => {
                setVerdict(null);
                setCheck(null);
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
