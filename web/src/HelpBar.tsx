/**
 * Help is always one tap away (CLAUDE.md, non-negotiables): emergency, crisis and the main dementia helpline, on every
 * page, fixed to the bottom of the screen. Real numbers, checked 2026-11-30: 911; 988 Suicide & Crisis Lifeline;
 * Alzheimer's Association 24/7 Helpline.
 *
 * Each button shows a main line and a smaller one. Screen readers hear `hidden` first, so the name says whose line it
 * is and still contains the words on screen.
 */
export const HELP_LINES = [
  { main: 'Call 911', sub: 'Emergency', hidden: '', tel: '911', emergency: true },
  { main: 'Call 988', sub: 'Crisis line', hidden: '', tel: '988', emergency: false },
  {
    main: '24/7 line',
    sub: '800-272-3900',
    hidden: "Call the Alzheimer's Association ",
    tel: '+18002723900',
    emergency: false,
  },
] as const

export function HelpBar() {
  return (
    <nav className="helpbar" aria-label="Get help now">
      <div className="wrap helpbar-inner">
        <p className="helpbar-title" aria-hidden="true">
          Need help now?
        </p>
        <ul>
          {HELP_LINES.map((line) => (
            <li key={line.tel}>
              <a
                href={`tel:${line.tel}`}
                className={line.emergency ? 'emergency' : undefined}
                aria-label={`${line.hidden}${line.main} ${line.sub}`}
              >
                <span>{line.main}</span>{' '}
                <span className="helpbar-sub">{line.sub}</span>
              </a>
            </li>
          ))}
        </ul>
      </div>
    </nav>
  )
}
