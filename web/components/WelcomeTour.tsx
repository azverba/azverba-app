"use client";
import { useEffect, useRef, useState } from "react";
import { useI18n } from "@/lib/i18n";
import Brand from "./Brand";
import Icon from "./Icon";
// The creator introduction is new. Never reuse or clear the earlier onboarding flag.
export const WELCOME_KEY = "azverba.creator-introduction.v1";
export default function WelcomeTour({ onDone }: { onDone: () => void }) {
  const { lang, setLang } = useI18n(),
    ar = lang === "ar";
  const [step, setStep] = useState(0);
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    dialog.current?.showModal();
    return () => {
      dialog.current?.close();
    };
  }, []);
  const titles = ar
    ? [
        "إنجليزي ينفعك في شغلك.",
        "خطوات صغيرة. ممارسة حقيقية.",
        "ابدأ من مستواك، وكمل براحتك.",
      ]
    : [
        "English you can put to work.",
        "Small steps. Real practice.",
        "Your level. Your pace.",
      ];
  const descriptions = ar
    ? [
        "من رسالة للمورد لتقرير جودة واضح. اتعلم اللغة، وبعدين استخدمها في مواقف قريبة من شغلك.",
        "درس مفهوم، مثال عملي، وتمرين قصير. اختار الكتابة أو المحادثة أو النطق، حسب اللي محتاجه.",
        "ابدأ بتقييم تقريبي، أو تصفح الدروس الأول. أدوات الذكاء الاصطناعي والصوت بتشتغل لما تطلبها، مش لوحدها.",
      ]
    : [
        "From a supplier email to a clear quality report. Learn the language, then use it in familiar work situations.",
        "A focused lesson, a practical example, a short check. Choose writing, conversation or speaking for the skill you need.",
        "Start with an estimated-level diagnostic, or explore the lessons first. AI and audio tools run when you ask, never by themselves.",
      ];
  return (
    <dialog
      className="welcome-dialog"
      ref={dialog}
      onCancel={onDone}
      aria-labelledby="welcome-heading"
    >
      <div className="welcome-inner">
        <header className="welcome-top">
          <Brand compact />
          <button className="ghost" onClick={() => setLang(ar ? "en" : "ar")}>
            {ar ? "English" : "العربية"}
          </button>
        </header>
        <div className="welcome-portrait">
          <img
            src="/abdelaziz.jpg"
            alt={ar ? "عبدالعزيز عمرو" : "Abdelaziz Amr"}
          />
          <p>
            {ar
              ? "أهلاً بيك، أنا عبدالعزيز عمرو."
              : "Welcome, I’m Abdelaziz Amr."}
          </p>
          <small>
            {ar
              ? "عملت المساحة دي عشان الإنجليزي يبقى جزء من شغلك."
              : "I built this space to help you put English to work."}
          </small>
        </div>
        <div className="welcome-copy" key={step}>
          <p className="eyebrow">
            {ar ? "أهلاً بيك في Azverba" : "WELCOME TO AZVERBA"} ·{" "}
            <bdi>{step + 1} / 3</bdi>
          </p>
          <h1 id="welcome-heading">{titles[step]}</h1>
          <p className="muted">{descriptions[step]}</p>
          {step === 2 && (
            <p className="welcome-note">
              {ar
                ? "النتيجة للتعلّم، مش شهادة معتمدة. وما تكتبش بيانات سرية من شغلك."
                : "This is learning support, not a certification. Keep confidential work information out of your practice."}
            </p>
          )}
        </div>
        <div
          className="tour-dots"
          aria-label={ar ? `الخطوة ${step + 1} من ٣` : `Step ${step + 1} of 3`}
        >
          {[0, 1, 2].map((i) => (
            <span key={i} className={i === step ? "active" : ""} />
          ))}
        </div>
        <footer className="welcome-actions">
          <button
            className="ghost"
            onClick={step === 0 ? onDone : () => setStep(step - 1)}
          >
            {step === 0
              ? ar
                ? "تخطي المقدمة"
                : "Skip tour"
              : ar
                ? "السابق"
                : "Back"}
          </button>
          <button
            autoFocus
            onClick={() => (step === 2 ? onDone() : setStep(step + 1))}
          >
            {step === 2
              ? ar
                ? "يلا نبدأ"
                : "Get started"
              : ar
                ? "التالي"
                : "Continue"}
            <Icon name="arrow" size={18} />
          </button>
        </footer>
      </div>
    </dialog>
  );
}
