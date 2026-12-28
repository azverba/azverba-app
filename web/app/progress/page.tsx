"use client";
import Shell from "@/components/Shell";
import Link from "next/link";
import LearningInsights from "@/components/LearningInsights";
import { useI18n } from "@/lib/i18n";
export default function Progress() {
  const { lang } = useI18n(),
    ar = lang === "ar";
  return (
    <Shell>
      <p className="eyebrow">
        {ar ? "تقدمك / الدليل قبل الأرقام" : "PROGRESS / EVIDENCE FIRST"}
      </p>
      <h1>
        {ar
          ? "شوف اللي اتسجّل. واعرف خطوتك."
          : "See your evidence. Find your next step."}
      </h1>
      <p className="page-intro">
        {ar
          ? "إنجازك وسجلك وتقديراتك المحفوظة. الأرقام غير المتاحة ليست صفرا."
          : "Your saved activity, history and learning estimates. Unavailable figures are not zero."}
      </p>
      <div className="az-progress-links">
        <Link href="/assessment">
          {ar ? "ابدأ أو كمّل التقييم" : "Start or resume assessment"}
        </Link>
        <Link href="/report">
          {ar ? "نتائج التقييم والسجل" : "Assessment results & history"}
        </Link>
        <Link href="/vocabulary">
          {ar ? "مفرداتك ومراجعاتك" : "Vocabulary & reviews"}
        </Link>
      </div>
      <LearningInsights />
    </Shell>
  );
}
