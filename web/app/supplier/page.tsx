"use client";
import { useState } from "react";
import Shell from "@/components/Shell";
import { useI18n } from "@/lib/i18n";
import { api } from "@/lib/api";
import { SUPPLIER_MONTHS } from "@/lib/work/data";
import {
  checkSupplier,
  modelSupplier,
  rateOf,
  readAi,
  type SupplierCheck,
} from "@/lib/work/coach";
import { captureMistakes, useDraft, useOwner } from "@/lib/work/store";
import type { AiFix } from "@/lib/work/types";
import {
  AiState,
  Bar,
  Marks,
  Notes,
  Panel,
  Verdict,
} from "@/components/WorkUI";

type Answer = { text: string; checked: boolean; concrete: boolean; at: number };
const KEY = "supplier/v1";

export default function Supplier() {
  const { lang } = useI18n();
  const ar = lang === "ar";
  const uid = useOwner();
  const [answers, setAnswers] = useDraft<Record<string, Answer>>(uid, KEY, {});
  const [open, setOpen] = useState("");

  const written = Object.values(answers).filter((a) => a.checked).length;
  const concrete = Object.values(answers).filter(
    (a) => a.checked && a.concrete,
  ).length;
  const next = SUPPLIER_MONTHS.find((m) => !answers[m.id]?.checked);
  const month = SUPPLIER_MONTHS.find((m) => m.id === open);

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
              SUPPLIER_MONTHS.find((m) => !answers[m.id]?.checked)?.id ?? "",
            )
          }
        />
      </Shell>
    );
  }

  return (
    <Shell>
      <p className="eyebrow">{ar ? "٣ · المورد" : "3 · SUPPLIER"}</p>
      <h1>{ar ? "المورد" : "Supplier"}</h1>
      <p className="page-intro">
        {ar
          ? "شهر وحش لمورد، وإنت بتكتب له إيه: احتواء، سبب جذري، إجراء تصحيحي، تحقق، وميعاد."
          : "A supplier's bad month, and what you write to them: containment, root cause, corrective action, verification, and a date."}
      </p>

      <Panel>
        <div className="w-count">
          <span className="muted">
            {ar ? "رسايل اتكتبت" : "Messages written"}
          </span>
          <strong>
            <bdi>
              {written} / {SUPPLIER_MONTHS.length}
            </bdi>
          </strong>
        </div>
        <Bar done={written} total={SUPPLIER_MONTHS.length} />
        {written > 0 && (
          <p className="muted">
            {ar
              ? `${concrete} فيهم الخمس طلبات والمعدل الصح.`
              : `${concrete} with all five asks and the right rate.`}
          </p>
        )}
        {next && (
          <div className="w-actions">
            <button className="btn" onClick={() => setOpen(next.id)}>
              {ar
                ? `اكتب لهم: ${next.supplierAr} · ${next.periodAr}`
                : `Write to them: ${next.supplierEn} · ${next.periodEn}`}
            </button>
          </div>
        )}
        {!next && (
          <p className="muted">
            {ar
              ? "كل الموردين اتكتبلهم. افتح أي واحد تاني وراجعه."
              : "Every supplier has a message. Open any one again and check it."}
          </p>
        )}
      </Panel>

      <div className="w-list">
        {SUPPLIER_MONTHS.map((m) => {
          const a = answers[m.id];
          const state =
            !a || !a.checked ? "waiting" : a.concrete ? "right" : "review";
          return (
            <button key={m.id} className="w-item" onClick={() => setOpen(m.id)}>
              <span className="w-item-main">
                <span className="w-item-title">
                  {ar
                    ? `${m.supplierAr} · ${m.periodAr}`
                    : `${m.supplierEn} · ${m.periodEn}`}
                </span>
                <span className="w-item-meta" dir="ltr">
                  {m.lots} lots · {m.defects} defects · {rateOf(m).toFixed(2)}%
                </span>
              </span>
              <span className={`w-badge ${state}`}>
                {ar
                  ? state === "waiting"
                    ? "مستني"
                    : state === "right"
                      ? "كامل"
                      : "راجع"
                  : state === "waiting"
                    ? "Waiting"
                    : state === "right"
                      ? "Complete"
                      : "Review"}
              </span>
            </button>
          );
        })}
      </div>

      <p className="evidence-note">
        {ar
          ? "التطبيق بيفحص الطلب نفسه مش الأدب: إيه هيحصل للوطات المشحونة، السبب الجذري، الإجراء التصحيحي، التحقق والميعاد، والمعدل مكتوب زي الأرقام."
          : "The app checks the ask, not the politeness: what happens to the shipped lots, the root cause, the corrective action, the verification and a date, with the rate stated as the numbers say."}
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
  month: (typeof SUPPLIER_MONTHS)[number];
  saved?: Answer;
  ar: boolean;
  uid: string;
  onSaved: (answer: Answer) => void;
  onClose: () => void;
  onNext: () => void;
}) {
  const [text, setText] = useState(saved?.text ?? "");
  const [check, setCheck] = useState<SupplierCheck | null>(null);
  const [aiState, setAiState] = useState<"idle" | "loading" | "failed" | "ok">(
    "idle",
  );
  const [aiFix, setAiFix] = useState<AiFix | null>(null);
  const [note, setNote] = useState("");

  function persist(checked: boolean | null) {
    onSaved({
      text,
      checked: checked ?? saved?.checked ?? false,
      concrete:
        checked === null
          ? (saved?.concrete ?? false)
          : (check?.concrete ?? false),
      at: Date.now(),
    });
  }

  async function run() {
    const judged = checkSupplier(month, text);
    setCheck(judged);
    persist(true);
    setAiFix(null);
    setAiState("loading");
    try {
      const raw = await api("/writing/evaluate", {
        body: {
          doc_type: "supplier_email",
          mode: "teacher",
          text,
          context: { source: "supplier_month", supplier: month.supplierEn },
        },
      });
      const fix = readAi(raw);
      setAiFix(fix);
      setAiState(fix ? "ok" : "failed");
      if (fix) captureMistakes(uid, raw, text);
    } catch {
      setAiFix(null);
      setAiState("failed");
    }
  }

  return (
    <>
      <button className="ghost" onClick={onClose}>
        ← {ar ? "كل الموردين" : "All suppliers"}
      </button>
      <h1 style={{ marginTop: 12 }}>
        {ar
          ? `${month.supplierAr} · ${month.periodAr}`
          : `${month.supplierEn} · ${month.periodEn}`}
      </h1>

      <Panel title={ar ? "الشهر" : "The month"}>
        <p dir="ltr">
          {month.lots} lots · {month.pieces.toLocaleString("en-US")} pieces
          inspected
        </p>
        <p dir="ltr">
          <strong>
            {month.defects} defects · {rateOf(month).toFixed(2)}%
          </strong>
        </p>
        <p dir="ltr" className="muted">
          Repeating defect: {month.defectEn}
        </p>
        <p className="muted">{ar ? month.contextAr : month.contextEn}</p>
      </Panel>

      <h2>{ar ? "إنت بتكتب لهم إيه" : "What you write to them"}</h2>
      <p className="muted">
        {ar
          ? "احتواء، سبب جذري، إجراء تصحيحي، تحقق، وميعاد لكل واحد. اذكر المعدل من الأرقام فوق."
          : "Containment, root cause, corrective action, verification, a date for each. State the rate from the numbers above."}
      </p>
      <label className="w-field">
        <span>
          {ar ? "اكتبها زي ما هتبعتاها" : "Write it as you would send it"}
        </span>
        <textarea
          dir="ltr"
          rows={9}
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            setCheck(null);
          }}
        />
      </label>

      <div className="w-actions">
        <button className="btn" onClick={run} disabled={!text.trim()}>
          {ar ? "راجع الطلب" : "Check the ask"}
        </button>
        <button
          className="ghost"
          onClick={() => {
            persist(null);
            setNote(
              ar
                ? "اتحفظ في المتصفح. تقدر تكمّلها بعدين."
                : "Saved in this browser. You can finish it later.",
            );
          }}
          disabled={!text.trim()}
        >
          {ar ? "احفظها للبعدين" : "Save for later"}
        </button>
      </div>
      {note && <p className="ok">{note}</p>}

      {check && (
        <>
          <Verdict
            good={check.concrete}
            title={
              check.concrete
                ? ar
                  ? "الخمس طلبات موجودة، والمعدل صح"
                  : "All five asks, and the rate is right"
                : ar
                  ? "لسه مش كامل"
                  : "Not complete yet"
            }
          >
            <Marks
              items={[
                {
                  ok: check.containment,
                  label: ar
                    ? "احتواء اللي اتشحن"
                    : "Containment of what they shipped",
                },
                {
                  ok: check.rootCause,
                  label: ar ? "سبب جذري بالدليل" : "Root cause with evidence",
                },
                {
                  ok: check.corrective,
                  label: ar
                    ? "إجراء تصحيحي على العملية"
                    : "Corrective action on the process",
                },
                {
                  ok: check.verification,
                  label: ar ? "تحقق إنه نفع" : "Verification that it worked",
                },
                {
                  ok: check.deadline,
                  label: ar ? "ميعاد لكل إجابة" : "A date for each answer",
                },
                {
                  ok: check.rateRight,
                  label: ar
                    ? `المعدل مكتوب: ${rateOf(month).toFixed(2)}%`
                    : `The rate stated: ${rateOf(month).toFixed(2)}%`,
                },
              ]}
            />
            <Notes notes={check.notes} />
          </Verdict>
          <AiState state={aiState} fix={aiFix} ar={ar} id="supplier" />
          <Panel title={ar ? "طريقة تكتبها" : "One way to write it"}>
            <p dir="ltr" className="w-quote">
              {modelSupplier(month)}
            </p>
          </Panel>
          <div className="w-actions">
            <button className="btn" onClick={onNext} disabled={!onNext}>
              {ar ? "المورد اللي بعده" : "Next supplier"}
            </button>
            <button
              className="ghost"
              onClick={() => {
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
