import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { cancelQuiz, deleteQuiz, decideQuiz, fetchQuizResults, markMessaged, notifyCandidate, resendQuiz } from '../api/client'
import DecisionMessagePanel from '../components/DecisionMessagePanel'
import Header from '../components/Header'

export default function QuizResults({ user }) {
  const [rows, setRows] = useState(null)
  const [error, setError] = useState('')

  const [notice, setNotice] = useState('')
  const [openId, setOpenId] = useState(null) // candidate whose message panel is open

  const act = async (action, done) => {
    try {
      const data = await action()
      setNotice(data?.sent === false ? 'The server could not send the email. Check the mail settings.' : done)
      setRows(await fetchQuizResults())
    } catch {
      setNotice('That did not work. Please try again.')
    }
  }

  useEffect(() => {
    const load = () =>
      fetchQuizResults()
        .then((data) => { setRows(data); setError('') })
        .catch(() => setError('Could not load the results.'))
    load()
    const timer = setInterval(load, 10000)
    return () => clearInterval(timer)
  }, [])

  return (
    <div className="min-h-screen">
      <Header user={user} />
      <main className="max-w-4xl mx-auto px-5 py-10 space-y-4">
        <Link to="/recruiter" className="text-sm underline">Back to matching</Link>
        <h1 className="font-display text-3xl font-bold">Candidate shortlist</h1>
        {notice && <p role="status" className="text-sm text-slate-300">{notice}</p>}
        {error && <p role="alert" className="text-red-300">{error}</p>}
        {rows?.length === 0 && <p className="text-slate-400">No quizzes sent yet.</p>}
        {[...(rows ?? [])].sort((a, b) => (b.score ?? -1) - (a.score ?? -1)).map((r) => (
          <section key={r.id} className="bg-dna-panel border border-dna-panelBorder rounded-xl p-5">
            <div className="flex justify-between gap-4">
              <div>
                <p className="font-bold break-all">{r.email}</p>
                <p className="text-xs text-slate-500">{r.role} · {r.status}</p>
              </div>
              <p className="font-display text-3xl font-bold">{r.score == null ? '–' : `${r.score}%`}</p>
            </div>
            <p className="text-sm mt-2">
              {r.repo ?? (r.github ? <a className="underline" href={`https://github.com/${r.github}`} target="_blank" rel="noreferrer">@{r.github}</a> : 'No repository')} · job fit {r.fitScore == null ? '–' : Math.round(r.fitScore)}
              {r.cloneWarning && <span className="text-amber-300"> · Possibly copied, not verified</span>}
              {r.decision && (
                <strong>
                  {' · '}{r.decision === 'SHORTLISTED' ? 'Shortlisted' : 'Rejected'}
                  {r.decision === 'SHORTLISTED' && (r.notified ? ' · awaiting next steps' : ' · message not sent yet')}
                </strong>
              )}
            </p>
            <div className="flex flex-wrap gap-2 mt-3">
              <button className="btn-quiet" onClick={() => window.confirm(`Shortlist ${r.email}? You can then message them by Gmail or LinkedIn.`) && act(() => decideQuiz(r.id, 'SHORTLISTED', false), 'Shortlisted. Now send them the message.').then(() => setOpenId(r.id))}>Shortlist</button>
              <button className="btn-quiet" onClick={() => window.confirm(`Reject ${r.email}? You can then message them by Gmail or LinkedIn.`) && act(() => decideQuiz(r.id, 'REJECTED', false), 'Rejected. Now send them the message.').then(() => setOpenId(r.id))}>Reject</button>
              {r.decision && (
                <button className="btn-quiet" onClick={() => setOpenId(openId === r.id ? null : r.id)}>
                  {openId === r.id ? 'Hide message' : 'Message candidate'}
                </button>
              )}
              {(r.status === 'Invited' || r.status === 'Started') && (
                <button className="btn-quiet" onClick={() => navigator.clipboard.writeText(r.link).then(() => setNotice('Link copied.'))}>Copy link</button>
              )}
              {(r.status === 'Invited' || r.status === 'Started') && (
                <button className="btn-quiet" onClick={() => act(() => cancelQuiz(r.id), 'Quiz cancelled.')}>Cancel quiz</button>
              )}
              {!r.email.startsWith('@') && (r.status === 'Invited' || r.status === 'Started') && (
                <>
                  <button className="btn-quiet" onClick={() => act(() => resendQuiz(r.id), 'Reminder sent.')}>Send reminder</button>
                </>
              )}
            </div>
            {openId === r.id && r.decision && r.messageBody && (
              <DecisionMessagePanel
                key={`${r.id}-${r.decision}`}
                row={{ ...r, contactEmail: r.email.startsWith('@') ? '' : r.email }}
                onSendByServer={() => act(() => notifyCandidate(r.id), 'Email sent. Waiting for next steps.')}
                onMarkMessaged={() => act(() => markMessaged(r.id), 'Marked as sent. Waiting for next steps.')}
              />
            )}
            <div className="flex flex-wrap gap-4 mt-3 text-sm">
              <a className="underline" href={`/api/recruiter/quiz/${r.id}/report`}>PDF report</a>
              <button className="underline text-red-300" onClick={() => window.confirm(`Permanently delete all quiz data for ${r.email}?`) && act(() => deleteQuiz(r.id), 'Deleted.')}>Delete data</button>
            </div>
            {r.breakdown && (
              <p className="text-sm text-slate-400 mt-2">
                {r.breakdown} · {r.tabSwitches} tab switch(es){r.late ? ' · submitted late, scored 0' : ''}
              </p>
            )}
            {r.code && (
              <details className="mt-3">
                <summary className="cursor-pointer text-sm">Submitted code</summary>
                <pre className="text-xs overflow-auto mt-2">{r.code}</pre>
              </details>
            )}
          </section>
        ))}
      </main>
    </div>
  )
}
