import { describe, expect, it } from 'vitest'
import { listing } from '../test/fixtures'
import {
  highlightsScript,
  listingScript,
  phoneWords,
  questionsScript,
  splitSentences,
  timeWords,
  zipWords,
} from './script'
import { localEnglishVoices, pickVoice } from './voices'

describe('phoneWords', () => {
  it('reads a phone number digit by digit, in its groups', () => {
    expect(phoneWords('614-555-0100')).toBe('six one four, five five five, zero one zero zero')
    expect(phoneWords('(614) 555-0100')).toBe('six one four, five five five, zero one zero zero')
  })

  it('reads a leading 1, an extension, and spelled numbers as the digits you dial', () => {
    expect(phoneWords('1-800-555-0199')).toBe('one, eight zero zero, five five five, zero one nine nine')
    expect(phoneWords('614-555-0100 ext. 12')).toBe('six one four, five five five, zero one zero zero, extension one two')
    expect(phoneWords('1-800-555-TEST')).toBe('one, eight zero zero, five five five, eight three seven eight')
    expect(phoneWords('614-555-0100x12')).toBe('six one four, five five five, zero one zero zero, extension one two')
  })
})

describe('zipWords and timeWords', () => {
  it('reads a ZIP code digit by digit', () => {
    expect(zipWords('43215')).toBe('four three two one five')
    expect(zipWords('43215-0001')).toBe('four three two one five, zero zero zero one')
  })

  it('reads times the way people say them', () => {
    expect(timeWords('Second Tuesday, 6 pm')).toBe('Second Tuesday, 6 P M')
    expect(timeWords('Mon–Fri 9:00am-4:30 p.m.')).toBe('Mon–Fri 9 A M to 4 30 P M')
    expect(timeWords('10am - 2pm')).toBe('10 A M to 2 P M')
    expect(timeWords('6:30 pm - 8 pm; call 1-800-555-0100')).toBe('6 30 P M to 8 P M; call 1-800-555-0100')
  })
})

describe('splitSentences', () => {
  it('splits into sentences and keeps every piece short enough for Chrome', () => {
    expect(splitSentences('One here. Two here!  3 more?')).toEqual(['One here.', 'Two here!', '3 more?'])
    const long = `${'word '.repeat(90)}end.`
    const pieces = splitSentences(long)
    expect(pieces.length).toBeGreaterThan(1)
    expect(pieces.every((p) => p.length <= 200)).toBe(true)
    expect(pieces.join(' ')).toBe(long)
  })
})

describe('listingScript', () => {
  it('reads in plain order: what it is, who it is for, phone, address, hours, last checked, source', () => {
    const chunks = listingScript(
      listing({ summary: 'A test group that meets to talk. Families are welcome.', dementiaTypes: ['LEWY_BODY'] }),
    )
    expect(chunks.map((c) => c.id)).toEqual([
      'name',
      'categories',
      'summary-0',
      'summary-1',
      'types',
      'how',
      'phone',
      'address',
      'hours',
      'checked',
      'source',
    ])
    const text = Object.fromEntries(chunks.map((c) => [c.id, c.text]))
    expect(text.name).toBe('Test Support Group.')
    expect(text.types).toBe("Who it's for: Lewy body dementia.")
    expect(text.phone).toBe('Phone: six one four, five five five, zero one zero zero.')
    expect(text.address).toBe('Address: 100 Test St, Columbus, Ohio, four three two one five.')
    expect(text.hours).toBe('When: Second Tuesday, 6 P M.')
    expect(text.checked).toBe('Last checked on November 2, 2026.')
    expect(text.source).toBe('Source: Test Source.')
  })

  it('leaves out what a listing does not have, and warns first when it may be out of date', () => {
    const chunks = listingScript(
      listing({ phone: null, addressLine: null, city: null, region: null, postalCode: null, hours: null, lastVerifiedAt: null, mayBeOutOfDate: true }),
    )
    expect(chunks.map((c) => c.id)).toEqual(['name', 'notice', 'categories', 'summary-0', 'how', 'checked', 'source'])
    expect(chunks.find((c) => c.id === 'checked')!.text).toBe('Not checked yet.')
  })

  it("says a trial's text is the study's own words before reading it", () => {
    const ids = listingScript(listing({ type: 'TRIAL', summary: 'A test study.' })).map((c) => c.id)
    expect(ids.slice(0, 5)).toEqual(['name', 'categories', 'study-says', 'study-note', 'summary-0'])
  })

  it("skips who it's for when the listing is for all types, as the page does", () => {
    const ids = listingScript(listing({ dementiaTypes: ['ALL', 'LEWY_BODY'] })).map((c) => c.id)
    expect(ids).not.toContain('types')
  })
})

describe('questionsScript', () => {
  it('reads the intro, then each group and its questions with their hints', () => {
    const chunks = questionsScript(
      ['Hello'],
      [{ id: 'stage-now', title: 'Right now', questions: [{ id: 'q-a', question: 'Who can help?', hint: 'Helplines' }] }],
    )
    expect(chunks).toEqual([
      { id: 'intro-0', text: 'Hello.' },
      { id: 'stage-now', text: 'Right now.' },
      { id: 'q-a', text: 'Who can help? Helplines.' },
    ])
  })
})

describe('local voices', () => {
  const voice = (name: string, lang: string, localService: boolean, isDefault = false) => ({ name, lang, localService, default: isDefault })

  it('never uses a network voice, which would send the page text away', () => {
    const voices = [voice('Google US English', 'en-US', false, true), voice('Test Online (Natural)', 'en-US', false)]
    expect(localEnglishVoices(voices)).toEqual([])
    expect(pickVoice(voices)).toBeNull()
  })

  it('picks a local English voice, the browser language first', () => {
    const voices = [
      voice('Google US English', 'en-US', false, true),
      voice('Test French', 'fr-FR', true),
      voice('Test UK', 'en-GB', true),
      voice('Test US', 'en-US', true),
    ]
    expect(localEnglishVoices(voices).map((v) => v.name)).toEqual(['Test UK', 'Test US'])
    expect(pickVoice(voices)!.name).toBe('Test US')
    expect(pickVoice(voices, 'en-GB')!.name).toBe('Test UK')
    expect(pickVoice([voice('Test French', 'fr-FR', true)])).toBeNull()
  })
})

describe('highlightsScript', () => {
  it('reads the heading, then each place with its reason, how and phone', () => {
    const chunks = highlightsScript([
      {
        reason: 'Can connect you to a group that fits',
        listing: listing({ name: 'Test Help Line', formats: ['PHONE'], phone: '800-555-0100' }),
      },
    ])
    expect(chunks.map((c) => c.id)).toEqual([
      'start-title',
      'start-intro',
      'start-0-name',
      'start-0-reason',
      'start-0-how',
      'start-0-phone',
    ])
    expect(chunks[0].text).toBe('Good places to start.')
    expect(chunks[3].text).toBe('Can connect you to a group that fits.')
    expect(chunks[5].text).toBe('Phone: eight zero zero, five five five, zero one zero zero.')
  })

  it('reads nothing when there are none', () => {
    expect(highlightsScript([])).toEqual([])
  })
})
