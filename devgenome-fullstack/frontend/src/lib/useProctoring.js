import { useCallback, useEffect, useRef, useState } from 'react'

const CHECK_MS = 1000
// A muted/disabled track can flicker for a moment (OS mic mute toggles, device hiccups),
// so it only counts as a violation after this many checks in a row. A track that has
// ended (camera unplugged, permission revoked) counts immediately.
const GRACE_CHECKS = 3

export function describeMediaError(err) {
  const name = err?.name || ''
  if (name === 'Unsupported' || !window.isSecureContext) {
    return 'This browser cannot reach a camera and microphone on this page. Use a current browser and open the site over https (or localhost).'
  }
  if (name === 'NotAllowedError' || name === 'SecurityError' || name === 'PermissionDeniedError') {
    return 'Camera and microphone access was blocked. Allow both in your browser’s site settings (the icon next to the address bar), then try again.'
  }
  if (name === 'NotFoundError' || name === 'OverconstrainedError' || name === 'DevicesNotFoundError') {
    return 'No camera or microphone was found. Connect one and try again.'
  }
  if (name === 'NotReadableError' || name === 'TrackStartError') {
    return 'Your camera or microphone is being used by another app. Close it and try again.'
  }
  return 'Could not start the camera and microphone. Check your browser permissions and try again.'
}

const trackState = (t) => {
  if (!t || t.readyState !== 'live') return 'gone'
  if (!t.enabled || t.muted) return 'quiet'
  return 'ok'
}

/**
 * Camera + microphone gate for the ownership quiz.
 *
 *  - request()  asks the browser for both devices (must come from a click).
 *  - While `monitoring` is true, checks once a second that both tracks are still live and
 *    calls onViolation('CAMERA_OFF' | 'MIC_OFF') once if either one stops.
 *
 * The media never leaves the browser: nothing is recorded, uploaded or sent to the server.
 * This only proves the devices are switched on; it is a deterrent, not tamper-proof proctoring.
 */
export default function useProctoring({ monitoring, onViolation }) {
  const [stream, setStream] = useState(null)
  const [error, setError] = useState('')
  const [requesting, setRequesting] = useState(false)
  const [micLevel, setMicLevel] = useState(0) // 0..1, drives the live mic meter

  const streamRef = useRef(null)
  const audioRef = useRef({ ctx: null, raf: 0 })
  const onViolationRef = useRef(onViolation)
  onViolationRef.current = onViolation

  const stop = useCallback(() => {
    cancelAnimationFrame(audioRef.current.raf)
    audioRef.current.ctx?.close().catch(() => {})
    audioRef.current = { ctx: null, raf: 0 }
    streamRef.current?.getTracks().forEach((t) => t.stop())
    streamRef.current = null
    setStream(null)
    setMicLevel(0)
  }, [])

  const startMeter = (s) => {
    const Ctx = window.AudioContext || window.webkitAudioContext
    if (!Ctx || s.getAudioTracks().length === 0) return
    const ctx = new Ctx()
    ctx.resume?.().catch(() => {})
    const analyser = ctx.createAnalyser()
    analyser.fftSize = 256
    ctx.createMediaStreamSource(s).connect(analyser)
    const data = new Uint8Array(analyser.fftSize)
    let last = 0
    const loop = (t) => {
      if (t - last > 100) {
        analyser.getByteTimeDomainData(data)
        let peak = 0
        for (let i = 0; i < data.length; i++) peak = Math.max(peak, Math.abs(data[i] - 128))
        setMicLevel(Math.min(1, peak / 64))
        last = t
      }
      audioRef.current.raf = requestAnimationFrame(loop)
    }
    audioRef.current = { ctx, raf: requestAnimationFrame(loop) }
  }

  const request = useCallback(async () => {
    stop()
    setError('')
    setRequesting(true)
    try {
      if (!navigator.mediaDevices?.getUserMedia) {
        throw Object.assign(new Error('unsupported'), { name: 'Unsupported' })
      }
      const s = await navigator.mediaDevices.getUserMedia({
        video: { width: { ideal: 320 }, height: { ideal: 240 } },
        audio: true,
      })
      streamRef.current = s
      setStream(s)
      startMeter(s)
      return true
    } catch (err) {
      setError(describeMediaError(err))
      return false
    } finally {
      setRequesting(false)
    }
  }, [stop])

  // Keep checking that both devices stay on for as long as the quiz is running.
  useEffect(() => {
    if (!monitoring || !stream) return
    let camQuiet = 0
    let micQuiet = 0
    let fired = false
    const fire = (code) => {
      if (fired) return
      fired = true
      onViolationRef.current?.(code)
    }
    const check = () => {
      const cam = trackState(stream.getVideoTracks()[0])
      const mic = trackState(stream.getAudioTracks()[0])
      camQuiet = cam === 'quiet' ? camQuiet + 1 : 0
      micQuiet = mic === 'quiet' ? micQuiet + 1 : 0
      if (cam === 'gone' || camQuiet >= GRACE_CHECKS) fire('CAMERA_OFF')
      else if (mic === 'gone' || micQuiet >= GRACE_CHECKS) fire('MIC_OFF')
    }
    const timer = setInterval(check, CHECK_MS)
    return () => clearInterval(timer)
  }, [monitoring, stream])

  // Release the devices when the page is left.
  useEffect(() => stop, [stop])

  return { stream, error, requesting, micLevel, request, stop }
}
