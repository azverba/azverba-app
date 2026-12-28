"use client";
import { useEffect, useRef, useState } from "react";
import Link from "next/link";
import Shell from "@/components/Shell";
import Recorder from "@/components/Recorder";
import { useI18n } from "@/lib/i18n";
import { api } from "@/lib/api";
import { readAi } from "@/lib/work/coach";
import {
  MOCK_ROLES,
  MOCK_SIZE,
  advice,
  allMockQuestions,
  band,
  bandAr,
  clock,
  nextQuestion,
  opening,
  scoreSession,
  topThree,
  turnFor,
  type MockQuestion,
  type MockSession,
  type MockTurn,
} from "@/lib/work/mock";
import { captureMistakes, useDraft, useIdentity } from "@/lib/work/store";
import type { AiFix } from "@/lib/work/types";
import { AiState, Marks, Notes, Panel, Verdict } from "@/components/WorkUI";

const KEY = "mock/v1";
const MAX = 5;

export default function MockInterview() {
  const { lang } = useI18n();
  const ar = lang === "ar";
  const { uid } = useIdentity();
  const [history, setHistory] = useDraft<MockSession[]>(uid, KEY, []);
  const [bank, setBank] = useDraft<Record<string, string>>(
    uid,
    "interview/bank",
    {},
  );
  const [step, setStep] = useState<"roles" | "session" | "report">("roles");
  const [role, setRole] = useState("");
  const [current, setCurrent] = useState<MockQuestion | null>(null);
  const [asked, setAsked] = useState<string[]>([]);
  const [turns, setTurns] = useState<MockTurn[]>([]);
  const [answer, setAnswer] = useState("");
  const [startedAt, setStartedAt] = useState(0);
  const [answerStart, setAnswerStart] = useState(0);
  const [now, setNow] = useState(0);
  const [report, setReport] = useState<MockSession | null>(null);
  const [voiceError, setVoiceError] = useState("");
  const tick = useRef<any>(null);

  useEffect(() => {
    if (step !== "session") {
      clearInterval(tick.current);
      return;
    }
    tick.current = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(tick.current);
  }, [step]);

  function start(roleId: string) {
    const q = opening(roleId);
    setRole(roleId);
    setCurrent(q);
    setAsked([q.id]);
    setTurns([]);
    setAnswer("");
    const at = Date.now();
    setStartedAt(at);
    setAnswerStart(at);
    setNow(at);
    setReport(null);
    setStep("session");
  }

  function finish(list: MockTurn[], roleId: string) {
    const session: MockSession = {
      id: `mock-${startedAt}`,
      role: roleId,
      at: startedAt,
      seconds: Math.floor((Date.now() - startedAt) / 1000),
      score: scoreSession(list),
      turns: list,
    };
    setReport(session);
    setHistory(
      [session, ...history.filter((item) => item.id !== session.id)].slice(
        0,
        MAX,
      ),
    );
    setStep("report");
  }

  function submit() {
    const q = current;
    const text = answer.trim();
    if (!q || !text) return;
    const turn = turnFor(
      q,
      text,
      Math.max(0, Math.floor((Date.now() - answerStart) / 1000)),
    );
    const list = [...turns, turn];
    setTurns(list);
    setBank({ ...bank, [q.id]: text });
    const next =
      list.length >= MOCK_SIZE
        ? null
        : nextQuestion(role, text, new Set([...asked, q.id]), q.kind);
    if (!next) finish(list, role);
    else {
      setCurrent(next);
      setAsked([...asked, q.id]);
      setAnswer("");
      setAnswerStart(Date.now());
    }
  }

  if (step === "session" && current) {
    const elapsed = Math.max(0, Math.floor((now - startedAt) / 1000));
    return (
      <Shell>
        <p className="eyebrow">{ar ? "مقابلة تجريبية" : "MOCK INTERVIEW"}</p>
        <h1>
          {ar
            ? MOCK_ROLES.find((r) => r.id === role)?.ar
            : MOCK_ROLES.find((r) => r.id === role)?.en}
        </h1>
        <div className="w-count">
          <span className="muted">
            {ar
              ? `سؤال ${turns.length + 1} من ${MOCK_SIZE}`
              : `Question ${turns.length + 1} of ${MOCK_SIZE}`}
          </span>
          <strong>
            <bdi>{clock(elapsed)}</bdi>
          </strong>
        </div>
        <Panel accent>
          <p className="eyebrow">
            {current.kind === "follow-up"
              ? ar
                ? "سؤال متابعة"
                : "Follow-up"
              : current.kind === "opening"
                ? ar
                  ? "سؤال البداية"
                  : "Opening"
                : ar
                  ? "سؤال"
                  : "Question"}
          </p>
          <p className="w-decision-line" dir="ltr" style={{ fontWeight: 600 }}>
            {current.text}
          </p>
        </Panel>

        <label className="w-field">
          <span>
            {ar
              ? "إجابتك، قولها بصوت عالي الأول وبعدين اكتبها"
              : "Your answer, out loud first then here"}
          </span>
          <textarea
            dir="ltr"
            rows={6}
            value={answer}
            onChange={(e) => setAnswer(e.target.value)}
          />
        </label>
        <div className="w-actions">
          <Recorder
            label={ar ? "اتكلم بالإجابة" : "Speak the answer"}
            onError={setVoiceError}
            onResult={(r: any) => {
              const spoken = String(r?.text ?? "");
              if (spoken)
                setAnswer((prev) =>
                  prev.trim() ? `${prev.trimEnd()} ${spoken}` : spoken,
                );
            }}
          />
        </div>
        {voiceError && (
          <p className="err" role="alert">
            {voiceError}
          </p>
        )}

        <div className="w-actions">
          <button className="btn" onClick={submit} disabled={!answer.trim()}>
            {turns.length + 1 >= MOCK_SIZE
              ? ar
                ? "خلّص وشوف التقرير"
                : "Finish and see the report"
              : ar
                ? "السؤال اللي بعده"
                : "Next question"}
          </button>
        </div>
        <p className="evidence-note">
          {ar
            ? "أسئلة المتابعة بتتولد من اللي بتقوله، زي ما المحاور بيسمع. التايمر هو المقابلة، مش امتحان."
            : "The follow-up questions come from what you say, the way an interviewer listens. The timer is the interview, not a test."}
        </p>
      </Shell>
    );
  }

  if (step === "report" && report) {
    return (
      <Report
        session={report}
        ar={ar}
        uid={uid}
        onAgain={() => start(report.role)}
        onAnother={() => setStep("roles")}
      />
    );
  }

  return (
    <Shell>
      <p className="eyebrow">
        {ar ? "تدريب · المقابلة" : "PRACTICE · INTERVIEW"}
      </p>
      <h1>{ar ? "مقابلة تجريبية" : "Mock interview"}</h1>
      <p className="page-intro">
        {ar
          ? "مقابلة كاملة: ست أسئلة، أسئلة متابعة من كلامك انت، تايمر شغال، وتقرير في الآخر."
          : "A full session: six questions, follow-ups from your own answers, a running timer, and a report card at the end."}
      </p>

      <Panel title={ar ? "بتشتغل إزاي" : "How it works"}>
        <Notes
          notes={[
            ar
              ? "اختار الوظيفة. ست أسئلة، أولهم سؤال البداية."
              : "Pick the role. Six questions, opening first.",
            ar
              ? "سؤال المتابعة بيرد على اللي قلته: قول 8D فيسألك عن أنهي خطوة انت مسؤول عنها وإيه الدليل اللي حفظته."
              : "The follow-up reacts to what you said: name 8D and it asks which step you owned and what evidence you kept.",
            ar
              ? "جاوب بالصوت أو بالكتابة. التايمر شغال زي المقابلة الحقيقية."
              : "Answer by voice or by typing. The timer runs like a real interview.",
            ar
              ? "في الآخر: درجة، اللي غطيته واللي فاتك، تصحيح الإنجليزي، وتلات حاجات تشتغل عليها."
              : "At the end: a score, what you covered and missed, the English fixes, and three things to work on.",
            ar
              ? "كل حاجة بتفضل في المتصفح ده. بس تصحيح الإنجليزي، لما تضغطه، بيستخدم الذكاء الاصطناعي المجاني."
              : "Everything stays in this browser. Only the English fix, when you press it, uses the free AI.",
          ]}
        />
      </Panel>

      <div className="w-list">
        {MOCK_ROLES.map((r) => (
          <button key={r.id} className="w-item" onClick={() => start(r.id)}>
            <span className="w-item-main">
              <span className="w-item-title">{ar ? r.ar : r.en}</span>
              <span className="w-item-meta">{r.sub}</span>
              <span className="w-item-meta">
                {ar ? "٦ أسئلة · تقرير في الآخر" : "6 questions · report card"}
              </span>
            </span>
          </button>
        ))}
      </div>

      {history.length > 0 && (
        <Panel title={ar ? "آخر مقابلاتك" : "Your last sessions"}>
          <div className="w-list">
            {history.map((h) => (
              <button
                key={h.id}
                className="w-item"
                onClick={() => {
                  setReport(h);
                  setStep("report");
                }}
              >
                <span className="w-item-main">
                  <span className="w-item-title">
                    {ar
                      ? MOCK_ROLES.find((r) => r.id === h.role)?.ar
                      : MOCK_ROLES.find((r) => r.id === h.role)?.en}{" "}
                    · {h.score}/100 · {clock(h.seconds)}
                  </span>
                  <span className="w-item-meta">
                    {ar ? "افتح التقرير" : "Open the report"}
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
          ? `من ${allMockQuestions().length} سؤال: أربع وظايف وتسع أسئلة متابعة، وكلها من بنك المقابلة.`
          : `${allMockQuestions().length} questions in the set: four roles, nine follow-ups, all from the interview bank.`}
      </p>
    </Shell>
  );
}

function Report({
  session,
  ar,
  uid,
  onAgain,
  onAnother,
}: {
  session: MockSession;
  ar: boolean;
  uid: string;
  onAgain: () => void;
  onAnother: () => void;
}) {
  const [aiState, setAiState] = useState<"idle" | "loading" | "failed" | "ok">(
    "idle",
  );
  const [aiFix, setAiFix] = useState<AiFix | null>(null);
  const notes = Array.from(new Set(session.turns.flatMap((t) => t.notes)));
  const role = MOCK_ROLES.find((r) => r.id === session.role);

  async function fix() {
    setAiState("loading");
    setAiFix(null);
    const body = session.turns
      .map((t, i) => `Answer ${i + 1}: ${t.answer}`)
      .join("\n\n");
    try {
      const raw = await api("/writing/evaluate", {
        body: {
          doc_type: "problem_statement",
          mode: "teacher",
          text: body,
          context: { source: "mock_interview", role: session.role },
        },
      });
      const parsed = readAi(raw);
      setAiFix(parsed);
      setAiState(parsed ? "ok" : "failed");
      if (parsed) captureMistakes(uid, raw, body);
    } catch {
      setAiFix(null);
      setAiState("failed");
    }
  }

  return (
    <Shell>
      <p className="eyebrow">{ar ? "تقرير المقابلة" : "REPORT CARD"}</p>
      <h1>{ar ? role?.ar : role?.en}</h1>

      <Panel accent>
        <p
          className="w-decision-line"
          dir="ltr"
          style={{ fontSize: "2rem", margin: 0 }}
        >
          {session.score}
        </p>
        <p style={{ fontWeight: 600 }}>
          {ar ? bandAr(session.score) : band(session.score)}
        </p>
        <p className="muted">
          {ar
            ? `${session.turns.length} إجابة في ${clock(session.seconds)}. ده تقدير تدريبي من اللي إجاباتك غطته، مش توقع قرار توظيف.`
            : `${session.turns.length} answers in ${clock(session.seconds)}. This is a practice estimate from what your answers covered, not a hiring prediction.`}
        </p>
      </Panel>

      <Panel
        title={ar ? "اللي غطيته واللي فاتك" : "What you covered and missed"}
      >
        {session.turns.map((turn, i) => (
          <div key={turn.qid + i} style={{ marginBottom: 14 }}>
            <p dir="ltr" style={{ fontWeight: 600, marginBottom: 4 }}>
              {i + 1}. {turn.question}
            </p>
            <p className="muted" style={{ fontSize: ".82rem" }}>
              {turn.words} {ar ? "كلمة" : "words"} · {clock(turn.seconds)} ·{" "}
              {turn.covered.length} / {turn.points}
            </p>
            <Marks
              items={[
                ...turn.covered.map((c) => ({ ok: true, label: c })),
                ...turn.missing.map((m) => ({ ok: false, label: m })),
              ]}
            />
          </div>
        ))}
      </Panel>

      <Panel
        title={
          ar
            ? "تلات حاجات تشتغل عليها قبل المقابلة الحقيقية"
            : "Three things to work on before the real one"
        }
      >
        <ol className="w-notes">
          {topThree(session.turns).map((line) => (
            <li key={line}>{advice(line)}</li>
          ))}
        </ol>
      </Panel>

      <Panel title={ar ? "الإنجليزي" : "The English"}>
        {notes.length === 0 ? (
          <p>
            {ar
              ? 'مفيش كلام حشو، ومفيش "we" مكان "I"، وفي رقم في كل إجابة.'
              : 'No filler, no "we" where you meant "I", and a number in every answer.'}
          </p>
        ) : (
          <Notes notes={notes} />
        )}
        <div className="w-actions">
          <button
            className="btn"
            onClick={fix}
            disabled={aiState === "loading"}
          >
            {ar
              ? "صحّح إنجليزيتي بالذكاء الاصطناعي المجاني"
              : "Fix my English with the free AI"}
          </button>
        </div>
        <AiState state={aiState} fix={aiFix} ar={ar} id="mock" />
      </Panel>

      <Verdict
        good
        title={ar ? "إجاباتك في بنك إجاباتك" : "Your answers are in your bank"}
      >
        <p className="muted">
          {ar
            ? "كل إجابة من المقابلة محفوظة في المتصفح ده. راجعها من إجابات المقابلة."
            : "Every answer from this session is saved in this browser. Revise them from Interview answers."}
        </p>
        <p>
          <Link href="/interview">
            {ar ? "افتح إجابات المقابلة" : "Open Interview answers"}
          </Link>
        </p>
      </Verdict>

      <div className="w-actions">
        <button className="btn" onClick={onAgain}>
          {ar ? "تاني، نفس الوظيفة" : "Again, same role"}
        </button>
        <button className="ghost" onClick={onAnother}>
          {ar ? "وظيفة تانية" : "Another role"}
        </button>
      </div>
    </Shell>
  );
}
