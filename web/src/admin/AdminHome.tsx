import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { useApi } from '../useApi'
import { Loading } from '../ui'
import type { ProblemReport, ProposalReview, ResourceView } from './types'
import { isAdmin, useMe } from './types'

const LIMIT = 100

/** What is waiting: proposed changes, open problem reports and listings due for a check. */
export function AdminHome() {
  const api = useApi()
  const me = useMe()
  const [counts, setCounts] = useState<{ review: number; reports: number; stale: number } | null>(null)
  const [failed, setFailed] = useState<string | null>(null)

  useEffect(() => {
    Promise.all([
      api<ProposalReview[]>('GET', `/api/review/proposals?status=PENDING&limit=${LIMIT}`),
      api<ProblemReport[]>('GET', `/api/review/reports?status=OPEN&limit=${LIMIT}`),
      api<ResourceView[]>('GET', `/api/review/resources?status=STALE&limit=${LIMIT}`),
    ]).then(
      ([review, reports, stale]) => setCounts({ review: review.length, reports: reports.length, stale: stale.length }),
      (e: Error) => setFailed(e.message),
    )
  }, [api])

  const n = (count: number) => (count >= LIMIT ? `${LIMIT}+` : String(count))

  return (
    <>
      <h1>Admin</h1>
      <p>
        Your access: {me?.roles.join(', ')}.
        {me && me.claimedRoles.includes('ADMIN') && !me.mfa && ' Admin needs a sign-in with multi-factor authentication.'}
      </p>
      {failed && (
        <p className="error" role="alert">
          {failed}
        </p>
      )}
      {!counts && !failed && <Loading />}
      {counts && (
        <ul className="counts">
          <li>
            <Link to="/admin/review">
              <b>{n(counts.review)}</b> proposed changes to review
            </Link>
          </li>
          <li>
            <Link to="/admin/reports">
              <b>{n(counts.reports)}</b> open problem reports
            </Link>
          </li>
          <li>
            <Link to="/admin/stale">
              <b>{n(counts.stale)}</b> stale listings to check
            </Link>
          </li>
        </ul>
      )}
      <p>
        <Link to="/admin/listings">Find a listing</Link>
        {isAdmin(me) && (
          <>
            {' '}
            or <Link to="/admin/listings/new">add a listing</Link>
          </>
        )}
        .
      </p>
    </>
  )
}
