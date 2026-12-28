"use client";
import DeveloperCredit from "@/components/DeveloperCredit";
import Brand from "@/components/Brand";
import Icon from "@/components/Icon";
import WelcomeTour, { WELCOME_KEY } from "@/components/WelcomeTour";
import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { supabase } from "@/lib/supabase";
import { useI18n } from "@/lib/i18n";
export default function Login() {
  const { t, lang, setLang } = useI18n();
  const ar = lang === "ar";
  const router = useRouter();
  const [welcome, setWelcome] = useState(false);
  useEffect(() => {
    try {
      if (!localStorage.getItem(WELCOME_KEY)) setWelcome(true);
    } catch {}
  }, []);
  function finishWelcome() {
    try {
      localStorage.setItem(WELCOME_KEY, "1");
    } catch {}
    setWelcome(false);
  }
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [msg, setMsg] = useState("");
  const [busy, setBusy] = useState(false);
  async function go(mode: "in" | "up") {
    setMsg("");
    const address = email.trim();
    if (!address || !password) {
      setMsg(
        ar
          ? "اكتب بريدك وكلمة المرور الأول، وبعدين اختار دخول أو إنشاء حساب."
          : "Enter your email and password first, then choose Sign in or Create account.",
      );
      return;
    }
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(address)) {
      setMsg(ar ? "اكتب بريد إلكتروني صحيح." : "Enter a valid email address.");
      return;
    }
    if (mode === "up" && password.length < 6) {
      setMsg(
        ar
          ? "اختار كلمة مرور من ٦ حروف على الأقل."
          : "Choose a password with at least 6 characters.",
      );
      return;
    }
    setBusy(true);
    try {
      const r =
        mode === "in"
          ? await supabase().auth.signInWithPassword({
              email: address,
              password,
            })
          : await supabase().auth.signUp({ email: address, password });
      if (r.error) setMsg(r.error.message);
      else if (mode === "up" && !r.data.session)
        setMsg(
          ar
            ? "راجع بريدك عشان تأكد الحساب، وبعدين ادخل."
            : "Check your email to confirm your account, then sign in.",
        );
      else router.replace("/");
    } catch (e: any) {
      setMsg(e.message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <main className="login-page">
      <section className="login-story">
        <Brand />
        <h1>
          {ar ? (
            <>
              خطوتك الجاية،
              <br />
              <span>بإنجليزي أقوى.</span>
            </>
          ) : (
            <>
              Your next step,
              <br />
              <span>in better English.</span>
            </>
          )}
        </h1>
        <p>
          {ar
            ? "تقارير أوضح. محادثات أسهل. إنجليزي عملي لهندسة الجودة، خطوة بخطوة."
            : "Clearer reports. Better conversations. Practical English for quality work, one step at a time."}
        </p>
        <div className="login-features">
          <span>{ar ? "دروس عملية" : "Focused lessons"}</span>
          <span>{ar ? "مواقف من الشغل" : "Workplace practice"}</span>
          <span>{ar ? "تقدمك في مكان واحد" : "Your progress, together"}</span>
        </div>
      </section>
      <section className="login-form">
        <div className="login-tools">
          <button className="ghost" onClick={() => setLang(ar ? "en" : "ar")}>
            {ar ? "English" : "العربية"}
          </button>
          <button className="text-button" onClick={() => setWelcome(true)}>
            {ar ? "جولة سريعة" : "Take a quick tour"}
            <Icon name="arrow" size={16} />
          </button>
        </div>
        <div className="card login-card">
          <h2>{ar ? "أهلاً بيك" : "Welcome to Azverba"}</h2>
          <p className="muted">
            {ar
              ? "عندك حساب؟ ادخل وكمّل. أول مرة؟ اكتب بريدك وكلمة مرور جديدة، واختار إنشاء حساب."
              : "Sign in to pick up where you left off. New here? Enter your email and a new password, then choose Create account."}
          </p>
          <label>
            {t("email")}
            <input
              type="email"
              autoComplete="email"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
            />
          </label>
          <label>
            {t("password")}
            <input
              type="password"
              autoComplete="current-password"
              required
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />
          </label>
          <div className="login-actions">
            <button disabled={busy} onClick={() => go("in")}>
              {busy ? t("loading") : t("signin")}
            </button>
            <button className="ghost" disabled={busy} onClick={() => go("up")}>
              {t("signup")}
            </button>
          </div>
          {msg && (
            <p dir="auto" className="err" role="alert">
              {msg}
            </p>
          )}
          <p className="login-note">
            {ar
              ? "ملاحظات الذكاء الاصطناعي للتعلّم. ما تستخدمش بيانات سرية من شغلك."
              : "AI feedback supports learning. Keep confidential work information out of your practice."}
          </p>
          <p className="login-note">
            <a href="/">
              {ar
                ? "كمّل من غير حساب، وشغلك بيتحفظ في المتصفح ده."
                : "Continue without an account. Your work is saved in this browser."}
            </a>
          </p>
        </div>
        <DeveloperCredit />
      </section>
      {welcome && <WelcomeTour onDone={finishWelcome} />}
    </main>
  );
}
