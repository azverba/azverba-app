"use client";
import { useEffect, useState } from "react";
import Link from "next/link";
import Shell from "@/components/Shell";
import FailureAnalysis from "@/components/FailureAnalysis";
import { useI18n } from "@/lib/i18n";
import { supabase } from "@/lib/supabase";
export default function FailureAnalysisPage() {
  const { lang } = useI18n(),
    ar = lang === "ar";
  const [owner, setOwner] = useState("");
  useEffect(() => {
    let active = true;
    supabase()
      .auth.getSession()
      .then(({ data }) => {
        if (active) setOwner(data.session?.user.id || "");
      });
    const {
      data: { subscription },
    } = supabase().auth.onAuthStateChange((_e, s) => {
      if (active) setOwner(s?.user.id || "");
    });
    return () => {
      active = false;
      subscription.unsubscribe();
    };
  }, []);
  return (
    <Shell>
      <p>
        <Link href="/practice">
          {ar ? "ارجع للتدريب العملي" : "Back to Practice Studio"}
        </Link>
      </p>
      {owner ? (
        <FailureAnalysis key={owner} owner={owner} ar={ar} />
      ) : (
        <p role="status">
          {ar
            ? "جارٍ فتح التدريب للحساب الحالي"
            : "Opening practice for the current account"}
        </p>
      )}
    </Shell>
  );
}
