"use client";
import ToolWorkspace from "@/components/ToolWorkspace";
import { useState } from "react";
import Shell from "@/components/Shell";
import Speak from "@/components/Speak";
import Recorder from "@/components/Recorder";
import { useI18n } from "@/lib/i18n";
const TARGETS = [
  "Twelve panels were rejected during incoming inspection.",
  "Lot PV-204 is on hold until we see your containment plan.",
  "That is a suspected cause, not a verified one.",
  "Could you confirm the owner and the deadline for corrective action?",
  "We can review the plan, but release depends on verification.",
  "The supplier quality engineer will confirm containment by two o'clock.",
  "I would like to be careful, because the monitoring is not finished yet.",
  "Please send the test log and photos of the defective boards.",
];
export default function Speaking() {
  const { lang } = useI18n();
  const ar = lang === "ar";
  const [i, setI] = useState(0),
    [res, setRes] = useState<any>(null),
    [err, setErr] = useState("");
  const target = TARGETS[i];
  return (
    <Shell>
      <ToolWorkspace kind="speaking">
        <p className="eyebrow">{ar ? "نطق" : "Speaking"}</p>
        <h1>{ar ? "اقرأ الجملة بصوت عالٍ" : "Read the sentence aloud"}</h1>
        <p className="muted">
          {ar
            ? "استمع للجملة، ثم اقرأها وسجّل. هنعرض الكلمات اللي النظام سمعها مقابل الجملة المطلوبة. ده بيكشف الكلمات الناقصة أو المختلفة، لكنه مش بيحكم على اللهجة."
            : "Listen to the sentence, then record yourself reading it. You will see which words the speech recogniser heard compared with the target. This finds missing or different words. It cannot judge your accent."}
        </p>
        <section className="card">
          <label htmlFor="t">{ar ? "اختر جملة" : "Choose a sentence"}</label>
          <select
            id="t"
            dir="ltr"
            value={i}
            onChange={(e) => {
              setI(+e.target.value);
              setRes(null);
              setErr("");
            }}
          >
            {TARGETS.map((t, n) => (
              <option key={n} value={n}>
                {n + 1}. {t}
              </option>
            ))}
          </select>
          <p dir="ltr" style={{ fontSize: "1.25rem" }}>
            {target}
          </p>
          <div className="row">
            <Speak text={target} label={ar ? "استمع" : "Listen first"} />
            <Recorder
              key={i}
              path={`/speech/check?target=${encodeURIComponent(target)}`}
              label={ar ? "سجّل قراءتك" : "Record my reading"}
              onError={(m) => setErr(m)}
              onResult={(r) => {
                setErr("");
                setRes(r);
              }}
            />
          </div>
          {err && (
            <p dir="auto" className="err" role="alert">
              {err}
            </p>
          )}
        </section>
        {res && (
          <section className="card" aria-live="polite">
            <h2>
              {res.match_percent}% {ar ? "تطابق" : "of words matched"}
            </h2>
            <p dir="ltr">
              <strong>{ar ? "سمعنا" : "Heard"}:</strong> {res.heard || "—"}
            </p>
            <p dir="ltr">
              {res.target_words.map((w: any, n: number) => (
                <span
                  key={n}
                  className={
                    w.status === "ok"
                      ? "diff-ok"
                      : w.status === "wrong"
                        ? "diff-bad"
                        : "diff-miss"
                  }
                  title={w.status === "wrong" ? `heard "${w.heard}"` : w.status}
                >
                  {w.word}
                  {w.status === "wrong" ? ` (→ ${w.heard})` : ""}{" "}
                </span>
              ))}
            </p>
            {res.extra_words.length > 0 && (
              <p dir="ltr" className="muted">
                {ar ? "كلمات زيادة" : "Extra words heard"}:{" "}
                {res.extra_words.join(", ")}
              </p>
            )}
            <p className="muted">{res.note}</p>
            {res.match_percent === 100 ? (
              <p className="ok">
                {ar
                  ? "ممتاز، كل الكلمات اتسمعت صح."
                  : "All words recognised. Try the next sentence."}
              </p>
            ) : (
              <p>
                {ar
                  ? "استمع مرة تانية وحاول تاني."
                  : "Listen again and try once more, slowly."}
              </p>
            )}
          </section>
        )}
      </ToolWorkspace>
    </Shell>
  );
}
