"use client";
import { ReactNode } from "react";
import type { AiFix } from "@/lib/work/types";

export function Panel({
  children,
  accent,
  title,
}: {
  children: ReactNode;
  accent?: boolean;
  title?: string;
}) {
  return (
    <section className={accent ? "card w-panel accent" : "card w-panel"}>
      {title && <h2 className="w-panel-title">{title}</h2>}
      {children}
    </section>
  );
}

export function Bar({ done, total }: { done: number; total: number }) {
  const percent = total > 0 ? Math.round((done / total) * 100) : 0;
  return (
    <div
      className="bar"
      role="progressbar"
      aria-valuemin={0}
      aria-valuemax={100}
      aria-valuenow={percent}
    >
      <i style={{ width: `${percent}%` }} />
    </div>
  );
}

export function Pick({
  options,
  value,
  onChange,
  ar,
}: {
  options: { value: string; label: string }[];
  value: string;
  onChange: (value: string) => void;
  ar: boolean;
}) {
  return (
    <div className="w-picks">
      {options.map((option) => (
        <button
          key={option.value}
          type="button"
          className={value === option.value ? "w-opt selected" : "w-opt"}
          aria-pressed={value === option.value}
          onClick={() => onChange(option.value)}
          dir={ar && /[\u0600-\u06FF]/.test(option.label) ? "rtl" : "ltr"}
        >
          {value === option.value ? "✓ " : ""}
          {option.label}
        </button>
      ))}
    </div>
  );
}

export function Marks({ items }: { items: { ok: boolean; label: string }[] }) {
  return (
    <ul className="w-marks">
      {items.map((item) => (
        <li key={item.label} className={item.ok ? "ok" : "w-miss"}>
          <span aria-hidden="true">{item.ok ? "✓" : "✗"}</span> {item.label}
        </li>
      ))}
    </ul>
  );
}

export function Notes({ notes }: { notes: string[] }) {
  if (!notes.length) return null;
  return (
    <ul className="w-notes">
      {notes.map((note) => (
        <li key={note}>{note}</li>
      ))}
    </ul>
  );
}

export function AiState({
  state,
  fix,
  ar,
  id,
}: {
  state: "idle" | "loading" | "failed" | "ok";
  fix: AiFix | null;
  ar: boolean;
  id: string;
}) {
  if (state === "idle") return null;
  if (state === "loading")
    return (
      <p className="muted" role="status" data-testid={`${id}-ai-loading`}>
        {ar
          ? "بصحح إنجليزيتك بالذكاء الاصطناعي المجاني…"
          : "Checking your English with the free AI…"}
      </p>
    );
  if (state === "failed" || !fix)
    return (
      <p className="muted" data-testid={`${id}-ai-failed`}>
        {ar
          ? "تصحيح الذكاء الاصطناعي مش متاح دلوقتي. الفحص اللي فوق لسه شغال."
          : "AI correction is unavailable right now. The check above still stands."}
      </p>
    );
  return (
    <Panel
      title={ar ? "اللي يتصلح في الإنجليزي" : "What to fix in the English"}
    >
      <div data-testid={`${id}-ai-fix`}>
        {fix.issues.map((issue, i) => (
          <p key={i} className="w-issue">
            <bdi dir="ltr">
              <strong>{issue.original}</strong> → {issue.corrected}
            </bdi>
            {issue.why && <span className="muted"> {issue.why}</span>}
          </p>
        ))}
        {fix.corrected && (
          <>
            <h3 className="w-sub">
              {ar ? "النص المصحح" : "The corrected text"}
            </h3>
            <p dir="ltr" className="w-quote">
              {fix.corrected}
            </p>
          </>
        )}
      </div>
    </Panel>
  );
}

export function Verdict({
  good,
  title,
  children,
}: {
  good: boolean;
  title: string;
  children: ReactNode;
}) {
  return (
    <section
      className={
        good ? "card w-panel accent w-verdict" : "card w-panel w-verdict"
      }
    >
      <h2 className="w-verdict-title">{title}</h2>
      {children}
    </section>
  );
}

export function Privacy({ children }: { children: ReactNode }) {
  return <p className="w-privacy">{children}</p>;
}
