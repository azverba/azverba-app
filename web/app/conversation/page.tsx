"use client";
import ToolWorkspace from "@/components/ToolWorkspace";
import ScenarioStudy from "@/components/ScenarioStudy";
import { useEffect, useRef, useState } from "react";
import Link from "next/link";
import Shell from "@/components/Shell";
import { api } from "@/lib/api";
import { useI18n } from "@/lib/i18n";
import Speak from "@/components/Speak";
import Recorder from "@/components/Recorder";
import { speak as say, stop as stopSay } from "@/lib/speech";
export default function Conversation() {
  const { lang } = useI18n();
  const ar = lang === "ar";
  const [scenarios, setScenarios] = useState<any[]>([]),
    [history, setHistory] = useState<any[]>([]),
    [session, setSession] = useState<any>(null),
    [text, setText] = useState(""),
    [err, setErr] = useState(""),
    [busy, setBusy] = useState(false),
    [loading, setLoading] = useState(true);
  const [auto, setAuto] = useState(false),
    [spoken, setSpoken] = useState(false);
  useEffect(() => {
    try {
      setAuto(localStorage.getItem("autoread") === "1");
    } catch {}
  }, []);
  const pending = useRef<{ id: string; text: string } | null>(null);
  const bottom = useRef<HTMLDivElement>(null);
  const refresh = () => api("/conversations").then(setHistory);
  useEffect(() => {
    Promise.all([api("/conversations/scenarios").then(setScenarios), refresh()])
      .catch((e) => setErr(e.message))
      .finally(() => setLoading(false));
  }, []);
  useEffect(() => {
    if (!auto || !session || !session.messages.length) return;
    const last = session.messages[session.messages.length - 1];
    if (last.role === "assistant" && session.messages.length > 1)
      say([{ text: last.content }]).catch(() => {});
  }, [session?.messages?.length]);
  useEffect(() => {
    if (session)
      bottom.current?.scrollIntoView({ behavior: "smooth", block: "nearest" });
  }, [session]);
  async function open(id: string) {
    setBusy(true);
    setErr("");
    try {
      setSession(await api(`/conversations/${id}`));
      setText("");
      pending.current = null;
    } catch (e: any) {
      setErr(e.message);
    } finally {
      setBusy(false);
    }
  }
  async function start(id: string) {
    setBusy(true);
    setErr("");
    try {
      const s = await api("/conversations", {
        body: { scenario_id: id, client_id: crypto.randomUUID() },
      });
      setSession(s);
      setText("");
      pending.current = null;
      await refresh();
    } catch (e: any) {
      setErr(e.message);
    } finally {
      setBusy(false);
    }
  }
  async function send() {
    if (busy || !text.trim()) return;
    setBusy(true);
    setErr("");
    const draft = text.trim();
    if (!pending.current || pending.current.text !== draft)
      pending.current = { id: crypto.randomUUID(), text: draft };
    try {
      const s = await api(
        `/conversations/${session.conversation.id}/messages`,
        { body: { text: draft, client_id: pending.current.id } },
      );
      setSession(s);
      setText("");
      pending.current = null;
      await refresh();
    } catch (e: any) {
      setErr(e.message);
    } finally {
      setBusy(false);
    }
  }
  async function finish() {
    setBusy(true);
    setErr("");
    try {
      setSession(
        await api(`/conversations/${session.conversation.id}/finish`, {
          body: {},
        }),
      );
      await refresh();
    } catch (e: any) {
      setErr(e.message);
    } finally {
      setBusy(false);
    }
  }
  const n = session?.messages.filter((m: any) => m.role === "user").length || 0;
  return (
    <Shell>
      <ToolWorkspace kind="conversation">
        <p className="eyebrow">Business English · Text practice</p>
        <h1>
          {ar
            ? "محادثات حقيقية في مواقف شغلك"
            : "Real conversations for your work"}
        </h1>
        <p className="muted">
          {ar
            ? "تبادل الكلام مع شخصية افتراضية، وخد تصحيح على كل رد. المواقف خيالية والمحادثات بتتحفظ في حسابك."
            : "Take turns with an AI workplace partner and get feedback on each reply. Scenarios are fictional and sessions are saved to your account."}
        </p>
        <div className="card learning-note">
          {ar
            ? "تدريب نصي، مش تقييم نطق ولا موافقة فنية. متكتبش معلومات شغل سرية. الردود تُرسل لمزوّد الذكاء الاصطناعي الحالي للتصحيح. راجع الملاحظات لأنها قد تخطئ."
            : "Text practice, not a pronunciation test or technical approval. Do not enter confidential workplace data. Your replies are sent to the app's AI provider for feedback. Review suggestions, AI feedback can be wrong."}
        </div>
        {err && (
          <p dir="auto" className="err" role="alert">
            {err}
          </p>
        )}
        {loading && <p>{ar ? "جارٍ التحميل…" : "Loading scenarios…"}</p>}
        {!session && (
          <>
            <div className="scenario-grid">
              {scenarios.map((s) => (
                <article className="card" key={s.id}>
                  <h2>{ar ? s.title_ar : s.title}</h2>
                  <p className="muted">{ar ? s.goal_ar : s.goal}</p>
                  <p dir="ltr">
                    <strong>Your partner:</strong> {s.role}
                  </p>
                  <details>
                    <summary>
                      {ar
                        ? "تدريب بدون AI: إرشادات ونموذج"
                        : "No-AI practice: guidance and model"}
                    </summary>
                    <ScenarioStudy s={s} />
                  </details>
                  <button disabled={busy} onClick={() => start(s.id)}>
                    {ar ? "ابدأ المحادثة" : "Start conversation"}
                  </button>
                </article>
              ))}
            </div>
            {!loading && (
              <section className="card">
                <h2>{ar ? "محادثاتك المحفوظة" : "Your saved sessions"}</h2>
                {history.length === 0 && (
                  <p className="muted">
                    {ar
                      ? "ابدأ أول محادثة وهتظهر هنا."
                      : "Start a conversation and it will appear here."}
                  </p>
                )}
                {history.map((s) => (
                  <button
                    key={s.id}
                    className="ghost session-item"
                    disabled={busy}
                    onClick={() => open(s.id)}
                  >
                    {scenarios.find((x) => x.id === s.scenario)?.[
                      ar ? "title_ar" : "title"
                    ] || s.scenario}{" "}
                    · {s.turns} {ar ? "ردود" : "replies"} ·{" "}
                    {new Date(s.started_at).toLocaleDateString()} ·{" "}
                    {s.ended_at
                      ? ar
                        ? "منتهية"
                        : "Finished"
                      : ar
                        ? "استكمال"
                        : "Resume"}
                  </button>
                ))}
              </section>
            )}
          </>
        )}
        {session && (
          <>
            <div className="row" style={{ marginBottom: 16 }}>
              <button
                className="ghost"
                disabled={busy}
                onClick={() => setSession(null)}
              >
                ← {ar ? "كل المواقف" : "All scenarios"}
              </button>
              <span className="muted">
                {n}/20 {ar ? "ردود" : "replies"}
              </span>
            </div>
            <section className="card">
              <h2>{ar ? session.scenario.title_ar : session.scenario.title}</h2>
              <p>{ar ? session.scenario.goal_ar : session.scenario.goal}</p>
              <details>
                <summary>
                  {ar ? "حقائق الموقف الخيالي" : "Fictional scenario facts"}
                </summary>
                <p dir="ltr">{session.scenario.facts}</p>
                <p dir="ltr">
                  Useful language: {session.scenario.vocabulary.join(" · ")}
                </p>
              </details>
            </section>
            <div aria-label="Conversation">
              {session.messages.map((m: any) => {
                const fb = session.feedback.find(
                  (f: any) => f.message_id === m.id,
                )?.feedback;
                return (
                  <div key={m.id}>
                    <div dir="ltr" className={`chat-message ${m.role}`}>
                      <strong className="eyebrow">
                        {m.role === "user" ? "You" : session.scenario.role}
                      </strong>
                      <div>{m.content}</div>
                      {m.role === "assistant" && (
                        <Speak
                          text={m.content}
                          label={ar ? "استمع" : "Listen"}
                        />
                      )}
                    </div>
                    {fb && (
                      <details className="chat-feedback" open>
                        <summary>
                          {ar ? "ملاحظات على ردك" : "Feedback on your reply"}
                        </summary>
                        <p dir="ltr" className="ok">
                          {fb.strength}
                        </p>
                        <div className="chat-scores">
                          {Object.entries(fb.scores).map(([k, v]) => (
                            <span key={k}>
                              {k.replaceAll("_", " ")}: {String(v)}/100
                            </span>
                          ))}
                        </div>
                        {fb.corrections.map((c: any, i: number) => (
                          <div key={i}>
                            <p dir="ltr">
                              <mark>{c.original}</mark> →{" "}
                              <strong>{c.corrected}</strong>
                            </p>
                            <p className="muted" dir="ltr">
                              {c.why_en}
                            </p>
                            {ar && <p dir="rtl">{c.why_ar}</p>}
                          </div>
                        ))}
                        <h3>
                          {ar
                            ? "ردك مع التصحيحات المقترحة"
                            : "Your reply with suggested corrections"}
                        </h3>
                        <p dir="ltr">{fb.better_reply}</p>
                        {fb.facts_warning?.length > 0 && (
                          <p className="warn">
                            {ar
                              ? "راجع الأرقام أو الأكواد قبل استخدام الصياغة:"
                              : "Check these missing numbers or codes before using the rewrite:"}{" "}
                            {fb.facts_warning.join(", ")}
                          </p>
                        )}
                        <p className="muted" dir={ar ? "rtl" : "ltr"}>
                          {ar ? fb.tip_ar : fb.tip_en}
                        </p>
                      </details>
                    )}
                  </div>
                );
              })}
            </div>
            <div ref={bottom} />
            <section className="card chat-composer">
              {!session.conversation.ended_at && n < 20 ? (
                <>
                  <label htmlFor="reply">
                    {ar ? "ردك بالإنجليزي" : "Your reply in English"}
                  </label>
                  <div className="row" style={{ marginBottom: 8 }}>
                    <Recorder
                      disabled={busy}
                      label={ar ? "تحدث بردك" : "Speak your reply"}
                      onError={(m) => setErr(m)}
                      onResult={(r) => {
                        setErr("");
                        setText(
                          (t) => (t.trim() ? t.trim() + " " : "") + r.text,
                        );
                      }}
                    />
                    <label className="speak-slow">
                      <input
                        type="checkbox"
                        checked={auto}
                        onChange={(e) => {
                          setAuto(e.target.checked);
                          try {
                            localStorage.setItem(
                              "autoread",
                              e.target.checked ? "1" : "0",
                            );
                          } catch {}
                          if (!e.target.checked) stopSay();
                        }}
                      />{" "}
                      {ar
                        ? "اقرأ ردود الشخصية بصوت عالٍ"
                        : "Read partner replies aloud"}
                    </label>
                  </div>
                  <p className="muted">
                    {ar
                      ? "سجّل ردك وهيتحول لنص. راجعه وعدّله لو لزم، وبعدين اضغط إرسال. تقدر تكتب عادي كمان."
                      : "Record your reply and it appears as text. Check it, edit if needed, then press Send. You can still just type."}
                  </p>
                  <textarea
                    id="reply"
                    dir="ltr"
                    value={text}
                    maxLength={2500}
                    onChange={(e) => setText(e.target.value)}
                    placeholder="Respond as the IQC quality engineer…"
                    disabled={busy}
                  />
                  <div className="row">
                    <button
                      disabled={busy || text.trim().length < 2}
                      onClick={send}
                    >
                      {busy
                        ? ar
                          ? "الشخصية بترد وبتراجع لغتك…"
                          : "Replying and reviewing your English…"
                        : ar
                          ? "إرسال الرد"
                          : "Send reply"}
                    </button>
                    <button className="ghost" disabled={busy} onClick={finish}>
                      {ar ? "إنهاء وحفظ" : "Finish session"}
                    </button>
                    <span className="muted">{text.length}/2500</span>
                  </div>
                </>
              ) : (
                <>
                  <h2>
                    {ar
                      ? "المحادثة محفوظة للمراجعة"
                      : "Session saved for review"}
                  </h2>
                  <p>
                    {ar
                      ? "ابدأ موقف جديد لمزيد من التدريب. الدرجات تخص الردود المكتوبة فقط، مش مستوى CEFR رسمي."
                      : "Start another scenario for more practice. Scores describe written replies only, not an official CEFR level."}
                  </p>
                  <button disabled={busy} onClick={() => setSession(null)}>
                    {ar ? "اختار موقف تاني" : "Choose another scenario"}
                  </button>
                </>
              )}
            </section>
            <Link href="/lessons">
              {ar ? "راجع الدروس المرتبطة" : "Review the related lessons"} →
            </Link>
          </>
        )}
      </ToolWorkspace>
    </Shell>
  );
}
