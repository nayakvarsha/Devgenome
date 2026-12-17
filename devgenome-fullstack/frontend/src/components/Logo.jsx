export default function Logo({ size = 28 }) {
  return (
    <svg width={size} height={size} viewBox="0 0 32 32" fill="none" aria-hidden="true">
      <rect width="32" height="32" rx="8" fill="#3E6FE0" />
      <path d="M10 6c0 6 12 6 12 12s-12 6-12 8" stroke="#fff" strokeWidth="2" strokeLinecap="round" />
      <path d="M22 6c0 6-12 6-12 12s12 6 12 8" stroke="#BFD2FF" strokeWidth="2" strokeLinecap="round" />
      <path d="M12 11h8M12 21h8" stroke="#fff" strokeWidth="1.5" strokeLinecap="round" opacity=".7" />
    </svg>
  )
}
