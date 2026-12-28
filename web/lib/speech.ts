import { apiSpeech } from "./api";
// Server Orpheus speech first, browser speech as an automatic fallback.
export type Line = { speaker?: string; text: string };
const canLocalSpeak = () =>
  typeof window !== "undefined" &&
  "speechSynthesis" in window &&
  typeof SpeechSynthesisUtterance !== "undefined";
let token = 0;
function voices(): SpeechSynthesisVoice[] {
  const all = window.speechSynthesis
    .getVoices()
    .filter((v) => /^en([-_]|$)/i.test(v.lang));
  return all.sort(
    (a, b) =>
      Number(/en[-_](US|GB)/i.test(b.lang)) -
        Number(/en[-_](US|GB)/i.test(a.lang)) ||
      Number(b.localService === false) - Number(a.localService === false),
  );
}
export function whenVoicesReady(cb: () => void) {
  if (!canLocalSpeak()) return () => {};
  const s = window.speechSynthesis;
  cb();
  s.addEventListener?.("voiceschanged", cb);
  return () => s.removeEventListener?.("voiceschanged", cb);
}
function chunks(text: string): string[] {
  // Chrome stops long utterances after about 15 seconds, so speak sentence by sentence.
  const parts = text.match(/[^.!?;:]+[.!?;:]*\s*/g) || [text];
  return parts.map((p) => p.trim()).filter(Boolean);
}
let activeAudio: HTMLAudioElement | null = null;
let aborter: AbortController | null = null;
let cancelPlayback: (() => void) | null = null;
export const canSpeak = () => typeof window !== "undefined";
export function stop() {
  token++;
  aborter?.abort();
  aborter = null;
  activeAudio?.pause();
  activeAudio = null;
  cancelPlayback?.();
  cancelPlayback = null;
  if (canLocalSpeak()) window.speechSynthesis.cancel();
}
/** Speak lines in order. Different speakers get different voices (or pitch when only one voice exists). Resolves when done or stopped. */
function localSpeak(
  lines: Line[],
  opts: {
    rate?: number;
    onLine?: (i: number) => void;
    localOnly?: boolean;
    rejectOnError?: boolean;
  } = {},
): Promise<void> {
  return new Promise((resolve, reject) => {
    if (!canLocalSpeak()) return resolve();
    const my = token;
    const s = window.speechSynthesis;
    const vs = opts.localOnly
      ? voices().filter((v) => v.localService)
      : voices();
    if (opts.localOnly && !vs.length) {
      reject(
        new Error("No installed English device voice. Use the transcript."),
      );
      return;
    }
    const done = () => {
      if (cancelPlayback === done) cancelPlayback = null;
      resolve();
    };
    cancelPlayback = done;
    const names = Array.from(new Set(lines.map((l) => l.speaker || "")));
    const queue: { text: string; line: number; speaker: string }[] = [];
    lines.forEach((l, i) =>
      chunks(l.text).forEach((t) =>
        queue.push({ text: t, line: i, speaker: l.speaker || "" }),
      ),
    );
    let i = 0;
    const next = () => {
      if (my !== token) return done();
      if (i >= queue.length) return done();
      const q = queue[i++];
      const u = new SpeechSynthesisUtterance(q.text);
      const idx = names.indexOf(q.speaker);
      u.lang = "en-US";
      u.rate = opts.rate ?? 0.95;
      if (vs.length)
        u.voice =
          vs[
            idx % Math.min(vs.length, 2) === 0 ? 0 : Math.min(1, vs.length - 1)
          ];
      if (vs.length < 2) u.pitch = idx % 2 === 0 ? 1 : 1.35;
      u.onstart = () => opts.onLine?.(q.line);
      u.onend = next;
      u.onerror = () => {
        if (opts.rejectOnError) {
          if (cancelPlayback === done) cancelPlayback = null;
          reject(new Error("Device voice failed. Use the transcript."));
        } else next();
      };
      s.speak(u);
    };
    next();
  });
}

/** Orpheus accepts at most 200 characters. Split on sentence/word boundaries. */
export function speechChunks(text: string): string[] {
  const out: string[] = [];
  let rest = text.trim();
  while (rest.length > 200) {
    let end = rest.lastIndexOf(" ", 200);
    if (end < 1) end = 200;
    out.push(rest.slice(0, end));
    rest = rest.slice(end).trim();
  }
  if (rest) out.push(rest);
  return out;
}
export async function speak(
  lines: Line[],
  opts: {
    rate?: number;
    onLine?: (i: number) => void;
    onSource?: (source: string) => void;
    deviceOnly?: boolean;
  } = {},
): Promise<void> {
  stop();
  if (opts.deviceOnly) {
    if (!canLocalSpeak())
      throw new Error("No device voice available. Use the transcript.");
    opts.onSource?.("Device voice only · no server call");
    await localSpeak(lines, { ...opts, localOnly: true, rejectOnError: true });
    return;
  }
  const mine = token;
  const controller = new AbortController();
  aborter = controller;
  const names = Array.from(new Set(lines.map((l) => l.speaker || "")));
  let useLocal = false;
  for (let i = 0; i < lines.length; i++) {
    for (const text of speechChunks(lines[i].text)) {
      if (mine !== token) return;
      if (!useLocal) {
        let url = "";
        let audio: HTMLAudioElement | null = null;
        let cancel: (() => void) | null = null;
        try {
          const timeout = setTimeout(() => controller.abort(), 30000);
          let blob: Blob;
          try {
            blob = await apiSpeech(
              text,
              names.indexOf(lines[i].speaker || "") % 2 ? "hannah" : "troy",
              controller.signal,
            );
          } finally {
            clearTimeout(timeout);
          }
          if (mine !== token) return;
          url = URL.createObjectURL(blob);
          audio = new Audio(url);
          activeAudio = audio;
          audio.playbackRate = opts.rate && opts.rate < 0.9 ? 0.8 : 1;
          opts.onLine?.(i);
          opts.onSource?.("Server voice");
          await new Promise<void>((resolve, reject) => {
            cancel = resolve;
            cancelPlayback = cancel;
            audio!.onended = () => resolve();
            audio!.onerror = () =>
              reject(new Error("Audio playback unavailable"));
            audio!.play().catch(reject);
          });
        } catch (e) {
          if (mine !== token) return;
          useLocal = true;
        } finally {
          audio?.pause();
          if (activeAudio === audio) activeAudio = null;
          if (cancelPlayback === cancel) cancelPlayback = null;
          if (url) URL.revokeObjectURL(url);
        }
      }
      if (useLocal) {
        opts.onSource?.("Device voice (server unavailable)");
        if (!canLocalSpeak())
          throw new Error("No voice available. Use the transcript.");
        await localSpeak([{ text }], {
          ...opts,
          onLine: () => opts.onLine?.(i),
        });
        if (mine !== token) return;
      }
    }
  }
}
