/**
 * Help is always one tap away (CLAUDE.md, non-negotiables): emergency, crisis and the main dementia helpline, on every
 * page. Real numbers, checked 2026-11-30: 911; 988 Suicide & Crisis Lifeline; Alzheimer's Association 24/7 Helpline.
 */
export const HELP_LINES = [
  { label: 'Emergency', number: '911', tel: '911' },
  { label: 'Crisis line', number: '988', tel: '988' },
  { label: "Alzheimer's Association 24/7 Helpline", number: '800-272-3900', tel: '+18002723900' },
] as const

export function HelpBar() {
  return (
    <nav className="helpbar" aria-label="Get help now">
      <ul>
        {HELP_LINES.map((line) => (
          <li key={line.tel}>
            <a href={`tel:${line.tel}`}>
              <span className="helpbar-label">{line.label}</span> <span className="helpbar-number">{line.number}</span>
            </a>
          </li>
        ))}
      </ul>
    </nav>
  )
}
