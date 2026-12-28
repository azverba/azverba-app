"use client";
import { useEffect, useState } from "react";
import { api } from "@/lib/api";
import { supabase } from "@/lib/supabase";
export default function PersonalPhrase({
  ar,
  choice,
  reset,
  onSaved,
}: {
  ar: boolean;
  choice: { id: number; value: string };
  reset: number;
  onSaved: () => void;
}) {
  const [term, setTerm] = useState(""),
    [arabic, setArabic] = useState(""),
    [definition, setDefinition] = useState(""),
    [example, setExample] = useState(""),
    [busy, setBusy] = useState(false),
    [message, setMessage] = useState(""),
    [error, setError] = useState(""),
    [owner, setOwner] = useState("");
  useEffect(() => {
    supabase()
      .auth.getSession()
      .then(({ data }) => setOwner(data.session?.user.id || ""));
  }, []);
  useEffect(() => {
    setTerm(choice.value);
    setArabic("");
    setDefinition("");
    setExample("");
    setMessage("");
    setError("");
  }, [choice.id, reset]);
  async function save() {
    setBusy(true);
    setError("");
    try {
      const { data } = await supabase().auth.getSession();
      if (data.session?.user.id !== owner)
        throw new Error("Account changed. Reload before saving.");
      const body = { term, arabic, definition, example };
      const r = await api("/vocab/personal/custom", { body });
      setMessage(
        ar
          ? r.saved
            ? "اتحفظت العبارة الخاصة واتضافت للمراجعة. المعنى من كتابتك، مش ترجمة آلية."
            : "العبارة موجودة بالفعل. مواعيد المراجعة القديمة لم تتغير."
          : r.saved
            ? "Private phrase saved and enrolled for review. The meaning is user-authored, not automatic translation."
            : "This phrase already exists. Existing review schedules are unchanged.",
      );
      setTerm("");
      setArabic("");
      setDefinition("");
      setExample("");
      onSaved();
    } catch (e: any) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <section className="personal-phrase">
      <h3>
        {ar
          ? "عبارة مش في القاموس؟ ضيف معناها بنفسك"
          : "A phrase outside the dictionary? Add your own meaning"}
      </h3>
      <p>
        {ar
          ? "اختار مجموعة كلمات مقترحة أو اكتب عبارة. راجع معناها وأضف شرحك ومثالا خياليا. الاقتراحات ليست ترجمة أو مصطلحات معتمدة."
          : "Choose a suggested word group or type a phrase. Check its meaning and add your own explanation and a fictional example. Suggestions are not translations or validated terminology."}
      </p>
      <div className="practice-questions">
        <label htmlFor="personal-term">
          {ar ? "المصطلح أو العبارة بالإنجليزي" : "English term or phrase"}
          <input
            id="personal-term"
            dir="ltr"
            maxLength={120}
            value={term}
            disabled={busy}
            onChange={(e) => setTerm(e.target.value)}
          />
        </label>
        <label htmlFor="personal-arabic">
          {ar ? "المعنى العربي اللي راجعته" : "Arabic meaning you have checked"}
          <input
            id="personal-arabic"
            dir="rtl"
            maxLength={160}
            value={arabic}
            disabled={busy}
            onChange={(e) => setArabic(e.target.value)}
          />
        </label>
      </div>
      <label htmlFor="personal-definition">
        {ar
          ? "شرح المعنى بالإنجليزي، من كتابتك"
          : "Your own English definition"}
        <textarea
          id="personal-definition"
          dir="ltr"
          maxLength={500}
          rows={2}
          value={definition}
          disabled={busy}
          onChange={(e) => setDefinition(e.target.value)}
        />
      </label>
      <label htmlFor="personal-example">
        {ar ? "مثال خيالي، اختياري" : "Fictional example, optional"}
        <textarea
          id="personal-example"
          dir="ltr"
          maxLength={600}
          rows={2}
          value={example}
          disabled={busy}
          onChange={(e) => setExample(e.target.value)}
        />
      </label>
      <p className="muted">
        {ar
          ? "زر الحفظ يرفع الحقول الأربعة الظاهرة فقط لمكتبتك الخاصة والمراجعة المتباعدة، وليس التقرير الأصلي. لا تكتب أسرار شغلك. لا يتم تحديد مستوى CEFR للكلمة."
          : "Save uploads only these four visible fields to your private vocabulary/review library, not the source report. Do not enter confidential work details. No CEFR label is assigned."}
      </p>
      <button
        disabled={
          busy ||
          !owner ||
          term.trim().length < 2 ||
          arabic.trim().length < 2 ||
          definition.trim().length < 5
        }
        onClick={save}
      >
        {busy
          ? ar
            ? "جارٍ الحفظ"
            : "Saving"
          : ar
            ? "احفظ العبارة الخاصة للمراجعة"
            : "Save my private phrase for review"}
      </button>
      {message && <p role="status">{message}</p>}
      {error && (
        <p className="err" role="alert">
          {error}
        </p>
      )}
    </section>
  );
}
