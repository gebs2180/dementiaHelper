import { useCallback, useEffect, useId, useRef, useState } from 'react'
import type { Chunk } from './script'
import { speechSynth, useLocalVoice } from './voices'

/*
 * The Listen button (Zach, 2026-11-30): reads the page aloud with a voice on the device, one sentence at a time, and
 * highlights the element showing that sentence (`data-read` on the page, `data-reading` while it is read). A plain
 * button with a clear name, so screen readers keep working; the highlight is a style only and changes nothing in ARIA.
 *
 * One sentence per utterance: Chrome cuts long utterances off, and pausing mid-utterance is unreliable on Android and
 * iOS, so Pause stops after cancelling and Resume starts that sentence again. Reading starts inside the tap (iOS
 * Safari needs that) and stops when the page goes away.
 */

const SPEEDS = [
  { id: 'slower', label: 'Slower', rate: 0.85 },
  { id: 'normal', label: 'Normal', rate: 1 },
] as const

type Speed = (typeof SPEEDS)[number]['id']

/** On this device only, like the text size: it says nothing about anyone's health. */
const SPEED_KEY = 'dementiahelper.readingSpeed'

function savedSpeed(): Speed {
  try {
    return localStorage.getItem(SPEED_KEY) === 'normal' ? 'normal' : 'slower'
  } catch {
    return 'slower'
  }
}

function rateOf(speed: Speed) {
  return SPEEDS.find((s) => s.id === speed)!.rate
}

type State = 'idle' | 'reading' | 'paused'

function marked(id: string) {
  return document.querySelectorAll<HTMLElement>(`[data-read="${id}"]`)
}

function clearHighlight() {
  document.querySelectorAll('[data-reading]').forEach((el) => el.removeAttribute('data-reading'))
}

function highlight(id: string) {
  clearHighlight()
  const els = marked(id)
  els.forEach((el) => el.setAttribute('data-reading', ''))
  const reduce = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false
  els[0]?.scrollIntoView?.({ block: 'nearest', behavior: reduce ? 'auto' : 'smooth' })
}

/**
 * `what` finishes the button's name: "Listen to this listing". It is for screen readers only unless `showWhat`, as on
 * the home page's "Listen to this page".
 */
export function Listen({ chunks, what, showWhat = false }: { chunks: readonly Chunk[]; what: string; showWhat?: boolean }) {
  const voice = useLocalVoice()
  const [state, setState] = useState<State>('idle')
  const [speed, setSpeed] = useState<Speed>(savedSpeed)
  // Each start, pause or stop bumps the run: events from a cancelled utterance then do nothing.
  const run = useRef(0)
  const index = useRef(0)
  // Held so Chrome doesn't garbage-collect the utterance and skip its end event.
  const current = useRef<SpeechSynthesisUtterance | null>(null)
  const rate = useRef(rateOf(speed))
  const speedLabel = useId()

  const halt = useCallback(() => {
    run.current++
    current.current = null
    speechSynth()?.cancel()
  }, [])

  const stop = useCallback(() => {
    halt()
    index.current = 0
    clearHighlight()
    setState('idle')
  }, [halt])

  const readFrom = (start: number) => {
    const synth = speechSynth()
    if (!synth || !voice) return
    halt()
    const mine = run.current
    const say = (i: number) => {
      if (mine !== run.current) return
      if (i >= chunks.length) {
        stop()
        return
      }
      index.current = i
      highlight(chunks[i].id)
      const u = new SpeechSynthesisUtterance(chunks[i].text)
      u.voice = voice
      u.lang = voice.lang
      u.rate = rate.current
      u.onend = () => say(i + 1)
      u.onerror = (e) => {
        if (mine !== run.current || e.error === 'interrupted' || e.error === 'canceled') return
        stop()
      }
      current.current = u
      synth.speak(u)
    }
    setState('reading')
    say(start)
  }

  const chooseSpeed = (next: Speed) => {
    setSpeed(next)
    rate.current = rateOf(next)
    try {
      localStorage.setItem(SPEED_KEY, next)
    } catch {
      // storage blocked: the speed holds until the page reloads
    }
    // Takes effect at once: the sentence being read starts again at the new speed.
    if (state === 'reading') readFrom(index.current)
  }

  // Leaving the page (another route, or closing the tab) stops the reading.
  useEffect(() => {
    window.addEventListener('pagehide', stop)
    return () => {
      window.removeEventListener('pagehide', stop)
      stop()
    }
  }, [stop])

  // If the voice list changes and no local voice is left, stop reading: the buttons go away with it.
  const [lastVoice, setLastVoice] = useState(voice)
  if (voice !== lastVoice) {
    setLastVoice(voice)
    if (!voice && state !== 'idle') setState('idle')
  }
  useEffect(() => {
    if (voice) return
    halt()
    index.current = 0
    clearHighlight()
  }, [voice, halt])

  if (!voice) return null

  function onMain() {
    if (state === 'reading') {
      halt()
      setState('paused')
    } else {
      readFrom(state === 'paused' ? index.current : 0)
    }
  }

  const main =
    state === 'reading'
      ? { label: 'Pause', icon: <PauseIcon />, hidden: '' }
      : state === 'paused'
        ? { label: 'Resume', icon: <PlayIcon />, hidden: 'reading' }
        : { label: 'Listen', icon: <SpeakerIcon />, hidden: `to ${what}` }

  return (
    <div className="listen">
      <div className="listen-controls">
        <button type="button" className="listen-main outline" onClick={onMain}>
          {main.icon}
          <span>
            {main.label}
            {main.hidden && (
              <>
                {' '}
                <span className={showWhat && state === 'idle' ? undefined : 'visually-hidden'}>{main.hidden}</span>
              </>
            )}
          </span>
        </button>
        {state !== 'idle' && (
          <button type="button" className="outline" onClick={stop}>
            <StopIcon />
            Stop{' '}
            <span className="visually-hidden">reading</span>
          </button>
        )}
      </div>
      {state !== 'idle' && (
      <div className="listen-speed" role="group" aria-labelledby={speedLabel}>
        <span id={speedLabel} className="listen-speed-label">
          Speed
        </span>
        {SPEEDS.map((s) => (
          <button
            key={s.id}
            type="button"
            className="outline"
            aria-pressed={speed === s.id}
            onClick={() => chooseSpeed(s.id)}
          >
            {s.label}
          </button>
        ))}
      </div>
      )}
    </div>
  )
}

const iconProps = { width: 22, height: 22, viewBox: '0 0 24 24', 'aria-hidden': true, focusable: false } as const

function SpeakerIcon() {
  return (
    <svg {...iconProps}>
      <path d="M4 9h4l5-4v14l-5-4H4z" fill="currentColor" />
      <path d="M16 8.5a5 5 0 0 1 0 7M18.5 6a8.5 8.5 0 0 1 0 12" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" />
    </svg>
  )
}

function PauseIcon() {
  return (
    <svg {...iconProps}>
      <rect x="6" y="5" width="4" height="14" rx="1" fill="currentColor" />
      <rect x="14" y="5" width="4" height="14" rx="1" fill="currentColor" />
    </svg>
  )
}

function PlayIcon() {
  return (
    <svg {...iconProps}>
      <path d="M7 5l12 7-12 7z" fill="currentColor" />
    </svg>
  )
}

function StopIcon() {
  return (
    <svg {...iconProps}>
      <rect x="6" y="6" width="12" height="12" rx="1.5" fill="currentColor" />
    </svg>
  )
}
