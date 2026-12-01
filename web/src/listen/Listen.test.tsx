import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import App from '../App'
import { listing, stubApi } from '../test/fixtures'
import { phoneWords } from './script'

/** A stand-in for the browser's speech engine: records what is spoken and lets a test finish each sentence. */
class FakeUtterance {
  text: string
  voice: unknown = null
  lang = ''
  rate = 1
  onend: (() => void) | null = null
  onerror: ((e: { error: string }) => void) | null = null
  constructor(text: string) {
    this.text = text
  }
}

function fakeSynth(voices: { name: string; lang: string; localService: boolean; default: boolean }[]) {
  const spoken: FakeUtterance[] = []
  const synth = {
    spoken,
    getVoices: () => voices,
    speak: vi.fn((u: FakeUtterance) => spoken.push(u)),
    cancel: vi.fn(),
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
    /** Ends the sentence being read, as the engine would. */
    finish() {
      act(() => spoken.at(-1)!.onend?.())
    },
  }
  vi.stubGlobal('speechSynthesis', synth)
  vi.stubGlobal('SpeechSynthesisUtterance', FakeUtterance)
  return synth
}

const LOCAL = { name: 'Test US', lang: 'en-US', localService: true, default: true }

function renderAt(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  )
}

beforeEach(() => {
  Element.prototype.scrollIntoView = vi.fn()
})

describe('phone numbers with a written 1', () => {
  it('keeps the 1 only when it is written', () => {
    expect(phoneWords('16145550100')).toBe('one, six one four, five five five, zero one zero zero')
    expect(phoneWords('+1 614 555 0100')).toBe('one, six one four, five five five, zero one zero zero')
  })
})

describe('Listen', () => {
  it('is hidden when the device has no local voice', async () => {
    fakeSynth([{ name: 'Google US English', lang: 'en-US', localService: false, default: true }])
    stubApi({ 'GET /api/public/resources/x1': listing({ id: 'x1' }) })
    renderAt('/listing/x1')
    await screen.findByRole('heading', { level: 1, name: 'Test Support Group' })
    expect(screen.queryByRole('button', { name: /Listen/ })).not.toBeInTheDocument()
  })

  it('reads a listing sentence by sentence with a local voice, highlighting each one, and pauses, resumes and stops', async () => {
    const user = userEvent.setup()
    const synth = fakeSynth([{ name: 'Google US English', lang: 'en-US', localService: false, default: true }, LOCAL])
    stubApi({ 'GET /api/public/resources/x1': listing({ id: 'x1' }) })
    renderAt('/listing/x1')
    const heading = await screen.findByRole('heading', { level: 1, name: 'Test Support Group' })

    await user.click(screen.getByRole('button', { name: 'Listen to this listing' }))
    expect(synth.spoken[0].text).toBe('Test Support Group.')
    expect(synth.spoken[0].voice).toBe(LOCAL)
    expect(synth.spoken[0].rate).toBe(0.85)
    expect(heading).toHaveAttribute('data-reading')

    synth.finish()
    expect(synth.spoken[1].text).toBe('It helps with: Support groups.')
    expect(heading).not.toHaveAttribute('data-reading')
    expect(screen.getByRole('list', { name: 'What this helps with' })).toHaveAttribute('data-reading')

    await user.click(screen.getByRole('button', { name: 'Pause' }))
    expect(synth.cancel).toHaveBeenCalled()
    // A cancelled sentence's end event does nothing.
    synth.finish()
    expect(synth.spoken).toHaveLength(2)
    await user.click(screen.getByRole('button', { name: 'Resume reading' }))
    expect(synth.spoken[2].text).toBe('It helps with: Support groups.')

    await user.click(screen.getByRole('button', { name: 'Normal' }))
    expect(synth.spoken.at(-1)!.rate).toBe(1)
    expect(localStorage.getItem('dementiahelper.readingSpeed')).toBe('normal')

    await user.click(screen.getByRole('button', { name: 'Stop reading' }))
    expect(screen.getByRole('button', { name: 'Listen to this listing' })).toBeInTheDocument()
    expect(document.querySelector('[data-reading]')).toBeNull()
  })

  it('reads the phone number digit by digit and ends with when we checked it and the source', async () => {
    const user = userEvent.setup()
    const synth = fakeSynth([LOCAL])
    localStorage.setItem('dementiahelper.readingSpeed', 'normal')
    stubApi({ 'GET /api/public/resources/x1': listing({ id: 'x1' }) })
    renderAt('/listing/x1')
    await user.click(await screen.findByRole('button', { name: 'Listen to this listing' }))
    expect(screen.getByRole('button', { name: 'Normal' })).toHaveAttribute('aria-pressed', 'true')
    for (let i = 0; i < 20 && synth.spoken.length < 11; i++) synth.finish()
    const texts = synth.spoken.map((u) => u.text)
    expect(texts).toContain('Phone: six one four, five five five, zero one zero zero.')
    expect(texts.slice(-2)).toEqual(['Last checked on November 2, 2026.', 'Source: Test Source.'])
    synth.finish()
    expect(screen.getByRole('button', { name: 'Listen to this listing' })).toBeInTheDocument()
  })

  it('reads the home page questions and stops when the person leaves the page', async () => {
    const user = userEvent.setup()
    const synth = fakeSynth([LOCAL])
    stubApi({ 'GET /api/public/resources': { local: [], national: [] } })
    renderAt('/')
    await user.click(screen.getByRole('button', { name: 'Listen to the questions on this page' }))
    expect(synth.spoken[0].text).toBe("You don't have to figure this out alone.")
    synth.cancel.mockClear()
    await user.click(screen.getByRole('link', { name: /support group/i }))
    expect(synth.cancel).toHaveBeenCalled()
    expect(document.querySelector('[data-reading]')).toBeNull()
  })
})
