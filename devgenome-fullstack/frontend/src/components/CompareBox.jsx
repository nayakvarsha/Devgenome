import { useState } from 'react'
import { compareRepos } from '../api/client'

export default function CompareBox() {
  const [repo, setRepo] = useState('')
  const [original, setOriginal] = useState('')
  const [result, setResult] = useState('')
  const [busy, setBusy] = useState(false)

  const check = async () => {
    setBusy(true)
    setResult('')
    try {
      const data = await compareRepos(repo, original)
      setResult(data.copied
        ? `Likely copied: ${data.similarity}% similar.`
        : data.similarity > 0 ? `Partial overlap: ${data.similarity}% similar. Review by hand.` : 'No significant overlap found.')
    } catch {
      setResult('Could not compare. Check both links are public. Very large repositories can time out.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <details className="my-6 bg-dna-panel border border-dna-panelBorder rounded-xl p-5">
      <summary className="cursor-pointer font-bold">Check whether a repo is copied</summary>
      <div className="mt-3 space-y-3">
        <input className="field" value={repo} onChange={(e) => setRepo(e.target.value)} placeholder="Candidate's repo link" aria-label="Candidate's repo link" />
        <input className="field" value={original} onChange={(e) => setOriginal(e.target.value)} placeholder="Suspected original repo link" aria-label="Suspected original repo link" />
        <button type="button" className="btn-quiet" disabled={busy || !repo || !original} onClick={check}>{busy ? 'Comparing…' : 'Compare'}</button>
        {busy && <p className="text-xs text-slate-500">Downloading both repositories. This can take a few minutes.</p>}
        {result && <p role="status" className="text-sm text-slate-300">{result}</p>}
      </div>
    </details>
  )
}
