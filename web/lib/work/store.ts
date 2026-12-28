"use client";
import { useEffect, useState } from "react";
import { supabase } from "@/lib/supabase";
import { fromAi, mergeMistakes, mistakeKey, type Mistake } from "./coach";

/** Local records are keyed to the signed-in account, exactly like the app's on-device drafts. */
const keyOf = (uid: string, key: string) => `azverba:${uid}:${key}`;

const GUEST_KEY = "azverba:guest-id";

/** A stable local identity for the signed-out app, so local records survive a reload. */
export function guestId(): string {
  try {
    const existing = localStorage.getItem(GUEST_KEY);
    if (existing) return existing;
    const made = `guest-${Math.random().toString(36).slice(2)}${Date.now().toString(36)}`;
    localStorage.setItem(GUEST_KEY, made);
    return made;
  } catch {
    return "guest-local";
  }
}

/**
 * The app works signed out: no gate, and every local record is kept in this browser under the
 * guest identity. Signing in swaps to the account's own records; nothing is deleted either way.
 */
export function useIdentity() {
  const [state, setState] = useState<{ uid: string; signedIn: boolean }>({
    uid: "",
    signedIn: false,
  });
  useEffect(() => {
    let alive = true;
    const apply = (session: any) => {
      if (!alive) return;
      setState(
        session?.user?.id
          ? { uid: session.user.id, signedIn: true }
          : { uid: guestId(), signedIn: false },
      );
    };
    supabase()
      .auth.getSession()
      .then(({ data }) => apply(data.session))
      .catch(() => apply(null));
    const {
      data: { subscription },
    } = supabase().auth.onAuthStateChange((_e, session) => apply(session));
    return () => {
      alive = false;
      subscription.unsubscribe();
    };
  }, []);
  return state;
}

export const useOwner = () => useIdentity().uid;

export function readLocal<T>(uid: string, key: string, fallback: T): T {
  if (!uid) return fallback;
  try {
    const raw = localStorage.getItem(keyOf(uid, key));
    return raw ? (JSON.parse(raw) as T) : fallback;
  } catch {
    return fallback;
  }
}

export function writeLocal(uid: string, key: string, value: unknown): boolean {
  if (!uid) return false;
  try {
    localStorage.setItem(keyOf(uid, key), JSON.stringify(value));
    return true;
  } catch {
    return false;
  }
}

export function clearLocal(uid: string, key: string): void {
  if (!uid) return;
  try {
    localStorage.removeItem(keyOf(uid, key));
  } catch {
    /* nothing to do */
  }
}

/** A local draft that survives a reload, scoped to the signed-in account. */
export function useDraft<T>(uid: string, key: string, initial: T) {
  const [value, setValue] = useState<T>(initial);
  const [ready, setReady] = useState(false);
  useEffect(() => {
    setValue(readLocal(uid, key, initial));
    setReady(!!uid);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [uid, key]);
  const put = (next: T) => {
    setValue(next);
    writeLocal(uid, key, next);
  };
  return [value, put, ready] as const;
}

/* ------------------------------------------------------- the mistake book */

export const MISTAKES_KEY = "mistakes/v1";

export const loadMistakes = (uid: string) =>
  readLocal<Mistake[]>(uid, MISTAKES_KEY, []);

/** Stores the corrections of one checked answer. Returns how many fragments came back. */
export function captureMistakes(
  uid: string,
  raw: unknown,
  sentence: string,
): number {
  const fresh = fromAi(raw, sentence);
  if (!fresh.length || !uid) return 0;
  writeLocal(
    uid,
    MISTAKES_KEY,
    mergeMistakes(loadMistakes(uid), fresh, Date.now()),
  );
  return fresh.length;
}

/** A clean reproduction brings the mistake closer to leaving; a miss pushes it back up. */
export function answerMistake(
  uid: string,
  item: Mistake,
  right: boolean,
): Mistake[] {
  const key = mistakeKey(item.original, item.corrected);
  const next = loadMistakes(uid).map((m) =>
    mistakeKey(m.original, m.corrected) !== key
      ? m
      : right
        ? { ...m, correct: m.correct + 1, lastSeen: Date.now() }
        : { ...m, times: m.times + 1, lastSeen: Date.now() },
  );
  writeLocal(uid, MISTAKES_KEY, next);
  return next;
}
