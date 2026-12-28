"use client";
import Shell from "@/components/Shell";
import WelcomeTour, { WELCOME_KEY } from "@/components/WelcomeTour";
import { useI18n } from "@/lib/i18n";
import { useIdentity } from "@/lib/work/store";
import { useState } from "react";
import { supabase } from "@/lib/supabase";
import { useRouter } from "next/navigation";
export default function Settings() {
  const identity = useIdentity();
  const { lang, setLang, theme, setTheme } = useI18n(),
    ar = lang === "ar";
  const [welcome, setWelcome] = useState(false);
  return (
    <Shell>
      <p className="eyebrow">Azverba</p>
      <h1>{ar ? "خلّي التجربة على مزاجك" : "Make it yours"}</h1>
      <p className="page-intro">
        {ar
          ? "لغتك، مظهرك، وخطوتك الجاية."
          : "Your language, your appearance, your next step."}
      </p>
      <section className="card">
        <h2>{ar ? "اللغة والمظهر" : "Language & appearance"}</h2>
        <div className="settings-grid">
          <div>
            <p>{ar ? "لغة الواجهة" : "App language"}</p>
            <button className="ghost" onClick={() => setLang(ar ? "en" : "ar")}>
              {ar ? "English" : "العربية"}
            </button>
          </div>
          <label>
            {ar ? "المظهر" : "Appearance"}
            <select
              value={theme}
              onChange={(e) =>
                setTheme(e.target.value as "light" | "dark" | "system")
              }
            >
              <option value="system">
                {ar ? "حسب الجهاز" : "Follow device"}
              </option>
              <option value="light">{ar ? "فاتح" : "Light"}</option>
              <option value="dark">{ar ? "داكن" : "Dark"}</option>
            </select>
          </label>
        </div>
      </section>
      <section className="card">
        <h2>{ar ? "أول مرة هنا؟" : "Find your way around"}</h2>
        <p className="muted">
          {ar
            ? "جولة سريعة تعرفك على الدروس والتدريبات، تقدر تفتحها في أي وقت."
            : "A short introduction to lessons and practice. Replay it any time."}
        </p>
        <button className="ghost" onClick={() => setWelcome(true)}>
          {ar ? "شوف المقدمة تاني" : "Replay welcome tour"}
        </button>
      </section>
      <section className="card">
        <h2>
          Azverba <span className="pill">Interface redesign</span>
        </h2>
        <p>
          {ar
            ? "إنجليزي عملي لهندسة الجودة. نفس حسابك وتقدمك على الويب وأندرويد."
            : "Practical English for quality engineering. One account and learning history across web and Android."}
        </p>
        <p className="muted">
          {ar
            ? "ملاحظات الذكاء الاصطناعي للتعلّم، مش موافقة فنية. ما تكتبش بيانات سرية من شغلك."
            : "AI feedback is for learning, not technical approval. Do not submit confidential workplace information."}
        </p>
      </section>
      <section className="card">
        <h2>{ar ? "الحساب والمزامنة" : "Account & sync"}</h2>
        {identity.signedIn ? (
          <>
            <p className="muted">
              {ar
                ? "انت داخل بحساب، وتقدمك بيتزامن مع التطبيق على أندرويد."
                : "You are signed in, and your progress syncs with the Android app."}
            </p>
            <button
              className="ghost"
              onClick={async () => {
                await supabase().auth.signOut();
                window.location.reload();
              }}
            >
              {ar ? "تسجيل الخروج" : "Sign out"}
            </button>
          </>
        ) : (
          <>
            <p className="muted">
              {ar
                ? "انت شغال من غير حساب، وكل حاجة بتتحفظ في المتصفح ده. الدخول اختياري، للمزامنة بس."
                : "You are using Azverba without an account, and everything is saved in this browser. Signing in is optional, only for syncing."}
            </p>
            <a className="btn" href="/login">
              {ar ? "ادخل للمزامنة" : "Sign in to sync"}
            </a>
          </>
        )}
      </section>
      {welcome && (
        <WelcomeTour
          onDone={() => {
            try {
              localStorage.setItem(WELCOME_KEY, "1");
            } catch {}
            setWelcome(false);
          }}
        />
      )}
    </Shell>
  );
}
