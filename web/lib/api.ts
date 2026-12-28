import { supabase } from "./supabase";
const BASE = process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8000";
export class ApiError extends Error {
  constructor(
    public status: number,
    msg: string,
  ) {
    super(msg);
  }
}
export async function api<T = any>(
  path: string,
  init: { method?: string; body?: unknown } = {},
): Promise<T> {
  const { data } = await supabase().auth.getSession();
  const token = data.session?.access_token;
  if (!token) throw new ApiError(401, "Not signed in");
  const r = await fetch(BASE + path, {
    method: init.method ?? (init.body ? "POST" : "GET"),
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${token}`,
    },
    body: init.body ? JSON.stringify(init.body) : undefined,
  });
  const j = await r.json().catch(() => ({}));
  if (!r.ok)
    throw new ApiError(
      r.status,
      typeof j.detail === "string" ? j.detail : JSON.stringify(j.detail ?? j),
    );
  return j as T;
}
export async function apiUpload<T = any>(
  path: string,
  blob: Blob,
  type?: string,
): Promise<T> {
  const { data } = await supabase().auth.getSession();
  const token = data.session?.access_token;
  if (!token) throw new ApiError(401, "Not signed in");
  const r = await fetch(BASE + path, {
    method: "POST",
    headers: {
      "Content-Type": (type || blob.type || "audio/webm").split(";")[0],
      Authorization: `Bearer ${token}`,
    },
    body: blob,
  });
  const j = await r.json().catch(() => ({}));
  if (!r.ok)
    throw new ApiError(
      r.status,
      typeof j.detail === "string" ? j.detail : JSON.stringify(j.detail ?? j),
    );
  return j as T;
}

export async function apiSpeech(
  text: string,
  voice: string,
  signal?: AbortSignal,
): Promise<Blob> {
  const { data } = await supabase().auth.getSession();
  if (!data.session) throw new Error("Not signed in");
  const r = await fetch(BASE + "/speech/synthesize", {
    method: "POST",
    signal,
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${data.session.access_token}`,
    },
    body: JSON.stringify({ text, voice }),
  });
  if (!r.ok) throw new Error("Server voice unavailable");
  return r.blob();
}
