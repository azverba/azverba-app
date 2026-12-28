export default function Brand({ compact = false }: { compact?: boolean }) {
  return (
    <span className="brand" dir="ltr">
      <img
        className="brand-symbol"
        src="/azverba-mark.svg"
        alt=""
        width="38"
        height="38"
      />
      <span>
        <strong>Azverba</strong>
        {!compact && <small>ENGLISH, PUT TO WORK.</small>}
      </span>
    </span>
  );
}
