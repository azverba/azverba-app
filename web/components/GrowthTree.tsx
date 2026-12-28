"use client";

/** The tree from the Android build, drawn as SVG: it grows with completed units and streak days. */
export default function GrowthTree({
  stage,
  size = 72,
  label,
}: {
  stage: number;
  size?: number;
  label?: string;
}) {
  const trunk = "#8a5a3b",
    soil = "#6b4a33";
  const leafA = "#6fae78",
    leafB = "#8cc58f",
    leafC = "#4f9262",
    fruit = "#f08a3c",
    gold = "#f4c95d";
  const trunkH = [0, 20, 30, 40, 46, 46][Math.min(stage, 5)];
  const trunkW = [0, 4, 6, 8, 10, 10][Math.min(stage, 5)];
  const top = 90 - trunkH;

  return (
    <svg
      className="w-tree"
      width={size}
      height={size}
      viewBox="0 0 100 100"
      role="img"
      aria-label={label ?? `Growth stage ${stage}`}
    >
      <ellipse cx="50" cy="91" rx="32" ry="5" fill={soil} opacity="0.55" />
      {stage === 0 && <ellipse cx="50" cy="84" rx="8" ry="6" fill="#c9a36b" />}
      {stage > 0 && (
        <>
          <rect
            x={50 - trunkW / 2}
            y={top}
            width={trunkW}
            height={trunkH}
            rx="2"
            fill={trunk}
          />
          {stage === 1 && (
            <>
              <circle cx="42" cy={top} r="8" fill={leafB} />
              <circle cx="58" cy={top - 2} r="8" fill={leafA} />
            </>
          )}
          {stage === 2 && (
            <>
              <circle cx="50" cy={top - 5} r="15" fill={leafA} />
              <circle cx="38" cy={top + 2} r="11" fill={leafB} />
              <circle cx="62" cy={top + 2} r="11" fill={leafB} />
            </>
          )}
          {stage >= 3 && (
            <>
              <circle
                cx="50"
                cy={top - 5}
                r={stage === 3 ? 20 : 25}
                fill={leafC}
              />
              <circle
                cx="30"
                cy={top + 5}
                r={stage === 3 ? 16 : 20}
                fill={leafA}
              />
              <circle
                cx="70"
                cy={top + 5}
                r={stage === 3 ? 16 : 20}
                fill={leafA}
              />
              <circle
                cx="50"
                cy={top - 20}
                r={stage === 3 ? 14 : 18}
                fill={leafB}
              />
            </>
          )}
          {stage >= 4 &&
            [0, 1, 2, 3, 4].slice(0, stage === 4 ? 3 : 5).map((i, index) => {
              const spots = [
                [32, top + 2],
                [66, top + 8],
                [50, top - 12],
                [42, top + 14],
                [74, top - 2],
              ];
              const [x, y] = spots[index];
              return <circle key={i} cx={x} cy={y} r="3" fill={fruit} />;
            })}
          {stage === 5 && (
            <>
              <circle cx="18" cy="18" r="2.5" fill={gold} />
              <circle cx="84" cy="26" r="2" fill={gold} />
              <circle cx="12" cy="42" r="1.5" fill={gold} />
            </>
          )}
        </>
      )}
    </svg>
  );
}
