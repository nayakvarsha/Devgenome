import { useEffect, useRef } from 'react'

/** Live camera preview plus a microphone level bar, so the person can see both devices are on. */
export default function ProctorPanel({ stream, micLevel, compact = false }) {
  const videoRef = useRef(null)

  useEffect(() => {
    if (videoRef.current) videoRef.current.srcObject = stream
  }, [stream])

  return (
    <div
      className={`bg-dna-panel border border-dna-panelBorder rounded-xl overflow-hidden ${
        compact ? 'w-40 shadow-glow' : 'w-full max-w-xs'
      }`}
    >
      <video
        ref={videoRef}
        autoPlay
        muted
        playsInline
        aria-label="Your camera preview"
        className="w-full aspect-[4/3] object-cover bg-black [transform:scaleX(-1)]"
      />
      <div className="px-3 py-2 space-y-1.5">
        <div className="flex items-center justify-between text-[11px] text-slate-300">
          <span className="inline-flex items-center gap-1.5">
            <span className="w-1.5 h-1.5 rounded-full bg-emerald-400" aria-hidden="true" />
            Camera on
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span className="w-1.5 h-1.5 rounded-full bg-emerald-400" aria-hidden="true" />
            Mic on
          </span>
        </div>
        <div
          className="h-1 w-full bg-dna-panelBorder rounded-full overflow-hidden"
          role="meter"
          aria-label="Microphone level"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={Math.round(micLevel * 100)}
        >
          <div
            className="h-full bg-emerald-400 transition-[width] duration-100"
            style={{ width: `${Math.round(micLevel * 100)}%` }}
          />
        </div>
      </div>
    </div>
  )
}
