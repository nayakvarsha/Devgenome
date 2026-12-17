/**
 * Live status feed from the analysis WebSocket.
 * - maxVisible: only show the latest N steps (profile runs can emit hundreds of messages).
 * - waiting: show a placeholder while no status message has arrived yet.
 * - finished: optional override for "everything is done" — needed when several repos share one feed,
 *   because the first "Analysis complete." message doesn't mean the others are finished.
 */
export default function ProgressPanel({ messages, connected, maxVisible = Infinity, finished, waiting = false }) {
  if (messages.length === 0) {
    if (!waiting) return null
    return (
      <div className="bg-dna-panel border border-dna-panelBorder rounded-xl p-4 mt-4">
        <div className="flex items-center gap-2">
          <span className="w-2 h-2 rounded-full bg-sky-400 animate-pulse" />
          <p className="text-sm text-slate-400">
            Working on it. Large repositories can take several minutes to download and scan.
          </p>
        </div>
      </div>
    )
  }

  const failed = messages.some((m) => m.startsWith('Analysis failed'))
  const complete = finished ?? messages.includes('Analysis complete.')
  const hidden = Math.max(0, messages.length - maxVisible)
  const visible = hidden > 0 ? messages.slice(-maxVisible) : messages

  return (
    <div className="bg-dna-panel border border-dna-panelBorder rounded-xl p-4 mt-4">
      <div className="flex items-center gap-2 mb-3">
        <span
          className={`w-2 h-2 rounded-full ${
            complete ? 'bg-emerald-400' : failed ? 'bg-amber-400' : connected ? 'bg-sky-400 animate-pulse' : 'bg-slate-500'
          }`}
        />
        <p className="text-sm text-slate-400 font-medium">
          {complete ? 'Analysis finished' : 'Live analysis progress'}
        </p>
        {hidden > 0 && <p className="text-xs text-slate-500 ml-auto">{hidden} earlier steps hidden</p>}
      </div>
      <ul className="space-y-1.5 text-sm">
        {visible.map((msg, i) => {
          const isLast = i === visible.length - 1
          const isFailure = msg.startsWith('Analysis failed')
          return (
            <li
              key={hidden + i}
              className={
                isFailure
                  ? 'text-red-400'
                  : isLast && !complete
                  ? 'text-dna-accentSoft font-medium'
                  : 'text-slate-400'
              }
            >
              {isFailure ? '✕ ' : isLast && !complete ? '→ ' : '✓ '}
              {msg}
            </li>
          )
        })}
      </ul>
    </div>
  )
}
