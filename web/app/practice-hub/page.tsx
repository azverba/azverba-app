"use client";
import Shell from "@/components/Shell";
import Link from "next/link";
import Icon from "@/components/Icon";
import { useI18n } from "@/lib/i18n";
export default function PracticeHub() {
  const { lang } = useI18n(),
    ar = lang === "ar";
  const groups = [
    {
      en: "Write",
      ar: "اكتب",
      icon: "writing",
      links: [
        ["/writing", "Writing Lab", "مختبر الكتابة"],
        ["/my-words", "My own words", "كلماتي من شغلي"],
        [
          "/practice",
          "Practice Studio & sentence workshop",
          "التدريب العملي وورشة الجمل",
        ],
      ],
    },
    {
      en: "Speak",
      ar: "اتكلم",
      icon: "conversation",
      links: [
        ["/conversation", "Business conversation", "محادثة العمل"],
        ["/speaking", "Recognized-word check", "فحص الكلمات المنطوقة"],
        ["/interview", "Interview answers", "إجابات المقابلة"],
        ["/mock-interview", "Mock interview", "مقابلة تجريبية"],
        [
          "/spoken-interview",
          "15-minute spoken interview",
          "مقابلة منطوقة ١٥ دقيقة",
        ],
        ["/mistakes", "Your mistakes", "أخطاءك"],
      ],
    },
    {
      en: "Listen",
      ar: "اسمع",
      icon: "speaking",
      links: [
        ["/lessons", "Lesson listening", "استماع الدروس"],
        [
          "/practice/failure-analysis",
          "Listen, reconcile and report",
          "اسمع وصحح واكتب التقرير",
        ],
      ],
    },
    {
      en: "Investigate",
      ar: "حلّل",
      icon: "assessment",
      links: [
        ["/practice/failure-analysis", "Failure analysis", "تحليل الأعطال"],
        [
          "/practice/investigation",
          "Investigation & corrective-action review",
          "التحقيق ومراجعة الإجراء التصحيحي",
        ],
      ],
    },
    {
      en: "Apply",
      ar: "طبّق",
      icon: "learn",
      links: [
        [
          "/practice/inspection",
          "Inspection to supplier follow-up",
          "من الفحص لمتابعة المورد",
        ],
        [
          "/practice/handoff",
          "Outgoing inspection to customer handoff",
          "من فحص الشحن لتسليم العميل",
        ],
        [
          "/practice/systems",
          "Audit to improvement review",
          "من التدقيق لمراجعة التحسين",
        ],
      ],
    },
  ];
  return (
    <Shell>
      <p className="eyebrow">
        {ar ? "اتدرّب / استخدم اللي اتعلمته" : "PRACTICE / PUT IT TO USE"}
      </p>
      <h1>
        {ar ? "موقف حقيقي. مهارة واضحة." : "Real situations. Clear skills."}
      </h1>
      <p className="page-intro">
        {ar
          ? "اختار مهارة واحدة، أو افتح مسار شغل متكامل. استخدم بيانات خيالية، مش أسرار شغلك."
          : "Choose one skill or a connected work path. Use fictional details, never confidential work data."}
      </p>
      <div className="az-practice-groups">
        {groups.map((g) => (
          <section key={g.en} className="az-skill-group">
            <h2>
              <Icon name={g.icon} />
              {ar ? g.ar : g.en}
            </h2>
            {g.links.map(([href, en, arabic]) => (
              <Link href={href} key={href}>
                {ar ? arabic : en}
                <Icon name="arrow" size={18} />
              </Link>
            ))}
          </section>
        ))}
      </div>
      <p className="evidence-note">
        {ar
          ? "فحص النطق يقارن الكلمات التي سمعها النظام، ولا يقيس اللكنة أو مخارج الحروف. الصوت والذكاء الاصطناعي يعملان عندما تطلبهما."
          : "Speaking compares recognized words, not accent or phonemes. Audio and AI run only when you ask."}
      </p>
    </Shell>
  );
}
