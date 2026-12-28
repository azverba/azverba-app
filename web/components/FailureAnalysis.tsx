"use client";
import { useEffect, useState } from "react";
import Speak from "./Speak";
import { stop } from "@/lib/speech";
import {
  failureUnit as u,
  failureCases as cases,
  failureKey,
  freshFailure,
  freshWork,
  parseFailure,
  canOpenCase,
  canSnapshot,
  addSnapshot,
  wordCount,
  FailureState,
  CaseWork,
  Help,
} from "@/lib/failureAnalysis";
export default function FailureAnalysis({
  owner,
  ar,
}: {
  owner: string;
  ar: boolean;
}) {
  const [state, setState] = useState<FailureState>(freshFailure),
    [ready, setReady] = useState(false),
    [persist, setPersist] = useState(true),
    [notice, setNotice] = useState(""),
    [confirm, setConfirm] = useState(false),
    [showTranscript, setTranscript] = useState(false),
    [showModel, setModel] = useState(false),
    [showReview, setReview] = useState(false);
  const t = (en: string, arabic: string) => (ar ? arabic : en);
  const key = failureKey(owner),
    i = state.index,
    c = cases[i],
    w = state.cases[i],
    questions = c.questions || [],
    first = w.snapshots[0],
    latest = w.snapshots[w.snapshots.length - 1];
  useEffect(() => {
    setReady(false);
    setState(freshFailure());
    setPersist(true);
    setNotice("");
    setTranscript(false);
    setModel(false);
    setReview(false);
    if (!key) return;
    try {
      const raw = localStorage.getItem(key);
      if (raw) {
        const parsed = parseFailure(raw);
        if (parsed) setState(parsed);
        else {
          setPersist(false);
          setNotice(
            t(
              "Saved work could not be opened and is kept unchanged. Start a new copy explicitly to replace it.",
              "النسخة المحفوظة ما اتفتحتش وسيبتها زي ما هي. ابدأ نسخة جديدة بشكل صريح لو عايز تستبدلها.",
            ),
          );
        }
      }
    } catch {
      setPersist(false);
      setNotice(
        t(
          "Local storage unavailable. New work is temporary.",
          "التخزين المحلي مش متاح. الشغل الجديد مؤقت.",
        ),
      );
    }
    setReady(true);
    return () => stop();
  }, [owner]);
  function commit(next: FailureState) {
    setState(next);
    if (ready && persist && key) {
      try {
        localStorage.setItem(key, JSON.stringify(next));
        setNotice(
          t(
            "Saved locally to this account in this browser. Not synced.",
            "اتحفظ محليا للحساب ده في المتصفح. مش متزامن.",
          ),
        );
      } catch {
        setNotice(
          t(
            "Local saving failed. Copy your writing before leaving.",
            "الحفظ المحلي فشل. انسخ كتابتك قبل الخروج.",
          ),
        );
      }
    }
  }
  function change(v: Partial<CaseWork>) {
    commit({
      ...state,
      cases: state.cases.map((x, j) => (i === j ? { ...x, ...v } : x)),
    });
  }
  function choose(index: number) {
    stop();
    setTranscript(false);
    setModel(false);
    setReview(false);
    setConfirm(false);
    commit({ ...state, index });
  }
  const helpLabel = (h: Help) =>
    [
      h.audioRequested
        ? t(
            "Audio requested, not proof of listening",
            "تم طلب تشغيل الصوت، مش إثبات استماع",
          )
        : t("No audio request recorded", "مفيش طلب صوت مسجل"),
      h.transcript
        ? t("Transcript opened", "النص اتفتح")
        : t(
            "Transcript not opened in this local record",
            "النص ما اتفتحش في السجل المحلي ده",
          ),
      h.feedback
        ? t("Answer feedback opened", "شرح الإجابات اتفتح")
        : t("No answer feedback opened", "شرح الإجابات ما اتفتحش"),
      h.model
        ? t("Writing model opened", "مثال الكتابة اتفتح")
        : t("No writing model opened", "مثال الكتابة ما اتفتحش"),
      h.review
        ? t("Review facts opened", "وقائع المراجعة اتفتحت")
        : t("Review facts not opened", "وقائع المراجعة ما اتفتحتش"),
    ].join(" · ");
  const since = Date.now() - (state.cases[0].snapshots[0]?.at || Date.now());
  return (
    <div className="practice-studio failure-unit" aria-busy={!ready}>
      <header>
        <p className="eyebrow">QENGLISH / LISTEN → RECONCILE → REPORT</p>
        <h1>{ar ? u.title_ar : u.title}</h1>
        <p>{ar ? u.purpose_ar : u.purpose}</p>
        <p className="muted">{ar ? u.disclaimer_ar : u.disclaimer}</p>
      </header>
      <section className="card">
        <h2>
          {t("One connected unit, three records", "وحدة مترابطة، ثلاث سجلات")}
        </h2>
        <p>
          {t(
            "Learn with R17, revise it, then transfer to D28. The third record is for a later revisit. This is not a graded exam or CEFR placement.",
            "اتعلم من R17 وراجع صياغتك، وبعدها طبّق على D28. السجل الثالث للرجوع في وقت لاحق. ده مش امتحان بدرجة ولا تحديد مستوى CEFR.",
          )}
        </p>
        <div
          className="failure-cases"
          role="group"
          aria-label={t("Practice records", "سجلات التدريب")}
        >
          {cases.map((x, j) => (
            <button
              key={x.id}
              className={j === i ? "" : "ghost"}
              disabled={!ready || !canOpenCase(state, j)}
              aria-pressed={j === i}
              onClick={() => choose(j)}
            >
              {j + 1}. {x.id}
            </button>
          ))}
        </div>
        <p className="muted">
          {t(
            "The next record opens after a first draft and a changed revision with a reflection. Saves document practice, not passing or mastery.",
            "السجل التالي بيفتح بعد مسودة أولى ومراجعة مختلفة معاها تفسير للتعديل. الحفظ بيوثق التدريب، مش نجاح أو إتقان.",
          )}
        </p>
        <p className="muted">
          {t(
            "Work stays local to this account and browser. No cloud save, sync, activity credit or AI grading. Sign-out may clear local data. Copy important writing before clearing browser data.",
            "الشغل محلي للحساب والمتصفح. مفيش حفظ سحابي أو مزامنة أو احتساب نشاط أو تقييم ذكاء اصطناعي. الخروج ممكن يمسح البيانات المحلية. انسخ كتابتك المهمة قبل مسح بيانات المتصفح.",
          )}
        </p>
      </section>
      {i === 2 && (
        <aside className="card">
          <h2>
            {t(
              "A later revisit, not an automatic independence result",
              "رجوع في وقت لاحق، مش نتيجة استقلالية تلقائية",
            )}
          </h2>
          <p>
            {since >= 48 * 3600000
              ? t(
                  "At least 48 hours have elapsed since the first local R17 snapshot. Timing alone does not prove independent use.",
                  "مر على أول نسخة R17 محلية 48 ساعة على الأقل. الوقت لوحده مش دليل على استقلالية المحاولة.",
                )
              : t(
                  "Fewer than 48 hours have elapsed, or the earlier time is unavailable. You can practise now, but this is an early retry, not delayed-use evidence.",
                  "لسه ما عداش 48 ساعة، أو الوقت السابق مش متاح. تقدر تتدرب دلوقتي، لكن دي إعادة مبكرة مش دليل استخدام بعد فترة.",
                )}
          </p>
          <p>
            {t(
              "Two days is an authoring suggestion, not a validated spacing optimum. Help remains allowed and recorded.",
              "اليومين اقتراح لتنظيم التدريب، مش مدة مثالية مثبتة. المساعدة متاحة وبتتسجل.",
            )}
          </p>
        </aside>
      )}
      <section className="card">
        <p className="eyebrow">
          01 / {t("READ THE PRELIMINARY RECORD", "اقرأ السجل المبدئي")}
        </p>
        <h2 dir="ltr">{c.id}</h2>
        <blockquote dir="ltr">{c.reading}</blockquote>
        <p>
          {t(
            "What is being counted: logged events or different physical units? Keep that question open for the update.",
            "الحاجة اللي بتتعد إيه: مرات العطل المسجلة ولا وحدات مختلفة؟ خليك منتبه للسؤال ده وانت بتسمع التحديث.",
          )}
        </p>
      </section>
      <section className="card">
        <p className="eyebrow">
          02 / {t("HEAR THE NEW INFORMATION", "اسمع المعلومة الجديدة")}
        </p>
        <h2>{t("The update changes the record", "التحديث بيصحح السجل")}</h2>
        <p>
          {t(
            "Try listening before opening the transcript. Replay and slow playback are allowed. If audio is unavailable or unsuitable, use the transcript with no penalty. This records the access path, not an ability score.",
            "جرّب تسمع قبل فتح النص. تقدر تعيد وتبطّأ الصوت. لو الصوت مش متاح أو مش مناسب، استخدم النص من غير عقوبة. بنسجل طريقة الوصول، مش درجة قدرتك.",
          )}
        </p>
        <Speak
          key={`${owner}:${i}`}
          lines={c.audio}
          label={t("Listen to the update", "اسمع التحديث")}
          deviceOnly
          onStart={() => change({ audioRequested: true })}
        />
        <p className="muted">
          {t(
            "Existing device voice only, no server/provider request. An installed English voice may be needed.",
            "صوت الجهاز الموجود فقط، بدون طلب للسيرفر أو مزود الخدمة. ممكن تحتاج صوت إنجليزي مثبت.",
          )}
        </p>
        <button
          className="ghost"
          disabled={!ready}
          onClick={() => {
            setTranscript(!showTranscript);
            if (!showTranscript) change({ transcript: true });
          }}
          aria-expanded={showTranscript}
        >
          {showTranscript
            ? t("Hide transcript", "اخفي النص")
            : t(
                "Open transcript / accessible text path",
                "افتح النص / مسار بديل للصوت",
              )}
        </button>
        {showTranscript && (
          <div className="practice-model" dir="ltr">
            {c.audio.map((line, n) => (
              <p key={n}>
                <strong>{line.speaker}: </strong>
                {line.text}
              </p>
            ))}
          </div>
        )}
      </section>
      {questions.length > 0 && (
        <section className="card">
          <p className="eyebrow">
            03 / {t("RECONCILE BOTH SOURCES", "راجع المصدرين مع بعض")}
          </p>
          <h2>{t("Which facts changed?", "إيه الوقائع اللي اتغيرت؟")}</h2>
          {questions.map((q, n) => (
            <fieldset key={`${i}:${q.id}`} className="failure-question">
              <legend>
                <span dir="ltr">
                  {n + 1}. {q.question}
                </span>
                {ar && <span className="practice-detail">{q.question_ar}</span>}
              </legend>
              {q.options.map((o) => (
                <label className="failure-option" key={o.id}>
                  <input
                    type="radio"
                    name={`${c.id}:${q.id}`}
                    value={o.id}
                    disabled={!ready}
                    checked={w.choices[q.id] === o.id}
                    onChange={() =>
                      change({
                        choices: { ...w.choices, [q.id]: o.id },
                        checked: false,
                      })
                    }
                  />
                  <span dir="ltr">{o.text}</span>
                </label>
              ))}
              {w.checked && (
                <p className="coach-feedback" role="status">
                  {w.choices[q.id] === q.correct_option
                    ? t("This option fits. ", "الاختيار ده مناسب. ")
                    : t("Review this choice. ", "راجع الاختيار ده. ")}
                  {ar ? q.feedback_ar : q.feedback}
                </p>
              )}
              {w.firstChoices[q.id] && (
                <small>
                  {t("First checked choice: ", "أول اختيار اتراجع: ")}
                  <span dir="ltr">
                    {q.options.find((o) => o.id === w.firstChoices[q.id])?.text}
                  </span>
                </small>
              )}
            </fieldset>
          ))}
          <button
            disabled={!ready || questions.some((q) => !w.choices[q.id])}
            onClick={() =>
              change({
                checked: true,
                feedback: true,
                firstChoices: Object.keys(w.firstChoices).length
                  ? w.firstChoices
                  : { ...w.choices },
              })
            }
          >
            {t("Check these supplied choices", "راجع الاختيارات المعروضة")}
          </button>
          <p className="muted">
            {t(
              "Feedback checks these options only. It does not grade original writing or prove unaided understanding.",
              "الشرح بيخص البدائل دي فقط. مش تصحيح للكتابة الأصلية أو إثبات فهم من غير مساعدة.",
            )}
          </p>
        </section>
      )}
      {i === 0 && (
        <section className="card">
          <h2>
            {t(
              "Use language that preserves the evidence",
              "استخدم لغة بتحافظ على الدليل",
            )}
          </h2>
          <details>
            <summary>
              {t(
                "Vocabulary and worked meaning contrasts",
                "المفردات ومقارنات المعنى",
              )}
            </summary>
            <dl>
              {u.vocabulary.map((v) => (
                <div key={v.term}>
                  <dt dir="ltr">
                    <strong>{v.term}</strong>
                  </dt>
                  {ar && <dd>{v.arabic}</dd>}
                  <dd dir="ltr">
                    {v.meaning}
                    <p>{v.example}</p>
                  </dd>
                </div>
              ))}
            </dl>
            {u.grammar.map((g) => (
              <div className="practice-explanation" key={g.contrast}>
                <h3 dir="ltr">{g.contrast}</h3>
                <p dir="ltr">{g.explanation}</p>
                {ar && <p>{g.explanation_ar}</p>}
                <p dir="ltr">
                  {t("Unsupported: ", "غير مدعوم: ")}
                  {g.unsafe}
                </p>
                <p dir="ltr">
                  {t("Bounded example: ", "صياغة محددة النطاق: ")}
                  {g.safer}
                </p>
              </div>
            ))}
          </details>
        </section>
      )}
      <section className="card">
        <p className="eyebrow">
          04 / {t("WRITE BEFORE THE MODEL", "اكتب قبل المثال")}
        </p>
        <h2>{t("Your manager update", "تحديثك لمدير الجودة")}</h2>
        <p dir="ltr">{c.writing_prompt}</p>
        {ar && <p>{c.writing_prompt_ar}</p>}
        <label htmlFor="failure-draft">
          {t(
            "Your English draft, fictional data only",
            "مسودتك بالإنجليزي، ببيانات خيالية فقط",
          )}
        </label>
        <textarea
          id="failure-draft"
          dir="ltr"
          rows={10}
          maxLength={6000}
          value={w.text}
          disabled={!ready}
          onChange={(e) => change({ text: e.target.value })}
        />
        <p className="muted">
          {wordCount(w.text)}{" "}
          {t(
            "words · aim for 80–140. Word count is not a quality score.",
            "كلمة · المطلوب من 80 إلى 140. عدد الكلمات مش درجة جودة.",
          )}
        </p>
        <label htmlFor="failure-reflection">
          {t(
            "For a revision: what changed and why? At least five words.",
            "للمراجعة: غيرت إيه وليه؟ خمس كلمات على الأقل.",
          )}
        </label>
        <textarea
          id="failure-reflection"
          dir="auto"
          rows={3}
          maxLength={1000}
          disabled={!ready}
          value={w.reflection}
          onChange={(e) => change({ reflection: e.target.value })}
        />
        <p role="status">{notice}</p>
        <button
          disabled={!ready || !persist || !canSnapshot(w, c)}
          onClick={() =>
            change(addSnapshot(w, c, crypto.randomUUID(), Date.now()))
          }
        >
          {w.snapshots.length
            ? t("Keep a revised local snapshot", "احفظ نسخة مراجعة محلية")
            : t("Keep the first local snapshot", "احفظ النسخة الأولى محليا")}
        </button>
        <p className="muted">
          {t(
            "Answer the questions, write 80–140 words, then keep a snapshot. A revision needs changed text and a five-word reflection. Up to 12 snapshots per case; this limit does not erase earlier ones. No automatic pass.",
            "جاوب الأسئلة واكتب من 80 إلى 140 كلمة قبل حفظ نسخة. المراجعة محتاجة نص مختلف وتفسير من خمس كلمات. الحد 12 نسخة لكل حالة من غير مسح النسخ السابقة. مفيش نجاح تلقائي.",
          )}
        </p>
        {c.model && (
          <>
            <button
              className="ghost"
              disabled={!ready || !first}
              aria-expanded={showModel}
              onClick={() => {
                setModel(!showModel);
                if (!showModel) change({ model: true });
              }}
            >
              {t(
                "Compare the writing model after your first snapshot",
                "قارن بمثال الكتابة بعد النسخة الأولى",
              )}
            </button>
            {showModel && first && (
              <div className="practice-model">
                <h3>
                  {t(
                    "One possible response, not a writing grade",
                    "صياغة ممكنة، مش درجة لكتابتك",
                  )}
                </h3>
                <p dir="ltr" className="preserve">
                  {c.model}
                </p>
              </div>
            )}
          </>
        )}
        {c.review_facts && (
          <>
            <button
              className="ghost"
              disabled={!first || !ready}
              aria-expanded={showReview}
              onClick={() => {
                setReview(!showReview);
                if (!showReview) change({ review: true });
              }}
            >
              {t(
                "Review the facts after your first snapshot",
                "راجع الوقائع بعد النسخة الأولى",
              )}
            </button>
            {showReview && first && (
              <ul>
                {(ar ? c.review_facts_ar : c.review_facts)?.map((x) => (
                  <li key={x} dir={ar ? "rtl" : "ltr"}>
                    {x}
                  </li>
                ))}
              </ul>
            )}
          </>
        )}
        <details>
          <summary>
            {t(
              "Self-review, not automatic marking",
              "مراجعة ذاتية، مش تصحيح آلي",
            )}
          </summary>
          <ul>
            {u.self_review.map((r, n) => (
              <li key={r.criterion}>{ar ? u.self_review_ar[n] : r.question}</li>
            ))}
          </ul>
        </details>
      </section>
      <section className="card">
        <h2>
          {t(
            "Local first draft and revisions",
            "المسودة الأولى والمراجعات المحلية",
          )}
        </h2>
        {!first ? (
          <p>
            {t(
              "No snapshot yet. Your editable draft is separate.",
              "لسه مفيش نسخة محفوظة. مسودتك القابلة للتعديل منفصلة.",
            )}
          </p>
        ) : (
          <>
            <div className="evidence-pair">
              <section>
                <h3>
                  {t(
                    "First snapshot, unchanged",
                    "النسخة الأولى، زي ما اتحفظت",
                  )}
                </h3>
                <p className="preserve" dir="ltr">
                  {first.text}
                </p>
                <p className="muted">{helpLabel(first.help)}</p>
              </section>
              {latest !== first && (
                <section>
                  <h3>{t("Latest revised snapshot", "آخر نسخة مراجعة")}</h3>
                  <p className="preserve" dir="ltr">
                    {latest.text}
                  </p>
                  <p dir="auto">{latest.reflection}</p>
                  <p className="muted">{helpLabel(latest.help)}</p>
                </section>
              )}
            </div>
            <details>
              <summary>
                {t("All local snapshots", "كل النسخ المحلية")} (
                {w.snapshots.length})
              </summary>
              {w.snapshots.map((snap) => (
                <article key={snap.id}>
                  <h3>
                    {new Date(snap.at).toLocaleString(ar ? "ar-EG" : "en-GB")}
                  </h3>
                  <p dir="ltr" className="preserve">
                    {snap.text}
                  </p>
                  <p dir="auto">{snap.reflection}</p>
                  <p className="muted">{helpLabel(snap.help)}</p>
                </article>
              ))}
            </details>
          </>
        )}
        {i < 2 && (
          <button
            disabled={!ready || !canOpenCase(state, i + 1)}
            onClick={() => choose(i + 1)}
          >
            {i === 0
              ? t("Apply it to a different record", "طبق على سجل مختلف")
              : t("Open the later-session record", "افتح سجل الرجوع لاحقًا")}
          </button>
        )}
      </section>
      <footer className="card">
        <p role="status">{notice}</p>
        <button
          className="ghost"
          disabled={!ready}
          onClick={() => setConfirm(true)}
        >
          {persist
            ? t("Clear this case only", "امسح الحالة دي فقط")
            : t("Start a new local copy", "ابدأ نسخة محلية جديدة")}
        </button>
        {confirm && (
          <div
            role="group"
            aria-label={t("Confirm local reset", "تأكيد المسح المحلي")}
          >
            <p>
              {persist
                ? t(
                    "Clear this case draft, answers, exposure and snapshots only? Other cases and all existing cloud data remain unchanged.",
                    "تمسح مسودة الحالة دي وإجاباتها والمساعدة المسجلة ونسخها فقط؟ باقي الحالات والبيانات السحابية مش هيتغيروا.",
                  )
                : t(
                    "Replace the unreadable saved copy for this unit? No other local or cloud data changes.",
                    "تستبدل نسخة الوحدة اللي ما اتفتحتش؟ باقي البيانات المحلية والسحابية مش هتتغير.",
                  )}
            </p>
            <button
              onClick={() => {
                stop();
                const next = persist
                  ? {
                      ...state,
                      cases: state.cases.map((x, j) =>
                        i === j ? freshWork() : x,
                      ),
                    }
                  : freshFailure();
                try {
                  localStorage.setItem(key, JSON.stringify(next));
                  setPersist(true);
                  setState(next);
                  setTranscript(false);
                  setModel(false);
                  setReview(false);
                  setConfirm(false);
                  setNotice(
                    t(
                      "Local reset complete. Cloud data unchanged.",
                      "المسح المحلي تم. بيانات السحابة ما اتغيرتش.",
                    ),
                  );
                } catch {
                  setNotice(
                    t(
                      "Reset could not be saved. Original copy remains.",
                      "المسح ما اتحفظش. النسخة الأصلية باقية.",
                    ),
                  );
                }
              }}
            >
              {t("Confirm reset", "أكد المسح")}
            </button>
            <button className="ghost" onClick={() => setConfirm(false)}>
              {t("Cancel", "إلغاء")}
            </button>
          </div>
        )}
      </footer>
    </div>
  );
}
