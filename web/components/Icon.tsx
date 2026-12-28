import { CSSProperties } from "react";
const paths: Record<string, string> = {
  volume: "M11 5 6 9H3v6h3l5 4ZM15 8a6 6 0 0 1 0 8M18 5a10 10 0 0 1 0 14",
  stop: "M6 6h12v12H6Z",
  volumeOff: "M11 5 6 9H3v6h3l5 4ZM16 9l6 6M22 9l-6 6",
  today: "m3 10 9-7 9 7v10a1 1 0 0 1-1 1h-5v-7H9v7H4a1 1 0 0 1-1-1Z",
  learn:
    "M12 5v16M3 3h5a4 4 0 0 1 4 2 4 4 0 0 1 4-2h5v16h-5a4 4 0 0 0-4 2 4 4 0 0 0-4-2H3Z",
  vocabulary: "M5 3h14v18l-7-4-7 4ZM9 7h6M9 11h4",
  practice: "m9 5 10 7L9 19ZM3 6v12",
  conversation: "M21 11a8 8 0 0 1-8 8H7l-4 3V11a9 9 0 0 1 18 0ZM7 10h10M7 14h6",
  speaking:
    "M9 4a3 3 0 0 1 6 0v8a3 3 0 0 1-6 0ZM5 10v2a7 7 0 0 0 14 0v-2M12 19v3M8 22h8",
  writing: "m15 4 5 5M4 20l5-1L21 7a2 2 0 0 0-5-5L4 14ZM3 22h18",
  assessment: "M9 4H5v17h14V4h-4M9 2h6v5H9ZM8 12l2 2 5-5M8 18h8",
  report: "M4 3v18h17M8 16v-4M13 16V8M18 16V5",
  settings:
    "M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8ZM9 3h6l1 3 3 1 2 5-2 5-3 1-1 3H9l-1-3-3-1-2-5 2-5 3-1Z",
  menu: "M4 6h16M4 12h16M4 18h16",
  close: "m6 6 12 12M6 18 18 6",
  arrow: "M5 12h14m-6-6 6 6-6 6",
  check: "m5 12 4 4L19 6",
  moon: "M20 15A9 9 0 0 1 9 3a9 9 0 1 0 11 12Z",
  globe:
    "M3 12h18M12 3a18 18 0 0 1 0 18 18 18 0 0 1 0-18ZM3 12a9 9 0 1 0 18 0 9 9 0 0 0-18 0Z",
};
export default function Icon({
  name,
  size = 22,
  style,
}: {
  name: string;
  size?: number;
  style?: CSSProperties;
}) {
  return (
    <svg
      className={name === "arrow" ? "directional-icon" : undefined}
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.7"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      style={style}
    >
      <path d={paths[name] ?? paths.learn} />
    </svg>
  );
}
