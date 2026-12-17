import { ARCHETYPES, archetypeColor } from '../lib/archetypes'

/**
 * One square per repository, coloured by its DNA archetype.
 * Makes a 100-repo profile readable at a glance; clicking a square selects the repo,
 * clicking a legend item filters the list below to that archetype.
 */
export default function GenomeStrip({ repos, selectedId, onSelect, activeType, onTypeChange }) {
  const counts = {}
  let pending = 0
  repos.forEach((r) => {
    if (!r.done) pending++
    else counts[r.personalityType] = (counts[r.personalityType] || 0) + 1
  })
  const types = [...Object.keys(ARCHETYPES), 'Unrated'].filter((t) =>
    t === 'Unrated'
      ? Object.keys(counts).some((k) => !ARCHETYPES[k])
      : counts[t]
  )
  const countFor = (t) =>
    t === 'Unrated'
      ? Object.entries(counts).filter(([k]) => !ARCHETYPES[k]).reduce((n, [, v]) => n + v, 0)
      : counts[t]

  return (
    <div>
      <div className="flex flex-wrap gap-1.5">
        {repos.map((r) => {
          const isSelected = r.id === selectedId
          const dimmed = activeType && r.done && !matchesType(r, activeType)
          return (
            <button
              key={r.id}
              type="button"
              disabled={!r.done}
              onClick={() => onSelect(r.id)}
              title={r.done ? `${r.fullName} — ${r.personalityType}` : `${r.fullName} — analyzing`}
              aria-label={r.done ? `${r.fullName}, ${r.personalityType}` : `${r.fullName}, still analyzing`}
              className={`w-4 h-4 rounded-[3px] transition-opacity ${
                r.done ? '' : 'bg-slate-700 animate-pulse'
              } ${isSelected ? 'ring-2 ring-white ring-offset-2 ring-offset-dna-bg' : ''} ${
                dimmed ? 'opacity-15' : ''
              }`}
              style={r.done ? { background: archetypeColor(r.personalityType) } : undefined}
            />
          )
        })}
      </div>

      <div className="flex flex-wrap gap-x-5 gap-y-2 mt-4 text-xs">
        {types.map((t) => {
          const active = activeType === t
          return (
            <button
              key={t}
              type="button"
              onClick={() => onTypeChange(active ? null : t)}
              aria-pressed={active}
              className={`inline-flex items-center gap-2 transition-colors ${
                active ? 'text-white' : 'text-slate-400 hover:text-white'
              }`}
            >
              <span className="w-2.5 h-2.5 rounded-[2px]" style={{ background: archetypeColor(t) }} />
              {t} <span className="text-slate-500">{countFor(t)}</span>
            </button>
          )
        })}
        {pending > 0 && (
          <span className="inline-flex items-center gap-2 text-slate-500">
            <span className="w-2.5 h-2.5 rounded-[2px] bg-slate-700" />
            Analyzing {pending}
          </span>
        )}
      </div>
    </div>
  )
}

export function matchesType(repo, type) {
  if (type === 'Unrated') return repo.done && !ARCHETYPES[repo.personalityType]
  return repo.personalityType === type
}
