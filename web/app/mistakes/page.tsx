"use client";
import { useEffect, useState } from "react";
import Link from "next/link";
import Shell from "@/components/Shell";
import { useI18n } from "@/lib/i18n";
import {
  answersMatch,
  drillList,
  kindName,
  mistakeSummary,
  norm,
  openMistakes,
  type Mistake,
} from "@/lib/work/coach";
import { answerMistake, loadMistakes, useOwner } from "@/lib/work/store";
import { Panel } from "@/components/WorkUI";

export default function Mistakes() {
  const { lang } = useI18n();
  const ar = lang === "ar";
  const uid = useOwner();
  const [all, setAll] = useState<Mistake[] | null>(null);
  const [queue, setQueue] = useState<Mistake[]>([]);
  const [index, setIndex] = useState(0);
  const [typed, setTyped] = useState("");
  const [verdict, setVerdict] = useState<"" | "right" | "wrong">("");
  const [fixed, setFixed] = useState(0);

  useEffect(() => {
    if (!uid) return;
    const list = loadMistakes(uid);
    setAll(list);
    setQueue(drillList(list));
  }, [uid]);

  const open = all ? openMistakes(all) : [];

  return (
    <Shell>
      <p className="eyebrow">
        {ar ? "تدريب · أخطاؤك" : "PRACTICE · YOUR MISTAKES"}
      </p>
      <h1>{ar ? "أخطاءك انت" : "Your own mistakes"}</h1>
      <p className="page-intro">
        {ar
          ? "جمل انت كتبتها والتطبيق صححها. اكتبها صح وبتختفي."
          : "Sentences you wrote, corrected by the app. Type each one right and it stops coming back."}
      </p>

      {all === null && (
        <Panel>
          <p role="status">
            {ar ? "بقرا أخطاءك المحفوظة…" : "Reading your saved mistakes…"}
          </p>
        </Panel>
      )}

      {all && queue.length === 0 && (
        <Panel title={ar ? "مفيش حاجة مستنية" : "Nothing waiting"}>
          <p>
            {ar
              ? "مفيش غلطة محفوظة مفتوحة دلوقتي. جاوب على سؤال مقابلة أو راجع كتابة، والإنجليزي اللي التطبيق يصححه بيتحفظ هنا."
              : "No saved mistake is open right now. Answer an interview question or check a piece of writing, and the English the app corrects lands here."}
          </p>
          <p className="muted">
            {mistakeSummary(all) ||
              (ar ? "لسه مفيش حاجة محفوظة." : "Nothing saved yet.")}
          </p>
          <div className="w-actions">
            <Link className="btn" href="/interview">
              {ar ? "اتدرب على إجابة مقابلة" : "Practise an interview answer"}
            </Link>
          </div>
        </Panel>
      )}

      {all && queue.length > 0 && index >= queue.length && (
        <Panel title={ar ? "خلصت النهاردة" : "Done for today"}>
          <p>
            <strong>
              {ar
                ? `${fixed} من ${queue.length} اتكتبوا صح.`
                : `${fixed} of ${queue.length} produced right.`}
            </strong>
          </p>
          <p className="muted">
            {ar
              ? "اللي جبته صح بيتأخر، واللي غلطت فيه بيفضل في التدريب. باقي غلطاتك مستنياك هنا."
              : "What you got right moves back; what you missed stays in the drill. The rest of your mistakes wait here."}
          </p>
          <div className="w-actions">
            <Link className="btn" href="/">
              {ar ? "ارجع لـToday" : "Back to Today"}
            </Link>
          </div>
        </Panel>
      )}

      {all &&
        queue.length > 0 &&
        index < queue.length &&
        (() => {
          const item = queue[index];
          return (
            <>
              <p className="muted">
                {ar
                  ? `غلطة ${index + 1} من ${queue.length}`
                  : `Mistake ${index + 1} of ${queue.length}`}
              </p>
              <Panel>
                <div className="w-count">
                  <span className="eyebrow">{kindName(item.kind, ar)}</span>
                  <span className="w-badge">
                    {item.times > 1
                      ? ar
                        ? `اتكررت ${item.times} مرات`
                        : `seen ${item.times} times`
                      : ar
                        ? "أول مرة"
                        : "first time"}
                  </span>
                </div>

                {item.sentence &&
                  norm(item.sentence) !== norm(item.original) && (
                    <div style={{ marginTop: 10 }}>
                      <p className="w-item-meta">
                        {ar ? "جملتك" : "Your sentence"}
                      </p>
                      <p dir="ltr" className="muted">
                        <em>{item.sentence}</em>
                      </p>
                    </div>
                  )}

                <div style={{ marginTop: 10 }}>
                  <p className="w-item-meta">{ar ? "انت كتبت" : "You wrote"}</p>
                  <p
                    dir="ltr"
                    className="muted"
                    style={{ textDecoration: "line-through" }}
                  >
                    {item.original}
                  </p>
                  <p className="w-item-meta">{ar ? "والصح" : "It should be"}</p>
                  <p
                    dir="ltr"
                    style={{ fontWeight: 700, color: "var(--accent)" }}
                  >
                    {item.corrected}
                  </p>
                  {item.rule && (
                    <p
                      dir="ltr"
                      className="muted"
                      style={{ fontSize: ".85rem" }}
                    >
                      {item.rule}
                    </p>
                  )}
                </div>

                <label className="w-field">
                  <span>
                    {ar ? "اكتبها تاني صح" : "Type it again, correctly"}
                  </span>
                  <textarea
                    dir="ltr"
                    rows={2}
                    value={typed}
                    onChange={(e) => {
                      setTyped(e.target.value);
                      setVerdict("");
                    }}
                  />
                </label>

                {verdict === "right" && (
                  <p className="ok">
                    {ar ? "✓ صح. دي اتأخرت." : "✓ Right. That one moves back."}
                  </p>
                )}
                {verdict === "wrong" && (
                  <div>
                    <p className="w-miss">
                      {ar
                        ? "لسه. اكتبها كمان مرة."
                        : "Not yet. Type it once more."}
                    </p>
                    <p dir="ltr">{item.corrected}</p>
                  </div>
                )}

                <div className="w-actions">
                  <button
                    className="btn"
                    disabled={!typed.trim()}
                    onClick={() => {
                      const right = answersMatch(typed, item.corrected);
                      setVerdict(right ? "right" : "wrong");
                      if (right) setFixed((n) => n + 1);
                      const next = answerMistake(uid, item, right);
                      setAll(next);
                    }}
                  >
                    {ar ? "صحّح" : "Check"}
                  </button>
                  <button
                    className="ghost"
                    onClick={() => {
                      setTyped("");
                      setVerdict("");
                      setIndex(index + 1);
                    }}
                  >
                    {verdict
                      ? ar
                        ? "الغلطة اللي بعدها"
                        : "Next mistake"
                      : ar
                        ? "تخطي"
                        : "Skip"}
                  </button>
                </div>
              </Panel>
            </>
          );
        })()}

      {all && open.length > 0 && (
        <p className="evidence-note">
          {ar
            ? `محفوظة في المتصفح ده من التصحيحات اللي انت طلبتها. مفيش استدعاء ذكاء اصطناعي هنا. ${mistakeSummary(all)}`
            : `Kept in this browser from the corrections you already asked for. No AI call is made here, so the drill works with the server asleep. ${mistakeSummary(all)}`}
        </p>
      )}
    </Shell>
  );
}
