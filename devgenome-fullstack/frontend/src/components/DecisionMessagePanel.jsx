import { useState } from 'react'

const LINKEDIN = /^https:\/\/([a-z]{2,3}\.)?linkedin\.com\//i

// Shown after a recruiter shortlists (or rejects) a candidate: send the message by Gmail, LinkedIn,
// or the server's email, then mark it sent so the candidate shows as "awaiting next steps".
export default function DecisionMessagePanel({ row, onSendByServer, onMarkMessaged }) {
  const [body, setBody] = useState(row.messageBody)
  const [linkedin, setLinkedin] = useState(row.linkedin ?? '')
  const [copied, setCopied] = useState(false)
  const [error, setError] = useState('')

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(body)
      setCopied(true)
      setError('')
    } catch {
      setError('Copy failed. Select the message and copy it by hand.')
    }
  }

  const gmail = `https://mail.google.com/mail/?view=cm&fs=1&to=${encodeURIComponent(row.contactEmail)}&su=${encodeURIComponent(row.messageSubject)}&body=${encodeURIComponent(body)}`

  return (
    <div className="mt-3 space-y-2 border-t border-dna-panelBorder pt-3">
      <p className="text-sm text-slate-300">
        {row.decision === 'SHORTLISTED'
          ? 'Send the shortlist message, then wait for the candidate to reply. Edit it first if you want to add interview details.'
          : 'Send the message below. You can edit it first.'}
      </p>
      <textarea value={body} onChange={(e) => setBody(e.target.value)} rows={6} className="field w-full"
        aria-label="Message to the candidate" />
      <input type="url" value={linkedin} onChange={(e) => setLinkedin(e.target.value)} className="field"
        placeholder="Candidate's LinkedIn profile URL" aria-label="LinkedIn profile URL" />
      {row.contactEmail && body !== row.messageBody && (
        <p className="text-xs text-slate-500">Server email sends only the original text, so use Gmail to send your edited message.</p>
      )}
      {error && <p role="alert" className="text-sm text-red-300">{error}</p>}
      <div className="flex flex-wrap gap-2">
        {row.contactEmail ? (
          <a className="btn-primary" target="_blank" rel="noreferrer" href={gmail}>Open in Gmail</a>
        ) : (
          <span className="text-xs text-slate-500 self-center">No email on file, so use LinkedIn or copy the message.</span>
        )}
        {LINKEDIN.test(linkedin.trim()) && (
          <a className="btn-quiet" target="_blank" rel="noreferrer" href={linkedin.trim()} onClick={copy}>
            Copy message and open LinkedIn
          </a>
        )}
        <button type="button" className="btn-quiet" onClick={copy}>{copied ? 'Copied' : 'Copy message'}</button>
        {row.contactEmail && body === row.messageBody && (
          <button type="button" className="btn-quiet" onClick={onSendByServer}>Send by server email</button>
        )}
        {!row.notified && (
          <button type="button" className="btn-quiet" onClick={onMarkMessaged}>I sent it</button>
        )}
      </div>
    </div>
  )
}
