import { useState } from 'react'
import { Link } from 'react-router-dom'
import { inviteToQuiz } from '../api/client'

export default function QuizEmailPanel({ role, skills, user, repoId, fitScore, owner }) {
  const [to, setTo] = useState(owner || '')
  const [result, setResult] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const [copied, setCopied] = useState(false)
  const [linkedin, setLinkedin] = useState('')

  const copy = async (text) => {
    try {
      await navigator.clipboard.writeText(text)
      setCopied(true)
    } catch {
      setError('Copy failed. Select the link and copy it by hand.')
    }
  }

  if (!user) {
    return <a href="/oauth2/authorization/github" className="btn-quiet inline-block mt-4">Sign in to send a quiz</a>
  }

  const send = async () => {
    setBusy(true)
    setError('')
    setResult(null)
    setCopied(false)
    try {
      setResult(await inviteToQuiz(to.trim(), role, skills, repoId, fitScore))
    } catch (err) {
      setError(err.response?.data?.message || 'Could not create the quiz. Check the username or email.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="mt-4 space-y-2">
      <div className="flex flex-wrap gap-3">
        <input type="text" value={to} onChange={(e) => setTo(e.target.value)} placeholder="GitHub username or email"
          aria-label="GitHub username or email" className="field flex-1" />
        <button type="button" onClick={send} disabled={busy || !to.trim()} className="btn-quiet">
          {busy ? 'Creating…' : 'Create quiz link'}
        </button>
      </div>
      {error && <p role="alert" className="text-sm text-red-300">{error}</p>}
      {result && (
        <div role="status" className="text-sm text-slate-300 space-y-2">
          <p>{result.sent ? 'Quiz emailed. You can also share the link:' : 'Quiz link ready. Send it to the candidate:'}</p>
          <input type="url" value={linkedin} onChange={(e) => setLinkedin(e.target.value)} className="field"
            placeholder="Candidate's LinkedIn profile URL (optional)" aria-label="LinkedIn profile URL" />
          <input readOnly value={result.link} aria-label="Quiz link" className="field" onFocus={(e) => e.target.select()} />
          <div className="flex flex-wrap gap-3">
            <button type="button" className="btn-primary" onClick={() => copy(result.body)}>{copied ? 'Copied' : 'Copy message'}</button>
            <a className="btn-quiet" target="_blank" rel="noreferrer" href={`https://wa.me/?text=${encodeURIComponent(result.body)}`}>WhatsApp</a>
            <a className="btn-quiet" target="_blank" rel="noreferrer" href={`https://mail.google.com/mail/?view=cm&fs=1&to=${encodeURIComponent(result.email)}&su=${encodeURIComponent(result.subject)}&body=${encodeURIComponent(result.body)}`}>Open in Gmail</a>
            {/^https:\/\/(www\.)?linkedin\.com\//.test(linkedin.trim()) && (
              <a className="btn-quiet" target="_blank" rel="noreferrer" href={linkedin.trim()} onClick={() => copy(result.body)}>
                Copy message and open LinkedIn
              </a>
            )}
            <Link className="btn-quiet" to="/recruiter/results">View scores</Link>
          </div>
        </div>
      )}
    </div>
  )
}
