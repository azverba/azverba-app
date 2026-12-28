"use client";
import { useState } from "react";
import Link from "next/link";
import Shell from "@/components/Shell";
import { useI18n } from "@/lib/i18n";
import { api } from "@/lib/api";
import {
  readWords,
  readWordsAi,
  type WordsCheck,
  type WordsResult,
} from "@/lib/work/coach";
import {
  captureMistakes,
  clearLocal,
  useDraft,
  useOwner,
} from "@/lib/work/store";
import { Notes, Panel, Privacy } from "@/components/WorkUI";

type Entry = {
  id: string;
  at: number;
  original: string;
  corrected: string;
  professional: string;
  issues: string[];
};
const KEY = "mywords/v1";
const MAX = 20;

export default function MyWords() {
  const { lang } = useI18n();
  const ar = lang === "ar";
  const uid = useOwner();
  const [history, setHistory] = useDraft<Entry[]>(uid, KEY, []);
  const [draft, setDraft] = useDraft<string>(uid, "mywords/draft", "");
  const [text, setText] = useState("");
  const [check, setCheck] = useState<WordsCheck | null>(null);
  const [result, setResult] = useState<WordsResult | null>(null);
  const [aiState, setAiState] = useState<"idle" | "loading" | "failed" | "ok">(
    "idle",
  );
  const [note, setNote] = useState("");
  const [confirmClear, setConfirmClear] = useState(false);

  async function correct() {
    setCheck(readWords(text));
    setResult(null);
    setAiState("loading");
    setNote("");
    setDraft(text);
    try {
      const raw = await api("/writing/evaluate", {
        body: {
          doc_type: "problem_statement",
          mode: "teacher",
          text,
          context: { source: "my_own_words" },
        },
      });
      const parsed = readWordsAi(raw);
      setResult(parsed);
      setAiState(parsed ? "ok" : "failed");
      if (parsed) {
        captureMistakes(uid, raw, text);
        const entry: Entry = {
          id: `w${Date.now()}`,
          at: Date.now(),
          original: text,
          corrected: parsed.corrected,
          professional: parsed.professional,
          issues: parsed.issues,
        };
        setHistory([entry, ...history].slice(0, MAX));
      }
    } catch {
      setResult(null);
      setAiState("failed");
    }
  }

  return (
    <Shell>
      <p className="eyebrow">
        {ar ? "اكتب · كلماتي أنا" : "WRITE · MY OWN WORDS"}
      </p>
      <h1>{ar ? "كلماتي أنا" : "My own words"}</h1>
      <p className="page-intro">
        {ar
          ? "الصق سطر كتبته فعلًا في شغلك: سطر NCR، إيميل لمورد، جملة من تقرير. هتاخد الإنجليزي المصحح، والنسخة اللي شغلك محتاجها، وإيه اللي كان غلط."
          : "Paste a line you actually wrote at work: an NCR line, a supplier email, a sentence from a report. Get the corrected English, the version your work needs, and what was wrong."}
      </p>

      <Panel
        accent
        title={ar ? "بيفضل على المتصفح ده" : "STAYS IN YOUR BROWSER"}
      >
        <Privacy>
          {ar
            ? "اللي بتلصقه بيتخزن في متصفحك للحساب ده. بيخرج بس في طلب التصحيح اللي بتبعته لما تضغط صحّح، والرد بيرجع هنا. مفيش حاجة بتتخزن على سيرفر، وتقدر تمسح السجل في أي وقت."
            : "What you paste is kept in this browser for this account. It leaves only in the correction request you send by pressing Correct it, and the answer comes back here. Nothing is stored on a server, and you can clear this history whenever you want."}
        </Privacy>
      </Panel>

      <h2>{ar ? "السطر اللي كتبته" : "The line you wrote"}</h2>
      <label className="w-field">
        <span>{ar ? "الصقه هنا بالإنجليزي" : "Paste it here, in English"}</span>
        <textarea
          dir="ltr"
          rows={6}
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            setCheck(null);
          }}
          placeholder={draft && !text ? draft : undefined}
        />
      </label>

      <div className="w-actions">
        <button
          className="btn"
          onClick={correct}
          disabled={text.trim().length < 8}
        >
          {ar ? "صحّح" : "Correct it"}
        </button>
        <button
          className="ghost"
          disabled={!text.trim()}
          onClick={() => {
            setDraft(text);
            setNote(
              ar
                ? "اتحفظ في المتصفح كمسودة."
                : "Saved in this browser as a draft.",
            );
          }}
        >
          {ar ? "احفظ المسودة" : "Keep the draft"}
        </button>
      </div>
      {note && <p className="ok">{note}</p>}

      {check && (
        <Panel title={ar ? "اللي الصفحة شايفاه" : "What this page can see"}>
          <p className="muted">
            {ar
              ? `${check.words} كلمة · ${check.sentences} جملة`
              : `${check.words} ${check.words === 1 ? "word" : "words"} · ${check.sentences} ${check.sentences === 1 ? "sentence" : "sentences"}`}
          </p>
          <Notes notes={check.notes} />
        </Panel>
      )}

      {aiState === "loading" && (
        <p className="muted" role="status">
          {ar
            ? "بصحح بالذكاء الاصطناعي المجاني…"
            : "Correcting with the free AI…"}
        </p>
      )}
      {aiState === "failed" && (
        <p className="muted">
          {ar
            ? "تصحيح الذكاء الاصطناعي مش متاح دلوقتي. اللي الصفحة شافته فوق لسه شغال، وسطرك محفوظ هنا."
            : "The AI correction is unavailable right now. What this page saw above still stands, and your line is saved here."}
        </p>
      )}

      {aiState === "ok" && result && (
        <>
          {result.corrected && (
            <Panel title={ar ? "الإنجليزي المصحح" : "The corrected English"}>
              <p dir="ltr" className="w-quote">
                {result.corrected}
              </p>
            </Panel>
          )}
          {result.professional && (
            <Panel
              accent
              title={
                ar ? "النسخة اللي شغلك محتاجها" : "The version your work needs"
              }
            >
              <p dir="ltr" className="w-quote">
                {result.professional}
              </p>
              <p className="muted">
                {ar
                  ? "قصير، وقائعي، ومش شكوى: الملاحظة، المواصفة، والطلب."
                  : "Short, factual, and not a complaint: the finding, the requirement, the ask."}
              </p>
            </Panel>
          )}
          {result.issues.length > 0 && (
            <Panel title={ar ? "إيه اللي كان غلط" : "What was wrong"}>
              <ul className="w-notes">
                {result.issues.map((issue, i) => (
                  <li key={i} dir="ltr">
                    {issue}
                  </li>
                ))}
              </ul>
            </Panel>
          )}
        </>
      )}

      {history.length > 0 && (
        <Panel
          title={ar ? "سجلك في المتصفح ده" : "Your history in this browser"}
        >
          <div className="w-list">
            {history.slice(0, 5).map((entry) => (
              <button
                key={entry.id}
                className="w-item"
                onClick={() => {
                  setText(entry.original);
                  setCheck(null);
                  setResult(null);
                  setAiState("idle");
                }}
              >
                <span className="w-item-main">
                  <span className="w-item-title" dir="ltr">
                    {entry.original.split("\n")[0].slice(0, 90)}
                  </span>
                  {entry.corrected && (
                    <span className="w-item-meta" dir="ltr">
                      {entry.corrected.split("\n")[0].slice(0, 90)}
                    </span>
                  )}
                </span>
                <span className="w-badge">{ar ? "افتحه" : "open"}</span>
              </button>
            ))}
          </div>
          {!confirmClear ? (
            <div className="w-actions">
              <button className="ghost" onClick={() => setConfirmClear(true)}>
                {ar ? "امسح سجل المتصفح" : "Clear this browser's history"}
              </button>
            </div>
          ) : (
            <div className="err">
              <p>
                {ar
                  ? "تمسح كل سطر حفظته هنا؟ مفيش حاجة اتخزنت في أي مكان تاني."
                  : "Delete every line you kept here? Nothing was stored anywhere else, so nothing else is affected."}
              </p>
              <div className="w-actions">
                <button
                  className="btn"
                  onClick={() => {
                    setHistory([]);
                    clearLocal(uid, KEY);
                    setText("");
                    setCheck(null);
                    setResult(null);
                    setAiState("idle");
                    setConfirmClear(false);
                    setNote(
                      ar ? "اتمسح السجل." : "History cleared in this browser.",
                    );
                  }}
                >
                  {ar ? "امسح" : "Clear"}
                </button>
                <button
                  className="ghost"
                  onClick={() => setConfirmClear(false)}
                >
                  {ar ? "سيبه" : "Keep it"}
                </button>
              </div>
            </div>
          )}
        </Panel>
      )}

      <p className="evidence-note">
        {ar
          ? "مفيش حاجة هنا بتترفع على سيرفر بتاعنا، ومفيش حاجة بتتخزن عليه. الاتصال الوحيد هو التصحيح اللي بتطلبه."
          : "Nothing here is uploaded to a server of ours, and nothing is kept on one. The only network call is the correction you ask for."}
      </p>
      <p>
        <Link href="/practice-hub">
          {ar ? "ارجع لـPractice" : "Back to Practice"}
        </Link>
      </p>
    </Shell>
  );
}
