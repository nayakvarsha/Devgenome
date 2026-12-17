import { useEffect, useState } from 'react'
import { useParams, Link, useNavigate } from 'react-router-dom'
import { fetchRepo, fetchCommitStats, fetchCloneMatches, reportDownloadUrl } from '../api/client'
import Header from '../components/Header'
import ScoreRadarChart from '../components/ScoreRadarChart'
import DnaCard from '../components/DnaCard'

// Keep in sync with CloneDetectionService.QUIZ_TRIGGER_SIMILARITY on the backend.
const SIMILARITY_QUIZ_THRESHOLD = 60

const METRIC_INFO = [
  {
    key: 'consistencyScore',
    label: 'Coding Consistency',
    color: 'text-dna-accent',
    bar: 'bg-dna-accent',
    description:
      'Measures how regularly you commit over time — steadier gaps between commits and sustained activity score higher than sporadic bursts.',
  },
  {
    key: 'codeQualityScore',
    label: 'Code Quality',
    color: 'text-emerald-400',
    bar: 'bg-emerald-400',
    description:
      'A static-analysis pass over your source files: comment density, long-line ratio, and function length are combined into a single score.',
  },
  {
    key: 'testingDisciplineScore',
    label: 'Testing Discipline',
    color: 'text-sky-400',
    bar: 'bg-sky-400',
    description:
      'The ratio of test files to source files in the repository — file and folder naming conventions are used to detect tests across languages.',
  },
  {
    key: 'refactoringScore',
    label: 'Refactoring Behavior',
    color: 'text-orange-400',
    bar: 'bg-orange-400',
    description:
      'How often your commit messages indicate refactoring work (cleanup, rename, restructure, simplify) relative to total commits.',
  },
]

function formatDate(iso) {
  if (!iso) return '—'
  return new Date(iso).toLocaleDateString(undefined, { year: 'numeric', month: 'short', day: 'numeric' })
}

function StatCard({ label, value }) {
  return (
    <div>
      <p className="text-gray-500 text-xs uppercase tracking-wide">{label}</p>
      <p className="text-xl font-bold mt-1">{value}</p>
    </div>
  )
}

export default function RepoDetail({ user }) {
  const { repoId } = useParams()
  const navigate = useNavigate()
  const [repo, setRepo] = useState(null)
  const [commitStats, setCommitStats] = useState(null)
  const [cloneMatches, setCloneMatches] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState(null)

  useEffect(() => {
    Promise.all([fetchRepo(repoId), fetchCommitStats(repoId), fetchCloneMatches(repoId)])
      .then(([repoData, statsData, matchesData]) => {
        setRepo(repoData)
        setCommitStats(statsData)
        setCloneMatches(matchesData)
      })
      .catch(() => setError('Could not load this repository.'))
      .finally(() => setLoading(false))
  }, [repoId])

  if (loading) {
    return (
      <div className="min-h-screen">
        <Header user={user} />
        <div className="max-w-4xl mx-auto p-8 text-gray-400">Loading report...</div>
      </div>
    )
  }

  if (error || !repo) {
    return (
      <div className="min-h-screen">
        <Header user={user} />
        <div className="max-w-4xl mx-auto p-8">
          <p className="text-red-400">{error || 'Repository not found.'}</p>
          <Link to="/dashboard" className="text-dna-accent underline mt-4 inline-block">
            Back to dashboard
          </Link>
        </div>
      </div>
    )
  }

  const hasScores = repo.consistencyScore != null
  const provenanceNotes = (repo.provenanceNotes || '').split(/\r?\n/).filter(Boolean)

  return (
    <div className="min-h-screen">
      <Header user={user} />

      <main className="max-w-4xl mx-auto p-8">
        <Link to="/dashboard" className="text-sm text-gray-500 hover:text-gray-300 transition-colors">
          ← Back to dashboard
        </Link>

        <div className="flex items-start justify-between mt-3 mb-8">
          <div>
            <h1 className="text-2xl font-bold tracking-tight">{repo.fullName}</h1>
            <p className="text-gray-400 mt-1">{repo.primaryLanguage || 'Unknown language'}</p>
          </div>
          {hasScores && (
            <a
              href={reportDownloadUrl(repo.id)}
              className="bg-dna-panel border border-dna-panelBorder hover:border-dna-accent/50 transition-colors rounded-lg px-4 py-2 text-sm font-medium flex items-center gap-2 shrink-0"
              download
            >
              ⬇ Download PDF Report
            </a>
          )}
        </div>

        {!hasScores ? (
          <p className="text-gray-400">
            This repository hasn't been analyzed yet — go back to the dashboard and click Analyze.
          </p>
        ) : (
          <>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4 mb-8">
              <ScoreRadarChart repo={repo} />
              <DnaCard repo={repo} />
            </div>

            {(repo.suspiciousCommitPattern || (repo.ownershipVerificationStatus && repo.ownershipVerificationStatus !== 'NOT_REQUIRED')) && (
              <div className="bg-amber-950/30 border border-amber-700/40 rounded-xl p-4 mb-8">
                <div className="flex items-start justify-between gap-4">
                  <div>
                    <p className="text-amber-400 font-medium text-sm">
                      {repo.ownershipVerificationStatus === 'PASSED' ? 'Ownership verification' : '⚠ Ownership verification required'}
                    </p>
                    {repo.suspiciousCommitPattern && (
                      <p className="text-sm text-amber-200/70 mt-1">
                        This repo has very few commits relative to its size — a signal worth a closer
                        look, not a confirmed finding on its own.
                      </p>
                    )}
                    {cloneMatches.length > 0 && cloneMatches[0].similarityScore >= SIMILARITY_QUIZ_THRESHOLD && (
                      <p className="text-sm text-amber-200/70 mt-1">
                        This repo is {cloneMatches[0].similarityScore}% similar to{' '}
                        {cloneMatches[0].matchedRepoFullName}. A stricter quiz (more questions, 80% to
                        pass) is required to confirm it is your own work.
                      </p>
                    )}

                    {repo.ownershipVerificationStatus === 'PASSED' && (
                      <p className="text-emerald-400 text-sm font-medium mt-3">
                        ✓ Ownership verified{repo.ownershipQuizScore != null ? ` (${repo.ownershipQuizScore}%)` : ''}
                      </p>
                    )}
                    {repo.ownershipVerificationStatus === 'FAILED' && (
                      <p className="text-red-400 text-sm font-medium mt-3">
                        ✕ Verification attempt failed{repo.ownershipQuizScore != null ? ` (${repo.ownershipQuizScore}%)` : ''} — the repo remains flagged.
                      </p>
                    )}
                    {repo.ownershipVerificationStatus === 'FLAGGED_TAB_SWITCH' && (
                      <p className="text-red-400 text-sm font-medium mt-3">
                        ✕ Verification failed — tab switch detected during the quiz.
                      </p>
                    )}
                    {repo.ownershipVerificationStatus === 'FLAGGED_PROCTORING' && (
                      <p className="text-red-400 text-sm font-medium mt-3">
                        ✕ Verification failed — the camera or microphone was turned off during the quiz.
                      </p>
                    )}
                  </div>

                  {repo.ownershipVerificationStatus !== 'PASSED' && (
                    <button
                      onClick={() => navigate(`/dashboard/repo/${repo.id}/quiz`)}
                      className="bg-amber-500/20 hover:bg-amber-500/30 text-amber-300 transition-colors rounded-lg px-4 py-2 text-sm font-medium shrink-0"
                    >
                      {repo.ownershipVerificationStatus === 'PENDING' ? 'Verify Ownership' : 'Retry Verification'}
                    </button>
                  )}
                </div>
              </div>
            )}

            <h2 className="text-lg font-semibold mb-3 tracking-tight">Score Breakdown</h2>
            <div className="space-y-2.5 mb-8">
              {METRIC_INFO.map((m) => {
                const score = repo[m.key] ?? 0
                return (
                  <div key={m.key} className="bg-dna-panel border border-dna-panelBorder rounded-xl p-4">
                    <div className="flex items-center justify-between mb-2">
                      <p className="font-medium text-sm">{m.label}</p>
                      <p className={`font-bold ${m.color}`}>{repo[m.key] ?? '—'}</p>
                    </div>
                    <div className="w-full h-1.5 bg-white/5 rounded-full overflow-hidden mb-2">
                      <div className={`h-full ${m.bar} rounded-full transition-all`} style={{ width: `${Math.min(100, score)}%` }} />
                    </div>
                    <p className="text-xs text-gray-500">{m.description}</p>
                  </div>
                )
              })}
            </div>

            {commitStats && (
              <>
                <h2 className="text-lg font-semibold mb-3 tracking-tight">Commit History</h2>
                <div className="bg-dna-panel border border-dna-panelBorder rounded-xl p-4 grid grid-cols-2 md:grid-cols-4 gap-4 mb-8">
                  <StatCard label="Total Commits" value={commitStats.totalCommits} />
                  <StatCard label="Contributors" value={commitStats.distinctAuthorCount} />
                  <StatCard label="First Commit" value={formatDate(commitStats.firstCommitDate)} />
                  <StatCard label="Last Commit" value={formatDate(commitStats.lastCommitDate)} />
                </div>
              </>
            )}

            <h2 className="text-lg font-semibold mb-3 tracking-tight">Code Originality Check</h2>
            <div className="bg-dna-panel border border-dna-panelBorder rounded-xl p-4">
              {provenanceNotes.length > 0 && (
                <div className="mb-3 pb-3 border-b border-white/5">
                  <p className="text-xs uppercase tracking-wide text-gray-500 mb-2">Signals from this repository alone</p>
                  <ul className="space-y-1.5 list-disc pl-5 marker:text-amber-500">
                    {provenanceNotes.map((note, i) => (
                      <li key={i} className="text-sm text-amber-200/80">{note}</li>
                    ))}
                  </ul>
                </div>
              )}
              {cloneMatches.length === 0 ? (
                <p className="text-sm text-gray-400">
                  {provenanceNotes.length === 0
                    ? 'No originality concerns found: the commit history looks like normal development by the repo owner, and no significant code similarity was found against the other repositories analysed so far.'
                    : 'No significant code similarity was found against the other repositories analysed so far.'}
                </p>
              ) : (
                <div className="space-y-2">
                  {cloneMatches.map((match) => (
                    <div key={match.id} className="flex items-center justify-between py-1.5">
                      <span className="text-sm">{match.matchedRepoFullName}</span>
                      <span
                        className={`text-sm font-bold ${
                          match.similarityScore > 70 ? 'text-red-400' : 'text-amber-400'
                        }`}
                      >
                        {match.similarityScore}% similar
                      </span>
                    </div>
                  ))}
                  <p className="text-xs text-gray-500 pt-2 border-t border-white/5 mt-2">
                    Similarity is based on token-level structural comparison, only against
                    repositories already analyzed in this system. This flags matches worth a
                    closer look — it is not proof of copying on its own.
                  </p>
                </div>
              )}
            </div>
          </>
        )}
      </main>
    </div>
  )
}
