import { ARCHETYPES, archetypeColor } from '../lib/archetypes'

export default function DnaCard({ repo }) {
  if (!repo.personalityType) {
    return (
      <div className="bg-dna-panel border border-dna-panelBorder rounded-xl p-6 text-slate-400 text-sm flex items-center justify-center">
        Run an analysis to generate this repository's DNA Card.
      </div>
    )
  }

  const color = archetypeColor(repo.personalityType)

  return (
    <div className="bg-dna-panel border border-dna-panelBorder rounded-xl p-6 flex flex-col justify-between relative overflow-hidden">
      <div className="absolute left-0 top-0 bottom-0 w-1" style={{ background: color }} />
      <div>
        <p className="text-sm text-slate-400 mb-1">Developer DNA</p>
        <h3 className="text-4xl font-extrabold tracking-tight mb-3" style={{ color }}>
          {repo.personalityType}
        </h3>
        <p className="text-sm text-slate-300 leading-relaxed max-w-md">
          {ARCHETYPES[repo.personalityType]?.blurb || ''}
        </p>
      </div>
      <div className="border-t border-dna-panelBorder pt-4 mt-6">
        <p className="text-sm text-slate-400 mb-1">Suggested career path</p>
        <p className="font-display font-bold text-xl text-white">{repo.careerPathSuggestion}</p>
      </div>
    </div>
  )
}
