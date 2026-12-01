import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { ApiError } from '../api'
import { reportProblem, type ReportReason } from '../directory'
import { REASON_LABELS } from '../format'

/**
 * "Report a problem" on every listing (CLAUDE.md, non-negotiables). Anonymous: no name, no contact details, and we ask
 * people to leave out health information.
 */
export function ReportProblem({ listingId }: { listingId: string }) {
  const id = useId()
  const [open, setOpen] = useState(false)
  const [reason, setReason] = useState<ReportReason | ''>('')
  const [details, setDetails] = useState('')
  const [state, setState] = useState<'idle' | 'sending' | 'sent'>('idle')
  const [error, setError] = useState<string | null>(null)
  const reasonRef = useRef<HTMLSelectElement>(null)
  const resultRef = useRef<HTMLParagraphElement>(null)

  // Opening the form moves focus into it; sending moves focus to the thank-you.
  useEffect(() => {
    if (open) reasonRef.current?.focus()
  }, [open])
  useEffect(() => {
    if (state === 'sent') resultRef.current?.focus()
  }, [state])

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    if (!reason) {
      setError('Please choose what is wrong.')
      return
    }
    setState('sending')
    setError(null)
    try {
      await reportProblem(listingId, reason, details)
      setState('sent')
    } catch (err) {
      setState('idle')
      setError(err instanceof ApiError || err instanceof Error ? err.message : "We couldn't send that.")
    }
  }

  return (
    <section className="panel" aria-labelledby={`${id}-title`}>
      <h2 id={`${id}-title`}>Report a problem</h2>
      {state === 'sent' ? (
        <p className="success" role="status" tabIndex={-1} ref={resultRef}>
          Thank you. Our team will check this listing.
        </p>
      ) : !open ? (
        <>
          <p>Is something wrong or out of date here? Tell us and we will check it.</p>
          <button type="button" className="secondary" onClick={() => setOpen(true)}>
            Report a problem
          </button>
        </>
      ) : (
        <form onSubmit={submit} noValidate>
          <label htmlFor={`${id}-reason`}>What is wrong?</label>
          <select
            id={`${id}-reason`}
            ref={reasonRef}
            value={reason}
            onChange={(e) => setReason(e.target.value as ReportReason | '')}
            aria-invalid={error && !reason ? true : undefined}
          >
            <option value="">Choose one</option>
            {(Object.keys(REASON_LABELS) as ReportReason[]).map((r) => (
              <option key={r} value={r}>
                {REASON_LABELS[r]}
              </option>
            ))}
          </select>
          <label htmlFor={`${id}-details`}>Tell us more (optional)</label>
          <p className="hint" id={`${id}-hint`}>
            Please don't include health information. We don't ask for your name.
          </p>
          <textarea
            id={`${id}-details`}
            value={details}
            maxLength={1000}
            onChange={(e) => setDetails(e.target.value)}
            aria-describedby={`${id}-hint`}
          />
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
          <div className="row" style={{ marginTop: '1rem' }}>
            <button type="submit" disabled={state === 'sending'}>
              {state === 'sending' ? 'Sending…' : 'Send report'}
            </button>
            <button type="button" className="secondary" onClick={() => setOpen(false)}>
              Cancel
            </button>
          </div>
        </form>
      )}
    </section>
  )
}
