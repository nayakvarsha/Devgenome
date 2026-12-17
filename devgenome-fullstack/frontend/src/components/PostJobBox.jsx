import { useState } from 'react'
import ApplyLinkBox from './ApplyLinkBox'

export default function PostJobBox() {
  const [role, setRole] = useState('')
  const [skills, setSkills] = useState('')
  const list = skills.split(',').map((s) => s.trim().toLowerCase().replace(/ /g, '-')).filter(Boolean)

  return (
    <details className="my-6 bg-dna-panel border border-dna-panelBorder rounded-xl p-5">
      <summary className="cursor-pointer font-bold">Post a job</summary>
      <div className="mt-3 space-y-3">
        <input className="field" value={role} onChange={(e) => setRole(e.target.value)} maxLength={100}
          placeholder="Job role, e.g. Java Developer" aria-label="Job role" />
        <input className="field" value={skills} onChange={(e) => setSkills(e.target.value)}
          placeholder="Skills, e.g. java, spring boot, sql" aria-label="Skills" />
        {role.trim() && <ApplyLinkBox key={`${role}|${skills}`} role={role.trim()} skills={list} />}
      </div>
    </details>
  )
}
