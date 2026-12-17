import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { applyToJob, fetchJob } from '../api/client'

export default function ApplyPage() {
  const { token } = useParams()
  const [role, setRole] = useState('')
  const [github, setGithub] = useState('')
  const [email, setEmail] = useState('')
  const [linkedin, setLinkedin] = useState('')
  const [consent, setConsent] = useState(false)
  const [message, setMessage] = useState('')
  const [done, setDone] = useState(false)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    fetchJob(token).then((job) => setRole(job.role)).catch(() => setMessage('This apply link is not valid.'))
  }, [token])

  const apply = async () => {
    setBusy(true)
    setMessage('')
    try {
      const { sent } = await applyToJob(token, { github: github.trim().replace(/^@/, ''), email: email.trim(), linkedin: linkedin.trim(), consent })
      setDone(true)
      setMessage(sent
        ? 'Application received. Check your email (and spam folder) for the quiz.'
        : 'Application received. The quiz email could not be sent, so the recruiter will send you the link.')
    } catch (err) {
      setMessage(err.response?.status === 409 ? 'You have already applied with this email.' : 'Could not apply. Check your details and try again.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="max-w-md mx-auto px-5 py-12 space-y-4">
      {role && !done && (
        <>
          <h1 className="font-display text-3xl font-bold">Apply: {role}</h1>
          <input className="field" placeholder="GitHub username" aria-label="GitHub username" value={github} onChange={(e) => setGithub(e.target.value)} />
          <input className="field" type="email" placeholder="Email" aria-label="Email" value={email} onChange={(e) => setEmail(e.target.value)} />
          <input className="field" type="url" placeholder="LinkedIn profile, like linkedin.com/in/your-name" aria-label="LinkedIn profile" value={linkedin} onChange={(e) => setLinkedin(e.target.value)} />
          <label className="flex gap-2 text-sm text-slate-300">
            <input type="checkbox" checked={consent} onChange={(e) => setConsent(e.target.checked)} />
            <span>I agree to receive a quiz by email and to share my answers with the recruiter. <a className="underline" href="/privacy" target="_blank">Privacy note</a></span>
          </label>
          <button type="button" className="btn-primary" disabled={busy || !github || !email || !/linkedin\.com\/in\//i.test(linkedin) || !consent} onClick={apply}>
            {busy ? 'Sending…' : 'Apply and get quiz'}
          </button>
        </>
      )}
      {message && <p role="status" className="text-slate-300">{message}</p>}
    </main>
  )
}
