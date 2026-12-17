import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { fetchUserRepos, startAnalysis } from '../api/client'
import { useAnalysisProgress } from '../api/useAnalysisProgress'
import Header from '../components/Header'
import RepoList from '../components/RepoList'
import ProgressPanel from '../components/ProgressPanel'
import ScoreRadarChart from '../components/ScoreRadarChart'
import DnaCard from '../components/DnaCard'

export default function Dashboard({ user }) {
  const [repos, setRepos] = useState([])
  const [analyzingRepoId, setAnalyzingRepoId] = useState(null)
  const [selectedRepo, setSelectedRepo] = useState(null)
  const { messages, connected, clear } = useAnalysisProgress(user.id)

  const loadRepos = async () => {
    try {
      const data = await fetchUserRepos(user.id)
      setRepos(data)
    } catch (err) {
      console.error('Failed to load repos', err)
    }
  }

  useEffect(() => {
    loadRepos()
  }, [])

  useEffect(() => {
    const last = messages[messages.length - 1]
    if (last === 'Analysis complete.') {
      loadRepos()
      setAnalyzingRepoId(null)
    }
  }, [messages])

  const handleAnalyze = async (repoId) => {
    clear()
    setAnalyzingRepoId(repoId)
    setSelectedRepo(repoId)
    try {
      await startAnalysis(repoId, user.id)
    } catch (err) {
      console.error('Failed to start analysis', err)
      setAnalyzingRepoId(null)
    }
  }

  const activeRepo = repos.find((r) => r.id === selectedRepo)

  return (
    <div className="min-h-screen">
      <Header user={user} />

      <main className="max-w-6xl mx-auto px-5 sm:px-8 py-10">
        <div className="mb-8 flex items-start justify-between">
          <div>
            <h1 className="text-2xl font-bold tracking-tight">Your Repositories</h1>
            <p className="text-gray-400 mt-1">
              Pick a repository to generate its Developer DNA Profile.
            </p>
          </div>
          <Link
            to="/dashboard/overall"
            className="bg-dna-panel border border-dna-panelBorder hover:border-dna-accent/50 transition-colors rounded-lg px-4 py-2 text-sm font-medium shrink-0"
          >
            View Overall DNA Profile →
          </Link>
        </div>

        <RepoList repos={repos} onAnalyze={handleAnalyze} analyzingRepoId={analyzingRepoId} />

        <ProgressPanel messages={messages} connected={connected} />

        {activeRepo && (
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4 mt-8">
            <ScoreRadarChart repo={activeRepo} />
            <DnaCard repo={activeRepo} />
          </div>
        )}
      </main>
    </div>
  )
}
