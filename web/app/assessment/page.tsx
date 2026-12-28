"use client";
import ToolWorkspace from "@/components/ToolWorkspace";
import { useState } from "react";
import { useRouter } from "next/navigation";
import Shell from "@/components/Shell";
import { api } from "@/lib/api";
import { useI18n } from "@/lib/i18n";
export default function Assessment() {
  const { t, lang } = useI18n();
  const ar = lang === "ar";
  const router = useRouter();
  const [aid, setAid] = useState<string | null>(null);
  const [item, setItem] = useState<any>(null);
  const [n, setN] = useState(0);
  const [choice, setChoice] = useState("");
  const [text, setText] = useState("");
  const [err, setErr] = useState("");
  const [busy, setBusy] = useState(false);
  const [t0, setT0] = useState(0);
  async function nextQ(id: string) {
    const r = await api(`/assessments/${id}/next`);
    if (r.done) {
      await api(`/assessments/${id}/complete`, { method: "POST", body: {} });
      router.push(`/report?id=${id}`);
      return;
    }
    setItem(r.item);
    setN(r.answered);
    setChoice("");
    setText("");
    setT0(Date.now());
    window.scrollTo(0, 0);
  }
  async function start() {
    setBusy(true);
    setErr("");
    try {
      const r = await api("/assessments", { body: { kind: "diagnostic" } });
      setAid(r.id);
      await nextQ(r.id);
    } catch (e: any) {
      setErr(e.message);
    } finally {
      setBusy(false);
    }
  }
  async function submit() {
    if (!aid || !item) return;
    setBusy(true);
    setErr("");
    try {
      const response = item.prompt.options ? { choice } : { text };
      await api(`/assessments/${aid}/answers`, {
        body: { item_id: item.id, response, time_spent_ms: Date.now() - t0 },
      });
      await nextQ(aid);
    } catch (e: any) {
      setErr(e.message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <Shell>
      <ToolWorkspace kind="assessment">
        <h1>{t("assessment")}</h1>
        <p className="page-intro">
          {ar
            ? "تقدير داخلي بمساعدة الذكاء الاصطناعي، مش شهادة CEFR رسمية."
            : "Estimated level from an internal AI-assisted assessment. Not an official CEFR certification."}
        </p>
        {!item && (
          <section className="card assessment-intro">
            <span className="pill">
              {ar ? "نقطة البداية" : "Your starting point"}
            </span>
            <h2 style={{ marginTop: 16 }}>
              {ar ? "خلّي تدريبك مناسب ليك" : "Make your practice fit you"}
            </h2>
            <p className="muted">
              {ar
                ? "جاوب سؤال بسؤال. اختار إجابة، أو اكتب رد قصير لما يُطلب منك. استخدم تفاصيل خيالية، مش بيانات سرية من شغلك."
                : "Take it one question at a time. Choose an answer, or write a short reply when asked. Use fictional details, never confidential work information."}
            </p>
            <p>
              {ar
                ? "بعد ما تكمّل، هتشوف تقدير لمهاراتك وأولويات تدريبك. ممكن تتقيّم إجابات الكتابة بالذكاء الاصطناعي."
                : "When you finish, see your estimated skills and practice priorities. Writing answers may be evaluated with AI."}
            </p>
            <button onClick={start} disabled={busy}>
              {busy ? t("loading") : t("start")}
            </button>
          </section>
        )}
        {item && (
          <div className="card" dir="ltr">
            <p className="muted">
              #{n + 1} · {item.skill.replace("_", " ")}
            </p>
            {item.prompt.passage && (
              <blockquote
                style={{
                  margin: "0 0 12px",
                  paddingInlineStart: 12,
                  borderInlineStart: "3px solid var(--line)",
                }}
              >
                {item.prompt.passage}
              </blockquote>
            )}
            <h2>{item.prompt.stem ?? item.prompt.task}</h2>
            {item.prompt.facts && (
              <p className="muted">
                <strong>Facts to use:</strong> {item.prompt.facts}
              </p>
            )}
            {item.prompt.options ? (
              item.prompt.options.map((o: any) => (
                <button
                  key={o.id}
                  className="opt"
                  aria-pressed={choice === o.id}
                  onClick={() => setChoice(o.id)}
                >
                  {o.text}
                </button>
              ))
            ) : (
              <textarea
                aria-label="Your answer"
                value={text}
                onChange={(e) => setText(e.target.value)}
              />
            )}
            <button
              onClick={submit}
              disabled={busy || !(choice || text.trim())}
            >
              {busy ? t("loading") : t("next")}
            </button>
          </div>
        )}
        {err && (
          <p dir="auto" className="err" role="alert">
            {err}
          </p>
        )}
      </ToolWorkspace>
    </Shell>
  );
}
