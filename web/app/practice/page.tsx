"use client";
import ToolWorkspace from "@/components/ToolWorkspace";
import { useEffect, useRef, useState } from "react";
import Link from "next/link";
import Shell from "@/components/Shell";
import CloudCopy from "@/components/CloudCopy";
import Speak from "@/components/Speak";
import SentenceCoach from "@/components/SentenceCoach";
import { sentenceCoach } from "@/lib/sentenceCoach";
import { useI18n } from "@/lib/i18n";
import { supabase } from "@/lib/supabase";
import { api } from "@/lib/api";
import { practiceCatalog, checkPractice } from "@/lib/practice";

type Saved = {
  id: string;
  client_id: string;
  unit_id: string;
  stage: string;
  text: string;
  reflection: string;
  created_at: string;
  baseline_client_id?: string;
  model_exposure?: string;
  first_draft?: {
    client_id: string;
    text: string;
    checks: any;
    model_exposure: string;
  };
  comparison?: {
    comparable_features: boolean;
    first_word_count: number;
    revised_word_count: number;
    feature_changes: {
      id: string;
      label: string;
      before: boolean;
      after: boolean;
    }[];
  };
  checks: ReturnType<typeof checkPractice>;
};
export default function Practice() {
  const { lang } = useI18n(),
    ar = lang === "ar";
  const [unitId, setUnit] = useState(practiceCatalog.units[0].id),
    [owner, setOwner] = useState("");
  const u = practiceCatalog.units.find((x) => x.id === unitId)!;
  const [text, setText] = useState(""),
    [answers, setAnswers] = useState<Record<string, string>>({}),
    [reflection, setReflection] = useState("");
  const [checked, setChecked] = useState<ReturnType<
      typeof checkPractice
    > | null>(null),
    [showModel, setModel] = useState(false);
  const [history, setHistory] = useState<Saved[]>([]),
    [stage, setStage] = useState("first"),
    [baseline, setBaseline] = useState("");
  const [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    [historyError, setHistoryError] = useState(""),
    [notice, setNotice] = useState(""),
    [draftReady, setDraftReady] = useState(false),
    [draftFor, setDraftFor] = useState("");
  const [confirmClear, setConfirmClear] = useState(false);
  const [exposure, setExposure] = useState("unknown"),
    [summary, setSummary] = useState<any>(null),
    [summaryError, setSummaryError] = useState("");
  const pending = useRef<{ signature: string; id: string } | null>(null);
  const lastSaved = useRef("");
  useEffect(() => {
    supabase()
      .auth.getSession()
      .then(({ data }) => setOwner(data.session?.user.id || ""));
  }, []);
  useEffect(() => {
    setDraftReady(false);
    setConfirmClear(false);
    setChecked(null);
    setModel(false);
    setNotice("");
    setError("");
    setHistory([]);
    setBaseline("");
    setStage("first");
    pending.current = null;
    lastSaved.current = "";
    if (!owner) return;
    try {
      const d = JSON.parse(
        localStorage.getItem(`practice05:${owner}:${unitId}`) || "{}",
      );
      setText(d.text || "");
      setExposure(
        ["opened_before_save", "not_opened_in_session", "unknown"].includes(
          d.model_exposure,
        )
          ? d.model_exposure
          : d.text
            ? "unknown"
            : "not_opened_in_session",
      );
      setAnswers(d.answers || {});
      setReflection(d.reflection || "");
      pending.current = d.pending || null;
    } catch {
      setText("");
      setAnswers({});
      setReflection("");
    }
    setDraftFor(`${owner}:${unitId}`);
    setDraftReady(true);
    let active = true;
    setHistoryError("");
    api<any>("/practice/summary")
      .then((d) => {
        if (active) {
          setSummary(d);
          setSummaryError("");
        }
      })
      .catch(() => {
        if (active) {
          setSummary(null);
          setSummaryError(
            ar
              ? "ملخص النشاط غير متاح حاليا، مش صفر."
              : "Activity summary unavailable, not zero.",
          );
        }
      });
    api<{ attempts: Saved[] }>(
      `/practice/attempts?unit_id=${encodeURIComponent(unitId)}`,
    )
      .then((d) => {
        if (active) setHistory(d.attempts);
      })
      .catch((e) => {
        if (active)
          setHistoryError(
            e.status === 404
              ? ar
                ? "تحديث الحفظ السحابي لم يصبح جاهزا بعد. التدريب المحلي متاح."
                : "The cloud update is not ready yet. Local study remains available."
              : e.message,
          );
      });
    return () => {
      active = false;
    };
  }, [owner, unitId, ar]);
  useEffect(() => {
    if (owner && draftReady && draftFor === `${owner}:${unitId}`) {
      try {
        localStorage.setItem(
          `practice05:${owner}:${unitId}`,
          JSON.stringify({
            text,
            answers,
            reflection,
            model_exposure: exposure,
            pending: pending.current,
          }),
        );
      } catch {
        setNotice(
          ar
            ? "تعذر حفظ المسودة على هذا الجهاز. انسخها قبل الخروج."
            : "Could not save the local draft. Copy it before leaving.",
        );
      }
    }
  }, [
    text,
    answers,
    reflection,
    exposure,
    owner,
    unitId,
    draftReady,
    draftFor,
    ar,
  ]);
  async function save() {
    setBusy(true);
    setError("");
    setNotice("");
    let body: any = {
      unit_id: unitId,
      stage,
      text,
      answers,
      reflection,
      baseline_client_id: stage === "revised" ? baseline : null,
      model_exposure: exposure,
      content_version: "content_version" in u ? u.content_version : "0.5.0",
      rubric_version:
        "rubric_version" in u ? u.rubric_version : "0.5.0-features",
    };
    const baseKeys = [
      "unit_id",
      "stage",
      "text",
      "answers",
      "reflection",
      "baseline_client_id",
    ];
    const baseSignature = JSON.stringify(baseKeys.map((k) => body[k]));
    if (pending.current) {
      try {
        const original = JSON.parse(pending.current.signature);
        if (
          baseKeys.every(
            (k) => JSON.stringify(original[k]) === JSON.stringify(body[k]),
          )
        )
          body = original;
      } catch {}
    }
    const signature = JSON.stringify(body);
    if (lastSaved.current === baseSignature) {
      setBusy(false);
      return;
    }
    if (pending.current?.signature !== signature)
      pending.current = { signature, id: crypto.randomUUID() };
    try {
      localStorage.setItem(
        `practice05:${owner}:${unitId}`,
        JSON.stringify({
          text,
          answers,
          reflection,
          model_exposure: exposure,
          pending: pending.current,
        }),
      );
    } catch {}
    try {
      const { data } = await supabase().auth.getSession();
      if (data.session?.user.id !== owner)
        throw new Error("Account changed. Reload before saving.");
      const result = await api<Saved>("/practice/attempts", {
        body: { ...body, client_id: pending.current.id },
      });
      setHistory((h) => [result, ...h.filter((x) => x.id !== result.id)]);
      setChecked(result.checks);
      lastSaved.current = baseSignature;
      pending.current = null;
      setHistoryError("");
      api<any>("/practice/summary")
        .then(setSummary)
        .catch(() => setSummary(null));
      setNotice(
        ar
          ? "اتحفظت في حسابك. ده سجل تدريب، مش إثبات إتقان أو درجة CEFR."
          : "Saved to your account. This is a practice record, not mastery evidence or a CEFR score.",
      );
    } catch (e: any) {
      setError(e.message);
      setNotice(
        e.status === 422 || e.status === 409
          ? ar
            ? "الحفظ ما تمش. اتبع السبب الموضح فوق؛ المسودة المحلية ما اتغيرتش."
            : "Not saved. Follow the reason above; your local draft is unchanged."
          : ar
            ? "المسودة على الجهاز فقط. جرب الحفظ لما يرجع الاتصال."
            : "The draft is local only. Try Save when connected.",
      );
    } finally {
      setBusy(false);
    }
  }
  function clear() {
    setText("");
    setAnswers({});
    setReflection("");
    setChecked(null);
    setNotice("");
    pending.current = null;
    lastSaved.current = "";
    setConfirmClear(false);
  }
  const transfer = "step" in u && u.step === "transfer";
  const firstDrafts = history.filter((x) => x.stage === "first");
  const hasSavedFirst =
    firstDrafts.length > 0 ||
    history.some((h) => !!h.first_draft) ||
    summary?.task_activity?.some(
      (t: any) => t.unit_id === unitId && t.first_drafts > 0,
    );
  const candidates = history
    .flatMap((h) =>
      h.stage === "first"
        ? [
            {
              client_id: h.client_id,
              text: h.text,
              checks: h.checks,
              date: h.created_at,
            },
          ]
        : h.first_draft
          ? [{ ...h.first_draft, date: "" }]
          : [],
    )
    .filter(
      (h, i, all) => all.findIndex((x) => x.client_id === h.client_id) === i,
    );
  const coach = sentenceCoach.modules.find((x) => x.id === u.module_id);
  return (
    <Shell>
      <ToolWorkspace kind="studio">
        <Link className="path-home-entry" href="/practice/systems">
          <p className="eyebrow">AUDIT → RESPONSE → IMPROVEMENT → REVIEW</p>
          <h2>
            {ar
              ? "من ملاحظة التدقيق لمراجعة التحسين"
              : "From audit finding to improvement review"}
          </h2>
          <p>
            {ar
              ? "رد بالدليل على التدقيق، واكتب الرد، واقترح تحسين وراجعه بالبيانات في ثلاث حالات."
              : "Answer an audit with evidence, write the response, propose an improvement and review it with data, in three cases."}
          </p>
        </Link>
        <Link className="path-home-entry" href="/practice/handoff">
          <p className="eyebrow">OQC → REPORT → MEETING → HANDOFF</p>
          <h2>
            {ar
              ? "من فحص الشحن النهائي لتسليم العميل"
              : "From outgoing inspection to customer handoff"}
          </h2>
          <p>
            {ar
              ? "اكتب التقرير، واعرضه وصححه في الاجتماع، واتفق على الإجراء وسلّم النتيجة في ثلاث حالات مختلفة."
              : "Report, present, correct, agree and hand off the result in three different cases."}
          </p>
        </Link>
        <Link className="path-home-entry" href="/practice/investigation">
          <p className="eyebrow">EVIDENCE → ACTION → REVIEW</p>
          <h2>
            {ar
              ? "من التحقيق لمراجعة الإجراء التصحيحي"
              : "From investigation to corrective-action review"}
          </h2>
          <p>
            {ar
              ? "قارن الأدلة، وافصل حالات التنفيذ، وراجع الفاعلية في ثلاث حالات مختلفة."
              : "Compare evidence, track implementation and review effectiveness in three different cases."}
          </p>
        </Link>
        <Link className="path-home-entry" href="/practice/inspection">
          <p className="eyebrow">IQC → NCR → SUPPLIER → EMAIL</p>
          <h2>
            {ar
              ? "مسار كامل من الفحص لمتابعة المورد"
              : "A complete inspection-to-supplier practice path"}
          </h2>
          <p>
            {ar
              ? "٣ سلاسل مترابطة: شرح واستماع وكتابة ومراجعة ومفردات."
              : "Three connected chains: language, listening, writing, revision and vocabulary."}
          </p>
        </Link>
        <div className="practice-studio">
          <header>
            <p className="eyebrow">AZVERBA / PRACTICE STUDIO</p>
            <h1>
              {ar
                ? "من المعلومة لرسالة تقدر تراجعها"
                : "From a record to a reviewable message"}
            </h1>
            <p>
              {ar
                ? "اتعلّم، استرجع الوقائع، اكتب، وبعدين راجع صياغتك. ستة دروس انتقالية ومسار كتابة B1/B2 من أربع وحدات مترابطة، مش كورس كامل لكل مستوى."
                : "Learn, recall the facts, draft and revise. Six bridge lessons plus a linked four-module B1/B2 writing strand. Not a complete course at each level."}
            </p>
          </header>
          <section className="card">
            <p className="eyebrow">LISTEN → RECONCILE → REPORT</p>
            <h2>
              {ar
                ? "تحليل الفشل: اسمع التصحيح واكتب التقرير"
                : "Failure analysis: listen, reconcile and report"}
            </h2>
            <p>
              {ar
                ? "وحدة مترابطة بسجلات مختلفة، ومسودة ومراجعة محليتين. مش متزامنة أو تقييم مستوى."
                : "A connected unit with different records, local first drafts and revisions. Not synced or level-graded."}
            </p>
            <Link href="/practice/failure-analysis">
              {ar ? "افتح وحدة تحليل الفشل" : "Open the Failure Analysis unit"}
            </Link>
          </section>
          <div className="card">
            <details open={!u.module_id}>
              <summary>
                {ar
                  ? "ستة أهداف انتقالية A1-C2"
                  : "Six bridge study targets A1-C2"}
              </summary>
              <div
                className="practice-levels"
                role="group"
                aria-label={
                  ar ? "هدف التدريب اللغوي" : "Editorial language target"
                }
              >
                {practiceCatalog.units
                  .filter((x) => !("module_id" in x))
                  .map((x) => (
                    <button
                      key={x.id}
                      className={x.id === unitId ? "" : "ghost"}
                      aria-pressed={x.id === unitId}
                      disabled={busy}
                      onClick={() => setUnit(x.id)}
                    >
                      {x.level}
                    </button>
                  ))}
              </div>
            </details>
            <label htmlFor="writing-strand">
              {ar
                ? "مسار الكتابة المترابط B1/B2"
                : "Linked B1/B2 writing strand"}
            </label>
            <select
              id="writing-strand"
              value={"module_id" in u ? unitId : ""}
              disabled={busy}
              onChange={(e) => {
                if (e.target.value) setUnit(e.target.value);
              }}
            >
              <option value="">
                {ar ? "اختار مرحلة في المسار" : "Choose a strand stage"}
              </option>
              {practiceCatalog.units
                .filter((x) => "module_id" in x)
                .map((x) => (
                  <option key={x.id} value={x.id}>
                    {ar ? x.title_ar : x.title}
                  </option>
                ))}
            </select>
            {"requires_unit_id" in u && u.requires_unit_id && (
              <p className="muted">
                {ar
                  ? "الحفظ محتاج مسودة المرحلة السابقة، ومراجعتها قبل الحالة الجديدة. القراءة والكتابة المحلية متاحة."
                  : "Saving requires the preceding stage first draft, or its revision before a fresh case. Reading and local drafting remain available."}
              </p>
            )}
            <p className="muted">
              {ar
                ? "أهداف تحريرية، مش تقييم لمستواك. الاستماع اختياري."
                : "Editorial targets, not an assessed level. Audio is optional."}
            </p>
          </div>

          <section className="card">
            <p className="eyebrow">
              01 / {ar ? "افهم السجل" : "UNDERSTAND THE RECORD"}
            </p>
            <h2 dir="ltr">{u.title}</h2>
            {ar && <h3>{u.title_ar}</h3>}
            <p dir="ltr">{u.objective}</p>
            {ar && <p>{u.objective_ar}</p>}
            <blockquote dir="ltr">{u.record}</blockquote>
            {ar && <p>{u.record_ar}</p>}
            <Speak text={u.record} />
            <p className="muted">
              {ar
                ? "كل الأسماء والأرقام هنا خيالية للتدريب."
                : "All names and figures in this lesson are fictional."}
            </p>
            {"concept" in u && (
              <>
                <h3>{ar ? "الفكرة والمفردات" : "Concept and vocabulary"}</h3>
                <p dir="ltr">{u.concept}</p>
                {ar && <p>{u.concept_ar}</p>}
                <dl>
                  {u.vocabulary?.map((v, i) => (
                    <div key={i}>
                      <dt dir="ltr">
                        <strong>{v[0]}</strong>
                      </dt>
                      <dd>
                        <span dir="ltr">{v[2]}</span>
                        {ar && <span> · {v[1]}</span>}
                      </dd>
                    </div>
                  ))}
                </dl>
                <details>
                  <summary>
                    {ar ? "نص حوار الاستماع" : "Listening dialogue script"}
                  </summary>
                  {u.listening_script?.map((t, i) => (
                    <p key={i} dir="ltr">
                      <strong>{t.speaker}: </strong>
                      {t.text}
                    </p>
                  ))}
                </details>
              </>
            )}
            {u.grammar.map((g, i) => (
              <div className="practice-explanation" key={i}>
                <h3 dir="ltr">{g[0]}</h3>
                <p dir="ltr">{g[1]}</p>
                {ar && <p>{g[2]}</p>}
              </div>
            ))}
            <h3>{ar ? "أمثلة في السياق" : "Examples in context"}</h3>
            <ul dir="ltr">
              {u.examples.map((e) => (
                <li key={e}>{e}</li>
              ))}
            </ul>
            <details>
              <summary>
                {ar ? "خطأ شائع وحدوده" : "A common mistake and its limit"}
              </summary>
              <p dir="ltr">{u.mistake[0]}</p>
              <p dir="ltr">
                <strong>{u.mistake[1]}</strong>
              </p>
              <p dir="ltr">{u.mistake[2]}</p>
            </details>
          </section>
          {coach && (
            <SentenceCoach
              key={`${owner}:${unitId}`}
              module={coach}
              owner={owner}
              ar={ar}
              locked={transfer && !hasSavedFirst}
              busy={busy}
              onExample={() => setExposure("opened_before_save")}
            />
          )}
          <section className="card">
            <p className="eyebrow">
              02 / {ar ? "استرجع الدليل" : "RECALL THE EVIDENCE"}
            </p>
            <h2>
              {ar ? "ارجع للسجل، مش للتخمين" : "Use the record, not a guess"}
            </h2>
            <div className="practice-questions">
              {u.questions.map((q, i) => (
                <label key={`${unitId}:${i}`}>
                  <span dir="ltr">{q[0]}</span>
                  <input
                    dir="ltr"
                    maxLength={120}
                    value={answers[i] || ""}
                    disabled={busy}
                    onChange={(e) => {
                      setAnswers((a) => ({ ...a, [i]: e.target.value }));
                      setChecked(null);
                    }}
                  />
                  {checked && (
                    <small dir={ar ? "rtl" : "ltr"}>
                      {checked.retrieval[i].detected
                        ? ar
                          ? "العبارة المحددة موجودة. "
                          : "Expected answer detected. "
                        : ar
                          ? "راجع إجابتك. "
                          : "Review your answer. "}
                      {ar
                        ? checked.retrieval[i].explanation_ar
                        : checked.retrieval[i].explanation}
                    </small>
                  )}
                </label>
              ))}
            </div>
          </section>
          <section className="card">
            <p className="eyebrow">
              03 / {ar ? "اكتب ثم راجع" : "DRAFT, THEN REVISE"}
            </p>
            <h2>
              {ar
                ? "حوّل الوقائع لرسالة مفيدة"
                : "Turn the facts into a useful message"}
            </h2>
            <p dir="ltr">{u.task}</p>
            {ar && <p>{u.task_ar}</p>}
            <label htmlFor="practice-draft">
              {ar
                ? "مسودتك بالإنجليزي، ببيانات خيالية فقط"
                : "Your English draft, fictional data only"}
            </label>
            <textarea
              id="practice-draft"
              dir="ltr"
              maxLength={6000}
              rows={10}
              disabled={busy}
              value={text}
              onChange={(e) => {
                setText(e.target.value);
                setChecked(null);
                setNotice("");
              }}
            />
            <p className="muted">
              {ar
                ? "المسودة على هذا المتصفح فقط. فحص السمات محلي. النص لا يُرفع لحسابك إلا لما تضغط زر الحفظ."
                : "The draft stays in this browser. Feature checks run locally. Text goes to your account only when you press Save."}
            </p>
            <div className="row wrap">
              <button
                disabled={busy}
                onClick={() => setChecked(checkPractice(u, text, answers))}
              >
                {ar ? "افحص السمات محليا" : "Check features locally"}
              </button>
              <button
                className="ghost"
                disabled={transfer && !hasSavedFirst}
                onClick={() => {
                  setModel((x) => !x);
                  setExposure("opened_before_save");
                }}
                aria-expanded={showModel}
              >
                {ar ? "قارن بنموذج مشروح" : "Compare an annotated model"}
              </button>
            </div>
            {checked && (
              <div className="practice-results" aria-live="polite">
                <h3>
                  {ar
                    ? "سمات اتوجدت، مش درجة لغة"
                    : "Detected features, not a language grade"}
                </h3>
                <p>
                  {checked.word_count} {ar ? "كلمة" : "words"}
                </p>
                <ul dir="ltr">
                  {checked.checks.map((c) => (
                    <li key={c.id}>
                      <strong>{c.detected ? "Detected" : "Review"}: </strong>
                      {c.label}
                      <small className="practice-detail">{c.detail}</small>
                    </li>
                  ))}
                </ul>
                <p className="muted">
                  {ar
                    ? "وجود كلمة أو رقم مش معناه إن الجملة صحيحة أو المعنى سليم. الفحص لا يقيّم القواعد أو النفي أو الحقيقة."
                    : "A token appearing does not prove that the sentence or meaning is correct. These checks do not evaluate grammar, negation or factual truth."}
                </p>
              </div>
            )}
            {transfer && !hasSavedFirst && (
              <p className="muted">
                {ar
                  ? "نموذج الحالة الجديدة بيظهر بعد حفظ مسودة أولى. دي ممارسة غير معتمدة، مش امتحان مؤمّن."
                  : "The fresh-case model unlocks after a cloud first-draft save. Informal practice, not a secure examination."}
              </p>
            )}
            <p className="muted">
              {ar
                ? "تعرض النموذج مسجل من حالة الجلسة، مش إثبات إن الإجابة بدون مساعدة."
                : "Model exposure is client-reported session state, not proof of an unaided response."}
            </p>
            {showModel && (
              <div className="practice-model">
                <h3>
                  {ar
                    ? "صياغة ممكنة، مش الإجابة الوحيدة"
                    : "One possible response, not the only answer"}
                </h3>
                <p className="preserve" dir="ltr">
                  {u.model}
                </p>
                <ul dir="ltr">
                  {u.annotate.map((a) => (
                    <li key={a}>{a}</li>
                  ))}
                </ul>
              </div>
            )}
            <p>{ar ? u.revision_prompt_ar : u.revision_prompt}</p>
            <label htmlFor="practice-stage">
              {ar ? "نوع الحفظ" : "Save as"}
            </label>
            <select
              id="practice-stage"
              value={stage}
              disabled={busy}
              onChange={(e) => {
                setStage(e.target.value);
                setNotice("");
              }}
            >
              <option value="first">{ar ? "مسودة أولى" : "First draft"}</option>
              <option value="revised">
                {ar
                  ? "مراجعة لمسودة محفوظة"
                  : "Revision of a saved first draft"}
              </option>
            </select>
            {stage === "revised" && (
              <label>
                {ar
                  ? "اختار المسودة الأولى من حسابك"
                  : "Choose the first draft in your account"}
                <select
                  value={baseline}
                  disabled={busy}
                  onChange={(e) => setBaseline(e.target.value)}
                >
                  <option value="">
                    {ar ? "اختار مسودة" : "Select a first draft"}
                  </option>
                  {candidates.map((h) => (
                    <option value={h.client_id} key={h.client_id}>
                      {h.date
                        ? new Date(h.date).toLocaleString(
                            ar ? "ar-EG" : "en-GB",
                          )
                        : ar
                          ? "مسودة محفوظة"
                          : "Saved first draft"}{" "}
                      / {h.checks.word_count} words
                    </option>
                  ))}
                </select>
              </label>
            )}
            <label htmlFor="practice-reflection">
              {ar
                ? "إيه اللي غيّرته وإيه اللي لسه محتاج مراجعة؟"
                : "What did you change, and what still needs review?"}
            </label>
            <textarea
              id="practice-reflection"
              rows={3}
              dir="auto"
              maxLength={1000}
              disabled={busy}
              value={reflection}
              onChange={(e) => {
                setReflection(e.target.value);
                setNotice("");
              }}
            />
            <div className="row wrap">
              <button
                disabled={
                  busy ||
                  !owner ||
                  text.trim().length < 10 ||
                  (stage === "revised" &&
                    (!baseline || reflection.trim().length < 5))
                }
                onClick={save}
              >
                {busy
                  ? ar
                    ? "جارٍ الحفظ"
                    : "Saving"
                  : ar
                    ? "احفظ النص في حسابي"
                    : "Save text to my account"}
              </button>
              <button
                className="ghost"
                disabled={busy}
                onClick={() => setConfirmClear(true)}
              >
                {ar ? "امسح المسودة المحلية" : "Clear local draft"}
              </button>
            </div>
            {confirmClear && (
              <div
                className="coach-feedback"
                role="group"
                aria-label={ar ? "تأكيد مسح المسودة" : "Confirm draft clear"}
              >
                <p>
                  {ar
                    ? "تمسح المسودة المحلية وأسئلة الاسترجاع؟ المحاولات السحابية والنسخ الاحتياطية هتفضل زي ما هي. الورشة منفصلة ومش هتتمسح."
                    : "Clear this local draft and retrieval answers? Cloud attempts and recovery backups remain unchanged. The separate workshop is not cleared."}
                </p>
                <button disabled={busy} onClick={clear}>
                  {ar ? "امسح المسودة" : "Clear draft"}
                </button>
                <button
                  className="ghost"
                  disabled={busy}
                  onClick={() => setConfirmClear(false)}
                >
                  {ar ? "إلغاء" : "Cancel"}
                </button>
              </div>
            )}
            {error && (
              <p className="err" role="alert">
                {error}
              </p>
            )}
            {notice && <p role="status">{notice}</p>}
          </section>
          <CloudCopy
            resource={`practice05:${unitId}`}
            disabled={busy || !draftReady || draftFor !== `${owner}:${unitId}`}
            payload={{ text, answers, reflection }}
            onUse={(p) => {
              setText(p.text);
              setAnswers(p.answers);
              setReflection(p.reflection);
              setExposure("unknown");
              setChecked(null);
            }}
          />
          <aside className="practice-activity">
            <strong>
              {ar
                ? "نشاطك المحفوظ، مش درجة لغة"
                : "Saved activity, not a language grade"}
            </strong>
            {summary ? (
              <p>
                {ar ? "مسودات أولى" : "First drafts"}: {summary.first_drafts} ·{" "}
                {ar ? "مراجعات" : "Revisions"}: {summary.revisions} ·{" "}
                {ar ? "مهام لها محاولات" : "Tasks attempted"}:{" "}
                {summary.tasks_attempted}
              </p>
            ) : (
              <p className="muted">
                {summaryError || (ar ? "جارٍ تحميل الملخص" : "Loading summary")}
              </p>
            )}
            <details>
              <summary>{ar ? "عن الأعداد دي" : "About these counts"}</summary>
              <p className="muted">
                {ar
                  ? "الأعداد من كل المحاولات المحفوظة، مش آخر 20 بس. مفيش ترقية تلقائية للمستوى."
                  : "Counts cover all saved attempts, not just the latest 20. No automatic level promotion."}
              </p>
            </details>
          </aside>
          <section className="card">
            <p className="eyebrow">
              04 / {ar ? "سجل المحاولات" : "SAVED ATTEMPTS"}
            </p>
            <h2>{ar ? "مسوداتك ومراجعاتك" : "Your drafts and revisions"}</h2>
            <p className="muted">
              {ar
                ? "آخر 20 محاولة محفوظة للدرس ده، من أي جهاز. فتح الدرس أو عرض النموذج لا يُحسب إتقانا."
                : "The latest 20 saved attempts for this lesson, from either client. Opening a lesson or model does not count as mastery."}
            </p>
            {historyError && <p role="status">{historyError}</p>}
            {!history.length && !historyError && (
              <p>
                {ar
                  ? "مفيش محاولة سحابية محفوظة للدرس ده لسه."
                  : "No cloud attempt saved for this lesson yet."}
              </p>
            )}
            {history.map((h) => (
              <details key={h.id}>
                <summary>
                  {h.stage === "first"
                    ? ar
                      ? "مسودة أولى"
                      : "First draft"
                    : ar
                      ? "مراجعة"
                      : "Revision"}{" "}
                  /{" "}
                  {new Date(h.created_at).toLocaleString(
                    ar ? "ar-EG" : "en-GB",
                  )}{" "}
                  / {h.checks.word_count} {ar ? "كلمة" : "words"}
                </summary>
                {h.first_draft ? (
                  <div className="evidence-pair">
                    <section>
                      <h3>
                        {ar ? "المسودة الأولى المحفوظة" : "Saved first draft"}
                      </h3>
                      <p dir="ltr" className="preserve">
                        {h.first_draft.text}
                      </p>
                    </section>
                    <section>
                      <h3>{ar ? "المراجعة المحفوظة" : "Saved revision"}</h3>
                      <p dir="ltr" className="preserve">
                        {h.text}
                      </p>
                    </section>
                  </div>
                ) : (
                  <p dir="ltr" className="preserve">
                    {h.text}
                  </p>
                )}
                <p className="muted">
                  {ar
                    ? "حالة النموذج، مش تقييم استقلالية"
                    : "Model state, not an independence grade"}
                  :{" "}
                  {h.model_exposure === "opened_before_save"
                    ? ar
                      ? "اتفتح قبل الحفظ"
                      : "Opened before save"
                    : h.model_exposure === "not_opened_in_session"
                      ? ar
                        ? "لم يفتح في الجلسة المسجلة"
                        : "Not opened in the recorded session"
                      : ar
                        ? "غير مسجل أو غير معروف"
                        : "Not recorded or unknown"}
                </p>
                {h.comparison && (
                  <>
                    <p>
                      {h.comparison.first_word_count} →{" "}
                      {h.comparison.revised_word_count}{" "}
                      {ar
                        ? "كلمة، مش قياس تحسن"
                        : "words, not an improvement score"}
                    </p>
                    {h.comparison.comparable_features ? (
                      <ul dir="ltr">
                        {h.comparison.feature_changes.map((c) => (
                          <li key={c.id}>
                            {c.label}: {c.before ? "Detected" : "Not detected"}{" "}
                            → {c.after ? "Detected" : "Not detected"}
                          </li>
                        ))}
                      </ul>
                    ) : (
                      <p className="muted">
                        {ar
                          ? "إصدار معايير المسودة القديمة غير مسجل؛ مفيش مقارنة سمات مفترضة."
                          : "Older rubric version unavailable; no inferred feature comparison."}
                      </p>
                    )}
                  </>
                )}
                {h.reflection && <p dir="auto">{h.reflection}</p>}
              </details>
            ))}
          </section>
          <p className="muted">
            {ar
              ? "المستويات أهداف تحريرية للتدريب. مفيش اعتماد CEFR، أو مراجعة تعليمية مستقلة، أو صلاحية لاتخاذ قرار فني."
              : "Levels are editorial practice targets. This is not CEFR certification, independent educational review or authority for technical decisions."}
          </p>
        </div>
      </ToolWorkspace>
    </Shell>
  );
}
