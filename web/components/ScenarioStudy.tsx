"use client";
import { useI18n } from "@/lib/i18n";
export default function ScenarioStudy({ s }: { s: any }) {
  const { lang } = useI18n();
  return (
    <div dir="ltr">
      <h3>Fictional case</h3>
      <p>{s.description || s.facts}</p>
      <h3>Learning objectives</h3>
      <ul>{s.learning_objectives?.map((x: string) => <li key={x}>{x}</li>)}</ul>
      <p>{s.instructions}</p>
      <p>{s.vocabulary?.join(" · ")}</p>
      <ul>
        {s.expected_expressions?.map((x: string) => <li key={x}>{x}</li>)}
      </ul>
      <h3>Model dialogue</h3>
      {s.model_dialogue?.map((x: any, i: number) => (
        <p key={i}>
          <strong>{x.speaker}:</strong> {x.text}
        </p>
      ))}
      <h3>Suggested responses</h3>
      {s.suggested_responses?.map((x: string) => <p key={x}>{x}</p>)}
      <h3>Common mistakes</h3>
      {s.common_mistakes?.map((x: any, i: number) => (
        <p key={i}>
          <mark>{x.before}</mark>
          <br />
          {x.explanation}
        </p>
      ))}
      <h3>Grammar in context</h3>
      {s.grammar_explanations?.map((x: any, i: number) => (
        <div key={i}>
          <p>{x.en}</p>
          {lang === "ar" && <p dir="rtl">{x.ar}</p>}
        </div>
      ))}
      <h3>Final task, no AI required</h3>
      <p>{s.final_task}</p>
    </div>
  );
}
