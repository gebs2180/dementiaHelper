import { useEffect, useId, useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import { useApi } from '../useApi'
import { Loading } from '../ui'
import { STATUS_LABELS, TYPE_LABELS, type CategoryHighlights, type ResourceType, type ResourceView } from './types'

/** As the server: at most 3 a topic, reasons up to 120 characters (Highlights.java). */
export const MAX_HIGHLIGHTS = 3
export const MAX_REASON = 120

/** The most listings the admin search returns (Directory.list). */
const SEARCH_LIMIT = 500

/** One provider among others, or a study: never a good place to start (Highlights.NOT_ELIGIBLE). */
const NOT_ELIGIBLE: readonly ResourceType[] = ['PROVIDER', 'FACILITY', 'TRIAL']

type Draft = {
  resourceId: string
  name: string
  type: ResourceType
  reason: string
  /** Why families can't see it now, for a saved highlight that has gone stale or left the topic. */
  hidden: string | null
}

function draftsOf(c: CategoryHighlights): Draft[] {
  return c.highlights.map((h) => ({
    resourceId: h.resourceId,
    name: h.name,
    type: h.type,
    reason: h.reason,
    hidden: h.shown
      ? null
      : h.status === 'LIVE'
        ? 'No longer in this topic, so families don’t see it.'
        : `${STATUS_LABELS[h.status]}, so families don’t see it until it is checked again.`,
  }))
}

/**
 * "Good places to start" (Zach, 2026-12-02), for admins: up to three listings per topic, shown above the full list on
 * page 1 with the reason written here. Changes are made on the page, then saved together.
 */
export function HighlightsPage() {
  const api = useApi()
  const [params, setParams] = useSearchParams()
  const [topics, setTopics] = useState<CategoryHighlights[] | null>(null)
  const [failed, setFailed] = useState<string | null>(null)
  const topicId = useId()
  const [dirty, setDirty] = useState(false)

  useEffect(() => {
    api<CategoryHighlights[]>('GET', '/api/admin/highlights').then(setTopics, (e: Error) => setFailed(e.message))
  }, [api])

  const code = params.get('topic') ?? topics?.[0]?.category ?? ''
  const topic = topics?.find((t) => t.category === code) ?? null

  const saved = (next: CategoryHighlights) =>
    setTopics((all) => all?.map((t) => (t.category === next.category ? next : t)) ?? null)

  return (
    <>
      <h1>Good places to start</h1>
      <div className="inset">
        <p>
          Pick up to {MAX_HIGHLIGHTS} listings for a topic. Families see them above the full list, on the first page.
        </p>
        <p>
          <b>Only services whose job is pointing families to other help</b>, such as a helpline, the Area Agency on
          Aging or an Alzheimer’s Association chapter. Never one provider over others: providers, facilities and studies
          can’t be picked.
        </p>
        <p>
          Write a short, plain reason families will read, like “Can connect you to a group that fits.” A listing shows
          only while it is live and fits the family’s search.
        </p>
      </div>
      {failed && (
        <p className="error" role="alert">
          {failed}
        </p>
      )}
      {!topics && !failed && <Loading />}
      {topics && (
        <>
          <div className="field">
            <label htmlFor={topicId}>Topic</label>
            <select id={topicId} value={code} onChange={(e) => {
                if (dirty && !window.confirm('Your changes to this topic aren’t saved yet. Leave them?')) return
                setDirty(false)
                setParams({ topic: e.target.value })
              }}
            >
              {topics.map((t) => (
                <option key={t.category} value={t.category}>
                  {t.label} ({t.highlights.length} of {MAX_HIGHLIGHTS})
                </option>
              ))}
            </select>
          </div>
          {topic ? <TopicEditor key={topic.category} topic={topic} onSaved={saved} onDirty={setDirty} /> : <p>There is no such topic.</p>}
        </>
      )}
    </>
  )
}

function TopicEditor({
  topic,
  onSaved,
  onDirty,
}: {
  topic: CategoryHighlights
  onSaved: (c: CategoryHighlights) => void
  onDirty: (dirty: boolean) => void
}) {
  const api = useApi()
  const [drafts, setDrafts] = useState<Draft[]>(() => draftsOf(topic))
  const [saving, setSaving] = useState(false)
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null)
  const changed =
    JSON.stringify(drafts.map((d) => [d.resourceId, d.reason.trim()])) !==
    JSON.stringify(topic.highlights.map((h) => [h.resourceId, h.reason]))
  useEffect(() => onDirty(changed), [changed, onDirty])
  const full = drafts.length >= MAX_HIGHLIGHTS
  const missingReason = drafts.some((d) => !d.reason.trim())

  const update = (next: Draft[]) => {
    setDrafts(next)
    setMessage(null)
  }
  const move = (i: number, by: -1 | 1) => {
    const next = [...drafts]
    ;[next[i], next[i + by]] = [next[i + by], next[i]]
    update(next)
  }

  const save = async () => {
    setSaving(true)
    setMessage(null)
    try {
      const result = await api<CategoryHighlights>('PUT', `/api/admin/highlights/${encodeURIComponent(topic.category)}`, {
        highlights: drafts.map((d) => ({ resourceId: d.resourceId, reason: d.reason })),
      })
      onSaved(result)
      setDrafts(draftsOf(result))
      setMessage({ ok: true, text: `Saved. ${topic.label} now has ${result.highlights.length} of ${MAX_HIGHLIGHTS}.` })
    } catch (e) {
      setMessage({ ok: false, text: (e as Error).message })
    } finally {
      setSaving(false)
    }
  }

  return (
    <section aria-labelledby="topic-title">
      <h2 id="topic-title">
        {topic.label}: {drafts.length} of {MAX_HIGHLIGHTS}
      </h2>
      {drafts.length === 0 ? (
        <p>None yet. Families see the full list only.</p>
      ) : (
        <ol className="highlight-list">
          {drafts.map((d, i) => (
            <li key={d.resourceId} className="panel">
              <h3>
                <span className="visually-hidden">Place {i + 1}: </span>
                <Link to={`/admin/listings/${d.resourceId}`}>{d.name}</Link>{' '}
                <span className="tag">{TYPE_LABELS[d.type]}</span>
              </h3>
              {d.hidden && <p className="notice">{d.hidden}</p>}
              <ReasonField
                id={`reason-${d.resourceId}`}
                name={d.name}
                value={d.reason}
                onChange={(reason) => update(drafts.map((x) => (x === d ? { ...x, reason } : x)))}
              />
              <div className="row">
                <button type="button" className="secondary" disabled={i === 0} onClick={() => move(i, -1)}>
                  Move up <span className="visually-hidden">{d.name}</span>
                </button>
                <button
                  type="button"
                  className="secondary"
                  disabled={i === drafts.length - 1}
                  onClick={() => move(i, 1)}
                >
                  Move down <span className="visually-hidden">{d.name}</span>
                </button>
                <button
                  type="button"
                  className="secondary"
                  onClick={() => update(drafts.filter((x) => x !== d))}
                >
                  Remove <span className="visually-hidden">{d.name}</span>
                </button>
              </div>
            </li>
          ))}
        </ol>
      )}
      <div className="row">
        <button type="button" onClick={save} disabled={saving || !changed || missingReason}>
          {saving ? 'Saving…' : 'Save changes'}
        </button>
        {changed && !saving && <span className="hint">You have changes that aren’t saved yet.</span>}
        {missingReason && <span className="hint">Each one needs a reason.</span>}
      </div>
      {message && (
        <p className={message.ok ? 'success' : 'error'} role={message.ok ? 'status' : 'alert'}>
          {message.text}
        </p>
      )}
      {full ? (
        <p>This topic has {MAX_HIGHLIGHTS}. Remove one to add another.</p>
      ) : (
        <AddListing
          topic={topic}
          taken={drafts.map((d) => d.resourceId)}
          onAdd={(r) =>
            update([
              ...drafts,
              { resourceId: r.id, name: r.resource.name, type: r.resource.type, reason: '', hidden: null },
            ])
          }
        />
      )}
    </section>
  )
}

function ReasonField({
  id,
  name,
  value,
  onChange,
}: {
  id: string
  name: string
  value: string
  onChange: (v: string) => void
}) {
  const left = MAX_REASON - value.length
  // Marked invalid once someone has been in the field, not as soon as a listing is added.
  const [touched, setTouched] = useState(false)
  return (
    <div className="field">
      <label htmlFor={id}>
        Reason families see <span className="visually-hidden">for {name}</span>
      </label>
      <span className="hint" id={`${id}-hint`}>
        One short sentence, about grade 6. {left} {left === 1 ? 'character' : 'characters'} left.
      </span>
      <textarea
        id={id}
        rows={2}
        maxLength={MAX_REASON}
        value={value}
        aria-describedby={`${id}-hint`}
        aria-invalid={(touched && !value.trim()) || undefined}
        onBlur={() => setTouched(true)}
        onChange={(e) => onChange(e.target.value)}
      />
    </div>
  )
}

/** Finds live listings in the topic that could be a good place to start. */
function AddListing({
  topic,
  taken,
  onAdd,
}: {
  topic: CategoryHighlights
  taken: string[]
  onAdd: (r: ResourceView) => void
}) {
  const api = useApi()
  const [name, setName] = useState('')
  const [found, setFound] = useState<ResourceView[] | null>(null)
  const [failed, setFailed] = useState<string | null>(null)
  const [searching, setSearching] = useState(false)
  const nameId = useId()

  const find = async (e: FormEvent) => {
    e.preventDefault()
    setSearching(true)
    setFailed(null)
    const q = new URLSearchParams({ status: 'LIVE', limit: String(SEARCH_LIMIT) })
    if (name.trim()) q.set('name', name.trim())
    try {
      const list = await api<ResourceView[]>('GET', `/api/review/resources?${q}`)
      setFound(
        list.filter((r) => r.resource.categories.includes(topic.category) && !NOT_ELIGIBLE.includes(r.resource.type)),
      )
    } catch (err) {
      setFailed((err as Error).message)
    } finally {
      setSearching(false)
    }
  }

  return (
    <div className="panel">
      <h3>Add a listing</h3>
      <form className="place-search" onSubmit={find} role="search" aria-label={`Find a listing in ${topic.label}`}>
        <div>
          <label htmlFor={nameId}>Name contains</label>
          <input id={nameId} value={name} onChange={(e) => setName(e.target.value)} style={{ width: '14rem' }} />
        </div>
        <button type="submit" disabled={searching}>
          Find
        </button>
      </form>
      <p className="hint">
        Looks through the first {SEARCH_LIMIT} live listings by name, and shows the ones in {topic.label} that aren’t
        providers, facilities or studies. Type part of the name to find one quickly.
      </p>
      {failed && (
        <p className="error" role="alert">
          {failed}
        </p>
      )}
      {found && found.length === 0 && (
        <p role="status">None found. Try part of the listing’s name.</p>
      )}
      {found && found.length > 0 && (
        <ul className="pick-list">
          {found.map((r) => (
            <li key={r.id}>
              <span>
                {r.resource.name} <span className="tag">{TYPE_LABELS[r.resource.type]}</span>
              </span>
              <button
                type="button"
                className="secondary"
                disabled={taken.includes(r.id)}
                onClick={() => onAdd(r)}
              >
                {taken.includes(r.id) ? 'Added' : 'Add'} <span className="visually-hidden">{r.resource.name}</span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
