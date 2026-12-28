"use client";
import { useEffect, useState } from "react";
import Link from "next/link";
import Speak from "./Speak";
import CloudCopy from "./CloudCopy";
import { stop } from "@/lib/speech";
import { inspectionEngine, PathState, Work, Help } from "@/lib/inspectionPath";
import { savePointer } from "@/lib/work/session";
export default function InspectionPath({
  owner,
  ar,
  engine = inspectionEngine,
  resource = "inspection-path",
}: {
  owner: string;
  ar: boolean;
  engine?: typeof inspectionEngine;
  resource?: string;
}) {
  const {
    pathPack: p,
    pathSteps: steps,
    allTerms,
    freshPath,
    freshWork,
    pathKey,
    parsePath,
    canOpen,
    canKeep,
    keep,
    rate,
    summary,
    done,
    words,
    helpKeys,
  } = engine;
  const [state, setState] = useState<PathState>(freshPath),
    [ready, setReady] = useState(false),
    [persist, setPersist] = useState(true),
    [notice, setNotice] = useState(""),
    [reset, setReset] = useState(false),
    [transcript, setTranscript] = useState(false),
    [model, setModel] = useState(false),
    [review, setReview] = useState(false),
    [tab, setTab] = useState<"path" | "words" | "evidence">("path"),
    [cardId, setCardId] = useState("0:0"),
    [revealed, setRevealed] = useState(false),
    [now, setNow] = useState(Date.now());
  const t = (en: string, arabic: string) => (ar ? arabic : en),
    b = (x: { en: string; ar: string }) => (ar ? x.ar : x.en),
    key = pathKey(owner),
    i = state.index,
    c = steps[i],
    w = state.steps[i],
    m = p.modules[c.module],
    first = w.snapshots[0],
    last = w.snapshots.at(-1),
    stats = summary(state, now),
    blocked = !owner || !ready;
  useEffect(() => {
    setReady(false);
    setState(freshPath());
    setPersist(true);
    setNotice("");
    if (!key) return;
    try {
      const raw = localStorage.getItem(key);
      if (raw) {
        const value = parsePath(raw);
        if (value) {
          setState(value);
          notePointer(value);
        } else {
          setPersist(false);
          setNotice(
            t(
              "Unreadable saved work is kept unchanged. Export or explicitly replace it before saving new records.",
              "النسخة المحفوظة ما اتفتحتش وسيبتها زي ما هي. صدّرها أو استبدلها صراحة قبل حفظ سجل جديد.",
            ),
          );
        }
      }
    } catch {
      setPersist(false);
      setNotice(
        t(
          "Local storage unavailable. Copy your writing before leaving.",
          "التخزين المحلي مش متاح. انسخ كتابتك قبل الخروج.",
        ),
      );
    }
    setReady(true);
    return () => stop();
  }, [owner]);
  useEffect(() => {
    const id = setInterval(() => setNow(Date.now()), 60000);
    return () => clearInterval(id);
  }, []);
  function notePointer(next: PathState) {
    const at = Date.now(),
      s = summary(next, at);
    savePointer(owner, { resource, completed: s.completed, next: s.next, at });
  }
  function commit(next: PathState) {
    if (blocked) return;
    setState(next);
    notePointer(next);
    if (persist) {
      try {
        localStorage.setItem(key, JSON.stringify(next));
        setNotice(
          t(
            "Saved to this account in this browser. Cloud copy changes only when you choose Save online.",
            "اتحفظ للحساب ده في المتصفح. السحابة بتتغير بس لما تختار الحفظ أونلاين.",
          ),
        );
      } catch {
        setPersist(false);
        setNotice(
          t(
            "Local save failed. Copy or export your writing before leaving.",
            "الحفظ المحلي فشل. انسخ أو صدّر كتابتك قبل الخروج.",
          ),
        );
      }
    }
  }
  function change(v: Partial<Work>) {
    commit({
      ...state,
      steps: state.steps.map((x, j) => (i === j ? { ...x, ...v } : x)),
    });
  }
  function choose(j: number) {
    if (!canOpen(state, j)) return;
    stop();
    setTranscript(false);
    setModel(false);
    setReview(false);
    setReset(false);
    setTab("path");
    commit({ ...state, index: j });
  }
  function exportWork() {
    const raw = localStorage.getItem(key) || JSON.stringify(state);
    const a = document.createElement("a");
    a.href = URL.createObjectURL(new Blob([raw], { type: "application/json" }));
    a.download = `QEnglish-${resource}-work.json`;
    a.click();
    URL.revokeObjectURL(a.href);
  }
  const help = (h: Help) =>
    helpKeys
      .filter((k) => h[k])
      .map(
        (k) =>
          ({
            audioRequested: t(
              "audio requested, not proof of hearing",
              "طلب صوت، مش إثبات سماع",
            ),
            transcript: t("transcript", "النص"),
            feedback: t("choice feedback", "شرح الاختيارات"),
            model: t("writing model", "نموذج الكتابة"),
            review: t("fact review", "مراجعة الوقائع"),
            language: t("language notes", "شرح اللغة"),
          })[k],
      )
      .join(" · ") ||
    t(
      "No help access recorded in this local snapshot.",
      "مفيش فتح مساعدة مسجل في النسخة المحلية دي.",
    );
  const card = allTerms.find((x) => x.id === cardId)!,
    cardWork = state.cards[card.id];
  return (
    <div className="inspection-path" aria-busy={!ready}>
      <header className="path-intro">
        <p className="eyebrow">AZVERBA / WORK PATH</p>
        <h1>{b(p.title)}</h1>
        <p>{b(p.purpose)}</p>
        <p className="muted">{b(p.prerequisites)}</p>
      </header>
      <section className="az-path-current">
        <p className="eyebrow">
          {t("CURRENT WORK STEP", "خطوة الشغل الحالية")}
        </p>
        <h2>{b(c.title)}</h2>
        <p>
          {i + 1} / {steps.length} · {b(m.title)}
        </p>
        <progress
          max={steps.length}
          value={stats.completed}
          aria-label={t("Saved work steps", "خطوات الشغل المحفوظة")}
        />
        <p className="muted">
          {t(
            "Progress counts saved first drafts, revisions and supplied checks, not proficiency.",
            "التقدم بيعد المسودات والمراجعات والاختيارات المحفوظة، مش الإتقان.",
          )}
        </p>
      </section>
      <section className="card path-status">
        <div>
          <strong>
            <bdi>{stats.completed} / 12</bdi>
          </strong>
          <span>{t("record-and-revision steps", "خطوة بسجل ومراجعة")}</span>
        </div>
        <div>
          <strong>
            <bdi>{stats.due} / 20</bdi>
          </strong>
          <span>{t("self-review cards due", "كارت مراجعة ذاتية مستحق")}</span>
        </div>
        <p>
          {t(
            "Practice records only. Word counts and supplied-choice checks are not writing grades or mastery. These local counts are separate from cloud lesson/streak totals.",
            "سجل تدريب فقط. عدد الكلمات واختبار البدائل مش درجة كتابة أو إتقان. الأرقام دي منفصلة عن إجمالي دروس وأنشطة السحابة.",
          )}
        </p>
      </section>
      <section className="card">
        <h2>
          {t(
            "One chain, then a new situation, then a later revisit",
            "سلسلة كاملة، وبعدها موقف مختلف، ورجوع لاحق",
          )}
        </h2>
        <div className="path-chains">
          {p.chains.map((chain, n) => (
            <details key={chain.id} open={c.chain === n}>
              <summary>{b(chain.name)}</summary>
              <div className="path-step-list">
                {steps.slice(n * 4, n * 4 + 4).map((step, k) => {
                  const j = n * 4 + k;
                  return (
                    <button
                      key={step.id}
                      className={i === j ? "" : "ghost"}
                      disabled={blocked || !canOpen(state, j)}
                      aria-pressed={i === j}
                      onClick={() => choose(j)}
                    >
                      {done(state.steps[j], j) ? "✓ " : ""}
                      {b(step.title)}
                      <small dir="ltr">{chain.id}</small>
                    </button>
                  );
                })}
              </div>
            </details>
          ))}
        </div>
        <p className="muted">
          {t(
            "Next step: check all supplied choices, keep a first draft, then a changed revision with a reflection. Incorrect first checks remain visible. Correct choices do not validate the meaning of your writing. Existing later drafts remain accessible after an earlier reset.",
            "للخطوة التالية: راجع كل البدائل، واحفظ مسودة أولى وبعدها مراجعة مختلفة بتفسير. الاختيارات الأولى الخاطئة بتفضل ظاهرة. صحة البدائل مش إثبات صحة معنى كتابتك. مسوداتك اللاحقة تفضل متاحة لو مسحت خطوة سابقة.",
          )}
        </p>
        {stats.next >= 0 && (
          <button
            className="ghost"
            onClick={() => choose(stats.next)}
            disabled={blocked || !canOpen(state, stats.next)}
          >
            {t(
              "Continue the next unfinished step",
              "كمّل الخطوة اللي لسه ناقصة",
            )}
          </button>
        )}
      </section>
      <nav
        className="path-tabs"
        aria-label={t("Work path sections", "أقسام المسار")}
      >
        {(["path", "words", "evidence"] as const).map((x) => (
          <button
            key={x}
            className={tab === x ? "" : "ghost"}
            aria-pressed={tab === x}
            onClick={() => setTab(x)}
          >
            {x === "path"
              ? t("Learn and write", "اتعلم واكتب")
              : x === "words"
                ? t("Vocabulary review", "مراجعة المفردات")
                : t("Evidence and saving", "السجل والحفظ")}
          </button>
        ))}
      </nav>
      {tab === "path" && (
        <>
          <section className="card">
            <p className="eyebrow" dir="ltr">
              {c.id} · {i + 1} / 12
            </p>
            <h2>{b(m.title)}</h2>
            <p>{b(m.goal)}</p>
            {c.chain === 2 && (
              <p className="evidence-note">
                {state.steps[3].snapshots.at(-1) &&
                now - state.steps[3].snapshots.at(-1)!.at >= 48 * 3600000
                  ? t(
                      "At least two days since the guided chain revision. Timing does not prove independent use.",
                      "مر يومين على الأقل من مراجعة السلسلة الموجهة. الوقت مش دليل استقلالية.",
                    )
                  : t(
                      "You can practise now. This is an early retry or the earlier time is unavailable, not delayed-use evidence. Two days is a planning suggestion, not a validated optimum.",
                      "تقدر تتدرب دلوقتي. دي إعادة مبكرة أو الوقت السابق غير متاح، مش دليل استخدام بعد فترة. اليومين اقتراح تنظيم، مش مدة مثالية مثبتة.",
                    )}
              </p>
            )}
            <h3>{t("Read the starting record", "اقرأ السجل المبدئي")}</h3>
            <blockquote dir="ltr">{c.reading}</blockquote>
          </section>
          <section className="card">
            <h2>{t("Listen for what changes", "اسمع إيه اللي اتغير")}</h2>
            <p>
              {t(
                "The update contains new information. Replay or use the accessible transcript without penalty. An audio request is not proof that you heard it.",
                "التحديث فيه معلومة جديدة. أعده أو استخدم النص البديل من غير عقوبة. طلب الصوت مش إثبات إنك سمعته.",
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
                "Existing installed English device voice only. No provider request. If unavailable, open the transcript.",
                "صوت إنجليزي مثبت على الجهاز فقط. مفيش طلب للمزود. لو مش متاح افتح النص.",
              )}
            </p>
            <button
              className="ghost"
              disabled={blocked}
              onClick={() => {
                setTranscript(!transcript);
                if (!transcript) change({ transcript: true });
              }}
              aria-expanded={transcript}
            >
              {t(
                transcript ? "Hide transcript" : "Open transcript",
                transcript ? "اخفي النص" : "افتح النص",
              )}
            </button>
            {transcript && (
              <div className="practice-model" dir="ltr">
                {c.audio.map((line, n) => (
                  <p key={n}>{line.text}</p>
                ))}
              </div>
            )}
          </section>
          <section className="card">
            <h2>{t("Language for this work skill", "لغة المهارة دي")}</h2>
            <details
              key={`language:${i}`}
              onToggle={(e) => {
                if (e.currentTarget.open && !w.language)
                  change({ language: true });
              }}
            >
              <summary>
                {t(
                  "Vocabulary, grammar and useful contrasts",
                  "المفردات والقواعد ومقارنات المعنى",
                )}
              </summary>
              <dl>
                {m.vocabulary.map((v) => (
                  <div key={v.term}>
                    <dt dir="ltr">
                      <strong>{v.term}</strong>
                    </dt>
                    <dd>{v.arabic}</dd>
                    <dd dir="ltr">
                      {v.meaning}
                      <p>{v.example}</p>
                    </dd>
                  </div>
                ))}
              </dl>
              {m.grammar.map((g) => (
                <article key={g.contrast} className="practice-explanation">
                  <h3 dir="ltr">{g.contrast}</h3>
                  <p dir="ltr">{g.explanation}</p>
                  {ar && <p>{g.explanation_ar}</p>}
                  <p dir="ltr">✕ {g.unsafe}</p>
                  <p dir="ltr">✓ {g.safer}</p>
                </article>
              ))}
            </details>
          </section>
          <section className="card">
            <h2>
              {t(
                "Reconcile meaning, not just keywords",
                "راجع المعنى، مش الكلمات بس",
              )}
            </h2>
            {c.questions.map((q, n) => (
              <fieldset key={`${i}:${q.id}`} className="failure-question">
                <legend>
                  <span dir="ltr">
                    {n + 1}. {q.question}
                  </span>
                  {ar && (
                    <span className="practice-detail">{q.question_ar}</span>
                  )}
                </legend>
                {q.options.map((o) => (
                  <label className="failure-option" key={o.id}>
                    <input
                      type="radio"
                      disabled={blocked}
                      name={`${c.id}:${q.id}`}
                      value={o.id}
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
                  <p role="status">
                    {w.choices[q.id] === q.correct_option ? "✓ " : "↻ "}
                    {ar ? q.feedback_ar : q.feedback}
                  </p>
                )}
                {w.firstChoices[q.id] !== undefined && (
                  <small>
                    {t("First checked choice: ", "أول اختيار اتراجع: ")}
                    <span dir="ltr">
                      {
                        q.options.find((o) => o.id === w.firstChoices[q.id])
                          ?.text
                      }
                    </span>
                  </small>
                )}
              </fieldset>
            ))}
            <button
              disabled={
                blocked ||
                c.questions.some((q) => w.choices[q.id] === undefined)
              }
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
              {t("Check supplied choices", "راجع البدائل المعروضة")}
            </button>
            <p className="muted">
              {t(
                "This checks only these alternatives. It does not assess your original writing.",
                "المراجعة دي تخص البدائل دي بس، مش تقييم كتابتك الأصلية.",
              )}
            </p>
          </section>
          <section className="card">
            <h2>{t("Write before the model", "اكتب قبل النموذج")}</h2>
            <p dir="ltr">{c.writing_prompt}</p>
            {ar && <p>{c.writing_prompt_ar}</p>}
            <label htmlFor="path-draft">
              {t(
                "Your English draft · fictional details only",
                "مسودتك بالإنجليزي · بيانات خيالية فقط",
              )}
            </label>
            <textarea
              id="path-draft"
              dir="ltr"
              rows={9}
              maxLength={3000}
              value={w.text}
              disabled={blocked}
              onChange={(e) => change({ text: e.target.value })}
            />
            <p>
              {words(w.text)} / 60–160{" "}
              {t("words, not a quality grade", "كلمة، مش درجة جودة")}
            </p>
            <label htmlFor="path-reflection">
              {t(
                "For a revision: what changed and why? At least five words.",
                "للمراجعة: غيرت إيه وليه؟ خمس كلمات على الأقل.",
              )}
            </label>
            <textarea
              id="path-reflection"
              dir="auto"
              rows={3}
              maxLength={1000}
              value={w.reflection}
              disabled={blocked}
              onChange={(e) => change({ reflection: e.target.value })}
            />
            <button
              disabled={blocked || !persist || !canKeep(w, i)}
              onClick={() =>
                change(keep(w, i, crypto.randomUUID(), Date.now()))
              }
            >
              {w.snapshots.length
                ? t("Keep revised snapshot", "احفظ نسخة المراجعة")
                : t("Keep first snapshot", "احفظ النسخة الأولى")}
            </button>
            <p className="muted">
              {t(
                "Check all questions first, then write 60–160 words. A revision needs changed text, all supplied choices correct and a five-word reflection. Up to six snapshots per step, with no silent deletion. None of this grades writing quality.",
                "راجع الأسئلة الأول، وبعدها اكتب ٦٠–١٦٠ كلمة. المراجعة تحتاج نص مختلف وكل البدائل صح وتفسير من خمس كلمات. الحد ست نسخ للخطوة من غير مسح صامت. ده كله مش درجة جودة كتابة.",
              )}
            </p>
            {c.model && (
              <>
                <button
                  className="ghost"
                  disabled={blocked || !first}
                  aria-expanded={model}
                  onClick={() => {
                    setModel(!model);
                    if (!model) change({ model: true });
                  }}
                >
                  {t(
                    "Compare model after first snapshot",
                    "قارن النموذج بعد النسخة الأولى",
                  )}
                </button>
                {model && first && (
                  <div className="practice-model">
                    <h3>
                      {t(
                        "One possible response, not a grade",
                        "صياغة ممكنة، مش درجة",
                      )}
                    </h3>
                    <p className="preserve" dir="ltr">
                      {c.model}
                    </p>
                  </div>
                )}
              </>
            )}
            <button
              className="ghost"
              disabled={blocked || !first}
              aria-expanded={review}
              onClick={() => {
                setReview(!review);
                if (!review) change({ review: true });
              }}
            >
              {t(
                "Review source facts after first snapshot",
                "راجع وقائع المصدر بعد النسخة الأولى",
              )}
            </button>
            {review && first && (
              <ul>
                {(ar ? c.review_facts_ar : c.review_facts).map((f, n) => (
                  <li key={n} dir={ar ? "rtl" : "ltr"}>
                    {f}
                  </li>
                ))}
              </ul>
            )}
            <details>
              <summary>
                {t("Self-review before revising", "راجع نفسك قبل التعديل")}
              </summary>
              <ul>
                {p.self_review.map((x) => (
                  <li key={x.en}>{b(x)}</li>
                ))}
              </ul>
            </details>
          </section>
          <section className="card">
            <h2>
              {t("First and revised writing", "الكتابة الأولى والمراجعة")}
            </h2>
            {first ? (
              <div className="evidence-pair">
                <div>
                  <h3>
                    {t("First snapshot, unchanged", "النسخة الأولى، زي ما هي")}
                  </h3>
                  <p dir="ltr" className="preserve">
                    {first.text}
                  </p>
                  <p className="muted">{help(first.help)}</p>
                </div>
                {last !== first && (
                  <div>
                    <h3>{t("Latest revision", "آخر مراجعة")}</h3>
                    <p dir="ltr" className="preserve">
                      {last?.text}
                    </p>
                    <p dir="auto">{last?.reflection}</p>
                    <p className="muted">{last && help(last.help)}</p>
                  </div>
                )}
              </div>
            ) : (
              <p>
                {t(
                  "No snapshot yet. Your editable draft is saved separately.",
                  "لسه مفيش نسخة. المسودة القابلة للتعديل بتتحفظ منفصلة.",
                )}
              </p>
            )}
            {i < 11 && (
              <button
                disabled={blocked || !canOpen(state, i + 1)}
                onClick={() => choose(i + 1)}
              >
                {t(
                  "Continue to the next work step",
                  "كمّل لخطوة الشغل التالية",
                )}
              </button>
            )}
            {stats.completed === 12 && (
              <p>
                {t(
                  "All 12 practice steps have first/revised records and supplied-choice checks. This is not a language certificate, a writing-quality result or completion of the full 14-domain project.",
                  "الـ١٢ خطوة ليهم سجل أول ومراجعة واختيارات متراجعة. ده مش شهادة مستوى أو نتيجة جودة كتابة أو إكمال مشروع الـ١٤ مجال.",
                )}
              </p>
            )}
          </section>
        </>
      )}
      {tab === "words" && (
        <section className="card">
          <h2>
            {t("Recall before opening the meaning", "افتكر قبل فتح المعنى")}
          </h2>
          <p>
            {t(
              "20 original learning cards. Review is self-rated, not measured retention. Again schedules one minute; Remembered grows from one to fourteen days. This is a simple local schedule, not a validated optimum.",
              "٢٠ كارت تعلّم. المراجعة بتقييمك لنفسك، مش قياس احتفاظ. تاني بعد دقيقة، وافتكرت من يوم لأربعتاشر يوم. ده جدول محلي بسيط، مش توقيت مثالي مثبت.",
            )}
          </p>
          <label htmlFor="path-card">
            {t("Choose a phrase", "اختار عبارة")}
          </label>
          <select
            id="path-card"
            value={cardId}
            onChange={(e) => {
              setCardId(e.target.value);
              setRevealed(false);
            }}
          >
            {allTerms.map((x) => (
              <option key={x.id} value={x.id}>
                {x.term}
                {!state.cards[x.id] || state.cards[x.id].due <= now
                  ? " · " + t("due", "مستحق")
                  : ""}
              </option>
            ))}
          </select>
          <h3 dir="ltr">{card.term}</h3>
          <button className="ghost" onClick={() => setRevealed(true)}>
            {t("Show meaning and example", "اعرض المعنى والمثال")}
          </button>
          {revealed && (
            <div className="practice-model">
              <p>{card.arabic}</p>
              <p dir="ltr">{card.meaning}</p>
              <p dir="ltr">{card.example}</p>
            </div>
          )}
          <div className="row wrap">
            {[true, false].map((again) => (
              <button
                key={String(again)}
                disabled={blocked || !persist || !revealed}
                onClick={() => {
                  commit(rate(state, card.id, again, Date.now()));
                  setRevealed(false);
                  setNow(Date.now());
                  const next = allTerms.find(
                    (x) =>
                      x.id !== card.id &&
                      (!state.cards[x.id] ||
                        state.cards[x.id].due <= Date.now()),
                  );
                  if (next) setCardId(next.id);
                }}
              >
                {again ? t("Again", "تاني") : t("Remembered", "افتكرت")}
              </button>
            ))}
          </div>
          <p>
            {cardWork
              ? t("Self-reviews: ", "مراجعات ذاتية: ") +
                cardWork.reviews +
                " · " +
                t("Next due: ", "الاستحقاق التالي: ") +
                new Date(cardWork.due).toLocaleString(ar ? "ar-EG" : "en-GB")
              : t("Not reviewed yet.", "لسه ما اتراجعش.")}
          </p>
          <p>
            <Link href="/vocabulary">
              {t(
                "Open the existing vocabulary library and its cloud reviews",
                "افتح مكتبة المفردات الموجودة ومراجعتها السحابية",
              )}
            </Link>
          </p>
          <p className="muted">
            {t(
              "These path cards are separate from existing cloud vocabulary. Path cards travel only in your explicit full-path cloud copy. No background enrolment or upload.",
              "كروت المسار منفصلة عن مفردات السحابة الموجودة. بتتنقل بس ضمن النسخة السحابية الكاملة اللي تحفظها بإيدك. مفيش إضافة أو رفع في الخلفية.",
            )}
          </p>
        </section>
      )}
      {tab === "evidence" && (
        <section className="card">
          <h2>
            {t(
              "Evidence, not an invented proficiency score",
              "سجل، مش درجة مستوى مخترعة",
            )}
          </h2>
          <p>
            {t("First checked supplied choices: ", "أول مراجعة للبدائل: ")}
            {stats.firstAnswered
              ? `${stats.firstCorrect} / ${stats.firstAnswered}`
              : t("not available yet", "لسه مش متاح")}
            .{" "}
            {t(
              "Help remains allowed and recorded.",
              "المساعدة مسموحة وبتتسجل.",
            )}
          </p>
          {steps.map((step, j) => (
            <details key={step.id}>
              <summary dir="ltr">
                {step.id} · {state.steps[j].snapshots.length}{" "}
                {t("snapshots", "نسخ")}
              </summary>
              {state.steps[j].snapshots.map((snap) => (
                <article key={snap.id}>
                  <p>
                    {new Date(snap.at).toLocaleString(ar ? "ar-EG" : "en-GB")}
                  </p>
                  <p dir="ltr" className="preserve">
                    {snap.text}
                  </p>
                  <p dir="auto">{snap.reflection}</p>
                  <p className="muted">{help(snap.help)}</p>
                </article>
              ))}
            </details>
          ))}
        </section>
      )}
      <section className="card">
        <h2>{t("Saving and recovery", "الحفظ والاسترجاع")}</h2>
        <p>
          {t(
            "Auto-save is local to this account and browser. The optional cloud copy contains the whole path: drafts, snapshots, choices, help access and these vocabulary schedules. It is not automatic sync or lesson activity credit. Copy/export before sign-out or clearing storage.",
            "الحفظ التلقائي محلي للحساب والمتصفح. النسخة السحابية الاختيارية بتشمل المسار كله: المسودات والنسخ والاختيارات والمساعدة وجدول مفرداته. مش مزامنة تلقائية ولا احتساب نشاط دروس. انسخ أو صدّر قبل الخروج أو مسح التخزين.",
          )}
        </p>
        <p role="status">{notice}</p>
        <div className="row wrap">
          <button className="ghost" disabled={blocked} onClick={exportWork}>
            {t("Export this local record", "صدّر السجل المحلي")}
          </button>
          <button
            className="ghost"
            disabled={blocked}
            onClick={() => setReset(true)}
          >
            {persist
              ? t("Reset this step only", "امسح الخطوة دي فقط")
              : t(
                  "Replace unreadable local copy",
                  "استبدل النسخة المحلية غير المقروءة",
                )}
          </button>
        </div>
        {reset && (
          <div className="err">
            <p>
              {persist
                ? t(
                    "Remove this step draft, answers and snapshots only? Other steps, word schedules and cloud copy stay unchanged.",
                    "تمسح مسودة وإجابات ونسخ الخطوة دي فقط؟ باقي الخطوات وجدول المفردات والسحابة هيفضلوا.",
                  )
                : t(
                    "Replace the unreadable full local record? Export it first if you need it. Cloud copy stays unchanged.",
                    "تستبدل السجل المحلي الكامل غير المقروء؟ صدّره الأول لو محتاجه. السحابة مش هتتغير.",
                  )}
            </p>
            <button
              onClick={() => {
                const next = persist
                  ? {
                      ...state,
                      steps: state.steps.map((x, j) =>
                        i === j ? freshWork() : x,
                      ),
                    }
                  : freshPath();
                try {
                  localStorage.setItem(key, JSON.stringify(next));
                  setState(next);
                  setPersist(true);
                  setReset(false);
                  setModel(false);
                  setReview(false);
                  setTranscript(false);
                  setNotice(
                    t(
                      "Local reset saved. Cloud copy unchanged.",
                      "المسح المحلي اتحفظ. السحابة لم تتغير.",
                    ),
                  );
                } catch {
                  setNotice(
                    t(
                      "Reset failed. Original local copy was not replaced.",
                      "المسح فشل. النسخة الأصلية لم تُستبدل.",
                    ),
                  );
                }
              }}
            >
              {t("Confirm reset", "أكد المسح")}
            </button>
            <button className="ghost" onClick={() => setReset(false)}>
              {t("Cancel", "إلغاء")}
            </button>
          </div>
        )}
      </section>
      <CloudCopy
        canUse={(payload) => !!parsePath(JSON.stringify(payload.state))}
        resource={resource}
        payload={{ state }}
        disabled={blocked || !persist}
        onUse={(payload) => {
          const parsed = parsePath(JSON.stringify(payload.state));
          if (!parsed)
            throw Error(
              t(
                "Cloud format not supported. Local record unchanged.",
                "صيغة السحابة مش مدعومة. السجل المحلي لم يتغير.",
              ),
            );
          commit(parsed);
          setTranscript(false);
          setModel(false);
          setReview(false);
        }}
        renderPreview={(payload) => {
          const s = parsePath(JSON.stringify(payload.state));
          if (!s)
            return (
              <p>
                {t(
                  "Unsupported record. Do not replace your local work.",
                  "سجل غير مدعوم. ما تستبدلش شغلك المحلي.",
                )}
              </p>
            );
          return (
            <div>
              <p>
                {t("Local completed steps / cloud: ", "خطوات محلية / سحابة: ")}
                {stats.completed} / {summary(s, now).completed}
              </p>
              {steps.map((x, j) => (
                <details key={x.id}>
                  <summary dir="ltr">
                    {x.id} · {s.steps[j].snapshots.length}{" "}
                    {t("snapshots", "نسخ")}
                  </summary>
                  <h4>{t("Local editable draft", "المسودة المحلية")}</h4>
                  <p dir="ltr" className="preserve">
                    {state.steps[j].text || "—"}
                  </p>
                  <h4>{t("Cloud editable draft", "مسودة السحابة")}</h4>
                  <p dir="ltr" className="preserve">
                    {s.steps[j].text || "—"}
                  </p>
                </details>
              ))}
              <p>
                {t(
                  "Using this copy also replaces the displayed choice history, snapshots and word schedules. Your previous full local copy is kept as the recoverable backup.",
                  "استخدام النسخة بيستبدل كمان تاريخ الاختيارات والنسخ وجدول المفردات. نسختك المحلية الكاملة السابقة بتفضل احتياطية للاسترجاع.",
                )}
              </p>
            </div>
          );
        }}
      />
      <footer className="card">
        <p>{b(p.disclaimer)}</p>
        <details>
          <summary>
            {t("Language references and boundaries", "مراجع اللغة وحدودها")}
          </summary>
          <p>
            {t(
              "These references inform language explanations, not validation of this course or its fictional technical decisions.",
              "المراجع دي لتفسير اللغة، مش اعتماد للمنهج أو القرارات الفنية الخيالية.",
            )}
          </p>
          {p.sources.map((x) => (
            <p key={x.url}>
              <a href={x.url} target="_blank" rel="noreferrer">
                {x.title}
              </a>
            </p>
          ))}
        </details>
      </footer>
    </div>
  );
}
