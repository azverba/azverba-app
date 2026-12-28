"use client";
import { useEffect, useRef, useState } from "react";
import Link from "next/link";
import Shell from "@/components/Shell";
import { useI18n } from "@/lib/i18n";
import { speak, stop as stopSpeaking } from "@/lib/speech";
import {
  ROLE_LABELS,
  SESSION_MS,
  analyseWeaknesses,
  attemptFor,
  band,
  bandAr,
  buildPlan,
  openingOf,
  plannerNext,
  plannerReason,
  poolFor,
  sentenceFixes,
  sessionScore,
  type SpokenSession,
  type SpokenTurn,
  type ThreadQuestion,
  type TwoWeekPlan,
} from "@/lib/work/spoken";
import { useDraft, useIdentity } from "@/lib/work/store";
import { Panel } from "@/components/WorkUI";

type Sample = { atMs: number; text: string };

export default function SpokenInterview() {
  const { lang } = useI18n();
  const ar = lang === "ar";
  const { uid } = useIdentity();
  const [sessions, setSessions] = useDraft<SpokenSession[]>(
    uid,
    "spoken/v1",
    [],
  );
  const [plan, setPlan] = useDraft<TwoWeekPlan | null>(uid, "plan/v1", null);
  const [bank, setBank] = useDraft<Record<string, string>>(
    uid,
    "interview/bank",
    {},
  );

  const [step, setStep] = useState<"roles" | "call" | "report">("roles");
  const [role, setRole] = useState("iqc");
  const [current, setCurrent] = useState<ThreadQuestion | null>(null);
  const [turns, setTurns] = useState<SpokenTurn[]>([]);
  const [asked, setAsked] = useState<string[]>([]);
  const [startedAt, setStartedAt] = useState(0);
  const [now, setNow] = useState(0);
  const [live, setLive] = useState("");
  const [listening, setListening] = useState(false);
  const [problem, setProblem] = useState("");
  const [session, setSession] = useState<SpokenSession | null>(null);
  const samples = useRef<Sample[]>([]);
  const answerStart = useRef(0);
  const recognition = useRef<any>(null);
  const quiet = useRef<any>(null);

  useEffect(() => {
    if (step !== "call") return;
    const id = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(id);
  }, [step]);

  useEffect(
    () => () => {
      try {
        recognition.current?.stop();
      } catch {}
      stopSpeaking();
    },
    [],
  );

  function ask(roleId: string) {
    const q = openingOf(roleId);
    setRole(roleId);
    setTurns([]);
    setAsked([q.id]);
    setCurrent(q);
    setLive("");
    setProblem("");
    const at = Date.now();
    setStartedAt(at);
    setNow(at);
    setSession(null);
    setStep("call");
    speak([{ text: q.text }]).catch(() => {});
  }

  function startListening() {
    const Ctor =
      (window as any).SpeechRecognition ||
      (window as any).webkitSpeechRecognition;
    if (!Ctor) {
      setProblem(
        ar
          ? "المتصفح ده مفيش فيه تعرّف صوتي. اكتب إجابتك في الصندوق."
          : "This browser has no speech recogniser. Type your answer in the box.",
      );
      return;
    }
    const rec = new Ctor();
    recognition.current = rec;
    rec.lang = "en-US";
    rec.continuous = true;
    rec.interimResults = true;
    samples.current = [];
    answerStart.current = Date.now();
    setLive("");
    setProblem("");
    rec.onresult = (event: any) => {
      let text = "";
      for (let i = 0; i < event.results.length; i++)
        text += event.results[i][0].transcript;
      const clean = text.trim();
      setLive(clean);
      if (clean) {
        const last = samples.current.at(-1);
        if (!last || last.text !== clean)
          samples.current.push({ atMs: Date.now(), text: clean });
        clearTimeout(quiet.current);
        quiet.current = setTimeout(() => finishAnswer(clean), 2200);
      }
    };
    rec.onerror = (event: any) => {
      setProblem(
        event?.error === "not-allowed"
          ? ar
            ? "الميكروفون مقفول. اسمح له من المتصفح، أو اكتب إجابتك."
            : "Microphone is blocked. Allow it in the browser, or type your answer."
          : ar
            ? "التعرف الصوتي وقف. تقدر تكمل بالكتابة."
            : "Speech recognition stopped. You can type instead.",
      );
      setListening(false);
    };
    rec.onend = () => setListening(false);
    try {
      rec.start();
      setListening(true);
    } catch {
      setListening(false);
    }
  }

  function stopListening() {
    try {
      recognition.current?.stop();
    } catch {}
    setListening(false);
    clearTimeout(quiet.current);
  }

  function finishAnswer(text: string) {
    const q = current;
    if (!q || !text.trim()) return;
    stopListening();
    const seconds = Math.max(
      1,
      Math.round((Date.now() - answerStart.current) / 1000),
    );
    const turn: SpokenTurn = {
      qid: q.id,
      question: q.text,
      kind: "spoken",
      attempts: [attemptFor(q, text, samples.current, seconds)],
    };
    const nextTurns = [...turns, turn];
    setTurns(nextTurns);
    setBank({ ...bank, [q.id]: text });
    setLive("");
    const elapsed = Date.now() - startedAt;
    const next =
      elapsed >= SESSION_MS
        ? null
        : plannerNext(role, nextTurns, new Set([...asked, q.id]));
    if (!next) return finishSession(nextTurns, elapsed);
    setCurrent(next);
    setAsked([...asked, q.id]);
    samples.current = [];
    speak([{ text: next.text }]).catch(() => {});
  }

  function finishSession(list: SpokenTurn[], elapsed: number) {
    const done: SpokenSession = {
      id: `spoken-${startedAt}`,
      role,
      at: startedAt,
      seconds: Math.round(elapsed / 1000),
      turns: list,
    };
    setSession(done);
    setSessions([done, ...sessions].slice(0, 3));
    const weaknesses = analyseWeaknesses(list);
    setPlan(buildPlan(role, list, weaknesses, Date.now()));
    stopListening();
    stopSpeaking();
    setStep("report");
  }

  if (step === "call" && current) {
    const remaining = Math.max(0, SESSION_MS - (now - startedAt));
    const clock = `${String(Math.floor(remaining / 60000)).padStart(2, "0")}:${String(Math.floor((remaining % 60000) / 1000)).padStart(2, "0")}`;
    const reason = plannerReason(role, turns, current);
    return (
      <Shell>
        <p className="eyebrow">{ar ? "مقابلة منطوقة" : "SPOKEN INTERVIEW"}</p>
        <h1>{ar ? ROLE_LABELS[role]?.ar : ROLE_LABELS[role]?.en}</h1>
        <div className="w-count">
          <span className="muted">
            {ar ? `سؤال ${turns.length + 1}` : `Question ${turns.length + 1}`}
          </span>
          <strong>
            <bdi>{clock}</bdi>
          </strong>
        </div>
        <Panel accent>
          <p className="eyebrow">{current.thread}</p>
          <p className="w-decision-line" dir="ltr">
            {current.text}
          </p>
          <p className="muted" style={{ fontSize: ".8rem" }}>
            {reason}
          </p>
        </Panel>

        <div className="w-actions">
          <button
            className="ghost"
            onClick={() => speak([{ text: current.text }]).catch(() => {})}
          >
            {ar ? "اسمع السؤال تاني" : "Hear it again"}
          </button>
          {!listening ? (
            <button className="btn" onClick={startListening}>
              {ar ? "ابدأ الإجابة بالصوت" : "Answer out loud"}
            </button>
          ) : (
            <button className="ghost" onClick={() => finishAnswer(live)}>
              {ar ? "خلّص الإجابة" : "Finish the answer"}
            </button>
          )}
        </div>

        {listening && (
          <p className="ok" role="status">
            {ar
              ? "بسمعك… اتكلم إنجليزي. هسيبك تكمل وأسأل اللي بعده لوحدي."
              : "Listening… speak English. I will move on when you stop."}
          </p>
        )}
        {problem && (
          <p className="err" role="alert">
            {problem}
          </p>
        )}

        <label className="w-field">
          <span>
            {ar
              ? "اللي اتسمع (تقدر تعدله أو تكتب مكانه)"
              : "What was heard (you can edit it, or type instead)"}
          </span>
          <textarea
            dir="ltr"
            rows={6}
            value={live}
            onChange={(e) => setLive(e.target.value)}
          />
        </label>
        <div className="w-actions">
          <button
            className="btn"
            onClick={() => finishAnswer(live)}
            disabled={!live.trim()}
          >
            {ar
              ? "ابعت الإجابة والسؤال اللي بعده"
              : "Send the answer and continue"}
          </button>
          <button
            className="ghost"
            onClick={() => finishSession(turns, Date.now() - startedAt)}
          >
            {ar
              ? "اقفل المقابلة واعرض التقرير"
              : "End the interview and see the report"}
          </button>
        </div>
        <p className="evidence-note">
          {ar
            ? "المقابلة ١٥ دقيقة. الأسئلة بترجع للمواضيع اللي سيبتها ناقصة. كل الأرقام بتتحسب هنا من كلامك، من غير سيرفر."
            : "The interview runs 15 minutes. Questions circle back to the threads you left thin. Every number is measured here from what you said, with no server."}
        </p>
      </Shell>
    );
  }

  if (step === "report" && session) {
    return (
      <Report
        session={session}
        plan={plan}
        ar={ar}
        uid={uid}
        onTick={(day) =>
          plan &&
          setPlan({
            ...plan,
            days: plan.days.map((d) =>
              d.day === day ? { ...d, done: !d.done } : d,
            ),
          })
        }
        onAgain={() => ask(session.role)}
        onBack={() => setStep("roles")}
      />
    );
  }

  return (
    <Shell>
      <p className="eyebrow">
        {ar ? "تدريب · مقابلة منطوقة" : "PRACTICE · SPOKEN INTERVIEW"}
      </p>
      <h1>{ar ? "مقابلة ١٥ دقيقة" : "The 15-minute interview"}</h1>
      <p className="page-intro">
        {ar
          ? "مقابلة كاملة بصوتك: التطبيق بيسأل بصوت، إنت بتجاوب بصوت، والأسئلة بترجع للمواضيع اللي سيبتها ناقصة. في الآخر تقرير بنقاط ضعفك بدليل من كلامك، وخطة أسبوعين."
          : "A full interview in your own voice: the app asks out loud, you answer out loud, and the questions circle back to what you left thin. At the end, a report of your weaknesses with evidence from your own words, and a two-week plan."}
      </p>

      <div className="w-list">
        {Object.entries(ROLE_LABELS).map(([id, label]) => (
          <button key={id} className="w-item" onClick={() => ask(id)}>
            <span className="w-item-main">
              <span className="w-item-title">{ar ? label.ar : label.en}</span>
              <span className="w-item-meta">
                {poolFor(id).length}{" "}
                {ar
                  ? "سؤال في البنك · ١٥ دقيقة"
                  : "questions in the bank · 15 minutes"}
              </span>
            </span>
          </button>
        ))}
      </div>

      {sessions.length > 0 && (
        <Panel title={ar ? "آخر مقابلاتك" : "Your last sessions"}>
          <div className="w-list">
            {sessions.map((s) => (
              <button
                key={s.id}
                className="w-item"
                onClick={() => {
                  setSession(s);
                  setRole(s.role);
                  setStep("report");
                }}
              >
                <span className="w-item-main">
                  <span className="w-item-title">
                    {ar ? ROLE_LABELS[s.role]?.ar : ROLE_LABELS[s.role]?.en} ·{" "}
                    {sessionScore(s.turns)}/100 · {s.turns.length}{" "}
                    {ar ? "سؤال" : "questions"}
                  </span>
                  <span className="w-item-meta">
                    {new Date(s.at).toLocaleString(ar ? "ar-EG" : "en-GB")}
                  </span>
                </span>
              </button>
            ))}
          </div>
        </Panel>
      )}

      <p>
        <Link href="/practice-hub">
          {ar ? "رجوع للتدريب" : "Back to Practice"}
        </Link>
      </p>
      <p className="evidence-note">
        {ar
          ? "الصوت هنا بيتسمع بمتعرف المتصفح (زي متعرف الموبايل في التطبيق). لو المتصفح مش بيدعمه، اكتب إجابتك. التقرير كله بيتحسب من كلامك على الجهاز."
          : "Voice here uses the browser's own recogniser, the way the app uses the phone's. If the browser has none, type the answer. The whole report is computed from your words on this device."}
      </p>
    </Shell>
  );
}

function Report({
  session,
  plan,
  ar,
  uid,
  onTick,
  onAgain,
  onBack,
}: {
  session: SpokenSession;
  plan: TwoWeekPlan | null;
  ar: boolean;
  uid: string;
  onTick: (day: number) => void;
  onAgain: () => void;
  onBack: () => void;
}) {
  const weaknesses = analyseWeaknesses(session.turns);
  const fixes = session.turns
    .flatMap((t) => sentenceFixes(t.attempts.at(-1)?.transcript ?? "", 2))
    .slice(0, 4);
  const score = sessionScore(session.turns);

  return (
    <Shell>
      <p className="eyebrow">{ar ? "تقرير المقابلة" : "INTERVIEW REPORT"}</p>
      <h1>
        {ar ? ROLE_LABELS[session.role]?.ar : ROLE_LABELS[session.role]?.en}
      </h1>

      <Panel accent>
        <p
          className="w-decision-line"
          dir="ltr"
          style={{ fontSize: "2rem", margin: 0 }}
        >
          {score}
        </p>
        <p style={{ fontWeight: 600 }}>{ar ? bandAr(score) : band(score)}</p>
        <p className="muted">
          {ar
            ? `${session.turns.length} إجابة في ${Math.round(session.seconds / 60)} دقيقة. تقدير تدريبي من كلامك، مش توقع قرار توظيف.`
            : `${session.turns.length} answers in ${Math.round(session.seconds / 60)} minutes. A practice estimate from your own words, not a hiring prediction.`}
        </p>
      </Panel>

      <Panel
        title={
          ar
            ? "نقاط ضعفك، بدليل من كلامك"
            : "Your weaknesses, with evidence from your own answers"
        }
      >
        {weaknesses.length === 0 && (
          <p>
            {ar
              ? "مفيش نمط متكرر واضح في المقابلة دي."
              : "No clear repeated pattern in this interview."}
          </p>
        )}
        {weaknesses.map((w) => (
          <div key={w.kind} style={{ marginBottom: 12 }}>
            <p style={{ fontWeight: 650 }}>
              {ar ? w.labelAr : w.label} · {w.count}
            </p>
            {w.evidence && (
              <p dir="ltr" className="muted" style={{ fontSize: ".85rem" }}>
                “{w.evidence}”
              </p>
            )}
          </div>
        ))}
      </Panel>

      {fixes.length > 0 && (
        <Panel
          title={
            ar
              ? "جملك، والنسخة الأوضح"
              : "Your sentences, and the clearer version"
          }
        >
          {fixes.map((f, i) => (
            <div key={i} style={{ marginBottom: 10 }}>
              <p
                dir="ltr"
                className="muted"
                style={{ textDecoration: "line-through" }}
              >
                {f.original}
              </p>
              <p dir="ltr" style={{ fontWeight: 600 }}>
                {f.better}
              </p>
              {f.why && (
                <p className="muted" style={{ fontSize: ".8rem" }}>
                  {f.why}
                </p>
              )}
            </div>
          ))}
        </Panel>
      )}

      <Panel title={ar ? "سؤال بسؤال" : "Question by question"}>
        {session.turns.map((t, i) => {
          const last = t.attempts.at(-1)!;
          return (
            <div key={t.qid + i} style={{ marginBottom: 12 }}>
              <p dir="ltr" style={{ fontWeight: 600 }}>
                {i + 1}. {t.question}
              </p>
              <p className="muted" style={{ fontSize: ".82rem" }}>
                {last.words} {ar ? "كلمة" : "words"} · {last.wpm} wpm ·{" "}
                {last.covered.length}/{last.points} · {ar ? "درجة" : "score"}{" "}
                {last.score}
              </p>
            </div>
          );
        })}
      </Panel>

      {plan && (
        <Panel title={ar ? "خطة أسبوعين" : "Your two-week plan"}>
          <div className="w-list">
            {plan.days.map((d) => (
              <button
                key={d.day}
                className="w-item"
                onClick={() => onTick(d.day)}
              >
                <span className="w-item-main">
                  <span className="w-item-title">
                    {ar
                      ? `يوم ${d.day}: ${d.focusAr}`
                      : `Day ${d.day}: ${d.focus}`}
                  </span>
                  <span className="w-item-meta">{d.drill}</span>
                </span>
                <span className={`w-badge ${d.done ? "right" : ""}`}>
                  {d.done ? (ar ? "تم" : "done") : "·"}
                </span>
              </button>
            ))}
          </div>
        </Panel>
      )}

      <div className="w-actions">
        <button className="btn" onClick={onAgain}>
          {ar ? "تاني، نفس الوظيفة" : "Again, same role"}
        </button>
        <button className="ghost" onClick={onBack}>
          {ar ? "وظيفة تانية" : "Another role"}
        </button>
      </div>
      <p className="evidence-note">
        {ar
          ? "إجاباتك محفوظة في المتصفح ده وفي بنك إجاباتك."
          : "Your answers are kept in this browser and in your answer bank."}
      </p>
    </Shell>
  );
}
