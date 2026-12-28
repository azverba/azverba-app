"use client";

/** Where the last saved workplace path is, so Today can pick it up where he stopped. */
export type WorkPointer = {
  resource: string;
  completed: number;
  next: number;
  at: number;
};

const key = (owner: string) => (owner ? `azverba:${owner}:work/last` : "");

export function savePointer(owner: string, pointer: WorkPointer): void {
  if (!owner) return;
  try {
    localStorage.setItem(key(owner), JSON.stringify(pointer));
  } catch {
    /* storage unavailable */
  }
}

export function readPointer(owner: string): WorkPointer | null {
  if (!owner) return null;
  try {
    const raw = localStorage.getItem(key(owner));
    return raw ? (JSON.parse(raw) as WorkPointer) : null;
  } catch {
    return null;
  }
}
