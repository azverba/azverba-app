"use client";
import { createContext, useContext, useEffect, useState, ReactNode } from "react";
type Lang = "en" | "ar"; type Theme = "light" | "dark" | "system";
const T: Record<string, Record<Lang, string>> = {
  practiceStudio:{en:"Practice Studio",ar:"تدريب عملي"},
  vocabulary:{en:"Vocabulary",ar:"المفردات"},
  settings:{en:"Settings",ar:"الإعدادات"},
  lessons: {en: "Lessons & videos", ar: "الدروس والفيديوهات"}, conversation: {en: "Business conversation", ar: "محادثة العمل"},
  speaking: {en: "Speaking check", ar: "فحص النطق"}, today: { en: "Today", ar: "اليوم" }, assessment: { en: "Assessment", ar: "التقييم" }, writing: { en: "Writing Lab", ar: "مختبر الكتابة" },
  report: { en: "Results", ar: "النتائج" }, signout: { en: "Sign out", ar: "تسجيل الخروج" },
  signin: { en: "Sign in", ar: "تسجيل الدخول" }, signup: { en: "Create account", ar: "إنشاء حساب" },
  email: { en: "Email", ar: "البريد الإلكتروني" }, password: { en: "Password", ar: "كلمة المرور" },
  start: { en: "Start diagnostic", ar: "ابدأ التقييم" }, next: { en: "Submit answer", ar: "إرسال الإجابة" },
  loading: { en: "Loading…", ar: "جارٍ التحميل…" }, minutes: { en: "min", ar: "دقيقة" },
  evaluate: { en: "Evaluate", ar: "قيّم" }, teacher: { en: "Teacher", ar: "معلم" }, editor: { en: "Editor", ar: "محرر" },
  noplan: { en: "No plan yet. Complete the diagnostic assessment first.", ar: "لا توجد خطة بعد. أكمل التقييم التشخيصي أولًا." },
};
const Ctx = createContext<{ lang: Lang; setLang: (l: Lang) => void; theme: Theme; setTheme: (t: Theme) => void; t: (k: string) => string }>(null as any);
export function Providers({ children }: { children: ReactNode }) {
  const [lang, setLang] = useState<Lang>("en"); const [theme, setTheme] = useState<Theme>("system");
  useEffect(() => { try { setLang((localStorage.getItem("lang") as Lang) || "en"); setTheme((localStorage.getItem("theme") as Theme) || "system"); } catch {} }, []);
  useEffect(() => {
    document.documentElement.lang = lang; document.documentElement.dir = lang === "ar" ? "rtl" : "ltr";
    if (theme === "system") document.documentElement.removeAttribute("data-theme"); else document.documentElement.setAttribute("data-theme", theme);
    try { localStorage.setItem("lang", lang); localStorage.setItem("theme", theme); } catch {}
  }, [lang, theme]);
  return <Ctx.Provider value={{ lang, setLang, theme, setTheme, t: (k) => T[k]?.[lang] ?? k }}>{children}</Ctx.Provider>;
}
export const useI18n = () => useContext(Ctx);
