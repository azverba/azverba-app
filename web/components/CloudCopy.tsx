"use client";
import { ReactNode, useEffect, useRef, useState } from "react";
import { api } from "@/lib/api";
import { supabase } from "@/lib/supabase";
import { useI18n } from "@/lib/i18n";
type Copy = {
  key: string;
  version: number;
  updated_at: string | null;
  payload: Record<string, any> | null;
};
export default function CloudCopy({
  resource,
  payload,
  onUse,
  disabled = false,
  renderPreview,
  canUse,
}: {
  resource: string;
  payload: Record<string, any>;
  onUse: (p: Record<string, any>) => void;
  disabled?: boolean;
  renderPreview?: (p: Record<string, any>) => ReactNode;
  canUse?: (p: Record<string, any>) => boolean;
}) {
  const { lang } = useI18n(),
    ar = lang === "ar";
  const [owner, setOwner] = useState(""),
    [base, setBase] = useState(0),
    [loaded, setLoaded] = useState(""),
    [busy, setBusy] = useState(false),
    [message, setMessage] = useState(""),
    [error, setError] = useState(""),
    [remote, setRemote] = useState<Copy | null>(null),
    [backup, setBackup] = useState<Record<string, any> | null>(null);
  const pending = useRef<{ signature: string; id: string } | null>(null);
  const storageKey = `qenglish:workspace:${owner}:${resource}`;
  useEffect(() => {
    supabase()
      .auth.getSession()
      .then(({ data }) => setOwner(data.session?.user.id || ""));
  }, []);
  useEffect(() => {
    setLoaded("");
    setRemote(null);
    setMessage("");
    setError("");
    pending.current = null;
    if (!owner) return;
    try {
      const d = JSON.parse(localStorage.getItem(storageKey) || "{}");
      setBase(Number(d.version) || 0);
      setBackup(d.backup || null);
      pending.current = d.pending || null;
    } catch {
      setBase(0);
      setBackup(null);
    }
    setLoaded(storageKey);
  }, [owner, resource, storageKey]);
  function remember(
    version: number,
    copy: Record<string, any> | null = backup,
  ) {
    setBase(version);
    try {
      localStorage.setItem(
        storageKey,
        JSON.stringify({ version, backup: copy, pending: pending.current }),
      );
    } catch {
      setMessage(
        ar
          ? "تعذر حفظ بيانات الاسترجاع المحلية. انسخ النص قبل المغادرة."
          : "Local recovery metadata could not be saved. Copy your text before leaving.",
      );
    }
  }
  async function account() {
    const { data } = await supabase().auth.getSession();
    if (data.session?.user.id !== owner)
      throw new Error(
        ar
          ? "الحساب اتغير. افتح الصفحة من جديد قبل المزامنة."
          : "Account changed. Reload before syncing.",
      );
  }
  async function load() {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await account();
      const d = await api<Copy>(`/workspace/${encodeURIComponent(resource)}`);
      setRemote(d);
      if (!d.payload) {
        remember(d.version);
        setMessage(
          ar
            ? "مفيش نسخة سحابية. مسودتك المحلية زي ما هي."
            : "No cloud copy. Your local data is unchanged.",
        );
      }
    } catch (e: any) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }
  async function save() {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await account();
      const signature = JSON.stringify({ base_version: base, payload });
      if (pending.current?.signature !== signature)
        pending.current = { signature, id: crypto.randomUUID() };
      remember(base);
      const d = await api<Copy>(`/workspace/${encodeURIComponent(resource)}`, {
        method: "PUT",
        body: { base_version: base, request_id: pending.current.id, payload },
      });
      pending.current = null;
      remember(d.version);
      setRemote(null);
      setMessage(
        ar
          ? "النسخة المختارة اتحفظت في حسابك. مفيش رفع تلقائي للتعديلات التالية."
          : "Selected copy saved to your account. Later edits will not upload automatically.",
      );
    } catch (e: any) {
      setError(
        e.status === 409
          ? ar
            ? "في نسخة سحابية أحدث. نسختك المحلية لم تتغير. اعرض النسخة السحابية وقارن قبل الاختيار."
            : "A newer cloud copy exists. Your local copy is unchanged. Load and compare before choosing."
          : e.message,
      );
    } finally {
      setBusy(false);
    }
  }
  function useRemote() {
    if (!remote?.payload || (canUse && !canUse(remote.payload))) return;
    setBackup(payload);
    remember(remote.version, payload);
    onUse(remote.payload);
    setRemote(null);
    setMessage(
      ar
        ? "اتفتحت النسخة السحابية. النسخة المحلية السابقة متاحة بزر الاسترجاع."
        : "Cloud copy opened. The previous local copy is available with Restore local backup.",
    );
  }
  async function remove() {
    if (
      !remote?.payload ||
      !confirm(
        ar
          ? "تمسح النسخة السحابية فقط؟ النسخة المحلية وسجل المحاولات هيفضلوا موجودين."
          : "Remove this cloud copy only? Local data and saved attempts will remain.",
      )
    )
      return;
    setBusy(true);
    setError("");
    try {
      await account();
      await api(`/workspace/${encodeURIComponent(resource)}/remove`, {
        body: { base_version: remote.version },
      });
      const d = await api<Copy>(`/workspace/${encodeURIComponent(resource)}`);
      setRemote(d);
      remember(d.version);
      setMessage(
        ar
          ? "اتمسحت النسخة السحابية، والبيانات المحلية لم تتغير."
          : "Cloud copy removed. Local data is unchanged.",
      );
    } catch (e: any) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }
  function forget() {
    if (
      !confirm(
        ar
          ? "تمسح الاحتياطية المحلية فقط؟ النص الحالي والنسخة السحابية والمحاولات المحفوظة مش هيتغيروا."
          : "Forget the local backup only? Your current text, cloud copy and saved attempts stay unchanged.",
      )
    )
      return;
    setBackup(null);
    pending.current = null;
    remember(base, null);
    setMessage(
      ar
        ? "اتمسحت الاحتياطية المحلية. النص الحالي لم يتغير."
        : "Local backup forgotten. Current text is unchanged.",
    );
  }
  const blocked = busy || disabled || !owner || loaded !== storageKey;
  return (
    <section className="cloud-copy">
      <h3>
        {ar ? "نسخة اختيارية بين أجهزتك" : "Optional copy across your devices"}
      </h3>
      <p className="muted">
        {ar
          ? "مفيش رفع تلقائي. احفظ نسخة مختارة في حسابك أو اعرض النسخة من الجهاز التاني. التغييرات المتعارضة مش هتكتب فوق بعض بصمت."
          : "No automatic upload. Save a chosen copy to your account, or inspect a copy from the other device. Conflicting edits will not overwrite silently."}
      </p>
      <div className="row wrap">
        <button className="ghost" disabled={blocked} onClick={load}>
          {ar ? "اعرض النسخة السحابية" : "Inspect cloud copy"}
        </button>
        <button className="ghost" disabled={blocked} onClick={save}>
          {ar ? "احفظ النسخة دي أونلاين" : "Save this copy online"}
        </button>
        {backup && (
          <>
            <button
              className="ghost"
              disabled={blocked}
              onClick={() => {
                if (
                  (!canUse || canUse(backup)) &&
                  confirm(
                    ar
                      ? "تسترجع النسخة المحلية السابقة مكان النص الحالي؟"
                      : "Restore the previous local backup over the current local copy?",
                  )
                )
                  onUse(backup);
              }}
            >
              {ar ? "استرجع النسخة المحلية السابقة" : "Restore local backup"}
            </button>
            <button className="ghost" disabled={blocked} onClick={forget}>
              {ar ? "امسح الاحتياطية المحلية" : "Forget local backup"}
            </button>
          </>
        )}
      </div>
      {error && (
        <p className="err" role="alert">
          {error}
        </p>
      )}
      {message && <p role="status">{message}</p>}
      {remote?.payload && (
        <div className="cloud-preview">
          <h4>
            {ar
              ? "للمقارنة فقط، لم تتغير نسختك المحلية"
              : "Preview only. Your local copy is unchanged."}
          </h4>
          <p>
            {ar ? "الإصدار" : "Version"} {remote.version} /{" "}
            {remote.updated_at &&
              new Date(remote.updated_at).toLocaleString(
                ar ? "ar-EG" : "en-GB",
              )}
          </p>
          <>
            {renderPreview ? (
              renderPreview(remote.payload)
            ) : (
              <pre dir="auto">
                {typeof remote.payload.text === "string"
                  ? remote.payload.text
                  : (remote.payload.ids || []).join("\n")}
              </pre>
            )}
          </>
          {remote.payload.reflection && (
            <p dir="auto">{remote.payload.reflection}</p>
          )}
          <div className="row wrap">
            <button
              disabled={
                blocked ||
                !!(canUse && remote.payload && !canUse(remote.payload))
              }
              onClick={useRemote}
            >
              {ar
                ? "استخدم النسخة السحابية مع حفظ نسخة محلية احتياطية"
                : "Use cloud copy, keep a local backup"}
            </button>
            <button className="ghost" disabled={blocked} onClick={remove}>
              {ar ? "امسح النسخة السحابية" : "Remove cloud copy"}
            </button>
            <button
              className="ghost"
              disabled={busy}
              onClick={() => setRemote(null)}
            >
              {ar ? "احتفظ بالمحلي" : "Keep local copy"}
            </button>
          </div>
        </div>
      )}
    </section>
  );
}
