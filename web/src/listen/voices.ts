import { useEffect, useState } from 'react'

/*
 * Only voices on the device itself (Zach, 2026-11-30). A network voice, such as Chrome's "Google …" voices or Edge's
 * "Online (Natural)" ones, sends the page text to a third party, which breaks the no-trackers rule. With no local
 * English voice the Listen button is hidden. The voice is always set on each utterance: left unset, Chrome may pick a
 * network voice by itself.
 */

type Voice = Pick<SpeechSynthesisVoice, 'localService' | 'lang' | 'default' | 'name'>

export function localEnglishVoices<V extends Voice>(voices: readonly V[]): V[] {
  return voices.filter((v) => v.localService === true && /^en([-_]|$)/i.test(v.lang))
}

/** The device's own English voice, closest to the browser's language first (en-US for most of our users). */
export function pickVoice<V extends Voice>(voices: readonly V[], preferredLang = 'en-US'): V | null {
  const local = localEnglishVoices(voices)
  const lang = (v: V) => v.lang.replace('_', '-').toLowerCase()
  const want = preferredLang.toLowerCase()
  return (
    local.find((v) => lang(v) === want && v.default) ??
    local.find((v) => lang(v) === want) ??
    local.find((v) => lang(v) === 'en-us') ??
    local.find((v) => v.default) ??
    local[0] ??
    null
  )
}

function synth(): SpeechSynthesis | null {
  return 'speechSynthesis' in globalThis && 'SpeechSynthesisUtterance' in globalThis ? globalThis.speechSynthesis : null
}

export function speechSynth() {
  return synth()
}

function preferred() {
  const lang = typeof navigator !== 'undefined' ? navigator.language : ''
  return /^en/i.test(lang) ? lang : 'en-US'
}

/** The local voice to read with, or null while voices load (they often arrive late, with `voiceschanged`) or if none. */
export function useLocalVoice(): SpeechSynthesisVoice | null {
  const [voice, setVoice] = useState<SpeechSynthesisVoice | null>(() => {
    const s = synth()
    return s ? pickVoice(s.getVoices(), preferred()) : null
  })
  useEffect(() => {
    const s = synth()
    if (!s) return
    const update = () => setVoice(pickVoice(s.getVoices(), preferred()))
    update()
    s.addEventListener?.('voiceschanged', update)
    return () => s.removeEventListener?.('voiceschanged', update)
  }, [])
  return voice
}
