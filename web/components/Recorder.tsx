"use client";
import Icon from "./Icon";
import { useEffect, useRef, useState } from "react";
import { apiUpload } from "@/lib/api";
const MAX_SECONDS = 90;
function pickType() {
  const c = [
    "audio/webm;codecs=opus",
    "audio/webm",
    "audio/mp4",
    "audio/ogg;codecs=opus",
  ];
  return (
    c.find(
      (t) =>
        typeof MediaRecorder !== "undefined" &&
        MediaRecorder.isTypeSupported(t),
    ) || ""
  );
}
/** Mic button: record, send to the backend, hand the text back. `path` decides what the backend does with the audio. */
export default function Recorder({
  path = "/speech/transcribe",
  disabled,
  onResult,
  onError,
  label = "Speak your reply",
}: {
  path?: string;
  disabled?: boolean;
  onResult: (r: any) => void;
  onError: (m: string) => void;
  label?: string;
}) {
  const [state, setState] = useState<"idle" | "rec" | "busy">("idle"),
    [secs, setSecs] = useState(0),
    [supported, setSupported] = useState(true);
  const rec = useRef<MediaRecorder | null>(null),
    chunks = useRef<Blob[]>([]),
    timer = useRef<any>(null),
    stream = useRef<MediaStream | null>(null);
  useEffect(() => {
    setSupported(
      typeof navigator !== "undefined" &&
        !!navigator.mediaDevices?.getUserMedia &&
        typeof MediaRecorder !== "undefined",
    );
    return () => {
      clearInterval(timer.current);
      stream.current?.getTracks().forEach((t) => t.stop());
    };
  }, []);
  async function start() {
    onError("");
    try {
      const s = await navigator.mediaDevices.getUserMedia({
        audio: { echoCancellation: true, noiseSuppression: true },
      });
      stream.current = s;
      const type = pickType();
      const r = new MediaRecorder(s, type ? { mimeType: type } : undefined);
      rec.current = r;
      chunks.current = [];
      r.ondataavailable = (e) => {
        if (e.data.size) chunks.current.push(e.data);
      };
      r.onstop = async () => {
        clearInterval(timer.current);
        s.getTracks().forEach((t) => t.stop());
        const blob = new Blob(chunks.current, {
          type: (r.mimeType || type || "audio/webm").split(";")[0],
        });
        if (blob.size < 1500) {
          setState("idle");
          onError(
            "Recording was empty. Press the button, speak, then press Stop.",
          );
          return;
        }
        setState("busy");
        try {
          onResult(await apiUpload(path, blob, r.mimeType || blob.type));
        } catch (e: any) {
          onError(e.message);
        } finally {
          setState("idle");
        }
      };
      r.start();
      setSecs(0);
      setState("rec");
      timer.current = setInterval(
        () =>
          setSecs((x) => {
            if (x + 1 >= MAX_SECONDS) r.state === "recording" && r.stop();
            return x + 1;
          }),
        1000,
      );
    } catch (e: any) {
      onError(
        e?.name === "NotAllowedError"
          ? "Microphone permission was blocked. Allow the microphone for this site, or type your reply."
          : "No microphone could be started. You can type your reply instead.",
      );
      setState("idle");
    }
  }
  function stop() {
    if (rec.current?.state === "recording") rec.current.stop();
  }
  if (!supported)
    return (
      <span className="muted">
        Voice input is not supported in this browser. Type instead.
      </span>
    );
  return state === "rec" ? (
    <button type="button" className="rec-btn recording" onClick={stop}>
      <Icon name="stop" size={20} />
      Stop ({secs}s)
    </button>
  ) : (
    <button
      type="button"
      className="ghost rec-btn"
      disabled={disabled || state === "busy"}
      onClick={start}
    >
      <Icon name="speaking" size={20} />
      {state === "busy" ? "Transcribing…" : label}
    </button>
  );
}
