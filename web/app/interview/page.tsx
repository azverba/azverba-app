"use client";
import { useState } from "react";
import Shell from "@/components/Shell";
import Recorder from "@/components/Recorder";
import { useI18n } from "@/lib/i18n";
import { api } from "@/lib/api";
import { INTERVIEW_QUESTIONS } from "@/lib/work/data";
import { allMockQuestions } from "@/lib/work/mock";
import { checkAnswer, readAi, type AnswerCheck } from "@/lib/work/coach";
import { captureMistakes, useDraft, useOwner } from "@/lib/work/store";
import type { AiFix, InterviewQuestion } from "@/lib/work/types";
import { AiState, Marks, Notes, Panel } from "@/components/WorkUI";

export default function Interview() {
  const { lang } = useI18n();
  const ar = lang === "ar";
  const uid = useOwner();
  const [bank, setBank] = useDraft<Record<string, string>>(
    uid,
    "interview/bank",
    {},
  );
  const [track, setTrack] = useState("All");
  const tracks = [
    "All",
    ...Array.from(new Set(INTERVIEW_QUESTIONS.map((q) => q.track))),
  ];

  // The mock interview saves its follow-up answers into the same bank, so they are listed here too.
  const mockBank = allMockQuestions().map((q) => ({
    id: q.id,
    question: q.text,
  }));
  const lookup = (id: string) =>
    INTERVIEW_QUESTIONS.find((x) => x.id === id) ??
    mockBank.find((x) => x.id === id);
  const saved = Object.entries(bank).filter(([, answer]) => answer.trim());
  const shown = INTERVIEW_QUESTIONS.filter(
    (q) => track === "All" || q.track === track,
  );

  return (
    <Shell>
      <p className="eyebrow">
        {ar ? "تدريب · المقابلة" : "PRACTICE · INTERVIEW"}
      </p>
      <h1>{ar ? "إجابات المقابلة" : "Interview answers"}</h1>
      <p className="page-intro">
        {ar
          ? "أسئلة حقيقية لوظايف IQC وجودة الموردين و8D في الخليج. جاوب، راجع، واحفظ إجابتك."
          : "Real questions for IQC, supplier quality and 8D roles in the Gulf. Answer, check, keep it."}
      </p>

      <div className="w-chips">
        {tracks.map((t) => (
          <button
            key={t}
            className="w-chip"
            aria-pressed={track === t}
            onClick={() => setTrack(t)}
          >
            {t}
          </button>
        ))}
      </div>

      {saved.length > 0 && (
        <Panel title={ar ? "بنك إجاباتك" : "Your answer bank"}>
          <div className="w-list">
            {saved.map(([id, answer]) => {
              const q = lookup(id);
              if (!q) return null;
              return (
                <button
                  key={id}
                  className="w-item"
                  onClick={() => {
                    setTrack("All");
                    document
                      .getElementById(`q-${id}`)
                      ?.scrollIntoView({ behavior: "smooth", block: "center" });
                  }}
                >
                  <span className="w-item-main">
                    <span className="w-item-title" dir="ltr">
                      {q.question}
                    </span>
                    <span className="w-item-meta">
                      {answer.trim().split(/\s+/).length}{" "}
                      {ar ? "كلمة" : "words"}
                    </span>
                  </span>
                  <span className="w-badge right">
                    {ar ? "محفوظة" : "saved"}
                  </span>
                </button>
              );
            })}
          </div>
        </Panel>
      )}

      {shown.map((q) => (
        <Question
          key={q.id}
          q={q}
          ar={ar}
          uid={uid}
          saved={bank[q.id] ?? ""}
          onSave={(answer) => setBank({ ...bank, [q.id]: answer })}
        />
      ))}

      <p className="evidence-note">
        {ar
          ? "الصوت هنا بيستخدم مايك المتصفح والتحويل على السيرفر (نفس خدمة الإنجليزي). التطبيق على أندرويد بيستخدم متعرف الصوت اللي في الموبايل. تصحيح الإنجليزي بيستخدم الذكاء الاصطناعي المجاني، ولو مش متاح فحص الصفحة لسه شغال."
          : "Voice here uses the browser microphone and the server's speech-to-text (the same service the rest of the site uses). The Android app uses the phone's own recogniser. The English correction uses the free AI, and if it is unavailable the check on this page still works."}
      </p>
    </Shell>
  );
}

function Question({
  q,
  ar,
  uid,
  saved,
  onSave,
}: {
  q: InterviewQuestion;
  ar: boolean;
  uid: string;
  saved: string;
  onSave: (answer: string) => void;
}) {
  const [open, setOpen] = useState(false);
  const [text, setText] = useState(saved);
  const [check, setCheck] = useState<AnswerCheck | null>(null);
  const [aiState, setAiState] = useState<"idle" | "loading" | "failed" | "ok">(
    "idle",
  );
  const [aiFix, setAiFix] = useState<AiFix | null>(null);
  const [voiceError, setVoiceError] = useState("");
  const [note, setNote] = useState("");

  async function run() {
    setCheck(checkAnswer(q, text));
    setAiFix(null);
    setAiState("loading");
    try {
      const raw = await api("/writing/evaluate", {
        body: {
          doc_type: "problem_statement",
          mode: "teacher",
          text,
          context: { source: "interview_answer", question: q.question },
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
    <section className="card w-panel" id={`q-${q.id}`}>
      <div className="w-count">
        <span className="eyebrow">{q.track}</span>
        {saved && (
          <span className="w-badge right">
            {ar ? "في البنك" : "in your bank"}
          </span>
        )}
      </div>
      <h2 style={{ marginTop: 6 }} dir="ltr">
        {q.question}
      </h2>

      {!open ? (
        <div className="w-actions">
          <button
            className="ghost"
            onClick={() => {
              setOpen(true);
              setText(saved);
              setCheck(null);
            }}
          >
            {saved
              ? ar
                ? "راجع إجابتي"
                : "Revise my answer"
              : ar
                ? "جاوب على ده"
                : "Answer this"}
          </button>
        </div>
      ) : (
        <>
          <label className="w-field">
            <span>{ar ? "إجابتك بالإنجليزي" : "Your answer in English"}</span>
            <textarea
              dir="ltr"
              rows={5}
              value={text}
              onChange={(e) => {
                setText(e.target.value);
                setCheck(null);
              }}
            />
          </label>

          <div className="w-actions">
            <Recorder
              label={ar ? "اتكلم بالإجابة" : "Speak the answer"}
              onError={setVoiceError}
              onResult={(r: any) => {
                const spoken = String(r?.text ?? "");
                if (!spoken) return;
                setText(spoken);
                setCheck(checkAnswer(q, spoken));
              }}
            />
            <button className="btn" onClick={run} disabled={!text.trim()}>
              {ar ? "صحّح" : "Check"}
            </button>
            <button
              className="ghost"
              onClick={() => {
                onSave(text);
                setNote(
                  ar ? "اتحفظت في بنك إجاباتك." : "Saved to your answer bank.",
                );
              }}
              disabled={!text.trim()}
            >
              {ar ? "احفظ" : "Save"}
            </button>
          </div>
          {voiceError && (
            <p className="err" role="alert">
              {voiceError}
            </p>
          )}
          {note && <p className="ok">{note}</p>}

          <AiState
            state={aiState}
            fix={aiFix}
            ar={ar}
            id={`interview-${q.id}`}
          />

          {check && (
            <div style={{ marginTop: 10 }}>
              <p>
                <strong>
                  {ar
                    ? `${check.words} كلمة · ${check.covered.length} من ${q.points.length} عنصر موجود`
                    : `${check.words} words · ${check.covered.length} of ${q.points.length} elements covered`}
                </strong>
              </p>
              <Marks
                items={[
                  ...check.covered.map((c) => ({ ok: true, label: c })),
                  ...check.missing.map((m) => ({ ok: false, label: m })),
                ]}
              />
              <Notes notes={check.notes} />
            </div>
          )}
        </>
      )}
    </section>
  );
}
