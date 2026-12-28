"use client";
import { useEffect, useState } from "react";
import PersonalPhrase from "./PersonalPhrase";
import { reportCandidates } from "@/lib/reportCandidates";
import { api } from "@/lib/api";
import { supabase } from "@/lib/supabase";
import {
  extractReport,
  ReportResult,
  SAMPLE_REPORT,
} from "@/lib/reportPatterns";

export default function ReportPractice({
  ar,
  onSaved,
}: {
  ar: boolean;
  onSaved: () => void;
}) {
  const [choice, setChoice] = useState({ id: 0, value: "" }),
    [reset, setReset] = useState(0);
  const [report, setReport] = useState(""),
    [result, setResult] = useState<ReportResult | null>(null),
    [selected, setSelected] = useState<string[]>([]),
    [busy, setBusy] = useState(false),
    [status, setStatus] = useState(""),
    [error, setError] = useState("");
  function clear() {
    setChoice((c) => ({ id: c.id + 1, value: "" }));
    setReset((x) => x + 1);
    setReport("");
    setResult(null);
    setSelected([]);
    setStatus("");
    setError("");
  }
  useEffect(() => {
    let owner: string | undefined;
    const { data } = supabase().auth.onAuthStateChange((_event, session) => {
      if (owner !== session?.user.id) {
        owner = session?.user.id;
        clear();
      }
    });
    return () => data.subscription.unsubscribe();
  }, []);
  function update(text: string) {
    setReport(text.slice(0, 12000));
    setResult(null);
    setSelected([]);
    setStatus("");
    setError("");
  }
  async function save() {
    setBusy(true);
    setError("");
    try {
      const ids = [...selected];
      const r = await api("/vocab/personal/patterns", { body: { ids } });
      setStatus(
        ar
          ? `تم حفظ ${r.saved} جديد، و${r.already_saved} موجود بالفعل. مواعيد مراجعة الكروت القديمة لم تتغير.`
          : `Saved ${r.saved} new items; ${r.already_saved} already existed. Existing review schedules were not reset.`,
      );
      setSelected([]);
      onSaved();
    } catch (e: any) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <section className="card report-practice">
      <p className="eyebrow">LOCAL REPORT PRACTICE</p>
      <h2>
        {ar
          ? "حوّل تقريرك لمصطلحات وجمل للمرة الجاية"
          : "Turn a report into reusable language"}
      </h2>
      <p>
        {ar
          ? "الصق تقرير إنجليزي أو عربي. الاستخراج بيشتغل على جهازك بقاموس وقواعد ثابتة، من غير AI ومن غير رفع نص التقرير. امسح الأسماء أو أي معلومات سرية قبل اللصق."
          : "Paste an English or Arabic report. Dictionary matching runs on this device, with no AI and no report upload. Remove names or confidential details before pasting."}
      </p>
      <p className="muted">
        {ar
          ? "النص مؤقت في الشاشة فقط، مش بيتحفظ كمسودة. الحفظ الاختياري يرسل المصطلحات وقوالب الجمل المختارة فقط لحسابك للمراجعة. الأرقام ومقتطفاتها تفضل على جهازك."
          : "The report stays in this screen only, not a saved draft. Saving sends only selected dictionary terms and placeholder patterns to your account for review. Number excerpts stay on this device."}
      </p>
      <label htmlFor="report-input">
        {ar
          ? "تقريرك، بحد أقصى 12000 حرف"
          : "Your report, up to 12,000 characters"}
      </label>
      <textarea
        id="report-input"
        dir="auto"
        value={report}
        maxLength={12000}
        rows={7}
        autoComplete="off"
        spellCheck={false}
        onChange={(e) => update(e.target.value)}
        disabled={busy}
      />
      <p className="muted">{report.length}/12000</p>
      <div className="row">
        <button
          disabled={busy || !report.trim()}
          onClick={() => {
            setResult(extractReport(report));
            setSelected([]);
            setStatus("");
            setError("");
          }}
        >
          {ar ? "استخرج على الجهاز" : "Find language locally"}
        </button>
        <button
          className="ghost"
          disabled={busy}
          onClick={() => update(SAMPLE_REPORT)}
        >
          {ar ? "مثال خيالي" : "Use fictional example"}
        </button>
        <button className="ghost" disabled={busy} onClick={clear}>
          {ar ? "مسح النص والنتيجة" : "Clear report and results"}
        </button>
      </div>
      {result && (
        <>
          <p className="learning-note">
            {ar
              ? "دي مطابقات كلمات، مش ترجمة كاملة أو تصحيح أو مراجعة فنية. النفي والسياق مش بيتفهموا تلقائيا: ظهور release مثلا مش معناه إن الإفراج اتوافق عليه. الجمل قوالب فيها خانات، مش حقائق مستخرجة."
              : "These are dictionary matches, not a translation, correction or technical review. Negation and context are not interpreted: a release match does not mean release was approved. Suggested sentences are placeholder patterns, not extracted factual claims."}
          </p>
          {(["term", "phrase"] as const).map((kind) => (
            <div key={kind}>
              <h3>
                {kind === "term"
                  ? ar
                    ? "مصطلحات متطابقة"
                    : "Matched terms"
                  : ar
                    ? "قوالب جمل مقترحة"
                    : "Suggested phrase patterns"}
              </h3>
              {!result.entries.some((e) => e.kind === kind) && (
                <p>
                  {ar
                    ? "مفيش مطابقات في القاموس الصغير ده. جرّب مصطلح جودة واضح."
                    : "No match in this small dictionary. Try a specific quality term."}
                </p>
              )}
              {result.entries
                .filter((e) => e.kind === kind)
                .map((e) => (
                  <label key={e.id} className="report-choice">
                    <input
                      type="checkbox"
                      disabled={busy}
                      checked={selected.includes(e.id)}
                      onChange={() =>
                        setSelected((old) =>
                          old.includes(e.id)
                            ? old.filter((x) => x !== e.id)
                            : [...old, e.id],
                        )
                      }
                    />
                    <span>
                      <strong dir="ltr">{e.term}</strong>
                      <span dir="rtl">{e.arabic}</span>
                      <small dir="ltr">{e.definition}</small>
                      {kind === "term" && (
                        <small>
                          {ar
                            ? "مرات ظهور كلمات مرتبطة"
                            : "Related keyword matches"}
                          : {e.matches}
                        </small>
                      )}
                    </span>
                  </label>
                ))}
            </div>
          ))}
          <button disabled={busy || selected.length === 0} onClick={save}>
            {busy
              ? ar
                ? "جارٍ الحفظ…"
                : "Saving…"
              : ar
                ? `حفظ ${selected.length} مختار في حسابي`
                : `Save ${selected.length} selected items to my account`}
          </button>
          <h3>
            {ar
              ? "أرقام لاحظتها القواعد، للمراجعة فقط"
              : "Number tokens to check, not validated"}
          </h3>
          <p className="muted">
            {ar
              ? "مفيش حساب نسب أو ربط أرقام بمؤشرات تلقائي. ممكن تشمل تواريخ أو أكواد؛ راجع الوحدة والمقام والفترة بنفسك. لا يتم حفظها أو إرسالها."
              : "No rate calculation or automatic assignment to metrics. These can include dates or codes. Check units, denominators and periods yourself. They are not saved or sent."}
          </p>
          {result.numbers.length === 0 ? (
            <p>{ar ? "مفيش أرقام متطابقة." : "No number tokens found."}</p>
          ) : (
            <ul dir="auto">
              {result.numbers.map((n, i) => (
                <li key={i}>
                  <b dir="ltr">{n.value}</b>
                  <p>{n.context}</p>
                </li>
              ))}
            </ul>
          )}
          {result.truncatedNumbers && (
            <p>
              {ar
                ? "أول 20 رقم فقط ظاهرين."
                : "Showing the first 20 number tokens only."}
            </p>
          )}
        </>
      )}
      <details className="personal-phrase-details">
        <summary>
          {ar
            ? "ضيف عبارة مش موجودة في القاموس"
            : "Add a phrase outside the dictionary"}
        </summary>
        {result && (
          <>
            <h3>
              {ar
                ? "مجموعات كلمات إنجليزي مقترحة محليا"
                : "Local English word-group suggestions"}
            </h3>
            <p className="muted">
              {ar
                ? "حد أقصى 12 مجموعة كلمات. مش استنتاج معنى أو إثبات إنها مصطلحات صحيحة. اختيار واحدة يملأ خانة العبارة فقط."
                : "Up to 12 adjacent word groups. These do not infer meaning or prove useful terminology. Choosing one only fills the phrase field."}
            </p>
            <div className="row wrap">
              {reportCandidates(report).map((v, i) => (
                <button
                  className="ghost"
                  key={v}
                  disabled={busy}
                  onClick={() => setChoice((c) => ({ id: c.id + 1, value: v }))}
                >
                  {v}
                </button>
              ))}
            </div>
          </>
        )}
        <PersonalPhrase
          ar={ar}
          choice={choice}
          reset={reset}
          onSaved={onSaved}
        />
      </details>
      {status && (
        <p role="status" className="ok">
          {status}
        </p>
      )}
      {error && (
        <p dir="auto" role="alert" className="err">
          {error}
        </p>
      )}
    </section>
  );
}
