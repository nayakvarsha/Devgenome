import { useEffect, useState } from 'react'
import { fetchQuizResults } from '../api/client'

const average = (list) => list.reduce((sum, n) => sum + n, 0) / list.length
const show = (n) => (n == null ? '–' : Math.round(n))

// One row per GitHub owner, built from the repos that matched the job.
function rank(repos, quizzes, role) {
  const byOwner = {}
  for (const r of repos) (byOwner[r.owner.toLowerCase()] ??= []).push(r)

  const rows = Object.entries(byOwner).map(([key, all]) => {
    const clean = all.filter((r) => !r.verificationRequired)
    const used = clean.length ? clean : all
    const scores = quizzes
      .filter((q) => q.role === role && q.score != null && (q.github || q.repo?.split('/')[0])?.toLowerCase() === key)
      .map((q) => q.score)
    return {
      name: all[0].owner,
      repos: all.length,
      flagged: all.length - clean.length,
      onlyFlagged: !clean.length,
      fit: Math.max(...used.map((r) => r.fitScore)),
      relevance: average(used.map((r) => r.relevanceScore)),
      quality: average(used.map((r) => r.qualityScore)),
      quiz: scores.length ? Math.max(...scores) : null,
    }
  })

  // Quiz scores only count once everyone eligible has one, so nobody is ranked on a different scale.
  const useQuiz = rows.filter((c) => !c.onlyFlagged).every((c) => c.quiz != null)
  for (const c of rows) c.overall = useQuiz && c.quiz != null ? c.fit * 0.6 + c.quiz * 0.4 : c.fit
  rows.sort((a, b) => a.onlyFlagged - b.onlyFlagged || b.overall - a.overall)
  return { rows, useQuiz }
}

export default function CandidateCompare({ repos, role, user }) {
  const [quizzes, setQuizzes] = useState([])

  useEffect(() => {
    if (user) fetchQuizResults().then(setQuizzes).catch(() => setQuizzes([]))
  }, [user])

  const { rows, useQuiz } = rank(repos, quizzes, role)
  if (rows.length < 2) return null

  const [first, second] = rows
  let verdict = `Strongest match: ${first.name}`
  if (first.onlyFlagged) verdict = 'No recommendation: every candidate’s repos need ownership checks.'
  else if (!second.onlyFlagged && first.overall - second.overall < 5) verdict = `Too close to call: ${first.name} and ${second.name}`

  return (
    <section className="my-6 bg-dna-panel border border-dna-panelBorder rounded-xl p-5">
      <h2 className="font-display text-xl font-bold">Compare candidates</h2>
      <p className="mt-1 text-dna-accentSoft font-bold">{verdict}</p>
      <p className="text-xs text-slate-500 mt-1">
        {useQuiz ? 'Overall = 60% job fit + 40% quiz score.' : 'Ranked by job fit only until every eligible candidate has a quiz score.'}
        {' '}A guide for your decision, not a replacement for an interview.
      </p>
      <div className="overflow-x-auto mt-4">
        <table className="w-full text-sm text-left">
          <thead className="text-xs text-slate-500">
            <tr>
              {['Candidate', 'Overall', 'Job fit', 'Relevance', 'Quality', 'Quiz', 'Repos', 'Copy warnings'].map((h) => (
                <th key={h} className="py-2 pr-4 font-normal whitespace-nowrap">{h}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {rows.map((c) => (
              <tr key={c.name} className="border-t border-dna-panelBorder">
                <td className="py-2 pr-4 font-bold">{c.name}</td>
                <td className="py-2 pr-4">{show(c.overall)}</td>
                <td className="py-2 pr-4">{show(c.fit)}</td>
                <td className="py-2 pr-4">{show(c.relevance)}</td>
                <td className="py-2 pr-4">{show(c.quality)}</td>
                <td className="py-2 pr-4">{show(c.quiz)}</td>
                <td className="py-2 pr-4">{c.repos}</td>
                <td className={`py-2 pr-4 ${c.flagged ? 'text-amber-300' : ''}`}>{c.flagged || 'None'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  )
}
