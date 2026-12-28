"use client";
import { useEffect, useState } from "react";
import Link from "next/link";
import Shell from "@/components/Shell";
import InspectionPath from "@/components/InspectionPath";
import { systemsEngine } from "@/lib/systemsPath";
import { useI18n } from "@/lib/i18n";
import { supabase } from "@/lib/supabase";
export default function SystemsPathPage() {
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
        <InspectionPath
          key={owner}
          owner={owner}
          ar={ar}
          engine={systemsEngine}
          resource="systems-path"
        />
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
