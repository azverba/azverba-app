"use client";
import { useEffect, useState } from "react";
import Link from "next/link";
import { useParams } from "next/navigation";
import Shell from "@/components/Shell";
import { api } from "@/lib/api";
import { useI18n } from "@/lib/i18n";
import Speak from "@/components/Speak";
export default function Lesson() {
  const params = useParams<{ id: string }>();
  const { lang } = useI18n();
  const ar = lang === "ar";
  const [l, setL] = useState<any>(null),
    [err, setErr] = useState(""),
    [busy, setBusy] = useState(false),
    [answers, setAnswers] = useState<Record<string, any>>({});
  useEffect(() => {
    let active = true;
    setL(null);
    setErr("");
    setAnswers({});
    api(`/lessons/${params.id}`)
      .then((x) => {
        if (active) setL(x);
      })
      .catch((e) => {
        if (active) setErr(e.message);
      });
    return () => {
      active = false;
    };
  }, [params.id]);
  async function answer(eid: string, option: number) {
    setBusy(true);
    setErr("");
    try {
      const f = await api(`/lessons/${params.id}/exercises/${eid}/answer`, {
        body: { option, client_id: crypto.randomUUID() },
      });
      setAnswers((a) => ({ ...a, [eid]: f }));
    } catch (e: any) {
      setErr(e.message);
    } finally {
      setBusy(false);
    }
  }
  async function complete() {
    setBusy(true);
    setErr("");
    try {
      await api(`/lessons/${params.id}/complete`, { body: {} });
      setL({ ...l, completed: true });
    } catch (e: any) {
      setErr(e.message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <Shell>
      <Link href="/lessons">← {ar ? "كل الدروس" : "All lessons"}</Link>
      {err && (
        <p dir="auto" role="alert" className="err">
          {err}
        </p>
      )}
      {!l && !err && <p>Loading lesson…</p>}
      {l && (
        <>
          <p className="eyebrow">
            {l.cefr} · {l.minutes} {ar ? "دقيقة" : "min"} ·{" "}
            {l.skill.replaceAll("_", " ")}
          </p>
          <h1>{ar ? l.body.title_ar : l.title}</h1>
          <p>{ar ? l.body.objective_ar : l.body.objective}</p>
          {l.exercises.length > 0 && (
            <div className="az-lesson-progress" role="status">
              <p>
                {
                  l.exercises.filter(
                    (e: any) =>
                      l.passed_exercise_ids?.includes(e.id) ||
                      answers[e.id]?.correct,
                  ).length
                }
                /{l.exercises.length} {ar ? "أسئلة مجتازة" : "checks passed"}
              </p>
              <progress
                aria-label={ar ? "الأسئلة المجتازة" : "Checks passed"}
                max={l.exercises.length}
                value={
                  l.exercises.filter(
                    (e: any) =>
                      l.passed_exercise_ids?.includes(e.id) ||
                      answers[e.id]?.correct,
                  ).length
                }
              />
            </div>
          )}
          <nav
            className="az-lesson-anchors"
            aria-label={ar ? "أقسام الدرس" : "Lesson sections"}
          >
            <a href="#lesson-explanation">
              {ar ? "الشرح والأمثلة" : "Explanation & examples"}
            </a>
            <a href="#lesson-checks">{ar ? "الأسئلة" : "Checks"}</a>
            <a href="#lesson-application">{ar ? "التطبيق" : "Apply"}</a>
          </nav>
          {l.body.listening && (
            <section className="card">
              <p className="eyebrow">{ar ? "استماع" : "Listening"}</p>
              <h2>
                {ar
                  ? "استمع إلى المحادثة ثم أجب"
                  : "Listen to the conversation, then answer"}
              </h2>
              <p className="muted">
                {ar
                  ? "استمع أولًا بدون قراءة. كرر الاستماع بالسرعة البطيئة إذا لزم. النص يظهر بعد أن تجرب الأسئلة."
                  : "Listen first without reading. Replay slowly if you need to. The transcript is below, to check after you try the questions."}
              </p>
              <Speak
                lines={l.body.listening.script.map((x: any) => ({
                  speaker: x.speaker,
                  text: x.text,
                }))}
                label={ar ? "شغّل المحادثة" : "Play the conversation"}
              />
              <details style={{ marginTop: 16 }}>
                <summary>{ar ? "إظهار النص" : "Show transcript"}</summary>
                <div className="transcript" dir="ltr">
                  {l.body.listening.script.map((x: any, i: number) => (
                    <p key={i}>
                      <strong>{x.speaker}:</strong> {x.text}
                    </p>
                  ))}
                </div>
              </details>
              <p className="muted" dir="ltr">
                Tip: {l.body.listening.tip}
              </p>
            </section>
          )}
          {l.body.blocks.map((b: any, i: number) => (
            <section
              id={i === 0 ? "lesson-explanation" : undefined}
              className="card az-lesson-reading"
              key={i}
            >
              <h2 dir="ltr">
                {i + 1}. {b.heading}
              </h2>
              <p dir="ltr">{b.en}</p>
              <Speak
                lines={[
                  { text: b.en },
                  ...b.examples.map((x: string) => ({ text: x })),
                ]}
                label={ar ? "استمع لهذا القسم" : "Listen to this section"}
              />
              {ar && (
                <p dir="rtl" className="arabic-help">
                  {b.ar}
                </p>
              )}
              <ul dir="ltr">
                {b.examples.map((s: string, j: number) => (
                  <li key={j}>{s}</li>
                ))}
              </ul>
            </section>
          ))}
          {l.resources.length > 0 && (
            <section className="card">
              <p className="eyebrow">
                {ar ? "شاهد ثم طبّق" : "Watch, then apply"}
              </p>
              <h2>
                {ar ? "فيديو حقيقي من مصدر خارجي" : "A real video lesson"}
              </h2>
              {l.resources.map((r: any) => (
                <div key={r.id}>
                  <h3>{r.title}</h3>
                  <p className="muted">{r.provider}</p>
                  <a
                    className="btn"
                    href={r.url}
                    target="_blank"
                    rel="noopener noreferrer"
                  >
                    {ar
                      ? "شاهد الفيديو عند المصدر"
                      : "Watch video on the provider's site"}{" "}
                    ↗
                  </a>
                  <p className="muted resource-note">
                    {ar
                      ? "رابط خارجي مجاني وقت التحقق. الفيديو مملوك لصاحبه، وليس نسخة داخل التطبيق. قد يعرض المصدر إعلانات أو يغير الإتاحة."
                      : "External video lesson, freely accessible when checked. Content belongs to its provider, not copied into this app. The provider may show ads or change access."}
                  </p>
                </div>
              ))}
              <p dir="ltr">
                <strong>Watch task: </strong>
                {l.body.watch_task}
              </p>
            </section>
          )}
          <section id="lesson-checks" className="card">
            <h2>{ar ? "اختبر فهمك" : "Check your understanding"}</h2>
            <p className="muted">
              {ar
                ? "جاوب كل سؤال صح لحفظ إكمال الدرس. تقدر تعيد المحاولة."
                : "Answer each check correctly to complete the lesson. You can retry."}
            </p>
            {l.exercises.map((e: any, i: number) => (
              <div className="lesson-check" key={e.id} dir="ltr">
                <h3>
                  {i + 1}. {e.prompt.question}
                </h3>
                {l.passed_exercise_ids?.includes(e.id) && (
                  <p className="ok">
                    {ar
                      ? "تم اجتياز السؤال وحفظه"
                      : "Previously passed, saved to your account"}
                  </p>
                )}
                {e.prompt.options.map((o: string, n: number) => (
                  <button
                    className="opt"
                    key={n}
                    disabled={busy}
                    onClick={() => answer(e.id, n)}
                  >
                    {o}
                  </button>
                ))}
                {answers[e.id] && (
                  <div className="feedback-note" role="status">
                    <strong className={answers[e.id].correct ? "ok" : "warn"}>
                      {answers[e.id].correct ? "Correct" : "Try again"}
                    </strong>
                    <p>{answers[e.id].explanation_en}</p>
                    {ar && <p dir="rtl">{answers[e.id].explanation_ar}</p>}
                  </div>
                )}
              </div>
            ))}
            <button onClick={complete} disabled={busy || l.completed}>
              {l.completed
                ? ar
                  ? "✓ تم حفظ إكمال الدرس"
                  : "✓ Completion saved"
                : ar
                  ? "حفظ إكمال الدرس"
                  : "Complete lesson"}
            </button>
          </section>
          <section id="lesson-application" className="card">
            <h2>{ar ? "طبّق على شغلك" : "Make it yours"}</h2>
            <p dir="ltr">{l.body.transfer}</p>
            <p className="muted">
              {ar
                ? "استخدم معلومات خيالية أو مجهولة الهوية فقط. تقييم الذكاء الاصطناعي للتعلّم، مش موافقة فنية."
                : "Use fictional or anonymised details only. AI feedback is for language learning, not technical approval."}
            </p>
            <div className="row">
              <Link href="/writing">
                {ar ? "افتح مختبر الكتابة" : "Open Writing Lab"} →
              </Link>
              <Link href="/conversation">
                {ar ? "جرّب محادثة" : "Try a conversation"} →
              </Link>
            </div>
          </section>
        </>
      )}
    </Shell>
  );
}
