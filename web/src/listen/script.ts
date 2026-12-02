import type { Highlight, Listing } from '../directory'
import { dementiaTypesText, formatsText, longDate, telHref } from '../format'

/*
 * What the Listen button reads, as plain text in sentence-sized pieces (Zach, 2026-11-30). Each piece carries the id of
 * the element on the page that shows it (`data-read`), so that element can be highlighted while it is read. Pure
 * functions only: no speech here, so it can be tested.
 */

export type Chunk = { id: string; text: string }

const DIGIT_WORDS = ['zero', 'one', 'two', 'three', 'four', 'five', 'six', 'seven', 'eight', 'nine']

function digitsToWords(digits: string) {
  return [...digits].map((d) => DIGIT_WORDS[Number(d)]).join(' ')
}

/**
 * A phone number read digit by digit, in its usual groups: "614-555-0100" is "six one four, five five five, zero one
 * zero zero". Spelled numbers (1-800-ABC-DEFG) read the digits you dial. An extension is read after it.
 */
export function phoneWords(phone: string) {
  // Not after a letter, so "Text 741741" isn't read as an extension.
  const [main, ext] = phone.split(/(?<![a-z])\s*(?:x|ext\.?|extension)\s*(?=\d)/i)
  // telHref gives the digits you dial, keypad letters included, with +1 added: keep the 1 only if it was written.
  const dialed = telHref(main).replace(/\D/g, '')
  const writtenOne = /^\s*\+?1(?:[\s.(-]|\d{10}\b)/.test(main)
  const digits = dialed.length === 11 && dialed.startsWith('1') && !writtenOne ? dialed.slice(1) : dialed
  let groups: string[]
  if (digits.length === 10) groups = [digits.slice(0, 3), digits.slice(3, 6), digits.slice(6)]
  else if (digits.length === 11 && digits.startsWith('1')) groups = ['1', digits.slice(1, 4), digits.slice(4, 7), digits.slice(7)]
  else groups = digits.match(/\d{1,4}/g) ?? []
  const spoken = groups.map(digitsToWords).join(', ')
  const extension = ext?.match(/\d+/)?.[0]
  return extension ? `${spoken}, extension ${digitsToWords(extension)}` : spoken
}

/** A ZIP code read digit by digit ("four three two one five"), not as a number in the tens of thousands. */
export function zipWords(zip: string) {
  const [five, four] = zip.split('-')
  return four ? `${digitsToWords(five)}, ${digitsToWords(four)}` : digitsToWords(five)
}

/**
 * Times as people say them: "6 pm" or "6:00pm" is "6 P M", "9:30am" is "9 30 A M", and a dash between times is "to".
 * Engines read "pm" as a word or skip it; spaced capitals they read as letters.
 */
export function timeWords(text: string) {
  const meridiem = /\b(\d{1,2})(?::(\d{2}))?\s*([ap])\.?\s?m\b\.?/gi
  // A dash only between times (an hour, maybe :mm and am/pm), so a phone number in the hours isn't read with "to".
  const range = /(\b\d{1,2}(?::\d{2})?(?:\s*[ap]\.?m\b\.?)?)\s*[-–—]\s*(?=\d{1,2}(?::\d{2})?(?:\s*[ap]\.?m)?\b(?![-–—]\d))/gi
  return text
    .replace(range, '$1 to ')
    .replace(meridiem, (_, hour: string, minutes: string | undefined, ap: string) => {
      const mins = minutes && minutes !== '00' ? ` ${minutes}` : ''
      return `${hour}${mins} ${ap.toUpperCase()} M`
    })
}

const STATES: Record<string, string> = { OH: 'Ohio' }

function addressWords(l: Pick<Listing, 'addressLine' | 'city' | 'region' | 'postalCode'>) {
  const region = l.region ? (STATES[l.region.toUpperCase()] ?? l.region) : null
  const zip = l.postalCode ? zipWords(l.postalCode) : null
  const cityLine = [l.city, [region, zip].filter(Boolean).join(', ')].filter(Boolean).join(', ')
  return [l.addressLine, cityLine].filter(Boolean).join(', ')
}

/** Ends a piece with a period, so the voice pauses between pieces. */
function sentence(text: string) {
  const trimmed = text.trim().replace(/\s+/g, ' ')
  return /[.!?…:]$/.test(trimmed) ? trimmed : `${trimmed}.`
}

const MAX_PIECE = 200

/**
 * Splits source text into sentences, and long sentences at commas or spaces, so no one piece is long enough for Chrome
 * to cut it off (it stops some voices after about 15 seconds).
 */
export function splitSentences(text: string): string[] {
  const sentences = text
    .replace(/\s+/g, ' ')
    .trim()
    .split(/(?<=[.!?])\s+(?=["'([]?[A-Z0-9])/)
    .filter(Boolean)
  return sentences.flatMap((s) => splitLong(s))
}

function splitLong(text: string): string[] {
  if (text.length <= MAX_PIECE) return [text]
  const window = text.slice(0, MAX_PIECE)
  const comma = Math.max(window.lastIndexOf(', '), window.lastIndexOf('; '))
  const cut = comma > MAX_PIECE / 3 ? comma + 1 : window.lastIndexOf(' ') > 0 ? window.lastIndexOf(' ') : MAX_PIECE
  return [text.slice(0, cut).trim(), ...splitLong(text.slice(cut).trim())]
}

/**
 * A listing in plain order: what it is, who it's for, phone, address, hours, then when we last checked it and the
 * source. A trial says first that these are the study's own words, as the page does.
 */
export function listingScript(l: Listing): Chunk[] {
  const trial = l.type === 'TRIAL'
  const chunks: Chunk[] = [{ id: 'name', text: sentence(l.name) }]
  const say = (id: string, text: string) => chunks.push({ id, text: sentence(text) })

  if (l.mayBeOutOfDate) {
    say('notice', "This listing may be out of date. We haven't checked it in a while. Please call before you go")
  }
  if (l.categories.length) say('categories', `It helps with: ${l.categories.map((c) => c.label).join(', ')}`)
  if (l.summary) {
    if (trial) {
      say('study-says', 'What the study says')
      say('study-note', "These are the study's own words. We don't recommend studies. Talk with your doctor before joining one")
    }
    splitSentences(l.summary).forEach((s, i) => say(`summary-${i}`, s))
  }
  // The same text the page shows, so the two never disagree (none when the listing is for all types).
  const types = dementiaTypesText(l.dementiaTypes)
  if (types) say('types', `Who it's for: ${types}`)
  if (l.formats.length) say('how', `How: ${formatsText(l.formats)}`)
  if (l.phone) say('phone', `Phone: ${phoneWords(l.phone)}`)
  const address = addressWords(l)
  if (address) say('address', `Address: ${address}`)
  if (l.hours) say('hours', `When: ${timeWords(l.hours)}`)

  const checked = longDate(l.lastVerifiedAt)
  say('checked', checked ? `Last checked on ${checked}` : 'Not checked yet')
  say('source', `Source: ${l.source.name}`)
  return chunks
}

/** The home page's questions: the heading, then each group and its questions, with the hint under each one. */
export function questionsScript(
  intro: readonly string[],
  stages: readonly { id: string; title: string; questions: readonly { id: string; question: string; hint: string }[] }[],
): Chunk[] {
  return [
    ...intro.map((text, i) => ({ id: `intro-${i}`, text: sentence(text) })),
    ...stages.flatMap((stage) => [
      { id: stage.id, text: sentence(stage.title) },
      ...stage.questions.map((q) => ({ id: q.id, text: `${sentence(q.question)} ${sentence(q.hint)}` })),
    ]),
  ]
}

/** The heading and intro of "Good places to start", shared by the page and the script so the two never disagree. */
export const START_TITLE = 'Good places to start'
export const START_INTRO = 'These can help you find the right service.'

/**
 * "Good places to start": the heading and intro, then each one's name, the reason it is here, how to reach it, and its
 * phone number. Ids are `start-…`, matching the `data-read` marks in the section.
 */
export function highlightsScript(highlights: readonly Highlight[]): Chunk[] {
  if (highlights.length === 0) return []
  const chunks: Chunk[] = [
    { id: 'start-title', text: sentence(START_TITLE) },
    { id: 'start-intro', text: sentence(START_INTRO) },
  ]
  highlights.forEach(({ listing: l, reason }, i) => {
    const say = (part: string, text: string) => chunks.push({ id: `start-${i}-${part}`, text: sentence(text) })
    say('name', l.name)
    say('reason', reason)
    if (l.formats.length) say('how', `How: ${formatsText(l.formats)}`)
    if (l.phone && l.type !== 'TRIAL') say('phone', `Phone: ${phoneWords(l.phone)}`)
  })
  return chunks
}
