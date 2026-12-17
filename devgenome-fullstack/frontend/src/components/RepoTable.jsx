import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { quizPath } from './QuizReminder'
import { archetypeColor, scoreText } from '../lib/archetypes'
import { matchesType } from './GenomeStrip'

const PAGE_SIZE = 20

const SORTS = {
  default: { label: 'Default order', cmp: null },
  quality: { label: 'Code quality', key: 'codeQualityScore' },
  consistency: { label: 'Consistency', key: 'consistencyScore' },
  testing: { label: 'Testing', key: 'testingDisciplineScore' },
  name: { label: 'Name (A–Z)', cmp: (a, b) => a.fullName.localeCompare(b.fullName) },
}

const COLUMNS =
  'grid-cols-[minmax(0,1fr)_auto] md:grid-cols-[minmax(0,1fr)_80px_80px_80px_130px_88px]'

function ArchetypePill({ type }) {
  const color = archetypeColor(type)
  return (
    <span
      className="inline-flex items-center gap-1.5 text-xs font-medium px-2 py-0.5 rounded-full border whitespace-nowrap"
      style={{ color, borderColor: `${color}55` }}
    >
      <span className="w-1.5 h-1.5 rounded-full" style={{ background: color }} />
      {type}
    </span>
  )
}

function RepoRow({ repo, selected, onSelect }) {
  return (
    <div
      className={`grid ${COLUMNS} items-center gap-x-4 px-4 py-3 border-l-2 transition-colors ${
        selected ? 'bg-dna-raised border-dna-accent' : 'border-transparent hover:bg-dna-raised/50'
      }`}
    >
      <div className="min-w-0">
        <a
          href={`https://github.com/${repo.fullName}`}
          target="_blank"
          rel="noreferrer"
          className="font-medium text-white hover:text-dna-accentSoft transition-colors truncate block"
        >
          {repo.fullName}
        </a>
        <p className="text-xs text-slate-500 mt-0.5 flex flex-wrap items-center gap-x-3 gap-y-1">
          <span>{repo.primaryLanguage || 'Unknown language'}</span>
          {repo.suspiciousCommitPattern && (
            <span className="text-amber-400 font-medium">Suspicious commit pattern</span>
          )}
          {repo.done && repo.quizRequired && (
            <Link to={quizPath(repo.id)} className="text-amber-400 font-medium underline underline-offset-2">
              Quiz required — take quiz
            </Link>
          )}
          {repo.done && repo.ownershipVerificationStatus === 'PASSED' && (
            <span className="text-emerald-400 font-medium">Ownership verified</span>
          )}
          {/* On small screens the archetype sits under the name */}
          {repo.done && (
            <span className="md:hidden">
              <ArchetypePill type={repo.personalityType} />
            </span>
          )}
        </p>
      </div>

      {repo.done ? (
        <>
          <span className="hidden md:block text-right text-sm text-slate-200">{scoreText(repo.consistencyScore)}</span>
          <span className="hidden md:block text-right text-sm text-slate-200">{scoreText(repo.codeQualityScore)}</span>
          <span className="hidden md:block text-right text-sm text-slate-200">{scoreText(repo.testingDisciplineScore)}</span>
          <span className="hidden md:block">
            <ArchetypePill type={repo.personalityType} />
          </span>
        </>
      ) : (
        <span className="hidden md:block md:col-span-4 text-sm text-slate-500 animate-pulse">Analyzing…</span>
      )}

      <button onClick={onSelect} disabled={!repo.done} className="btn-quiet !px-3 !py-1.5 justify-self-end">
        {repo.done ? 'View DNA' : 'Queued'}
      </button>
    </div>
  )
}

/**
 * Searchable, sortable list of analysed repositories with "show more" paging.
 * typeFilter (an archetype name) is controlled by the parent so the genome strip legend can drive it.
 */
export default function RepoTable({ repos, selectedId, onSelect, typeFilter, title = 'Repositories', showTools = true }) {
  const [query, setQuery] = useState('')
  const [sortKey, setSortKey] = useState('default')
  const [visible, setVisible] = useState(PAGE_SIZE)

  useEffect(() => setVisible(PAGE_SIZE), [typeFilter])

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase()
    let list = repos.filter(
      (r) =>
        (!q || r.fullName.toLowerCase().includes(q) || (r.primaryLanguage || '').toLowerCase().includes(q)) &&
        (!typeFilter || matchesType(r, typeFilter))
    )
    const sort = SORTS[sortKey]
    if (sort.key) {
      // highest first; repos still analyzing go to the bottom
      list = [...list].sort((a, b) => (b[sort.key] ?? -1) - (a[sort.key] ?? -1))
    } else if (sort.cmp) {
      list = [...list].sort(sort.cmp)
    }
    return list
  }, [repos, query, sortKey, typeFilter])

  const heading =
    repos.length > 1
      ? `${title} (${filtered.length}${filtered.length !== repos.length ? ` of ${repos.length}` : ''})`
      : title

  return (
    <div>
      <div className="flex flex-wrap items-end justify-between gap-3 mb-4">
        <h2 className="text-xl font-bold tracking-tight">{heading}</h2>

        {showTools && repos.length > 1 && (
          <div className="flex flex-wrap items-center gap-2">
            <label htmlFor="repo-filter" className="sr-only">
              Filter repositories
            </label>
            <input
              id="repo-filter"
              value={query}
              onChange={(e) => {
                setQuery(e.target.value)
                setVisible(PAGE_SIZE)
              }}
              placeholder="Filter by name or language"
              className="field !w-56 !py-2"
            />
            <label htmlFor="repo-sort" className="sr-only">
              Sort repositories
            </label>
            <select
              id="repo-sort"
              value={sortKey}
              onChange={(e) => setSortKey(e.target.value)}
              className="field !w-auto !py-2"
            >
              {Object.entries(SORTS).map(([k, s]) => (
                <option key={k} value={k}>
                  Sort: {s.label}
                </option>
              ))}
            </select>
          </div>
        )}
      </div>

      <div className="bg-dna-panel border border-dna-panelBorder rounded-xl overflow-hidden">
        <div
          className={`hidden md:grid ${COLUMNS} gap-x-4 px-4 py-2.5 border-b border-dna-panelBorder text-xs text-slate-500`}
        >
          <span>Repository</span>
          <span className="text-right">Consistency</span>
          <span className="text-right">Quality</span>
          <span className="text-right">Testing</span>
          <span>Archetype</span>
          <span />
        </div>

        <div className="divide-y divide-dna-panelBorder">
          {filtered.slice(0, visible).map((r) => (
            <RepoRow key={r.id} repo={r} selected={r.id === selectedId} onSelect={() => onSelect(r.id)} />
          ))}
        </div>

        {filtered.length === 0 && (
          <p className="px-4 py-8 text-sm text-slate-400 text-center">
            No repositories match. Clear the filter to see all {repos.length}.
          </p>
        )}

        {filtered.length > visible && (
          <button
            onClick={() => setVisible((v) => v + PAGE_SIZE)}
            className="w-full py-3 text-sm font-medium text-dna-accentSoft hover:bg-dna-raised/60 border-t border-dna-panelBorder transition-colors"
          >
            Show {Math.min(PAGE_SIZE, filtered.length - visible)} more ({filtered.length - visible} remaining)
          </button>
        )}
      </div>
    </div>
  )
}
