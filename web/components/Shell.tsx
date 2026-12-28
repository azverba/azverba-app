"use client";
import WelcomeTour, { WELCOME_KEY } from "./WelcomeTour";
import DeveloperCredit from "./DeveloperCredit";
import Brand from "./Brand";
import Icon from "./Icon";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { ReactNode, useEffect, useState } from "react";
import { supabase } from "@/lib/supabase";
import { useI18n } from "@/lib/i18n";
export default function Shell({ children }: { children: ReactNode }) {
  const { t, lang } = useI18n(),
    ar = lang === "ar";
  const path = usePathname(),
    router = useRouter();
  const [ready, setReady] = useState(false);
  const [welcome, setWelcome] = useState(false);
  useEffect(() => {
    if (ready) {
      try {
        if (!localStorage.getItem(WELCOME_KEY)) setWelcome(true);
      } catch {}
    }
  }, [ready]);
  function finishWelcome() {
    try {
      localStorage.setItem(WELCOME_KEY, "1");
    } catch {}
    setWelcome(false);
  }
  useEffect(() => {
    let uid = "";
    const update = (session: any) => {
      const next = session?.user?.id ?? "";
      if (uid && next && uid !== next) {
        window.location.reload();
        return;
      }
      uid = next;
      setReady(true);
    };
    supabase()
      .auth.getSession()
      .then(({ data }) => update(data.session))
      .catch(() => setReady(true));
    const {
      data: { subscription },
    } = supabase().auth.onAuthStateChange((_event, session) => update(session));
    return () => subscription.unsubscribe();
  }, []);

  const todayPages = [
    "/",
    "/decide",
    "/supplier",
    "/inspect",
    "/monthly-report",
    "/reference",
  ];
  const practicePages = [
    "/writing",
    "/conversation",
    "/speaking",
    "/interview",
    "/mock-interview",
    "/spoken-interview",
    "/mistakes",
    "/my-words",
  ];
  const active = (h: string) =>
    h === "/"
      ? todayPages.includes(path)
      : h === "/lessons"
        ? path.startsWith("/lessons") || path === "/vocabulary"
        : h === "/practice-hub"
          ? path.startsWith("/practice") || practicePages.includes(path)
          : h === "/progress"
            ? ["/progress", "/assessment", "/report"].includes(path)
            : path === h;
  const destinations = [
    ["/", "today", "today"],
    ["/lessons", ar ? "اتعلّم" : "Learn", "learn"],
    ["/practice-hub", ar ? "اتدرّب" : "Practice", "writing"],
    ["/progress", ar ? "تقدمك" : "Progress", "report"],
  ];
  const navigation = () =>
    destinations.map(([h, label, icon]) => (
      <Link key={h} href={h} aria-current={active(h) ? "page" : undefined}>
        <Icon name={icon} />
        <span>{label === "today" ? t("today") : label}</span>
      </Link>
    ));
  if (!ready)
    return (
      <main className="app-opening" role="status">
        <Brand />
        <span className="loading-line" />
        {t("loading")}
      </main>
    );
  return (
    <>
      <a className="skip-link" href="#main-content">
        {ar ? "انتقل للمحتوى" : "Skip to content"}
      </a>
      <div className="az-shell">
        <aside className="az-sidebar">
          <Link href="/" className="brand-link" aria-label="Azverba">
            <Brand />
          </Link>
          <nav
            className="az-navigation"
            aria-label={ar ? "التنقل الرئيسي" : "Main navigation"}
          >
            {navigation()}
          </nav>
          <Link className="az-profile" href="/settings">
            <Icon name="settings" />
            {ar ? "حسابك والإعدادات" : "Account & settings"}
          </Link>
        </aside>
        <div className="az-main-column">
          <header className="az-app-header">
            <Link href="/" className="brand-link" aria-label="Azverba">
              <Brand compact />
            </Link>
            <Link
              className="az-avatar"
              href="/settings"
              aria-label={ar ? "حسابك والإعدادات" : "Account and settings"}
            >
              <Icon name="settings" />
            </Link>
          </header>
          <main id="main-content">
            {children}
            <DeveloperCredit />
          </main>
        </div>
      </div>
      <nav
        className="az-bottom-nav"
        aria-label={ar ? "التنقل الرئيسي" : "Main navigation"}
      >
        {navigation()}
      </nav>
      {welcome && <WelcomeTour onDone={finishWelcome} />}
    </>
  );
}
