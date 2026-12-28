"use client";
import { useEffect, useState } from "react";
import Link from "next/link";
import { supabase } from "@/lib/supabase";
import { inspectionEngine } from "@/lib/inspectionPath";
export default function InspectionSummary({
  ar,
  engine = inspectionEngine,
  href = "/practice/inspection",
  eyebrow = "IQC → NCR → SUPPLIER → EMAIL",
}: {
  ar: boolean;
  engine?: typeof inspectionEngine;
  href?: string;
  eyebrow?: string;
}) {
  const { parsePath, pathKey, pathPack, summary } = engine;
  const [info, setInfo] = useState<{
      completed: number;
      due: number;
      next: number;
    } | null>(null),
    [invalid, setInvalid] = useState(false);
  useEffect(() => {
    let active = true;
    async function read() {
      const { data } = await supabase().auth.getSession();
      if (!active) return;
      setInfo(null);
      setInvalid(false);
      const id = data.session?.user.id;
      if (!id) return;
      try {
        const raw = localStorage.getItem(pathKey(id));
        if (raw) {
          const s = parsePath(raw);
          if (s) setInfo(summary(s, Date.now()));
          else setInvalid(true);
        }
      } catch {
        setInvalid(true);
      }
    }
    read();
    const {
      data: { subscription },
    } = supabase().auth.onAuthStateChange(() => read());
    return () => {
      active = false;
      subscription.unsubscribe();
    };
  }, []);
  return (
    <Link href={href} className="path-home-entry">
      <p className="eyebrow">{eyebrow}</p>
      <h2>{ar ? pathPack.title.ar : pathPack.title.en}</h2>
      <p>
        {invalid
          ? ar
            ? "سجلك المحلي محتاج استرجاع. افتح المسار من غير استبدال صامت."
            : "Your local record needs recovery. Open it without silent replacement."
          : info
            ? ar
              ? `${info.completed} من ١٢ خطوة بسجل ومراجعة · ${info.due} كارت مراجعة ذاتية مستحق`
              : `${info.completed} of 12 recorded/revised steps · ${info.due} self-review cards due`
            : ar
              ? "ابدأ سلسلة موجهة، وبعدها طبّق على موقف مختلف وارجع للمراجعة."
              : "Start a guided chain, then transfer to a new situation and return for review."}
      </p>
      {info && info.next >= 0 && (
        <p>
          {ar
            ? pathPack.modules[info.next % 4].title.ar
            : pathPack.modules[info.next % 4].title.en}
        </p>
      )}
      <small>
        {ar
          ? "تقدم المسار محلي أو من نسختك السحابية المختارة، مش درجة مستوى ولا رصيد نشاط تلقائي."
          : "Path records are local or from your selected cloud copy, not proficiency or automatic activity credit."}
      </small>
    </Link>
  );
}
