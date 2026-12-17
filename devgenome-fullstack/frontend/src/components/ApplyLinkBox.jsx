import { useState } from 'react'
import { createApplyLink } from '../api/client'

export default function ApplyLinkBox({ role, skills }) {
  const [link, setLink] = useState('')
  const [note, setNote] = useState('')

  const create = () =>
    createApplyLink(role, skills)
      .then((data) => setLink(data.link))
      .catch(() => setNote('Could not create the link.'))

  return (
    <div className="my-4 space-y-2">
      {!link && <button type="button" className="btn-primary" onClick={create}>Create apply link for this job</button>}
      {link && (
        <>
          <p className="text-sm text-slate-300">Put this in your job post. Applicants get the quiz by email.</p>
          <input readOnly value={link} aria-label="Apply link" className="field" onFocus={(e) => e.target.select()} />
          <button type="button" className="btn-quiet" onClick={() => navigator.clipboard.writeText(link).then(() => setNote('Copied.'))}>Copy link</button>
        </>
      )}
      {note && <p role="status" className="text-sm text-slate-400">{note}</p>}
    </div>
  )
}
