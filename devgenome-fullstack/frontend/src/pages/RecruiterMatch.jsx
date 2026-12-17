import { useEffect, useMemo, useState } from 'react'
import { analyzeBatch, fetchReposByIds, matchJobs } from '../api/client'
import { scoreText } from '../lib/archetypes'
import Header from '../components/Header'
import CandidateCompare from '../components/CandidateCompare'
import PostJobBox from '../components/PostJobBox'
import CompareBox from '../components/CompareBox'
import ApplyLinkBox from '../components/ApplyLinkBox'
import QuizEmailPanel from '../components/QuizEmailPanel'
import AnalyzeTabs from '../components/AnalyzeTabs'

const MAX_LINKS = 50 // matches JobMatchService.MAX_REPOS
const POLL_MS = 3000
const STALL_MS = 15 * 60 * 1000
const MAX_RUN_MS = 60 * 60 * 1000

const PLACEHOLDER = `https://github.com/spring-projects/spring-petclinic
octocat/Hello-World
https://github.com/facebook/react
https://github.com/pallets/flask
https://github.com/vuejs/core`

const parseLinks = (text) => text.split(/[\s,]+/).map((x) => x.trim()).filter(Boolean)
const parseSkills = (text) => text.split(/[,\n]+/).map((x) => x.trim()).filter(Boolean)
const label = (token) => token.replace(/-/g, ' ')

function Chip({ children, tone = 'neutral' }) {
  const tones = {
    neutral: 'bg-dna-raised text-slate-300 border-dna-panelBorder',
    match: 'bg-emerald-500/10 text-emerald-300 border-emerald-500/30',
    missing: 'bg-amber-500/10 text-amber-300 border-amber-500/30',
  }
  return (
    <span className={`inline-block text-xs px-2 py-0.5 rounded-md border ${tones[tone]}`}>{children}</span>
  )
}

function Bar({ value, title }) {
  return (
    <div>
      <div className="flex justify-between text-xs text-slate-400 mb-1">
        <span>{title}</span>
        <span className="text-slate-200">{scoreText(value)}</span>
      </div>
      <div className="h-1.5 bg-dna-panelBorder rounded-full overflow-hidden">
        <div className="h-full bg-dna-accent" style={{ width: `${Math.max(2, Math.min(100, value))}%` }} />
      </div>
    </div>
  )
}

function Verification({ repo }) {
  if (repo.verificationRequired) {
    return (
      <p className="text-xs text-amber-400 font-medium">
        Possibly copied. Ownership not verified (score reduced).
      </p>
    )
  }
  if (repo.verificationStatus === 'PASSED') {
    return <p className="text-xs text-emerald-400 font-medium">Ownership verified by quiz</p>
  }
  return null
}

function MatchCard({ repo, rank, role, skills, user }) {
  return (
    <li
      className={`bg-dna-panel border rounded-xl p-5 ${
        rank === 1 && !repo.verificationRequired ? 'border-dna-accent/60 shadow-glow' : 'border-dna-panelBorder'
      }`}
    >
      <div className="flex items-start justify-between gap-4">
        <div className="min-w-0">
          <p className="text-xs text-slate-500">#{rank}</p>
          <a
            href={`https://github.com/${repo.fullName}`}
            target="_blank"
            rel="noreferrer"
            className="font-display text-lg font-bold text-white hover:text-dna-accentSoft transition-colors break-all"
          >
            {repo.fullName}
          </a>
          <p className="text-xs text-slate-500 mt-0.5">
            {repo.primaryLanguage || 'Unknown language'}
            {repo.personalityType && !String(repo.personalityType).startsWith('Unrated') && ` · ${repo.personalityType}`}
          </p>
        </div>
        <div className="text-right shrink-0">
          <p className="font-display text-3xl font-extrabold text-white leading-none">{scoreText(repo.fitScore)}</p>
          <p className="text-xs text-slate-500 mt-1">job fit</p>
        </div>
      </div>

      <div className="grid sm:grid-cols-2 gap-4 mt-4">
        <Bar title="Relevance to the job" value={repo.relevanceScore} />
        <Bar title="Code quality and habits" value={repo.qualityScore} />
      </div>

      <div className="flex flex-wrap items-center gap-1.5 mt-4">
        {repo.matchedSkills.map((s) => (
          <Chip key={s} tone="match">{label(s)}</Chip>
        ))}
        {repo.missingSkills.map((s) => (
          <Chip key={s} tone="missing">missing: {label(s)}</Chip>
        ))}
        {repo.matchedSkills.length === 0 && repo.missingSkills.length === 0 && (
          <span className="text-xs text-slate-500">No specific skills matched</span>
        )}
      </div>

      <div className="mt-3">
        <Verification repo={repo} />
      </div>

      <QuizEmailPanel role={role} skills={skills} user={user} repoId={repo.id} fitScore={repo.fitScore} owner={repo.fullName?.split('/')[0]} />
    </li>
  )
}

export default function RecruiterMatch({ user }) {
  const [role, setRole] = useState('')
  const [skillsText, setSkillsText] = useState('')
  const [description, setDescription] = useState('')
  const [linksText, setLinksText] = useState('')
  const [error, setError] = useState('')
  const [phase, setPhase] = useState('idle') // idle | queuing | analyzing | matching | done
  const [job, setJob] = useState(null) // { batch, role, skills }: what was submitted
  const [repos, setRepos] = useState([])
  const [match, setMatch] = useState(null)
  const [partial, setPartial] = useState(false)

  const links = useMemo(() => parseLinks(linksText), [linksText])
  const uniqueCount = useMemo(() => new Set(links.map((l) => l.toLowerCase())).size, [links])
  const tooMany = uniqueCount > MAX_LINKS
  const busy = phase === 'queuing' || phase === 'analyzing' || phase === 'matching'

  const run = async (force = false) => {
    if (!role.trim()) {
      setError('Enter the job role you are hiring for, for example "Java developer".')
      return
    }
    if (links.length === 0) {
      setError('Paste at least one repository link, one per line.')
      return
    }
    if (tooMany) {
      setError(`Up to ${MAX_LINKS} repositories can be matched at once. You pasted ${uniqueCount}.`)
      return
    }
    setError('')
    setMatch(null)
    setRepos([])
    setPartial(false)
    setJob(null)
    setPhase('queuing')
    const skills = parseSkills(skillsText)
    const jd = description.trim()
    try {
      const batch = await analyzeBatch(links, force)
      if (batch.repoIds.length === 0) {
        setJob({ batch, role: role.trim(), skills, description: jd })
        setPhase('idle')
        setError('None of these links could be analyzed. See the reasons below.')
        return
      }
      setJob({ batch, role: role.trim(), skills, description: jd })
      setPhase('analyzing')
    } catch (err) {
      setPhase('idle')
      setError(
        err.response?.data?.error || 'Could not reach the DevGenome server. Is the backend running on port 8080?'
      )
    }
  }

  // Wait for the repositories to finish analysing, then ask the server which ones fit the job.
  useEffect(() => {
    if (!job || job.batch.repoIds.length === 0) return
    let stopped = false
    let timer = null
    let lastDone = -1
    const started = Date.now()
    let lastChange = started

    const finish = async (isPartial) => {
      setPartial(isPartial)
      setPhase('matching')
      try {
        const result = await matchJobs(job.role, job.skills, job.batch.repoIds, job.description)
        if (stopped) return
        setMatch(result)
        setPhase('done')
      } catch (err) {
        if (stopped) return
        setError(err.response?.data?.error || 'Could not match the repositories to the job.')
        setPhase('idle')
      }
    }

    const tick = async () => {
      try {
        const list = await fetchReposByIds(job.batch.repoIds)
        if (stopped) return
        setRepos(list)
        const done = list.filter((r) => r.done).length
        if (done !== lastDone) {
          lastDone = done
          lastChange = Date.now()
        }
        if (list.length > 0 && done === list.length) {
          await finish(false)
          return
        }
        const now = Date.now()
        if (now - lastChange > STALL_MS || now - started > MAX_RUN_MS) {
          await finish(true)
          return
        }
      } catch {
        /* transient error: try again */
      }
      timer = setTimeout(tick, POLL_MS)
    }

    tick()
    return () => {
      stopped = true
      clearTimeout(timer)
    }
  }, [job])

  const doneCount = repos.filter((r) => r.done).length
  const failed = job?.batch.failed ?? []

  const onSubmit = (e) => {
    e.preventDefault()
    run(false)
  }

  return (
    <div className="min-h-screen">
      <Header user={user} />

      <main className="max-w-4xl mx-auto px-5 sm:px-8 py-10">
        <AnalyzeTabs />
        {user && (
          <a href="/recruiter/results" className="block text-sm underline mb-4">Candidate shortlist</a>
        )}

        <div className={match ? 'mb-6' : 'mb-8 max-w-3xl'}>
          <h1
            className={`font-display font-extrabold tracking-tight ${
              match ? 'text-2xl' : 'text-4xl sm:text-5xl leading-[1.08]'
            }`}
          >
            {match ? `Best repositories for ${match.role}` : 'Find the repositories that fit the job.'}
          </h1>
          {!match && (
            <p className="text-slate-400 text-lg mt-4 leading-relaxed">
              Tell us the role, paste the candidate repositories, and DevGenome analyzes each one and lists only the
              repositories related to the job, best match first.
            </p>
          )}
        </div>

        <form onSubmit={onSubmit} className="max-w-3xl space-y-5">
          <div className="grid sm:grid-cols-2 gap-4">
            <div>
              <label htmlFor="role" className="block text-sm text-slate-300 mb-2">
                Job role
              </label>
              <input
                id="role"
                value={role}
                onChange={(e) => setRole(e.target.value)}
                placeholder="Java developer"
                maxLength={100}
                className="field"
                autoFocus
              />
            </div>
            <div>
              <label htmlFor="skills" className="block text-sm text-slate-300 mb-2">
                Required skills <span className="text-slate-500">(optional, comma separated)</span>
              </label>
              <input
                id="skills"
                value={skillsText}
                onChange={(e) => setSkillsText(e.target.value)}
                placeholder="Spring Boot, PostgreSQL, JUnit"
                className="field"
              />
            </div>
          </div>

          <div>
            <label htmlFor="jd" className="block text-sm text-slate-300 mb-2">
              Job description <span className="text-slate-500">(optional, paste the whole posting)</span>
            </label>
            <textarea
              id="jd"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="We are looking for a Python developer with Django and PostgreSQL experience..."
              rows={4}
              maxLength={10000}
              className="field resize-y"
            />
          </div>

          <div>
            <label htmlFor="links" className="block text-sm text-slate-300 mb-2">
              Candidate repositories
            </label>
            <textarea
              id="links"
              value={linksText}
              onChange={(e) => setLinksText(e.target.value)}
              placeholder={PLACEHOLDER}
              rows={match ? 4 : 7}
              spellCheck={false}
              className="field font-mono !text-[13px] leading-relaxed resize-y"
            />
            <div className="flex flex-wrap items-center justify-between gap-3 mt-3">
              <p className={`text-sm ${tooMany ? 'text-red-400' : 'text-slate-500'}`}>
                {links.length === 0
                  ? `One link per line, up to ${MAX_LINKS}`
                  : `${uniqueCount} repositor${uniqueCount === 1 ? 'y' : 'ies'}${tooMany ? `, over the ${MAX_LINKS} limit` : ''}`}
              </p>
              <button type="submit" disabled={busy || tooMany} className="btn-primary sm:w-48">
                {busy ? 'Working…' : 'Analyze and match'}
              </button>
            </div>
          </div>
        </form>

        {error && (
          <div role="alert" className="mt-6 bg-red-500/10 border border-red-500/30 text-red-300 rounded-lg p-4 text-sm max-w-3xl">
            {error}
          </div>
        )}

        {/* Progress while the repositories are analysed */}
        {(phase === 'queuing' || phase === 'analyzing' || phase === 'matching') && (
          <div className="mt-8 max-w-3xl">
            <div className="flex justify-between text-xs text-slate-400 mb-1.5">
              <span>
                {phase === 'queuing' && 'Checking the links…'}
                {phase === 'analyzing' && 'Analyzing repositories, a few at a time'}
                {phase === 'matching' && 'Matching repositories to the job…'}
              </span>
              {repos.length > 0 && (
                <span>
                  {doneCount} / {repos.length}
                </span>
              )}
            </div>
            <div className="h-1.5 w-full bg-dna-panelBorder rounded-full overflow-hidden">
              <div
                className="h-full bg-dna-accent transition-all duration-500"
                style={{ width: `${repos.length ? Math.max(3, (doneCount / repos.length) * 100) : 3}%` }}
              />
            </div>
          </div>
        )}

        {/* Links that could not be queued */}
        {failed.length > 0 && (
          <details className="mt-6 bg-dna-panel border border-dna-panelBorder rounded-xl max-w-3xl" open={!match}>
            <summary className="cursor-pointer select-none px-4 py-3 text-sm font-medium text-amber-300">
              {failed.length} link{failed.length === 1 ? '' : 's'} could not be analyzed
            </summary>
            <ul className="divide-y divide-dna-panelBorder border-t border-dna-panelBorder">
              {failed.map((f, i) => (
                <li key={i} className="px-4 py-2.5 text-sm grid sm:grid-cols-[minmax(0,2fr)_3fr] gap-x-4 gap-y-0.5">
                  <span className="text-slate-200 truncate" title={f.input}>{f.input}</span>
                  <span className="text-slate-400">{f.reason}</span>
                </li>
              ))}
            </ul>
          </details>
        )}

        {user && (
          <a href="/access" className="block text-sm underline mb-4">Recruiter access</a>
        )}
        {user && <PostJobBox />}
        {user && <CompareBox />}

        {/* Results */}
        {match && (
          <section className="mt-10">
            {user && (
              <ApplyLinkBox key={match.role} role={match.role} skills={[...match.technologies, ...match.languages]} />
            )}
            <CandidateCompare repos={match.related} role={match.role} user={user} />
            <div className="pb-6 border-b border-dna-panelBorder">
              <p className="font-display text-2xl font-bold">
                {match.related.length} of {match.related.length + match.notRelated.length} repositor
                {match.related.length + match.notRelated.length === 1 ? 'y is' : 'ies are'} related to this job
              </p>
              {(match.languages.length > 0 || match.technologies.length > 0) && (
                <div className="mt-3 flex flex-wrap items-center gap-1.5">
                  <span className="text-xs text-slate-500 mr-1">Looked for:</span>
                  {match.languages.map((l) => (
                    <Chip key={`l-${l}`}>{label(l)}</Chip>
                  ))}
                  {match.technologies.map((t) => (
                    <Chip key={`t-${t}`}>{label(t)}</Chip>
                  ))}
                </div>
              )}
              <p className="text-xs text-slate-500 mt-3">
                Job fit = 65% relevance to the role and skills + 35% code quality, consistency, testing and
                refactoring. Repositories that look copied and have not passed the ownership quiz are scaled down.
              </p>
            </div>

            {(partial || match.notReady.length > 0) && (
              <div className="mt-4 bg-amber-500/10 border border-amber-500/30 text-amber-300 rounded-lg p-4 text-sm">
                {match.notReady.length || repos.length - doneCount} repositor
                {(match.notReady.length || repos.length - doneCount) === 1 ? 'y' : 'ies'} did not finish analysing
                and {(match.notReady.length || repos.length - doneCount) === 1 ? 'is' : 'are'} not included below.
              </div>
            )}

            {match.notes.length > 0 && (
              <ul className="mt-4 text-sm text-slate-400 space-y-1 list-disc pl-5 marker:text-slate-600">
                {match.notes.map((n, i) => (
                  <li key={i}>{n}</li>
                ))}
              </ul>
            )}

            {match.related.length > 0 ? (
              <ol className="mt-6 space-y-4">
                {match.related.map((r, i) => (
                  <MatchCard
                    key={r.id}
                    repo={r}
                    rank={i + 1}
                    role={match.role}
                    skills={[...match.technologies, ...match.languages]}
                    user={user}
                  />
                ))}
              </ol>
            ) : (
              <p className="mt-6 text-slate-400">
                None of these repositories use the technologies this role needs. Try other repositories, or a
                broader job title.
              </p>
            )}

            {match.notRelated.length > 0 && (
              <details className="mt-8 bg-dna-panel border border-dna-panelBorder rounded-xl">
                <summary className="cursor-pointer select-none px-4 py-3 text-sm font-medium text-slate-300">
                  Not related to this role ({match.notRelated.length})
                </summary>
                <ul className="divide-y divide-dna-panelBorder border-t border-dna-panelBorder">
                  {match.notRelated.map((r) => (
                    <li key={r.id} className="px-4 py-2.5 text-sm flex items-center justify-between gap-4">
                      <a
                        href={`https://github.com/${r.fullName}`}
                        target="_blank"
                        rel="noreferrer"
                        className="truncate text-slate-200 hover:text-dna-accentSoft"
                      >
                        {r.fullName}
                      </a>
                      <span className="text-slate-500 shrink-0">{r.primaryLanguage || 'Unknown language'}</span>
                    </li>
                  ))}
                </ul>
              </details>
            )}

            <div className="mt-8">
              <button onClick={() => run(true)} disabled={busy} className="btn-quiet">
                Re-analyze all
              </button>
            </div>
          </section>
        )}

        <p className="mt-14 text-xs text-slate-500 leading-relaxed max-w-2xl">
          Only public repositories are analyzed. Matches are heuristic indicators based on the technologies found in
          the code and DevGenome’s quality scores, not a verdict on a person’s ability.
        </p>
      </main>
    </div>
  )
}
