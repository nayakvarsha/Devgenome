import { Link } from 'react-router-dom'
import { archetypeColor, scoreText } from '../lib/archetypes'

const Pill = ({ type }) => (
  <span
    className="inline-flex items-center gap-1.5 text-xs font-medium px-2 py-0.5 rounded-full border"
    style={{ color: archetypeColor(type), borderColor: `${archetypeColor(type)}55` }}
  >
    <span className="w-1.5 h-1.5 rounded-full" style={{ background: archetypeColor(type) }} />
    {type}
  </span>
)

export default function RepoList({ repos, onAnalyze, analyzingRepoId }) {
  if (!repos || repos.length === 0) {
    return <p className="text-slate-400">No repositories found yet.</p>
  }

  return (
    <div className="bg-dna-panel border border-dna-panelBorder rounded-xl divide-y divide-dna-panelBorder overflow-hidden">
      {repos.map((repo) => (
        <div
          key={repo.id}
          className="px-4 py-3.5 flex items-center justify-between gap-4 hover:bg-dna-raised/60 transition-colors"
        >
          <div className="min-w-0">
            <Link
              to={`/dashboard/repo/${repo.id}`}
              className="font-medium text-white hover:text-dna-accentSoft transition-colors truncate block"
            >
              {repo.fullName}
            </Link>
            <div className="flex flex-wrap items-center gap-x-3 gap-y-1 mt-1.5 text-xs text-slate-400">
              <span>{repo.primaryLanguage || 'Unknown language'}</span>
              {repo.consistencyScore != null && <span>Consistency {scoreText(repo.consistencyScore)}</span>}
              {repo.codeQualityScore != null && <span>Quality {scoreText(repo.codeQualityScore)}</span>}
              {repo.testingDisciplineScore != null && <span>Testing {scoreText(repo.testingDisciplineScore)}</span>}
              {repo.personalityType && <Pill type={repo.personalityType} />}
              {repo.suspiciousCommitPattern && (
                <span className="text-amber-400 font-medium">Suspicious commit pattern</span>
              )}
            </div>
          </div>
          <button
            onClick={() => onAnalyze(repo.id)}
            disabled={analyzingRepoId === repo.id}
            className="btn-quiet shrink-0"
          >
            {analyzingRepoId === repo.id ? 'Analyzing…' : repo.personalityType ? 'Re-run' : 'Analyze'}
          </button>
        </div>
      ))}
    </div>
  )
}
