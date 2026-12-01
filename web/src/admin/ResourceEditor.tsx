import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router'
import { getCategories, type Category } from '../directory'
import { DEMENTIA_TYPE_LABELS, FORMAT_LABELS, OWNERSHIP_LABELS, shortDate } from '../format'
import { COUNTIES } from '../needs'
import { useApi } from '../useApi'
import { Loading, NotFound } from '../ui'
import { emptyDraft, problems, toDraft, toggle, toInput, type Draft } from './listingForm'
import {
  STATUS_LABELS,
  TYPE_LABELS,
  isAdmin,
  useMe,
  type DementiaType,
  type Format,
  type Ownership,
  type ResourceType,
  type ResourceView,
} from './types'

/** Add a listing, or edit one by hand (admin only). Reviewers re-verify from the stale list instead. */
export function ResourceEditor() {
  const { id } = useParams()
  const me = useMe()
  const api = useApi()
  const [categories, setCategories] = useState<Category[] | null>(null)
  const [categoriesError, setCategoriesError] = useState<string | null>(null)
  // Keyed by id, so moving between listings shows Loading rather than the last one.
  const [loaded, setLoaded] = useState<{ id: string; view?: ResourceView; status?: number; message?: string } | null>(null)

  useEffect(() => {
    getCategories().then(setCategories, (e: Error) => setCategoriesError(e.message))
  }, [])

  useEffect(() => {
    if (!id) return
    let live = true
    api<ResourceView>('GET', `/api/review/resources/${id}`).then(
      (view) => live && setLoaded({ id, view }),
      (e: Error & { status?: number }) => live && setLoaded({ id, status: e.status, message: e.message }),
    )
    return () => {
      live = false
    }
  }, [api, id])

  if (!isAdmin(me)) {
    return (
      <>
        <h1>Edit a listing</h1>
        <p>Only admins can add or edit listings.</p>
      </>
    )
  }
  const current = id && loaded?.id === id ? loaded : null
  if (current?.status === 404 || current?.status === 400) return <NotFound />
  const failed = current?.message ?? categoriesError
  if (failed)
    return (
      <>
        <h1>Couldn't open this listing</h1>
        <p className="error" role="alert">
          {failed}
        </p>
      </>
    )
  if (!categories || (id && !current?.view)) return <Loading />
  return <EditorForm key={id ?? 'new'} initial={current?.view ?? null} categories={categories} />
}

function EditorForm({ initial, categories }: { initial: ResourceView | null; categories: Category[] }) {
  const api = useApi()
  const navigate = useNavigate()
  const isNew = !initial
  const [view, setView] = useState(initial)
  const [draft, setDraft] = useState<Draft>(() => (initial ? toDraft(initial.resource) : emptyDraft()))
  const [errors, setErrors] = useState<string[]>([])
  const location = useLocation()
  const added = (location.state as { added?: string } | null)?.added
  const [message, setMessage] = useState<string | null>(added ? `Added “${added}”.` : null)
  const [verified, setVerified] = useState(true)
  const [busy, setBusy] = useState(false)
  const [confirmRetire, setConfirmRetire] = useState(false)
  const errorRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (errors.length) errorRef.current?.focus()
  }, [errors])

  // The "Added" note is for this visit only; drop it from history so a reload doesn't show it again.
  useEffect(() => {
    if (added) navigate(location.pathname, { replace: true, state: null })
  }, [added, location.pathname, navigate])

  const set = <K extends keyof Draft>(key: K, value: Draft[K]) => setDraft((d) => ({ ...d, [key]: value }))
  const retired = view?.status === 'RETIRED'

  const save = async (e: FormEvent) => {
    e.preventDefault()
    setMessage(null)
    const found = problems(draft)
    setErrors(found)
    if (found.length) return
    setBusy(true)
    try {
      const resource = toInput(draft)
      if (isNew) {
        const created = await api<ResourceView>('POST', '/api/admin/resources', resource)
        navigate(`/admin/listings/${created.id}`, { replace: true, state: { added: created.resource.name } })
      } else {
        const saved = await api<ResourceView>('PUT', `/api/admin/resources/${view!.id}`, {
          version: view!.version,
          verified,
          resource,
        })
        setView(saved)
        setDraft(toDraft(saved.resource))
        setMessage('Saved.')
      }
    } catch (err) {
      setErrors([(err as Error).message])
    } finally {
      setBusy(false)
    }
  }

  const retire = async () => {
    setBusy(true)
    setErrors([])
    try {
      const saved = await api<ResourceView>('POST', `/api/admin/resources/${view!.id}/retire`, { version: view!.version })
      setView(saved)
      setConfirmRetire(false)
      setMessage('Removed from the site.')
    } catch (err) {
      setErrors([(err as Error).message])
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <nav className="breadcrumb" aria-label="Breadcrumb">
        <Link to="/admin/listings">All listings</Link>
      </nav>
      <h1>{isNew ? 'Add a listing' : `Edit ${view!.resource.name}`}</h1>
      {view && (
        <p className="stamp">
          <span>Status: {STATUS_LABELS[view.status]}</span>
          <span>Last checked {shortDate(view.lastVerifiedAt) ?? 'never'}</span>
          <span>Source: {view.sourceName ?? view.source}</span>
          {(view.status === 'LIVE' || view.status === 'STALE') && <Link to={`/listing/${view.id}`}>Public page</Link>}
        </p>
      )}
      {message && (
        <p className="success" role="status">
          {message}
        </p>
      )}
      {errors.length > 0 && (
        <div className="error" role="alert" tabIndex={-1} ref={errorRef}>
          <p>
            <b>Please fix this before saving:</b>
          </p>
          <ul>
            {errors.map((x) => (
              <li key={x}>{x}</li>
            ))}
          </ul>
        </div>
      )}
      {retired ? (
        <p>This listing has been removed from the site and can't be edited.</p>
      ) : (
        <form onSubmit={save} noValidate className="editor">
          <fieldset>
            <legend>About it</legend>
            <label htmlFor="ed-name">Name</label>
            <input id="ed-name" required maxLength={200} value={draft.name} onChange={(e) => set('name', e.target.value)} />

            <label htmlFor="ed-type">Kind of listing</label>
            <select id="ed-type" value={draft.type} onChange={(e) => set('type', e.target.value as ResourceType)}>
              {(Object.keys(TYPE_LABELS) as ResourceType[]).map((t) => (
                <option key={t} value={t}>
                  {TYPE_LABELS[t]}
                </option>
              ))}
            </select>

            <label htmlFor="ed-summary">Summary</label>
            <p className="hint" id="ed-summary-hint">
              Plain words, from the source. No medical advice. For a trial, paste the study's own description.
            </p>
            <textarea
              id="ed-summary"
              aria-describedby="ed-summary-hint"
              value={draft.summary}
              onChange={(e) => set('summary', e.target.value)}
            />
          </fieldset>

          <fieldset>
            <legend>Categories</legend>
            {categories.map((c) => (
              <label key={c.code} className="check">
                <input
                  type="checkbox"
                  checked={draft.categories.includes(c.code)}
                  onChange={(e) => set('categories', toggle(draft.categories, c.code, e.target.checked))}
                />
                {c.label}
              </label>
            ))}
          </fieldset>

          <fieldset>
            <legend>How people take part</legend>
            {(Object.keys(FORMAT_LABELS) as Format[]).map((f) => (
              <label key={f} className="check">
                <input
                  type="checkbox"
                  checked={draft.formats.includes(f)}
                  onChange={(e) => set('formats', toggle(draft.formats, f, e.target.checked))}
                />
                {FORMAT_LABELS[f]}
              </label>
            ))}
          </fieldset>

          <fieldset>
            <legend>Who it is for</legend>
            {(Object.keys(DEMENTIA_TYPE_LABELS) as DementiaType[]).map((t) => (
              <label key={t} className="check">
                <input
                  type="checkbox"
                  checked={draft.dementiaTypes.includes(t)}
                  onChange={(e) => {
                    // "All types" and specific types don't mix (the API rejects it).
                    const next =
                      t === 'ALL'
                        ? e.target.checked
                          ? (['ALL'] as DementiaType[])
                          : []
                        : toggle(
                            draft.dementiaTypes.filter((x) => x !== 'ALL'),
                            t,
                            e.target.checked,
                          )
                    set('dementiaTypes', next)
                  }}
                />
                {DEMENTIA_TYPE_LABELS[t]}
              </label>
            ))}
          </fieldset>

          <fieldset>
            <legend>Where</legend>
            <label className="check">
              <input type="checkbox" checked={draft.national} onChange={(e) => set('national', e.target.checked)} />
              Available anywhere in the U.S. (not tied to Central Ohio)
            </label>
            {!draft.national && (
              <>
                <label htmlFor="ed-county">County</label>
                <select id="ed-county" value={draft.county} onChange={(e) => set('county', e.target.value)}>
                  <option value="">Not set</option>
                  {COUNTIES.map((c) => (
                    <option key={c} value={c}>
                      {c}
                    </option>
                  ))}
                </select>
              </>
            )}
            <label htmlFor="ed-address">Street address</label>
            <input id="ed-address" value={draft.addressLine} onChange={(e) => set('addressLine', e.target.value)} />
            <div className="row">
              <div>
                <label htmlFor="ed-city">City</label>
                <input id="ed-city" value={draft.city} onChange={(e) => set('city', e.target.value)} />
              </div>
              <div>
                <label htmlFor="ed-region">State</label>
                <input id="ed-region" value={draft.region} maxLength={2} style={{ width: '5rem' }} onChange={(e) => set('region', e.target.value)} />
              </div>
              <div>
                <label htmlFor="ed-zip">ZIP</label>
                <input
                  id="ed-zip"
                  inputMode="numeric"
                  value={draft.postalCode}
                  maxLength={10}
                  style={{ width: '8rem' }}
                  onChange={(e) => set('postalCode', e.target.value)}
                />
              </div>
            </div>
            <p className="hint" id="ed-point-hint">
              For distance search. Leave both blank if you don't know them.
            </p>
            <div className="row">
              <div>
                <label htmlFor="ed-lat">Latitude</label>
                <input
                  id="ed-lat"
                  inputMode="decimal"
                  aria-describedby="ed-point-hint"
                  value={draft.latitude}
                  style={{ width: '10rem' }}
                  onChange={(e) => set('latitude', e.target.value)}
                />
              </div>
              <div>
                <label htmlFor="ed-lng">Longitude</label>
                <input
                  id="ed-lng"
                  inputMode="decimal"
                  aria-describedby="ed-point-hint"
                  value={draft.longitude}
                  style={{ width: '10rem' }}
                  onChange={(e) => set('longitude', e.target.value)}
                />
              </div>
            </div>
          </fieldset>

          <fieldset>
            <legend>Contact</legend>
            <label htmlFor="ed-phone">Phone</label>
            <input id="ed-phone" type="tel" value={draft.phone} onChange={(e) => set('phone', e.target.value)} />
            <label htmlFor="ed-email">Email</label>
            <input id="ed-email" type="email" value={draft.email} onChange={(e) => set('email', e.target.value)} />
            <label htmlFor="ed-website">Website</label>
            <input id="ed-website" type="url" value={draft.website} onChange={(e) => set('website', e.target.value)} />
            <label htmlFor="ed-hours">Days and times</label>
            <input id="ed-hours" value={draft.hours} onChange={(e) => set('hours', e.target.value)} />
          </fieldset>

          <fieldset>
            <legend>Who runs it and where this came from</legend>
            <label htmlFor="ed-ownership">Run by</label>
            <select id="ed-ownership" value={draft.ownership} onChange={(e) => set('ownership', e.target.value as Ownership | '')}>
              <option value="">Not checked yet</option>
              {(Object.keys(OWNERSHIP_LABELS) as Ownership[]).map((o) => (
                <option key={o} value={o}>
                  {OWNERSHIP_LABELS[o]}
                </option>
              ))}
            </select>
            <label htmlFor="ed-disclosure">Good to know</label>
            <p className="hint" id="ed-disclosure-hint">
              For example, who pays a placement service. Shown on the listing as written.
            </p>
            <textarea
              id="ed-disclosure"
              aria-describedby="ed-disclosure-hint"
              value={draft.disclosure}
              onChange={(e) => set('disclosure', e.target.value)}
            />
            <label htmlFor="ed-source">Source page</label>
            <input id="ed-source" type="url" value={draft.sourceUrl} onChange={(e) => set('sourceUrl', e.target.value)} />
          </fieldset>

          {!isNew && (
            <label className="check">
              <input type="checkbox" checked={verified} onChange={(e) => setVerified(e.target.checked)} />I checked these details
              against the source today
            </label>
          )}
          <div className="row" style={{ marginTop: '1rem' }}>
            <button type="submit" disabled={busy}>
              {isNew ? 'Add listing' : 'Save changes'}
            </button>
          </div>
        </form>
      )}

      {!isNew && !retired && (
        <section className="panel" aria-labelledby="retire-title" style={{ marginTop: '2rem' }}>
          <h2 id="retire-title">Remove from the site</h2>
          <p>For a group that has stopped meeting or a service that has closed. Families won't see it any more.</p>
          {confirmRetire ? (
            <div className="row">
              <button type="button" className="danger" disabled={busy} onClick={retire}>
                Yes, remove it
              </button>
              <button type="button" className="secondary" onClick={() => setConfirmRetire(false)}>
                Keep it
              </button>
            </div>
          ) : (
            <button type="button" className="danger" onClick={() => setConfirmRetire(true)}>
              Remove this listing
            </button>
          )}
        </section>
      )}
    </>
  )
}
