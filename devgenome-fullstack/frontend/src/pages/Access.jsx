import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { decideAccess, fetchAccess, fetchAccessRequests, requestAccess } from '../api/client'
import Header from '../components/Header'

export default function Access({ user }) {
  const [me, setMe] = useState(null)
  const [rows, setRows] = useState([])
  const [company, setCompany] = useState('')
  const [error, setError] = useState('')

  const load = async () => {
    try {
      const data = await fetchAccess()
      setMe(data)
      if (data.admin) setRows(await fetchAccessRequests())
    } catch {
      setError('Could not load. Please sign in again.')
    }
  }
  useEffect(() => { load() }, [])

  const act = (action) => action().then(load).catch(() => setError('That did not work. Please try again.'))

  return (
    <div className="min-h-screen">
      <Header user={user} />
      <main className="max-w-2xl mx-auto px-5 py-10 space-y-4">
        <h1 className="font-display text-3xl font-bold">Recruiter access</h1>
        {error && <p role="alert" className="text-red-300">{error}</p>}
        {me?.status === 'APPROVED' && (
          <p>You have access. <Link className="underline" to="/recruiter">Open recruiter tools</Link></p>
        )}
        {me?.status === 'PENDING' && <p>Your request is waiting for approval.</p>}
        {me?.status === 'REJECTED' && <p>Your request was not approved.</p>}
        {me?.status === 'NONE' && (
          <>
            <input className="field" value={company} onChange={(e) => setCompany(e.target.value)} maxLength={100}
              placeholder="Company or college name" aria-label="Company or college name" />
            <button className="btn-primary" disabled={!company.trim()} onClick={() => act(() => requestAccess(company))}>
              Request access
            </button>
          </>
        )}
        {me?.admin && (
          <section className="space-y-3 pt-6">
            <h2 className="font-display text-xl font-bold">Requests (admin)</h2>
            {rows.length === 0 && <p className="text-slate-400">No requests yet.</p>}
            {rows.map((r) => (
              <div key={r.id} className="flex flex-wrap items-center gap-3 bg-dna-panel border border-dna-panelBorder rounded-xl p-4">
                <p className="flex-1">
                  <a className="underline" href={`https://github.com/${r.login}`} target="_blank" rel="noreferrer">@{r.login}</a>
                  {' '}· {r.company} · {r.status}
                </p>
                <button className="btn-quiet" onClick={() => act(() => decideAccess(r.id, true))}>Approve</button>
                <button className="btn-quiet" onClick={() => act(() => decideAccess(r.id, false))}>Reject</button>
              </div>
            ))}
          </section>
        )}
      </main>
    </div>
  )
}
