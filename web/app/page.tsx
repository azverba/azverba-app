"use client";
import { useEffect, useState } from "react";
import Link from "next/link";
import Shell from "@/components/Shell";
import Icon from "@/components/Icon";
import GrowthTree from "@/components/GrowthTree";
import LearningInsights from "@/components/LearningInsights";
import { api, ApiError } from "@/lib/api";
import { useI18n } from "@/lib/i18n";
import {
  mistakeSummary,
  openMistakes,
  DRILL_SIZE,
  type Mistake,
} from "@/lib/work/coach";
import { loadMistakes, readLocal, useIdentity } from "@/lib/work/store";
import { readPointer, type WorkPointer } from "@/lib/work/session";
import {
  decide,
  growth,
  oneThing,
  resumeHref,
  SECTIONS,
  STAGE_NAMES,
} from "@/lib/work/today";
import {
  LOT_DECISIONS,
  SUPPLIER_MONTHS,
  INSPECT_SCENARIOS,
  MONTH_REPORTS,
} from "@/lib/work/data";

type Act = {
  id: string;
  kind: string;
  planned_minutes: number;
  reason: string;
  status: string;
  actual_seconds: number;
};

const PATHS = [
  {
    href: "/practice/inspection",
    en: "Inspection to supplier follow-up",
    ar: "من الفحص لمتابعة المورد",
  },
  {
    href: "/practice/investigation",
    en: "Investigation & corrective-action review",
    ar: "التحقيق ومراجعة الإجراء التصحيحي",
  },
  {
    href: "/practice/handoff",
    en: "Outgoing inspection to customer handoff",
    ar: "من فحص الشحن لتسليم العميل",
  },
  {
    href: "/practice/systems",
    en: "Audit to improvement review",
    ar: "من التدقيق لمراجعة التحسين",
  },
];

export default function Today() {
  const { t, lang } = useI18n();
  const ar = lang === "ar";
  const { uid, signedIn } = useIdentity();
  const [plan, setPlan] = useState<any>(null);
  const [history, setHistory] = useState<any>(null);
  const [rec, setRec] = useState<any>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [noPlan, setNoPlan] = useState(false);
  const [refresh, setRefresh] = useState(0);
  const [more, setMore] = useState(false);
  const [mistakes, setMistakes] = useState<Mistake[]>([]);
  const [pointer, setPointer] = useState<WorkPointer | null>(null);

  useEffect(() => {
    let alive = true;
    setErrors({});
    if (!signedIn) {
      setPlan(null);
      setHistory(null);
      setRec(null);
      setNoPlan(true);
      return () => {
        alive = false;
      };
    }
    const fail = (key: string, e: any) => {
      if (alive) setErrors((old) => ({ ...old, [key]: e.message }));
    };
    api("/today")
      .then((x) => {
        if (alive) {
          setPlan(x);
          setNoPlan(false);
        }
      })
      .catch((e) => {
        if (e instanceof ApiError && e.status === 404) {
          if (alive) {
            setNoPlan(true);
            setPlan(null);
          }
        } else fail("plan", e);
      });
    api("/analytics")
      .then((x) => {
        if (alive) setHistory(x);
      })
      .catch((e) => fail("history", e));
    api("/recommendations")
      .then((x) => {
        if (alive) setRec(x);
      })
      .catch((e) => fail("recommendations", e));
    return () => {
      alive = false;
    };
  }, [refresh, signedIn]);

  useEffect(() => {
    if (!uid) return;
    setMistakes(loadMistakes(uid));
    setPointer(readPointer(uid));
  }, [uid]);

  async function mark(a: Act, status: string) {
    let skip_reason: string | undefined;
    if (status === "skipped") {
      skip_reason =
        prompt(
          ar ? "ليه هتتخطى النشاط ده؟" : "Why are you skipping this activity?",
        ) ?? "";
      if (!skip_reason.trim()) return;
    }
    try {
      await api(`/activities/${a.id}`, {
        method: "PATCH",
        body: { status, skip_reason },
      });
      setRefresh((n) => n + 1);
    } catch (e: any) {
      setErrors((old) => ({ ...old, action: e.message }));
    }
  }

  const kind = (k: string) =>
    ar
      ? ((
          {
            grammar: "قواعد",
            vocabulary: "مفردات",
            quality_terminology: "مصطلحات الجودة",
            reading: "قراءة",
            writing: "كتابة",
            listening: "استماع",
            speaking: "نطق",
            business_communication: "محادثة العمل",
            review: "مراجعة",
          } as Record<string, string>
        )[k] ?? k.replaceAll("_", " "))
      : k.replaceAll("_", " ");
  const number = (x: any) =>
    typeof x === "number" && Number.isFinite(x) ? x : "—";
  const dateText = (value: string, weekday = false) =>
    new Date(`${value}T12:00:00Z`).toLocaleDateString(
      ar ? "ar-EG" : "en-GB",
      weekday
        ? { weekday: "short", timeZone: "UTC" }
        : { day: "numeric", month: "short", timeZone: "UTC" },
    );
  const days = (history?.activity ?? [])
    .filter((d: any) => d.date <= history.as_of)
    .slice(-7);
  const actual =
    typeof plan?.actual_minutes === "number" ? plan.actual_minutes : null;
  const target =
    typeof plan?.target_minutes === "number" ? plan.target_minutes : null;

  const local = uid
    ? {
        decide: {
          done: countChecked(
            readLocal<Record<string, { checked?: boolean }>>(
              uid,
              "decide/v1",
              {},
            ),
          ),
          total: LOT_DECISIONS.length,
          label: "Decide",
          href: "/decide",
        },
        inspect: {
          done: countChecked(
            readLocal<Record<string, { checked?: boolean }>>(
              uid,
              "inspect/v1",
              {},
            ),
          ),
          total: INSPECT_SCENARIOS.length,
          label: "Inspect",
          href: "/inspect",
        },
        supplier: {
          done: countChecked(
            readLocal<Record<string, { checked?: boolean }>>(
              uid,
              "supplier/v1",
              {},
            ),
          ),
          total: SUPPLIER_MONTHS.length,
          label: "Supplier",
          href: "/supplier",
        },
        report: {
          done: countChecked(
            readLocal<Record<string, { checked?: boolean }>>(
              uid,
              "report/v1",
              {},
            ),
          ),
          total: MONTH_REPORTS.length,
          label: "Report",
          href: "/monthly-report",
        },
      }
    : null;
  const decision: any = signedIn
    ? {
        ...decide(
          plan,
          history,
          noPlan,
          !plan && Object.keys(errors).includes("plan"),
        ),
        href: undefined as string | undefined,
      }
    : localDecision(local);
  const thing = oneThing(rec, history);
  const g = growth(history);
  const open = openMistakes(mistakes);
  const take = Math.min(open.length, DRILL_SIZE);

  return (
    <Shell>
      <header className="home-intro">
        <div>
          <p className="eyebrow">
            {ar ? "مساحة صغيرة، لخطوة كل يوم" : "A LITTLE ROOM TO GROW"}
          </p>
          <h1>{ar ? "إنجليزيك، في شغلك." : "Your English. Put to work."}</h1>
          <p className="muted">
            {ar
              ? "من معرفة الكلمة، لاستخدامها في موقف حقيقي."
              : "From knowing the words to using them at work."}
          </p>
        </div>
        {history?.as_of && (
          <time dateTime={history.as_of}>{dateText(history.as_of)}</time>
        )}
      </header>

      {!signedIn && (
        <p className="evidence-note" role="status">
          {ar
            ? "انت شغال على المتصفح ده من غير حساب، وتقدمك محفوظ هنا. لو حبيت تزامن بين الأجهزة، ادخل من الحساب والإعدادات."
            : "You are using Azverba in this browser without an account, and your progress is saved here. To sync across devices, sign in from Account & settings."}
        </p>
      )}

      {Object.entries(errors).map(([key, text]) => (
        <div className="err home-error" role="alert" key={key}>
          <p>
            {ar
              ? "تعذر تحديث جزء من بياناتك. أي أرقام ظاهرة هي آخر بيانات محمّلة."
              : "Some information could not refresh. Visible values are the last loaded data."}
          </p>
          <small dir="auto">{text}</small>
          <button className="ghost" onClick={() => setRefresh((n) => n + 1)}>
            {ar ? "حاول تاني" : "Try again"}
          </button>
        </div>
      ))}

      <section
        className="card w-panel w-decision"
        aria-labelledby="decision-title"
      >
        <p className="eyebrow" id="decision-title">
          {ar ? "قرار النهاردة" : "TODAY'S DECISION"}
        </p>
        <p className="w-decision-line" dir="ltr">
          {decision.sentence}
        </p>
        <p className="muted">
          {[
            decision.openActivities > 0
              ? ar
                ? `${decision.openActivities} من ${decision.totalActivities} نشاط مفتوح`
                : `${decision.openActivities} of ${decision.totalActivities} activities open`
              : "",
            decision.plannedMinutes > 0
              ? ar
                ? `${decision.plannedMinutes} دقيقة مخططة`
                : `${decision.plannedMinutes} min planned`
              : "",
            decision.dueCards > 0
              ? ar
                ? `${decision.dueCards} كارت مستحق`
                : `${decision.dueCards} cards due`
              : "",
          ]
            .filter(Boolean)
            .join(" · ")}
        </p>
        <div className="w-actions">
          <Link
            className="btn"
            href={
              decision.href ??
              (decision.sectionKey === "progress"
                ? "/assessment"
                : decision.sectionKey === "today"
                  ? "/"
                  : "/lessons")
            }
          >
            {decision.sectionKey === "progress"
              ? ar
                ? "ابدأ أو كمّل التقييم"
                : "Start or resume assessment"
              : decision.sectionKey === "today"
                ? ar
                  ? "حدّث الخطة"
                  : "Refresh the plan"
                : ar
                  ? "افتح التعلّم"
                  : "Open Learn"}
          </Link>
        </div>
      </section>

      {open.length > 0 && (
        <section className="card w-panel">
          <p className="eyebrow">{ar ? "أخطاءك انت" : "YOUR OWN MISTAKES"}</p>
          <p style={{ fontWeight: 600, margin: "6px 0" }}>
            {take === 1
              ? ar
                ? "في غلطة واحدة من غلطاتك لسه مفتوحة."
                : "1 mistake of yours is still open."
              : ar
                ? `في ${take} غلطات من غلطاتك لسه مفتوحة.`
                : `${take} mistakes of yours are still open.`}
          </p>
          <p className="muted">{mistakeSummary(mistakes)}</p>
          <p className="muted">
            {ar
              ? "دي جمل انت كتبتها والتطبيق صححها. قولها صح تاني مرة."
              : "These are sentences you wrote and the app already corrected. Say them right once more."}
          </p>
          <div className="w-actions">
            <Link className="btn" href="/mistakes">
              {take === 1
                ? ar
                  ? "صلّحها دلوقتي"
                  : "Fix it now"
                : ar
                  ? `صلّح ${take} دلوقتي`
                  : `Fix ${take} now`}
            </Link>
          </div>
        </section>
      )}

      <section className="card w-panel" aria-labelledby="one-thing">
        <p className="eyebrow" id="one-thing">
          {ar ? "حاجة واحدة مستنياك" : "ONE THING WAITING"}
        </p>
        {thing ? (
          <>
            <p className="w-decision-line" dir="ltr">
              {thing.title}
            </p>
            {thing.why && <p className="muted">{thing.why}</p>}
            <p className="muted">
              {thing.minutes === 1 ? "1 min" : `${thing.minutes} min`}
            </p>
            <div className="w-actions">
              <Link className="btn" href={thing.href}>
                {ar ? "ابدأ دلوقتي" : "Start now"}
              </Link>
            </div>
          </>
        ) : (
          <p>
            {ar
              ? "مفيش حاجة مستنية. خطتك النهاردة خلصت."
              : "Nothing waiting. Your plan is clear for today."}
          </p>
        )}
      </section>

      <section
        className="card w-panel"
        aria-label={ar ? "أسبوعك" : "Your week"}
      >
        <div className="w-count">
          <span className="muted">{ar ? "أسبوعك" : "Your week"}</span>
          <strong>{ar ? "آخر ٧ أيام" : "Last 7 days"}</strong>
        </div>
        <div className="w-week" dir="ltr">
          {days.map((d: any) => (
            <div
              key={d.date}
              className={d.actions > 0 ? "w-day on" : "w-day"}
              title={`${d.date}: ${d.actions}`}
            >
              <span>{dateText(d.date, true)}</span>
              <i
                aria-label={`${d.date}: ${d.actions} ${ar ? "أنشطة محفوظة" : "saved actions"}`}
              >
                {d.actions > 0 ? "✓" : "·"}
              </i>
            </div>
          ))}
        </div>
        <p className="muted">
          {ar
            ? "أيام نشطة في آخر ٧ أيام: "
            : "Active days in the last 7 days: "}
          <bdi>{number(history?.consistency?.active_days_7)} / 7</bdi>
          {history?.timezone ? ` · ${history.timezone}` : ""}
        </p>
      </section>

      <section aria-labelledby="sections-title">
        <h2 id="sections-title">
          {ar
            ? "التمانية أقسام، بالترتيب اللي بتفتحه في يوم شغل"
            : "The eight sections, in the order a work day opens them"}
        </h2>
        <div className="w-list">
          {SECTIONS.map((sec) => (
            <Link key={sec.key} className="w-section-row" href={sec.href}>
              <span className="w-section-num" dir="ltr">
                {sec.number}
              </span>
              <span className="w-section-body">
                <span className="w-section-title">{ar ? sec.ar : sec.en}</span>
                <span className="w-section-purpose">
                  {ar ? sec.purposeAr : sec.purposeEn}
                </span>
              </span>
              <Icon name="arrow" size={16} />
            </Link>
          ))}
        </div>
      </section>

      <section className="card w-panel" aria-labelledby="step-title">
        <p className="eyebrow" id="step-title">
          {ar ? "خطوة النهارده" : "TODAY'S STEP"}
        </p>
        <p style={{ fontWeight: 700, fontSize: "1.05rem", margin: "4px 0" }}>
          {ar ? "خطوة واحدة تكمل بيها شغلك." : "One next step. Your own work."}
        </p>
        <p className="muted">
          {pointer
            ? ar
              ? `هنكمل «${PATHS.find((p) => p.href === resumeHref(pointer))?.ar ?? ""}» من حيث وقفت (${pointer.completed} / 12 خطوة محفوظة).`
              : `We pick up "${PATHS.find((p) => p.href === resumeHref(pointer))?.en ?? ""}" where you stopped (${pointer.completed} / 12 steps saved).`
            : ar
              ? "هنكمل موقف الشغل المحفوظ من حيث وقفت."
              : "We pick up your saved workplace task where you stopped."}
        </p>
        <div className="w-actions">
          <Link className="btn" href={resumeHref(pointer)}>
            {ar ? "ابدأ" : "Begin"}
          </Link>
        </div>
        <p className="muted" style={{ fontSize: ".78rem" }}>
          {ar
            ? "من غير رفع تلقائي للسحابة، ومن غير درجة كتابة AI."
            : "No automatic cloud upload. Not an AI writing grade."}
        </p>
      </section>

      <Link
        href="/progress"
        className="card w-panel"
        style={{ display: "block", textDecoration: "none", color: "inherit" }}
      >
        <div className="w-tree-row">
          <GrowthTree
            stage={g.stage}
            size={78}
            label={STAGE_NAMES[g.stage].en}
          />
          <div>
            <p className="eyebrow">{ar ? "شجرتك" : "YOUR TREE"}</p>
            <p
              style={{ fontWeight: 700, fontSize: "1.05rem", margin: "2px 0" }}
            >
              {ar ? STAGE_NAMES[g.stage].ar : STAGE_NAMES[g.stage].en}
            </p>
            <p className="muted" style={{ fontSize: ".85rem" }}>
              {ar
                ? `${g.streak} يوم متواصل · ${g.units} وحدة`
                : `${g.streak}-day streak · ${g.units} units done`}
              {g.nextAt > 0
                ? ar
                  ? ` · فاضل ${g.nextAt - g.points} خطوة للمرحلة الجاية`
                  : ` · ${g.nextAt - g.points} more steps to the next stage`
                : ""}
            </p>
          </div>
        </div>
      </Link>

      <button
        className="ghost"
        onClick={() => setMore(!more)}
        style={{ width: "100%" }}
      >
        {more
          ? ar
            ? "اعرض أقل"
            : "Show less"
          : ar
            ? "المزيد النهارده"
            : "More for today"}
      </button>

      {more && (
        <>
          {plan && (
            <section className="card">
              <h2>{ar ? "خطتك النهاردة" : "Today's plan"}</h2>
              <div className="w-count">
                <span className="muted">
                  {ar ? "دقائق مسجّلة" : "Recorded minutes"}
                </span>
                <strong>
                  <bdi>
                    {actual === null ? "—" : number(actual)} / {target ?? "—"}
                  </bdi>
                </strong>
              </div>
              <div
                className="bar"
                role="progressbar"
                aria-valuemin={0}
                aria-valuemax={100}
                aria-valuenow={
                  actual !== null && target
                    ? Math.min(
                        100,
                        Math.round((actual / Math.max(1, target)) * 100),
                      )
                    : undefined
                }
              >
                <i
                  style={{
                    width: `${actual !== null && target ? Math.min(100, (actual / target) * 100) : 0}%`,
                  }}
                />
              </div>
              <p className="muted">
                {ar
                  ? "دقائق تدريب مسجلة، مش وقت فتح التطبيق."
                  : "Recorded practice, not time with the app open."}
              </p>
              <div className="daily-activities">
                {(plan.activities ?? []).map((a: Act) => (
                  <section className="card activity-card" key={a.id}>
                    <div className="row">
                      <h3 style={{ margin: 0, textTransform: "capitalize" }}>
                        {kind(a.kind)}
                      </h3>
                      <span className="pill">
                        <bdi>{a.planned_minutes}</bdi> {t("minutes")}
                      </span>
                      <span className={a.status === "done" ? "ok" : "muted"}>
                        {ar
                          ? ((
                              {
                                done: "مكتمل",
                                skipped: "متخطّي",
                                pending: "لسه ما بدأش",
                                planned: "مخطط",
                              } as Record<string, string>
                            )[a.status] ?? a.status)
                          : a.status}
                      </span>
                    </div>
                    <p className="muted">{a.reason}</p>
                    <div className="row">
                      <Link
                        href={
                          a.kind === "writing"
                            ? "/writing"
                            : a.kind === "vocabulary"
                              ? "/vocabulary"
                              : a.kind === "speaking"
                                ? "/speaking"
                                : "/lessons"
                        }
                      >
                        {ar ? "اتدرّب" : "Practise"}
                      </Link>
                      <button
                        onClick={() => mark(a, "done")}
                        disabled={a.status === "done"}
                      >
                        <Icon name="check" size={17} />
                        {ar ? "تم" : "Done"}
                      </button>
                      <button
                        className="ghost"
                        onClick={() => mark(a, "skipped")}
                      >
                        {ar ? "تخطي" : "Skip"}
                      </button>
                    </div>
                  </section>
                ))}
              </div>
            </section>
          )}

          {rec?.lessons?.[0] && (
            <section className="card">
              <h2>{ar ? "درسك الجاي" : "Your next lesson"}</h2>
              <p dir="ltr" style={{ fontWeight: 650 }}>
                {rec.lessons[0].title}
              </p>
              {rec.lessons[0].objective && (
                <p className="muted" dir="ltr">
                  {rec.lessons[0].objective}
                </p>
              )}
              <div className="w-actions">
                <Link className="btn" href={`/lessons/${rec.lessons[0].id}`}>
                  {ar ? "افتح الدرس" : "Open lesson"}
                </Link>
              </div>
            </section>
          )}

          <section className="card">
            <div className="section-heading">
              <h2>{ar ? "شوية تركيز هنا" : "A little focus here"}</h2>
              <span>{ar ? "من التقييم المحفوظ" : "Saved assessment"}</span>
            </div>
            {history ? (
              history.weakest?.length ? (
                history.weakest.slice(0, 2).map((s: any) => (
                  <article className="priority-skill" key={s.skill}>
                    <div>
                      <span>{kind(s.skill)}</span>
                      <strong>
                        <bdi>
                          {number(s.score)} <small>/ 100</small>
                        </bdi>
                      </strong>
                    </div>
                    <div
                      className="bar"
                      role="meter"
                      aria-label={kind(s.skill)}
                      aria-valuemin={0}
                      aria-valuemax={100}
                      aria-valuenow={s.score}
                    >
                      <i
                        style={{
                          width: `${Math.max(0, Math.min(100, s.score))}%`,
                        }}
                      />
                    </div>
                  </article>
                ))
              ) : (
                <>
                  <p>
                    {ar
                      ? "أول خطوة، نعرف نقطة بدايتك."
                      : "First, find your starting point."}
                  </p>
                  <Link href="/assessment">
                    {ar ? "ابدأ التقييم" : "Start an assessment"}
                  </Link>
                </>
              )
            ) : (
              <p role="status">
                {errors.history
                  ? ar
                    ? "البيانات غير متاحة"
                    : "Data unavailable"
                  : t("loading")}
              </p>
            )}
            <p className="evidence-note">
              {ar
                ? "تقديرات للتعلّم، مش شهادة مستوى."
                : "Learning estimates, not certification. Unassessed skills have no score."}
            </p>
          </section>

          <section className="card">
            <h2>
              {ar ? "جرّب في موقف من شغلك" : "Try it in a work situation"}
            </h2>
            <div className="practice-pair">
              <Link href="/conversation" className="practice-link">
                <Icon name="conversation" size={28} />
                <div>
                  <h3>{ar ? "محادثة مع مورد" : "A supplier conversation"}</h3>
                  <p>
                    {ar
                      ? "وضّح المشكلة واطلب الإجراء"
                      : "Explain the issue. Agree the next step."}
                  </p>
                </div>
                <Icon name="arrow" size={17} />
              </Link>
              <Link href="/writing" className="practice-link writing">
                <Icon name="writing" size={28} />
                <div>
                  <h3>{ar ? "اكتب إيميل شغل" : "Write a work email"}</h3>
                  <p>
                    {ar
                      ? "ابدأ من قالب، واكتب بطريقتك"
                      : "Start from a template. Make it yours."}
                  </p>
                </div>
                <Icon name="arrow" size={17} />
              </Link>
            </div>
          </section>

          <section className="card">
            <h2>
              {ar ? "مسارات الشغل التطبيقية" : "Workplace learning paths"}
            </h2>
            <div className="w-list">
              {PATHS.map((p) => (
                <Link key={p.href} className="w-section-row" href={p.href}>
                  <span className="w-section-body">
                    <span className="w-section-title">{ar ? p.ar : p.en}</span>
                  </span>
                  <Icon name="arrow" size={16} />
                </Link>
              ))}
            </div>
          </section>

          {history && (
            <details className="home-history" open>
              <summary>
                {ar
                  ? "كل تقدمك والأدلة والتوصيات"
                  : "All progress, evidence and recommendations"}
              </summary>
              <LearningInsights supplied={{ history, rec }} />
            </details>
          )}

          {noPlan && (
            <section className="card">
              <h2>{ar ? "اعرف نقطة بدايتك" : "Find your starting point"}</h2>
              <p className="muted">{t("noplan")}</p>
              <Link className="btn" href="/assessment">
                {t("start")}
              </Link>
            </section>
          )}
        </>
      )}

      {open.length === 0 && mistakes.length > 0 && (
        <p className="evidence-note">
          {ar
            ? `أخطاؤك المفتوحة خلصت. ${mistakeSummary(mistakes)}`
            : `Nothing open in your mistake book right now. ${mistakeSummary(mistakes)}`}
        </p>
      )}
      <p className="evidence-note catalogue-note">
        {ar
          ? "المكتبة بتشمل دروس ومراجعات قصيرة. الأرقام من بيانات حسابك المحفوظة."
          : "The catalogue includes lessons and short reviews. Figures come from your saved account data."}
      </p>
    </Shell>
  );
}

function countChecked(records: Record<string, { checked?: boolean }>) {
  return Object.values(records ?? {}).filter((record) => record?.checked)
    .length;
}

/** Signed out, the line comes from this browser's own records, never from a server. */
function localDecision(
  local: Record<
    string,
    { done: number; total: number; label: string; href: string }
  > | null,
) {
  if (!local)
    return {
      sentence:
        "Today's decision: open Decide and size the first lot on your bench.",
      sectionKey: "today",
      href: "/decide",
      openActivities: 0,
      totalActivities: 0,
      plannedMinutes: 0,
      dueCards: 0,
    };
  const order = ["decide", "inspect", "supplier", "report"];
  const open = order
    .map((key) => ({ key, ...local[key] }))
    .filter((item) => item.done < item.total);
  if (!open.length)
    return {
      sentence:
        "Today's decision: every section has a saved record, so open a mock interview and answer one question out loud.",
      sectionKey: "today",
      href: "/mock-interview",
      openActivities: 0,
      totalActivities: 0,
      plannedMinutes: 0,
      dueCards: 0,
    };
  const first = open[0];
  const left = first.total - first.done;
  return {
    sentence: `Today's decision: open ${first.label} and clear ${left} ${left === 1 ? "record" : "records"} still waiting there.`,
    sectionKey: "today",
    href: first.href,
    openActivities: open.reduce(
      (sum, item) => sum + (item.total - item.done),
      0,
    ),
    totalActivities: order.reduce((sum, key) => sum + local[key].total, 0),
    plannedMinutes: 0,
    dueCards: 0,
  };
}
