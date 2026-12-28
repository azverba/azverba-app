// Repeated or adjacent English word groups only. No definition or meaning inference.
const STOP = new Set(
  "a an the this that these those is are was were be been being am and or but so if then than to of in on at by for from with as it its we our you your they their he she not no had has have did do does can could will would should may might were was".split(
    " ",
  ),
);
export function reportCandidates(input: string): string[] {
  if (input.length > 12000)
    throw new Error("Report exceeds 12,000 characters.");
  const words = [
    ...input.matchAll(/(?<![\p{L}\p{N}_])[A-Za-z]{2,}(?![\p{L}\p{N}_])/gu),
  ];
  const found = new Map<
    string,
    { text: string; count: number; first: number }
  >();
  for (let i = 0; i < words.length - 1; i++) {
    const a = words[i],
      b = words[i + 1],
      gap = input.slice(a.index! + a[0].length, b.index);
    if (
      !/^[ \t]+$/.test(gap) ||
      STOP.has(a[0].toLowerCase()) ||
      STOP.has(b[0].toLowerCase())
    )
      continue;
    const text = a[0] + " " + b[0];
    if (text.length < 5 || text.length > 80) continue;
    const key = text.toLowerCase(),
      old = found.get(key);
    if (old) old.count++;
    else found.set(key, { text, count: 1, first: i });
  }
  return [...found.values()]
    .sort((a, b) => b.count - a.count || a.first - b.first)
    .slice(0, 12)
    .map((x) => x.text);
}
