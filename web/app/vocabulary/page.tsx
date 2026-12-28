"use client";
import ToolWorkspace from "@/components/ToolWorkspace";
import { useEffect, useState } from "react";
import ReportPractice from "@/components/ReportPractice";
import Shell from "@/components/Shell";
import { api } from "@/lib/api";
import { useI18n } from "@/lib/i18n";
export default function Vocabulary() {
  const { lang } = useI18n(),
    ar = lang === "ar";
  const [data, setData] = useState<any>(null),
    [cards, setCards] = useState<any[]>([]),
    [q, setQ] = useState(""),
    [category, setCategory] = useState(""),
    [level, setLevel] = useState(""),
    [difficult, setDifficult] = useState(false),
    [show, setShow] = useState(false),
    [err, setErr] = useState(""),
    [busy, setBusy] = useState(false),
    [loading, setLoading] = useState(true);
  async function load() {
    setLoading(true);
    setErr("");
    try {
      const [l, c] = await Promise.all([
        api(
          `/vocab/library?q=${encodeURIComponent(q)}&collection=${encodeURIComponent(category)}&difficult=${difficult}&level=${level}`,
        ),
        api("/vocab/due"),
      ]);
      setData(l);
      setCards(c);
      setShow(false);
    } catch (e: any) {
      setErr(e.message);
    } finally {
      setLoading(false);
    }
  }
  useEffect(() => {
    load();
  }, [category, difficult, level]);
  async function action(f: () => Promise<any>) {
    setBusy(true);
    setErr("");
    try {
      await f();
      await load();
    } catch (e: any) {
      setErr(e.message);
    } finally {
      setBusy(false);
    }
  }
  const card = cards[0];
  return (
    <Shell>
      <ToolWorkspace kind="vocabulary">
        <h1>{ar ? "مفردات الشغل" : "Workplace vocabulary"}</h1>
        <p>
          {ar
            ? "افتكر المعنى قبل ما تكشفه. المراجعات محفوظة في حسابك."
            : "Recall before revealing. Reviews are saved to your shared account."}
        </p>
        {loading && (
          <p role="status">
            {ar ? "جارٍ تحميل المصطلحات…" : "Loading vocabulary…"}
          </p>
        )}
        {err && (
          <p dir="auto" role="alert" className="err">
            {err}
          </p>
        )}
        <section className="card">
          <h2>
            {ar ? "مراجعات مستحقة" : "Due reviews"} ({cards.length})
          </h2>
          {loading ? (
            <p>{ar ? "جارٍ تحديث المراجعات…" : "Refreshing due cards…"}</p>
          ) : card ? (
            <>
              <h3 dir="ltr">{card.term}</h3>
              <button onClick={() => setShow(!show)}>
                {show
                  ? ar
                    ? "إخفاء"
                    : "Hide"
                  : ar
                    ? "اكشف المعنى"
                    : "Reveal meaning"}
              </button>
              {show && (
                <>
                  <p dir="rtl">{card.arabic}</p>
                  <p dir="ltr">{card.definition}</p>
                  <p dir="ltr">{card.example}</p>
                  <div className="row">
                    {[
                      [1, "Again"],
                      [3, "Hard"],
                      [4, "Good"],
                      [5, "Easy"],
                    ].map(([quality, label]) => (
                      <button
                        key={label}
                        disabled={busy}
                        onClick={() =>
                          action(() =>
                            api(`/vocab/cards/${card.card_id}/review`, {
                              body: { quality, client_id: crypto.randomUUID() },
                            }),
                          )
                        }
                      >
                        {label}
                      </button>
                    ))}
                  </div>
                </>
              )}
            </>
          ) : (
            <p>
              {ar
                ? "مفيش مراجعات مستحقة. اختار مجموعة تحت لإضافة كروت."
                : "No due reviews. Enrol a collection below to add cards."}
            </p>
          )}
        </section>
        <ReportPractice ar={ar} onSaved={() => load()} />
        <section className="card">
          <h2>{ar ? "مكتبة المصطلحات" : "Term library"}</h2>
          <form
            onSubmit={(e) => {
              e.preventDefault();
              load();
            }}
          >
            <label>
              {ar ? "بحث بالإنجليزي أو العربي" : "Search English or Arabic"}
              <input
                value={q}
                maxLength={100}
                onChange={(e) => setQ(e.target.value)}
              />
            </label>
            <button>{ar ? "بحث" : "Search"}</button>
          </form>
          <label>
            {ar ? "المجموعة" : "Collection"}
            <select
              value={category}
              onChange={(e) => setCategory(e.target.value)}
            >
              <option value="">{ar ? "الكل" : "All"}</option>
              {data?.collections.map((c: any) => (
                <option key={c.collection}>{c.collection}</option>
              ))}
            </select>
          </label>
          <label>
            Study level, where classified
            <select value={level} onChange={(e) => setLevel(e.target.value)}>
              <option value="">All levels</option>
              {["A1", "A2", "B1", "B2", "C1", "C2"].map((x) => (
                <option key={x}>{x}</option>
              ))}
            </select>
          </label>
          <label>
            <input
              type="checkbox"
              checked={difficult}
              onChange={(e) => setDifficult(e.target.checked)}
            />
            {ar ? "الكلمات الصعبة فقط" : "Difficult words only"}
          </label>
          <p className="muted">
            {ar
              ? "الصعبة: تعثّرت مرتين أو انخفض معامل سهولتها."
              : "Difficult means two lapses or a low SRS ease score."}
          </p>
          <div className="row">
            {data?.collections.map((c: any) => (
              <button
                className="ghost"
                key={c.collection}
                disabled={busy}
                onClick={() =>
                  action(() =>
                    api(
                      `/vocab/collections/${encodeURIComponent(c.collection)}/enroll`,
                      { body: {} },
                    ),
                  )
                }
              >
                + {c.collection} ({c.count})
              </button>
            ))}
          </div>
          {data?.terms.length === 0 && (
            <p>
              {ar
                ? "مفيش نتائج. جرّب بحث مختلف."
                : "No matching terms. Try another search."}
            </p>
          )}
          {data?.terms.map((t: any) => (
            <details key={t.id}>
              <summary>
                {t.term} · {t.arabic} {t.difficult ? "• Difficult" : ""}
              </summary>
              <p>{t.definition}</p>
              <p dir="ltr">{t.example}</p>
              <p dir="ltr">{t.professional_use}</p>
              <p dir="ltr">
                {t.cefr || "Unclassified"}: {t.level_basis}
              </p>
              <p dir="ltr">
                Collocations: {t.collocations?.join(" · ") || "—"}
              </p>
              {t.synonyms?.length > 0 && (
                <p dir="ltr">Related meanings: {t.synonyms.join(" · ")}</p>
              )}
              <p dir="ltr">{t.review_recommendation}</p>
              {t.personal_report_item && (
                <button
                  className="ghost"
                  disabled={busy}
                  onClick={() => {
                    if (
                      window.confirm(
                        ar
                          ? "حذف العنصر الشخصي ومراجعاته؟"
                          : "Delete this personal item and its review history?",
                      )
                    )
                      action(() =>
                        api(`/vocab/personal/${t.id}`, { method: "DELETE" }),
                      );
                  }}
                >
                  {ar ? "حذف العنصر الشخصي" : "Remove personal item"}
                </button>
              )}
              <p>
                {t.card_id
                  ? `${t.repetitions} successful repetitions · ${t.interval_days} days interval`
                  : "Not enrolled"}
              </p>
            </details>
          ))}
        </section>
      </ToolWorkspace>
    </Shell>
  );
}
