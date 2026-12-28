"use client";
import { useEffect, useState } from "react";
import {
  CoachModule,
  CoachState,
  freshCoach,
  parseCoach,
  coachStorageKey,
  choiceFits,
  updateCoach,
} from "@/lib/sentenceCoach";

type Props = {
  module: CoachModule;
  owner: string;
  ar: boolean;
  locked: boolean;
  busy: boolean;
  onExample: () => void;
};
/** Separate local workshop state. Never changes a queued save or uploads a rewrite. */
export default function SentenceCoach({
  module: m,
  owner,
  ar,
  locked,
  busy,
  onExample,
}: Props) {
  const [state, setState] = useState<CoachState>(() => freshCoach(m));
  const [ready, setReady] = useState(false);
  const [open, setOpen] = useState(false),
    [dirty, setDirty] = useState(false),
    [persist, setPersist] = useState(true),
    [confirmClear, setConfirmClear] = useState(false),
    [storageError, setStorageError] = useState("");
  const key = coachStorageKey(owner, m.id),
    c = m.cases[state.index],
    a = state.cases[state.index],
    fits = choiceFits(c, a),
    selected = c.options.find((x) => x.id === a.choice);
  useEffect(() => {
    if (!key) return;
    try {
      const raw = localStorage.getItem(key);
      if (raw) {
        const saved = parseCoach(raw, m);
        if (saved) setState(saved);
        else {
          setPersist(false);
          setStorageError(
            ar
              ? "نسخة التدريب القديمة ما اتفتحتش، وسيبتها زي ما هي. العمل الجديد مؤقت لحد ما تختار بدء نسخة جديدة."
              : "The saved workshop could not be opened and was kept unchanged. New work is temporary until you choose Start a new copy.",
          );
        }
      }
    } catch {
      setPersist(false);
      setStorageError(
        ar
          ? "تخزين المتصفح مش متاح. العمل في الجلسة دي بس."
          : "Browser storage is unavailable. Work lasts only in this session.",
      );
    }
    setReady(true);
  }, [key]);
  useEffect(() => {
    if (!ready || !dirty || !persist || !key) return;
    try {
      localStorage.setItem(key, JSON.stringify(state));
      setDirty(false);
    } catch {
      setStorageError(
        ar
          ? "الحفظ المحلي فشل. انسخ صياغتك قبل الخروج."
          : "Local saving failed. Copy your rewrite before leaving.",
      );
    }
  }, [state, ready, dirty, persist, key, ar]);
  useEffect(() => {
    if (open && a.compared && !locked) onExample();
  }, [open, a.compared, locked]);
  const change = (v: Partial<typeof a>) => {
    setState((x) => updateCoach(x, v));
    setDirty(true);
  };
  const disabled = busy || !ready;
  return (
    <section
      className="card sentence-coach"
      aria-labelledby="sentence-coach-heading"
    >
      <p className="eyebrow">
        {ar
          ? "ورشة الجملة / ممارسة موجهة"
          : "SENTENCE WORKSHOP / GUIDED PRACTICE"}
      </p>
      <h2 id="sentence-coach-heading">
        {ar
          ? "صلّح المعنى قبل ما تطوّل الرسالة"
          : "Repair the meaning before making the message longer"}
      </h2>
      <p>
        {ar
          ? "اختار سبب المشكلة، اكتب صياغتك، وبعدها قارن بمثال وجرب حالة مختلفة. تقييم الاختيار هنا خاص بالبدائل المكتوبة، مش درجة لكتابتك الحرة."
          : "Identify the problem, write your rewrite, then compare an example and try another case. Choice feedback applies only to the supplied options, not the quality of your free writing."}
      </p>
      <details>
        <summary>
          {ar ? "عن الحفظ وحدود التدريب" : "Local work and limits"}
        </summary>
        <p className="muted">
          {ar
            ? "الورشة منفصلة عن سجل الدرس ومسودته. الشغل محلي لهذا الحساب على المتصفح، ومش بيتزامن أو يرفع نشاطك ومستواك. الحالات خيالية ومختلفة عن مهمة الدرس؛ ما تنقلش أسماءها وأرقامها لمسودتك."
            : "This workshop is separate from the lesson draft and history. Work is local to this account in this browser, not synced or counted toward activity or level. Its fictional cases differ from the lesson task; do not copy their names or figures into your draft."}
        </p>
      </details>
      {locked ? (
        <p role="status">
          {ar
            ? "في مرحلة الحالة الجديدة، الورشة والأمثلة بتظهر بعد حفظ أول مسودة سحابية. تقدر تكتب مسودتك المحلية دلوقتي."
            : "In a fresh-case stage, the workshop and examples open after its first cloud draft save. You can draft locally now."}
        </p>
      ) : (
        <>
          <button
            className="ghost"
            disabled={disabled || !owner}
            aria-expanded={open}
            onClick={() => setOpen((x) => !x)}
          >
            {open
              ? ar
                ? "اقفل الورشة"
                : "Close workshop"
              : ar
                ? "افتح ورشة الجملة"
                : "Open sentence workshop"}
          </button>
          {open && (
            <div className="coach-body">
              <h3>{ar ? m.title_ar : m.title}</h3>
              <p>{ar ? m.goal_ar : m.goal}</p>
              <p>
                {ar
                  ? `حالة ${state.index + 1} من ${m.cases.length} · مش نسبة إتقان`
                  : `Case ${state.index + 1} / ${m.cases.length} · not a mastery score`}
              </p>
              <h4>{ar ? "السجل الخيالي" : "Fictional record"}</h4>
              <blockquote dir="ltr">{c.record}</blockquote>
              <h4>{ar ? "الجملة اللي محتاجة إصلاح" : "Sentence to repair"}</h4>
              <p className="coach-review" dir="ltr">
                {c.review}
              </p>
              <fieldset disabled={disabled}>
                <legend>
                  {ar
                    ? "إيه المشكلة الأساسية هنا؟"
                    : "What is the main problem here?"}
                </legend>
                {c.options.map((o) => (
                  <label className="coach-option" key={o.id}>
                    <input
                      type="radio"
                      name="coach-reason"
                      checked={a.choice === o.id}
                      onChange={() =>
                        change({
                          choice: o.id,
                          checked: false,
                          compared: false,
                        })
                      }
                    />
                    <span>
                      <span dir="ltr">{o.text}</span>
                      {ar && (
                        <span className="practice-detail">{o.text_ar}</span>
                      )}
                    </span>
                  </label>
                ))}
              </fieldset>
              <button
                disabled={disabled || !a.choice}
                onClick={() =>
                  change({ checked: true, first: a.first || a.choice })
                }
              >
                {ar ? "راجع اختياري" : "Check my choice"}
              </button>
              {a.checked && selected && (
                <div role="status" className="coach-feedback">
                  <strong>
                    {fits
                      ? ar
                        ? "السبب ده مناسب للحالة."
                        : "This reason fits the case."
                      : ar
                        ? "راجع السبب ده وجرب تاني."
                        : "Review this reason and try again."}
                  </strong>
                  <p dir="ltr">{selected.feedback}</p>
                  {ar && <p>{selected.feedback_ar}</p>}
                </div>
              )}
              {a.first && (
                <p className="muted">
                  {c.options.find((o) => o.id === a.first)?.correct
                    ? ar
                      ? "أول اختيار اتراجع كان مناسب للبدائل دي. ده مش تقييم عام."
                      : "Your first checked choice fit these options. This is not a general assessment."
                    : ar
                      ? "أول اختيار اتراجع احتاج مراجعة. التعديل بعد المساعدة جزء من التدريب، مش نجاح مستقل."
                      : "Your first checked choice needed review. A correction after help is practice, not independent success."}
                </p>
              )}
              <label htmlFor="coach-rewrite">
                {ar
                  ? "اكتب إصلاحك بالإنجليزي قبل ما تشوف المثال"
                  : "Write your English repair before seeing the example"}
              </label>
              <p dir="ltr">{c.rewrite_prompt}</p>
              <textarea
                id="coach-rewrite"
                dir="ltr"
                maxLength={1000}
                rows={4}
                disabled={disabled}
                value={a.rewrite}
                onChange={(e) =>
                  change({ rewrite: e.target.value, compared: false })
                }
              />
              <button
                className="ghost"
                disabled={disabled || !fits || a.rewrite.trim().length < 10}
                onClick={() => change({ compared: true })}
              >
                {ar ? "قارن إصلاحي بمثال" : "Compare my repair with an example"}
              </button>
              {!a.compared && (
                <p className="muted">
                  {ar
                    ? "راجع سبب المشكلة واكتب جملة فعلية الأول. اختلاف صياغتك عن المثال مش معناه إنها غلط."
                    : "Check a fitting reason and write a real sentence first. Wording different from the example is not automatically wrong."}
                </p>
              )}
              {a.compared && (
                <div className="practice-model">
                  <h4>
                    {ar
                      ? "مثال للمقارنة، مش تصحيح آلي لنصك"
                      : "Example for comparison, not an automatic grade of your text"}
                  </h4>
                  <p dir="ltr">{c.model}</p>
                  <p dir="ltr">{c.explanation}</p>
                  {ar && <p>{c.explanation_ar}</p>}
                  <strong dir="ltr">{c.focus}</strong>
                  {ar && <p>{c.focus_ar}</p>}
                  <p>
                    {ar
                      ? "ارجع لصياغتك: هل حافظت على الأرقام والنطاق والزمن والحدود؟ حدد بنفسك عبارة واحدة تصلحها، أو سجل نقطة لسه مش متأكد منها."
                      : "Return to your rewrite: did you preserve the figures, scope, timing and limits? Choose one phrase to revise yourself, or note something you are still unsure about."}
                  </p>
                </div>
              )}
              <div className="row wrap">
                {state.index > 0 && (
                  <button
                    className="ghost"
                    disabled={disabled}
                    onClick={() => {
                      setState((x) => ({ ...x, index: x.index - 1 }));
                      setDirty(true);
                    }}
                  >
                    {ar ? "ارجع للحالة السابقة" : "Previous case"}
                  </button>
                )}
                {state.index < m.cases.length - 1 && (
                  <button
                    disabled={disabled || !a.compared}
                    onClick={() => {
                      setState((x) => ({ ...x, index: x.index + 1 }));
                      setDirty(true);
                    }}
                  >
                    {ar ? "جرب حالة مختلفة" : "Try another case"}
                  </button>
                )}
              </div>
              {a.compared && state.index === m.cases.length - 1 && (
                <p>
                  {ar
                    ? "راجعت الحالتين بمساعدة. دي مش شهادة إتقان. ارجع لمهمة الدرس وطبق نفس المراجعة على وقائعها هي."
                    : "You have compared both cases with support. This is not mastery certification. Return to the lesson task and apply the same review to its own facts."}
                </p>
              )}
              <p>
                <a href="#practice-draft">
                  {ar
                    ? "ارجع لمسودة الدرس من غير نقل نص تلقائي"
                    : "Return to the lesson draft without inserting text"}
                </a>
              </p>
              <button
                className="ghost"
                disabled={disabled}
                onClick={() => setConfirmClear(true)}
              >
                {persist
                  ? ar
                    ? "امسح شغل الورشة دي فقط"
                    : "Clear this workshop only"
                  : ar
                    ? "ابدأ نسخة جديدة"
                    : "Start a new copy"}
              </button>
              {confirmClear && (
                <div
                  className="coach-feedback"
                  role="group"
                  aria-label={
                    ar ? "تأكيد مسح الورشة" : "Confirm workshop reset"
                  }
                >
                  <p>
                    {ar
                      ? "ده يمسح اختيارات وصياغات الورشة المحلية للوحدة دي بس. مسودة الدرس والسحابة وباقي البيانات مش هيتغيروا."
                      : "This clears only this module workshop choices and rewrites in this browser. Lesson drafts, cloud attempts and other data will not change."}
                  </p>
                  <button
                    disabled={disabled}
                    onClick={() => {
                      setState(freshCoach(m));
                      setPersist(true);
                      setDirty(true);
                      setStorageError("");
                      setConfirmClear(false);
                    }}
                  >
                    {ar ? "امسح الورشة" : "Clear workshop"}
                  </button>
                  <button
                    className="ghost"
                    onClick={() => setConfirmClear(false)}
                  >
                    {ar ? "إلغاء" : "Cancel"}
                  </button>
                </div>
              )}
            </div>
          )}
        </>
      )}
      {storageError && (
        <p className="err" role="status">
          {storageError}
        </p>
      )}
    </section>
  );
}
