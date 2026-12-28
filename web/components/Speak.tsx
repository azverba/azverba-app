"use client";
import Icon from "./Icon";
import { useEffect, useState } from "react";
import { canSpeak, speak, stop, whenVoicesReady, Line } from "@/lib/speech";
/** Listen button. Plays one text or a list of lines. Slow option for careful listening. */
export default function Speak({
  lines,
  text,
  label,
  className,
  onStart,
  deviceOnly,
}: {
  lines?: Line[];
  text?: string;
  label?: string;
  className?: string;
  onStart?: () => void;
  deviceOnly?: boolean;
}) {
  const [ok, setOk] = useState(true),
    [playing, setPlaying] = useState(false),
    [slow, setSlow] = useState(false),
    [source, setSource] = useState("");
  useEffect(() => {
    setOk(canSpeak());
    return whenVoicesReady(() => {});
  }, []);
  useEffect(() => () => stop(), []);
  if (!ok)
    return (
      <span className="muted" title="This browser has no text-to-speech">
        <Icon name="volumeOff" size={20} />
      </span>
    );
  const items: Line[] = lines ?? [{ text: text ?? "" }];
  async function toggle() {
    if (playing) {
      stop();
      setPlaying(false);
      return;
    }
    onStart?.();
    setPlaying(true);
    try {
      await speak(items, {
        rate: slow ? 0.7 : 0.95,
        onSource: setSource,
        deviceOnly,
      });
    } catch (e) {
      setSource("Voice unavailable. Read the transcript.");
    } finally {
      setPlaying(false);
    }
  }
  return (
    <span className={`speak ${className ?? ""}`}>
      <button
        type="button"
        className="ghost speak-btn"
        aria-pressed={playing}
        onClick={toggle}
      >
        <Icon name={playing ? "stop" : "volume"} size={20} />
        {playing ? "Stop" : (label ?? "Listen")}
      </button>
      <label className="speak-slow">
        <input
          type="checkbox"
          checked={slow}
          onChange={(e) => setSlow(e.target.checked)}
        />{" "}
        Slow
      </label>
      {source && (
        <small className="muted" role="status">
          {source}
        </small>
      )}
    </span>
  );
}
