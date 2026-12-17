import { useEffect, useMemo, useRef, useState } from 'react'
import { analyzeBatch, fetchReposByIds } from '../api/client'
import { scoreText } from '../lib/archetypes'
import Header from '../components/Header'
import AnalyzeTabs from '../components/AnalyzeTabs'
import GenomeStrip from '../components/GenomeStrip'
import RepoTable from '../components/RepoTable'
import QuizReminder from '../components/QuizReminder'
import DnaCard from '../components/DnaCard'
import ScoreRadarChart from '../components/ScoreRadarChart'

const MAX_LINKS = 200 // keep in sync with devgenome.link-analysis.max-batch-links
const POLL_MS = 3000
const STALL_MS = 15 * 60 * 1000
const MAX_RUN_MS = 3 * 60 * 60 * 1000

const PLACEHOLDER = `https://github.com/facebook/react
https://github.com/vuejs/core
torvalds/linux
octocat/Hello-World`

// One link per line, but also tolerate spaces or commas between links.
const parseLinks = (text) => text.split(/[\s,]+/).map((x) => x.trim()).filter(Boolean)

export default function BatchAnalysis({ user }) {
  const [text, setText] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')
  const [result, setResult] = useState(null) // response of POST /public/analyze-batch
  const [repos, setRepos] = useState([])
  const [selectedId, setSelectedId] = useState(null)
  const [typeFilter, setTypeFilter] = useState(null)
  const [timedOut, setTimedOut] = useState(false)
  const [runId, setRunId] = useState(0)
  const detailRef = useRef(null)

  const links = useMemo(() => parseLinks(text), [text])
  const uniqueCount = useMemo(() => new Set(links.map((l) => l.toLowerCase())).size, [links])
  const tooMany = links.length > MAX_LINKS

  const run = async (force = false) => {
    if (links.length === 0) {
      setError('Paste at least one repository link, one per line.')
      return
    }
    if (tooMany) {
      setError(`Up to ${MAX_LINKS} links per batch. You pasted ${links.length}.`)
      return
    }
    setError('')
    setSubmitting(true)
    setResult(null)
    setRepos([])
    setSelectedId(null)
    setTypeFilter(null)
    setTimedOut(false)
    setRunId((n) => n + 1)
    try {
      setResult(await analyzeBatch(links, force))
    } catch (err) {
      setError(
        err.response?.data?.error ||
          'Could not reach the DevGenome server. Is the backend running on port 8080?'
      )
    } finally {
      setSubmitting(false)
    }
  }

  // Poll by repo id until everything has finished, or progress stalls.
  useEffect(() => {
    if (!result || result.repoIds.length === 0) return
    let stopped = false
    let timer = null
    let lastDone = -1
    const started = Date.now()
    let lastChange = started

    const tick = async () => {
      try {
        const list = await fetchReposByIds(result.repoIds)
        if (stopped) return
        // keep the order the links were pasted in
        const byId = new Map(list.map((r) => [r.id, r]))
        const ordered = result.repoIds.map((id) => byId.get(id)).filter(Boolean)
        setRepos(ordered)

        const doneCount = ordered.filter((r) => r.done).length
        if (doneCount !== lastDone) {
          lastDone = doneCount
          lastChange = Date.now()
        }
        if (ordered.length > 0 && doneCount === ordered.length) return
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

  const averages = useMemo(() => {
    const rated = repos.filter((r) => r.done && !String(r.personalityType).startsWith('Unrated'))
    if (rated.length === 0) return null
    const avg = (k) => rated.reduce((n, r) => n + (r[k] ?? 0), 0) / rated.length
    return {
      count: rated.length,
      items: [
        ['Consistency', avg('consistencyScore')],
        ['Code quality', avg('codeQualityScore')],
        ['Testing', avg('testingDisciplineScore')],
        ['Refactoring', avg('refactoringScore')],
      ],
    }
  }, [repos])

  const selectRepo = (id) => {
    setSelectedId(id)
    requestAnimationFrame(() => detailRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' }))
  }

  const onSubmit = (e) => {
    e.preventDefault()
    run(false)
  }

  return (
    <div className="min-h-screen">
      <Header user={user} />

      <main className="max-w-6xl mx-auto px-5 sm:px-8 py-10">
        <AnalyzeTabs />

        <div className={result ? 'mb-6' : 'mb-8 max-w-3xl'}>
          <h1
            className={`font-display font-extrabold tracking-tight ${
              result ? 'text-2xl' : 'text-4xl sm:text-5xl leading-[1.08]'
            }`}
          >
            {result ? 'Analyze many repositories' : 'Check many repositories at once.'}
          </h1>
          {!result && (
            <p className="text-slate-400 text-lg mt-4 leading-relaxed">
              Paste up to {MAX_LINKS} repository links, one per line. They can belong to different
              people, and each one is analyzed and scored separately.
            </p>
          )}
        </div>

        <form onSubmit={onSubmit} className="max-w-3xl">
          <label htmlFor="batch-links" className="block text-sm text-slate-300 mb-2">
            Repository links
          </label>
          <textarea
            id="batch-links"
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder={PLACEHOLDER}
            rows={result ? 5 : 9}
            spellCheck={false}
            autoFocus
            className="field font-mono !text-[13px] leading-relaxed resize-y"
          />
          <div className="flex flex-wrap items-center justify-between gap-3 mt-3">
            <p className={`text-sm ${tooMany ? 'text-red-400' : 'text-slate-500'}`}>
              {links.length === 0
                ? `Up to ${MAX_LINKS} links`
                : `${links.length} link${links.length === 1 ? '' : 's'}${
                    uniqueCount < links.length ? `, ${uniqueCount} unique` : ''
                  }${tooMany ? `, ${links.length - MAX_LINKS} over the ${MAX_LINKS} limit` : ''}`}
            </p>
            <button type="submit" disabled={submitting || tooMany} className="btn-primary sm:w-44">
              {submitting
                ? 'Checking links…'
                : `Analyze ${links.length > 0 ? uniqueCount : ''} ${uniqueCount === 1 ? 'repository' : 'repositories'}`.replace(/\s+/g, ' ')}
            </button>
          </div>
        </form>

        {!result && (
          <p className="mt-8 text-sm text-slate-500 max-w-3xl">
            Accepts full URLs, owner/repo, or git@ links. Each repository can be up to 1 GB, public only.
            Profile links aren't accepted here; use “One link” for those.
          </p>
        )}

        {error && (
          <div role="alert" className="mt-6 bg-red-500/10 border border-red-500/30 text-red-300 rounded-lg p-4 text-sm max-w-3xl">
            {error}
          </div>
        )}

        {result && (
          <section className="mt-10">
            {/* Summary */}
            <div className="flex flex-wrap items-center justify-between gap-4 pb-6 border-b border-dna-panelBorder">
              <div>
                <p className="font-display text-2xl font-bold">
                  {repos.length > 0 ? `${doneCount} of ${repos.length} analyzed` : `${result.repoIds.length} queued`}
                </p>
                <p className="text-sm text-slate-400 mt-0.5">
                  {result.requested} link{result.requested === 1 ? '' : 's'} submitted
                  {result.failed.length > 0 && `, ${result.failed.length} could not be analyzed`}
                </p>
              </div>
              {allDone && (
                <button onClick={() => run(true)} className="btn-quiet">
                  Re-analyze all
                </button>
              )}
            </div>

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

            {timedOut && !allDone && (
              <div className="mt-4 bg-amber-500/10 border border-amber-500/30 text-amber-300 rounded-lg p-4 text-sm">
                {repos.length - doneCount} of {repos.length} repositories didn't finish. They may be too
                large or unreachable. Results for the {doneCount} that completed are shown below.
              </div>
            )}

            {result.notes.length > 0 && (
              <ul className="mt-5 text-sm text-slate-400 space-y-1 list-disc pl-5 marker:text-slate-600">
                {result.notes.map((n, i) => (
                  <li key={i}>{n}</li>
                ))}
              </ul>
            )}

            {/* Links that could not be queued */}
            {result.failed.length > 0 && (
              <details className="mt-5 bg-dna-panel border border-dna-panelBorder rounded-xl group" open={result.repoIds.length === 0}>
                <summary className="cursor-pointer select-none px-4 py-3 text-sm font-medium text-amber-300">
                  {result.failed.length} link{result.failed.length === 1 ? '' : 's'} could not be analyzed
                </summary>
                <ul className="divide-y divide-dna-panelBorder border-t border-dna-panelBorder">
                  {result.failed.map((f, i) => (
                    <li key={i} className="px-4 py-2.5 text-sm grid sm:grid-cols-[minmax(0,2fr)_3fr] gap-x-4 gap-y-0.5">
                      <span className="text-slate-200 truncate" title={f.input}>
                        {f.input}
                      </span>
                      <span className="text-slate-400">{f.reason}</span>
                    </li>
                  ))}
                </ul>
              </details>
            )}

            {/* Averages across the batch */}
            {averages && (
              <div className="mt-10">
                <h2 className="text-xl font-bold tracking-tight">Batch averages</h2>
                <p className="text-sm text-slate-400 mt-1 mb-4">
                  Across {averages.count} analyzed repositor{averages.count === 1 ? 'y' : 'ies'}.
                </p>
                <dl className="grid grid-cols-2 md:grid-cols-4 bg-dna-panel border border-dna-panelBorder rounded-xl divide-x divide-y md:divide-y-0 divide-dna-panelBorder overflow-hidden">
                  {averages.items.map(([label, value]) => (
                    <div key={label} className="px-5 py-4">
                      <dt className="text-sm text-slate-400">{label}</dt>
                      <dd className="font-display text-2xl font-bold text-white mt-0.5">{scoreText(value)}</dd>
                    </div>
                  ))}
                </dl>
              </div>
            )}

            {/* Genome strip */}
            {repos.length > 1 && (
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

            <QuizReminder repos={repos} />

            {selectedRepo && selectedRepo.done && (
              <div ref={detailRef} className="mt-10 scroll-mt-24">
                <h2 className="text-xl font-bold tracking-tight mb-4">{selectedRepo.fullName}</h2>
                <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
                  <DnaCard repo={selectedRepo} />
                  <ScoreRadarChart repo={selectedRepo} />
                </div>
              </div>
            )}

            {repos.length > 0 && (
              <div className="mt-10">
                <RepoTable
                  key={runId}
                  repos={repos}
                  selectedId={selectedId}
                  onSelect={selectRepo}
                  typeFilter={typeFilter}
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
