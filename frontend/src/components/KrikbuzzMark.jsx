export function KrikbuzzMark({ className = '' }) {
  return <svg className={className} viewBox="0 0 64 64" role="img" aria-label="Krikbuzz Live">
    <rect x="2" y="2" width="60" height="60" rx="14" fill="currentColor"/>
    <path d="M18 16h8v13l13-13h10L31 32l19 16H39L26 36v12h-8z" fill="var(--brand-mark)"/>
    <circle cx="49" cy="49" r="5" fill="var(--brand-mark)"/>
  </svg>;
}
