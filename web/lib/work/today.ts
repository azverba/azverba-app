import type { WorkPointer } from "./session";

/** The one English sentence Today opens on, built only from data the app already has. */
export type TodayDecision = {
  sentence: string;
  sectionKey: string;
  openActivities: number;
  totalActivities: number;
  plannedMinutes: number;
  dueCards: number;
};

const minutesText = (m: number) => (m === 1 ? "1 minute" : `${m} minutes`);
const skillWord = (kind: string) =>
  kind === "business_communication"
    ? "business communication"
    : kind === "quality_terminology"
      ? "quality vocabulary"
      : kind === ""
        ? "your plan"
        : kind.replace(/_/g, " ");

export function decide(
  plan: any,
  analytics: any,
  planMissing: boolean,
  planUnavailable: boolean,
): TodayDecision {
  const activities: any[] = Array.isArray(plan?.activities)
    ? plan.activities
    : [];
  const due = Number(plan?.due_cards ?? analytics?.cards?.due ?? 0) || 0;
  const planned =
    Number(
      plan?.target_minutes ??
        activities.reduce(
          (sum, a) => sum + (Number(a?.planned_minutes) || 0),
          0,
        ),
    ) || 0;

  if (planUnavailable)
    return {
      sentence:
        "Today's decision is on hold until the plan loads: reconnect, and this line fills in from your saved copy.",
      sectionKey: "today",
      openActivities: 0,
      totalActivities: 0,
      plannedMinutes: planned,
      dueCards: due,
    };
  if (planMissing || !plan)
    return {
      sentence:
        "Today's decision: finish the assessment, so tomorrow's line knows what to tell you.",
      sectionKey: "progress",
      openActivities: 0,
      totalActivities: 0,
      plannedMinutes: planned,
      dueCards: due,
    };

  const open = activities.filter(
    (a) => a?.status !== "done" && a?.status !== "skipped",
  );
  if (open.length) {
    const top = [...open].sort(
      (a, b) =>
        (Number(b?.planned_minutes) || 0) - (Number(a?.planned_minutes) || 0) ||
        String(a?.kind).localeCompare(String(b?.kind)),
    )[0];
    const minutes = Number(top?.planned_minutes) || 0;
    const rest = open.length - 1;
    const sentence =
      rest <= 0
        ? `Today's decision: start with ${skillWord(top?.kind ?? "")} for ${minutesText(minutes)}, the last thing your plan asks for today.`
        : rest === 1
          ? `Today's decision: start with ${skillWord(top?.kind ?? "")} for ${minutesText(minutes)}, then clear the 1 activity still open.`
          : `Today's decision: start with ${skillWord(top?.kind ?? "")} for ${minutesText(minutes)}, then clear the ${rest} activities still open.`;
    return {
      sentence,
      sectionKey: "learn",
      openActivities: open.length,
      totalActivities: activities.length,
      plannedMinutes: planned,
      dueCards: due,
    };
  }
  if (due > 0)
    return {
      sentence: `Today's decision: close the day on ${due} due cards, since the plan itself is already done.`,
      sectionKey: "learn",
      openActivities: 0,
      totalActivities: activities.length,
      plannedMinutes: planned,
      dueCards: due,
    };
  return {
    sentence:
      "Today's decision: stop here, nothing is due and the plan is complete.",
    sectionKey: "progress",
    openActivities: 0,
    totalActivities: activities.length,
    plannedMinutes: planned,
    dueCards: due,
  };
}

/** The one thing waiting: his next recommended lesson, or the words due. Never more than one. */
export type OneThing = {
  title: string;
  why: string;
  minutes: number;
  href: string;
  kind: "lesson" | "cards";
};

export function oneThing(rec: any, analytics: any): OneThing | null {
  const lesson = rec?.lessons?.[0];
  if (lesson?.title) {
    return {
      title: String(lesson.title),
      why: String(lesson.objective || lesson.reason || ""),
      minutes: Number(lesson.minutes) || 10,
      href: `/lessons/${lesson.id}`,
      kind: "lesson",
    };
  }
  const due = Number(analytics?.cards?.due ?? rec?.due_cards ?? 0) || 0;
  if (due > 0)
    return {
      title: due === 1 ? "Review 1 saved word" : `Review ${due} saved words`,
      why: "They are due today and take about three minutes.",
      minutes: 3,
      href: "/vocabulary",
      kind: "cards",
    };
  return null;
}

export type Growth = {
  units: number;
  streak: number;
  activeDays: number;
  points: number;
  stage: number;
  nextAt: number;
};

export function growth(analytics: any): Growth {
  const units = Number(analytics?.completed_lessons) || 0;
  const streak = Number(analytics?.streak) || 0;
  const activeDays = Number(analytics?.consistency?.active_days_7) || 0;
  const points = units + streak;
  const stage =
    points >= 16
      ? 5
      : points >= 10
        ? 4
        : points >= 6
          ? 3
          : points >= 3
            ? 2
            : points >= 1
              ? 1
              : 0;
  const nextAt = [1, 3, 6, 10, 16, 0][stage];
  return { units, streak, activeDays, points, stage, nextAt };
}

export const STAGE_NAMES = [
  { en: "Seed", ar: "بذرة" },
  { en: "Sprout", ar: "برعم" },
  { en: "Sapling", ar: "شتلة" },
  { en: "Young tree", ar: "شجرة صغيرة" },
  { en: "Fruiting tree", ar: "شجرة بتثمر" },
  { en: "Grown tree", ar: "شجرة كبيرة" },
];

/** The eight sections, in the order a working day opens them. */
export const SECTIONS = [
  {
    key: "today",
    number: 1,
    en: "Today",
    ar: "اليوم",
    purposeEn:
      "One English line: today's decision, and the section to open next.",
    purposeAr: "سطر إنجليزي واحد: قرار النهاردة، والقسم اللي تفتحه بعده.",
    href: "/",
  },
  {
    key: "decide",
    number: 2,
    en: "Decide",
    ar: "اقرر",
    purposeEn:
      "A lot on the bench: size the sample from the lot and the AQL, read the accept and reject numbers, then decide.",
    purposeAr:
      "لوط على الترابيزة: حدد العينة من حجم اللوط والـAQL، اقرا أرقام القبول والرفض، وبعدين قرر.",
    href: "/decide",
  },
  {
    key: "supplier",
    number: 3,
    en: "Supplier",
    ar: "المورد",
    purposeEn:
      "A supplier's bad month: containment, root cause, corrective action, verification and a date.",
    purposeAr: "شهر وحش لمورد: احتواء، سبب جذري، إجراء تصحيحي، تحقق وميعاد.",
    href: "/supplier",
  },
  {
    key: "inspect",
    number: 4,
    en: "Inspect",
    ar: "افحص",
    purposeEn:
      "A lot on your bench: what arrived, what the standard says, what you see. Decide, name the defect, write the NCR line.",
    purposeAr:
      "لوط على ترابيزتك: إيه اللي وصل، المواصفة بتقول إيه، وإنت شايف إيه.",
    href: "/inspect",
  },
  {
    key: "report",
    number: 5,
    en: "Report",
    ar: "التقرير",
    purposeEn:
      "A month of numbers: rank by defect rate, name the supplier, the material and the defect, then say the action.",
    purposeAr:
      "شهر أرقام: رتّب بالمعدل، سمّي المورد والمادة والعيب، وقول الإجراء.",
    href: "/monthly-report",
  },
  {
    key: "reference",
    number: 6,
    en: "Reference",
    ar: "المراجع",
    purposeEn:
      "Your own sheets for the desk: the AQL table, the defect classes, the NCR flow, and the 8D.",
    purposeAr:
      "أوراقك على الترازة: جدول الـAQL، فئات العيوب، مسار الـNCR، والـ8D.",
    href: "/reference",
  },
  {
    key: "learn",
    number: 7,
    en: "Learn",
    ar: "تعلّم",
    purposeEn:
      "The English path you already have, folded into one place, ten minutes a day.",
    purposeAr:
      "مسار الإنجليزي اللي موجود، مطوي جوه مكان واحد، عشر دقايق في اليوم.",
    href: "/lessons",
  },
  {
    key: "progress",
    number: 8,
    en: "Progress",
    ar: "تقدّمك",
    purposeEn: "Small: the streak, what moved, and the next step.",
    purposeAr: "صغير: الستريك، وإيه اللي اتحرك، والخطوة الجاية.",
    href: "/progress",
  },
];

export const PATH_HREF: Record<string, string> = {
  "inspection-path": "/practice/inspection",
  investigation10: "/practice/investigation",
  handoff11: "/practice/handoff",
  systems12: "/practice/systems",
};

export function resumeHref(pointer: WorkPointer | null): string {
  if (!pointer) return "/practice/inspection";
  return PATH_HREF[pointer.resource] ?? "/practice/inspection";
}
