"use client";
import { useState } from "react";
import Shell from "@/components/Shell";
import { useI18n } from "@/lib/i18n";
import { AQL_LADDER, LOT_DECISIONS } from "@/lib/work/data";
import {
  AC_RE_OPTIONS,
  acReOf,
  judgeLot,
  planFor,
  sampleOptions,
  type DecideVerdict,
} from "@/lib/work/coach";
import { useDraft, useOwner } from "@/lib/work/store";
import { Bar, Marks, Panel, Pick, Verdict } from "@/components/WorkUI";

type Answer = {
  sample: number;
  acRe: string;
  accept: boolean;
  checked: boolean;
  right: boolean;
  at: number;
};
const KEY = "decide/v1";

export default function Decide() {
  const { lang } = useI18n();
  const ar = lang === "ar";
  const uid = useOwner();
  const [answers, setAnswers] = useDraft<Record<string, Answer>>(uid, KEY, {});
  const [open, setOpen] = useState("");

  const done = Object.values(answers).filter((a) => a.checked).length;
  const correct = Object.values(answers).filter(
    (a) => a.checked && a.right,
  ).length;
  const next = LOT_DECISIONS.find((lot) => !answers[lot.id]?.checked);
  const lot = LOT_DECISIONS.find((l) => l.id === open);

  if (lot) {
    return (
      <Shell>
        <LotSheet
          key={lot.id}
          lot={lot}
          saved={answers[lot.id]}
          ar={ar}
          onSaved={(answer) => setAnswers({ ...answers, [lot.id]: answer })}
          onClose={() => setOpen("")}
          onNext={() =>
            setOpen(
              LOT_DECISIONS.find((l) => !answers[l.id]?.checked)?.id ?? "",
            )
          }
        />
      </Shell>
    );
  }

  return (
    <Shell>
      <p className="eyebrow">{ar ? "٢ · اقرر" : "2 · DECIDE"}</p>
      <h1>{ar ? "اقرر" : "Decide"}</h1>
      <p className="page-intro">
        {ar
          ? "لوط بيوصل ولازم تحدد العينة قبل ما تبص: ISO 2859-1، مستوى II، AQL 0.65، الخطة اللي مصنعك بيستخدمها."
          : "A lot arrives and you have to size the sample before you look at it: ISO 2859-1, general level II, AQL 0.65, the plan your plant uses."}
      </p>

      <Panel>
        <div className="w-count">
          <span className="muted">{ar ? "لوطات اتقررت" : "Lots decided"}</span>
          <strong>
            <bdi>
              {done} / {LOT_DECISIONS.length}
            </bdi>
          </strong>
        </div>
        <Bar done={done} total={LOT_DECISIONS.length} />
        {done > 0 && (
          <p className="muted">
            {ar
              ? `${correct} صح في العينة والأرقام والقرار.`
              : `${correct} right on the sample, the numbers and the decision.`}
          </p>
        )}
        {next && (
          <div className="w-actions">
            <button className="btn" onClick={() => setOpen(next.id)}>
              {ar
                ? `حدد عينة: ${next.partAr}`
                : `Size this lot: ${next.partEn}`}
            </button>
          </div>
        )}
        {!next && (
          <p className="muted">
            {ar
              ? "كل اللوطات اتقررت. افتح أي واحد تاني وراجعه."
              : "Every lot is decided. Open any one again and check it."}
          </p>
        )}
      </Panel>

      <div className="w-list">
        {LOT_DECISIONS.map((d) => {
          const a = answers[d.id];
          const state =
            !a || !a.checked ? "waiting" : a.right ? "right" : "review";
          return (
            <button key={d.id} className="w-item" onClick={() => setOpen(d.id)}>
              <span className="w-item-main">
                <span className="w-item-title" dir="ltr">
                  {d.partEn}
                </span>
                <span className="w-item-meta" dir="ltr">
                  {d.lot.toLocaleString("en-US")} pcs · {d.found} defect
                  {d.found === 1 ? "" : "s"} in the sample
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
          ? "السلم بتاع المواصفة: مستوى II، AQL 0.65، عينة واحدة، تفتيش عادي. التطبيق بيشرحلك الصف اللي غلطت فيه."
          : "The ladder is the standard's: level II, AQL 0.65, single sampling, normal inspection. The app explains the row you missed."}
      </p>
    </Shell>
  );
}

function LotSheet({
  lot,
  saved,
  ar,
  onSaved,
  onClose,
  onNext,
}: {
  lot: (typeof LOT_DECISIONS)[number];
  saved?: Answer;
  ar: boolean;
  onSaved: (answer: Answer) => void;
  onClose: () => void;
  onNext: () => void;
}) {
  const plan = planFor(lot.lot);
  const [sample, setSample] = useState(saved?.sample ?? 0);
  const [acRe, setAcRe] = useState(saved?.acRe ?? "");
  const [accept, setAccept] = useState<boolean | null>(
    saved?.checked ? saved.accept : null,
  );
  const [verdict, setVerdict] = useState<DecideVerdict | null>(null);
  const [ladder, setLadder] = useState(false);

  if (!plan)
    return (
      <p>
        {ar
          ? "حجم اللوط ده خارج السلم."
          : "This lot size is outside the ladder."}
      </p>
    );

  function check() {
    const judged = judgeLot(lot, sample, acRe, accept === true);
    setVerdict(judged);
    onSaved({
      sample,
      acRe,
      accept: accept === true,
      checked: true,
      right: judged?.right ?? false,
      at: Date.now(),
    });
  }

  return (
    <>
      <button className="ghost" onClick={onClose}>
        ← {ar ? "كل اللوطات" : "All lots"}
      </button>
      <h1 dir="ltr" style={{ marginTop: 12 }}>
        {lot.partEn}
      </h1>

      <Panel title={ar ? "إيه اللي وصل" : "What arrived"}>
        <p dir="ltr">
          {lot.lot.toLocaleString("en-US")} pieces · AQL 0.65 · general
          inspection level II · single sampling, normal inspection
        </p>
        <p className="muted">{ar ? lot.contextAr : lot.contextEn}</p>
      </Panel>

      <Panel accent title={ar ? "العينة لقيت إيه" : "What the sample found"}>
        <p dir="ltr">
          <strong>
            {lot.found} defect{lot.found === 1 ? "" : "s"} in the sample
          </strong>
        </p>
      </Panel>

      <h2>{ar ? "١. حجم العينة" : "1. Sample size"}</h2>
      <Pick
        ar={ar}
        value={String(sample)}
        onChange={(value) => {
          setSample(Number(value));
          setVerdict(null);
        }}
        options={sampleOptions(plan).map((option) => ({
          value: String(option),
          label: String(option),
        }))}
      />

      <h2>{ar ? "٢. أرقام القبول والرفض" : "2. Accept / reject numbers"}</h2>
      <Pick
        ar={ar}
        value={acRe}
        onChange={(value) => {
          setAcRe(value);
          setVerdict(null);
        }}
        options={AC_RE_OPTIONS.map((option) => ({
          value: option,
          label: option,
        }))}
      />

      <h2>{ar ? "٣. القرار" : "3. The decision"}</h2>
      <Pick
        ar={ar}
        value={accept === null ? "" : String(accept)}
        onChange={(value) => {
          setAccept(value === "true");
          setVerdict(null);
        }}
        options={[
          { value: "true", label: ar ? "اقبل" : "Accept" },
          { value: "false", label: ar ? "ارفض" : "Reject" },
        ]}
      />

      <div className="w-actions">
        <button
          className="btn"
          onClick={check}
          disabled={!sample || !acRe || accept === null}
        >
          {ar ? "راجع الخطة" : "Check the plan"}
        </button>
      </div>

      {verdict && (
        <Verdict
          good={verdict.right}
          title={
            verdict.right
              ? ar
                ? "صح في الخطة والقرار"
                : "Right on the plan and the decision"
              : ar
                ? "لسه"
                : "Not yet"
          }
        >
          <Marks
            items={[
              {
                ok: verdict.sampleRight,
                label: `${ar ? "العينة" : "Sample"}: ${verdict.plan.sample}`,
              },
              {
                ok: verdict.acReRight,
                label: `${ar ? "اقبل / ارفض" : "Accept / reject"}: ${acReOf(verdict.plan)}`,
              },
              {
                ok: verdict.decisionRight,
                label: ar
                  ? verdict.shouldAccept
                    ? "اقبل اللوط"
                    : "ارفض اللوط"
                  : verdict.shouldAccept
                    ? "Accept the lot"
                    : "Reject the lot",
              },
            ]}
          />
          <p dir="ltr" style={{ marginTop: 10 }}>
            {ar ? verdict.explanationAr : verdict.explanationEn}
          </p>
          <button className="ghost" onClick={() => setLadder(!ladder)}>
            {ladder
              ? ar
                ? "اخفي السلم"
                : "Hide the ladder"
              : ar
                ? "اعرض السلم كله"
                : "Show the whole ladder"}
          </button>
          {ladder && (
            <table className="w-table" dir="ltr">
              <thead>
                <tr>
                  <th>Lot size</th>
                  <th>Code</th>
                  <th className="num">Sample · accept/reject</th>
                </tr>
              </thead>
              <tbody>
                {AQL_LADDER.map((row) => (
                  <tr
                    key={row.code}
                    style={
                      row.code === verdict.plan.code
                        ? { fontWeight: 700 }
                        : undefined
                    }
                  >
                    <td>
                      {row.minLot.toLocaleString("en-US")}–
                      {row.maxLot.toLocaleString("en-US")}
                    </td>
                    <td>{row.code}</td>
                    <td className="num">
                      {row.sample} · {row.accept}/{row.reject}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          <div className="w-actions">
            <button className="btn" onClick={onNext} disabled={!onNext}>
              {ar ? "اللوط اللي بعده" : "Next lot"}
            </button>
            <button className="ghost" onClick={() => setVerdict(null)}>
              {ar ? "جرّب تاني" : "Try again"}
            </button>
          </div>
        </Verdict>
      )}
    </>
  );
}
