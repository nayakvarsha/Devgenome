import { useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import {
  analyzeByLink,
  fetchPublicRepos,
  fetchPublicOverall,
  publicOverallReportUrl,
} from '../api/client'
import { useAnalysisProgress } from '../api/useAnalysisProgress'
import { scoreText } from '../lib/archetypes'
import Header from '../components/Header'
import ProgressPanel from '../components/ProgressPanel'
import ScoreRadarChart from '../components/ScoreRadarChart'
import DnaCard from '../components/DnaCard'
import GenomeStrip from '../components/GenomeStrip'
import RepoTable from '../components/RepoTable'
import QuizReminder from '../components/QuizReminder'
import AnalyzeTabs from '../components/AnalyzeTabs'

const EXAMPLES = ['octocat', 'octocat/Hello-World']
const POLL_MS = 3000
const STALL_MS = 15 * 60 * 1000 // give up when no repo has finished for this long
const MAX_RUN_MS = 3 * 60 * 60 * 1000

export default function LinkAnalysis({ user }) {
  const [params, setParams] = useSearchParams()
  const initialUrl = params.get('url') || ''

  const [input, setInput] = useState(initialUrl)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')
  const [result, setResult] = useState(null) // response of POST /public/analyze
  const [repos, setRepos] = useState([])
  const [overall, setOverall] = useState(null)
  const [selectedId, setSelectedId] = useState(null)
  const [timedOut, setTimedOut] = useState(false)

  const [typeFilter, setTypeFilter] = useState(null)
  const [runId, setRunId] = useState(0)

  const { messages, connected, clear } = useAnalysisProgress(result?.userId)
  const startedRef = useRef(false)
  const detailRef = useRef(null)

  const failedCount = messages.filter((m) => m.startsWith('Analysis failed')).length

  const run = async (url, force = false) => {
    const trimmed = url.trim()
    if (!trimmed) {
      setError('Paste a GitHub profile or repository link first.')
      return
    }
    setError('')
    setSubmitting(true)
    setResult(null)
    setRepos([])
    setOverall(null)
    setSelectedId(null)
    setTimedOut(false)
    setTypeFilter(null)
    setRunId((n) => n + 1)
    clear()
    try {
      const data = await analyzeByLink(trimmed, force)
      setResult(data)
    } catch (err) {
      setError(
        err.response?.data?.error ||
          'Could not reach the DevGenome server. Is the backend running on port 8080?'
      )
    } finally {
      setSubmitting(false)
    }
  }

  // Auto-run when arriving from the login page with ?url=... (ref guard: StrictMode runs effects twice in dev)
  useEffect(() => {
    if (initialUrl && !startedRef.current) {
      startedRef.current = true
      run(initialUrl)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  // Poll until every repo in this run has finished, or progress stalls.
  useEffect(() => {
    if (!result || result.repoIds.length === 0) return
    let stopped = false
    let timer = null
    let lastDone = -1
    const started = Date.now()
    let lastChange = started

    const tick = async () => {
      try {
        const list = await fetchPublicRepos(result.user.username, result.repoIds)
        if (stopped) return
        setRepos(list)

        const doneCount = list.filter((r) => r.done).length
        if (doneCount !== lastDone) {
          lastChange = Date.now()
          if (!result.singleRepo && doneCount > 0) {
            lastDone = doneCount
            const o = await fetchPublicOverall(result.user.username)
            if (!stopped) setOverall(o)
          } else {
            lastDone = doneCount
          }
        }
        if (result.singleRepo && doneCount === 1) {
          setSelectedId((cur) => cur ?? list[0].id)
        }

        if (list.length > 0 && doneCount === list.length) return // all finished
        const now = Date.now()
        if (now - lastChange > STALL_MS || now - started > MAX_RUN_MS) {
          setTimedOut(true)
          return
        }
      } catch {
        /* transient error — just try again */
      }
      timer = setTimeout(tick, POLL_MS)
    }

    tick()
    return () => {
      stopped = true
      clearTimeout(timer)
    }
  }, [result])

  const doneCount = repos.filter((r) => r.done).length
  const allDone = repos.length > 0 && doneCount === repos.length
  const selectedRepo = repos.find((r) => r.id === selectedId)
  const overallAsRepo =
    overall && overall.totalReposAnalyzed > 0
      ? {
          consistencyScore: overall.averageConsistencyScore,
          codeQualityScore: overall.averageCodeQualityScore,
          testingDisciplineScore: overall.averageTestingDisciplineScore,
          refactoringScore: overall.averageRefactoringScore,
          personalityType: overall.overallPersonalityType,
          careerPathSuggestion: overall.overallCareerPath,
        }
      : null

  const selectRepo = (id) => {
    setSelectedId(id)
    requestAnimationFrame(() => detailRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' }))
  }

  const onSubmit = (e) => {
    e.preventDefault()
    setParams(input.trim() ? { url: input.trim() } : {})
    run(input)
  }

  const showProfileExtras = result && !result.singleRepo

  return (
    <div className="min-h-screen">
      <Header user={user} />

      <main className="max-w-6xl mx-auto px-5 sm:px-8 py-10">
        <AnalyzeTabs />

        {/* Intro + input */}
        <div className={result ? 'mb-8' : 'mb-10 pt-6 max-w-3xl'}>
          <h1
            className={`font-display font-extrabold tracking-tight ${
              result ? 'text-2xl' : 'text-4xl sm:text-5xl leading-[1.08]'
            }`}
          >
            {result ? 'Analyze a GitHub link' : 'Analyze any developer from a GitHub link.'}
          </h1>
          {!result && (
            <p className="text-slate-400 text-lg mt-4 leading-relaxed">
              Paste a public profile or repository URL. Profiles are scanned across up to 100
              repositories, and no login is needed. Have a list of repositories? Use “Many repositories”.
            </p>
          )}
        </div>

        <form onSubmit={onSubmit} className="flex flex-col sm:flex-row gap-3 max-w-3xl">
          <label htmlFor="gh-link" className="sr-only">
            GitHub profile or repository link
          </label>
          <input
            id="gh-link"
            value={input}
            onChange={(e) => setInput(e.target.value)}
            placeholder="https://github.com/username  or  https://github.com/username/repo"
            spellCheck={false}
            autoFocus
            className="field flex-1 !py-3.5"
          />
          <button type="submit" disabled={submitting} className="btn-primary !py-3.5 sm:w-36">
            {submitting ? 'Starting…' : 'Analyze'}
          </button>
        </form>

        <div className="flex flex-wrap items-center gap-x-4 gap-y-2 mt-4 text-xs text-slate-500">
          <span>Try</span>
          {EXAMPLES.map((ex) => (
            <button
              key={ex}
              type="button"
              onClick={() => setInput(ex)}
              className="text-slate-300 underline decoration-slate-600 underline-offset-4 hover:decoration-dna-accentSoft transition-colors"
            >
              {ex}
            </button>
          ))}
        </div>

        {!result && (
          <p className="mt-8 text-sm text-slate-500 max-w-3xl">
            Limits: up to 100 original repositories per profile (forks and empty repos are skipped),
            each up to 1 GB. Public repositories only.
          </p>
        )}

        {error && (
          <div role="alert" className="mt-6 bg-red-500/10 border border-red-500/30 text-red-300 rounded-lg p-4 text-sm max-w-3xl">
            {error}
          </div>
        )}

        {result && (
          <section className="mt-10">
            {/* Profile bar */}
            <div className="flex flex-wrap items-center justify-between gap-4 pb-6 border-b border-dna-panelBorder">
              <div className="flex items-center gap-4 min-w-0">
                {result.user.avatarUrl && (
                  <img
                    src={result.user.avatarUrl}
                    alt=""
                    className="w-14 h-14 rounded-full ring-1 ring-dna-panelBorder"
                  />
                )}
                <div className="min-w-0">
                  <a
                    href={`https://github.com/${result.user.username}`}
                    target="_blank"
                    rel="noreferrer"
                    className="font-display text-2xl font-bold hover:text-dna-accentSoft transition-colors"
                  >
                    @{result.user.username}
                  </a>
                  <p className="text-sm text-slate-400 mt-0.5">
                    {result.singleRepo ? 'Single repository' : 'GitHub profile'}
                    {repos.length > 0 && `, ${doneCount} of ${repos.length} analyzed`}
                  </p>
                </div>
              </div>

              <div className="flex items-center gap-2">
                {showProfileExtras && overallAsRepo && (
                  <a href={publicOverallReportUrl(result.user.username)} className="btn-quiet">
                    Download PDF report
                  </a>
                )}
                {allDone && (
                  <button onClick={() => run(input || result.user.username, true)} className="btn-quiet">
                    Re-analyze
                  </button>
                )}
              </div>
            </div>

            {/* Progress */}
            {repos.length > 0 && !allDone && !timedOut && (
              <div className="mt-5">
                <div className="flex justify-between text-xs text-slate-400 mb-1.5">
                  <span>Analyzing repositories, a few at a time</span>
                  <span>
                    {doneCount} / {repos.length}
                  </span>
                </div>
                <div className="h-1.5 w-full bg-dna-panelBorder rounded-full overflow-hidden">
                  <div
                    className="h-full bg-dna-accent transition-all duration-500"
                    style={{ width: `${Math.max(3, (doneCount / repos.length) * 100)}%` }}
                  />
                </div>
              </div>
            )}

            <ProgressPanel
              messages={messages}
              connected={connected}
              maxVisible={4}
              finished={repos.length > 0 ? allDone : undefined}
              waiting={repos.length > 0 && !allDone && !timedOut}
            />

            {timedOut && !allDone && (
              <div className="mt-4 bg-amber-500/10 border border-amber-500/30 text-amber-300 rounded-lg p-4 text-sm">
                {repos.length - doneCount} of {repos.length} repositories didn't finish
                {failedCount > 0 ? ` (${failedCount} reported errors)` : ''}. They may be too large or
                unreachable. Results for the {doneCount} that completed are shown below.
              </div>
            )}

            {result.notes.length > 0 && (
              <ul className="mt-5 text-sm text-slate-400 space-y-1 list-disc pl-5 marker:text-slate-600">
                {result.notes.map((n, i) => (
                  <li key={i}>{n}</li>
                ))}
              </ul>
            )}

            {/* Overall DNA */}
            {showProfileExtras && overallAsRepo && (
              <div className="mt-10">
                <h2 className="text-xl font-bold tracking-tight">Overall Developer DNA</h2>
                <p className="text-sm text-slate-400 mt-1 mb-4">
                  Averaged across {overall.totalReposAnalyzed} analyzed repositor
                  {overall.totalReposAnalyzed === 1 ? 'y' : 'ies'}.
                </p>
                <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
                  <DnaCard repo={overallAsRepo} />
                  <ScoreRadarChart repo={overallAsRepo} />
                </div>
                <dl className="grid grid-cols-2 md:grid-cols-4 mt-4 bg-dna-panel border border-dna-panelBorder rounded-xl divide-x divide-y md:divide-y-0 divide-dna-panelBorder overflow-hidden">
                  {[
                    ['Consistency', overall.averageConsistencyScore],
                    ['Code quality', overall.averageCodeQualityScore],
                    ['Testing', overall.averageTestingDisciplineScore],
                    ['Refactoring', overall.averageRefactoringScore],
                  ].map(([label, value]) => (
                    <div key={label} className="px-5 py-4">
                      <dt className="text-sm text-slate-400">{label}</dt>
                      <dd className="font-display text-2xl font-bold text-white mt-0.5">{scoreText(value)}</dd>
                    </div>
                  ))}
                </dl>
              </div>
            )}

            <QuizReminder repos={repos} />

            {/* Genome strip */}
            {showProfileExtras && repos.length > 1 && (
              <div className="mt-10">
                <h2 className="text-xl font-bold tracking-tight">Repository genome</h2>
                <p className="text-sm text-slate-400 mt-1 mb-4">
                  One square per repository. Click a square to open it, or a legend item to filter the list.
                </p>
                <GenomeStrip
                  repos={repos}
                  selectedId={selectedId}
                  onSelect={selectRepo}
                  activeType={typeFilter}
                  onTypeChange={setTypeFilter}
                />
              </div>
            )}

            {/* Selected repository */}
            {selectedRepo && selectedRepo.done && (
              <div ref={detailRef} className="mt-10 scroll-mt-24">
                <h2 className="text-xl font-bold tracking-tight mb-4">{selectedRepo.fullName}</h2>
                <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
                  <DnaCard repo={selectedRepo} />
                  <ScoreRadarChart repo={selectedRepo} />
                </div>
              </div>
            )}

            {/* Repositories */}
            {repos.length > 0 && (
              <div className="mt-10">
                <RepoTable
                  key={runId}
                  repos={repos}
                  selectedId={selectedId}
                  onSelect={selectRepo}
                  typeFilter={typeFilter}
                  title={result.singleRepo ? 'Repository' : 'Repositories'}
                />
              </div>
            )}
          </section>
        )}

        <p className="mt-14 text-xs text-slate-500 leading-relaxed max-w-2xl">
          Only public repositories are analyzed, using publicly visible commit history and code. Scores and
          DNA types are heuristic indicators of working habits, not a verdict on a person's ability.
        </p>
      </main>
    </div>
  )
}
