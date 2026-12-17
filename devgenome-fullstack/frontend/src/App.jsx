import { useEffect, useState } from 'react'
import { Routes, Route, Navigate } from 'react-router-dom'
import { fetchCurrentUser } from './api/client'
import Login from './pages/Login'
import Dashboard from './pages/Dashboard'
import RepoDetail from './pages/RepoDetail'
import OverallProfile from './pages/OverallProfile'
import QuizPage from './pages/QuizPage'
import LinkAnalysis from './pages/LinkAnalysis'
import BatchAnalysis from './pages/BatchAnalysis'
import RecruiterMatch from './pages/RecruiterMatch'
import JobQuizPage from './pages/JobQuizPage'
import Access from './pages/Access'
import Privacy from './pages/Privacy'
import ApplyPage from './pages/ApplyPage'
import QuizResults from './pages/QuizResults'

export default function App() {
  const [user, setUser] = useState(null)
  const [checked, setChecked] = useState(false)

  useEffect(() => {
    fetchCurrentUser()
      .then((data) => setUser(data))
      .catch(() => setUser(false))
      .finally(() => setChecked(true))
  }, [])

  if (!checked) {
    return <div className="min-h-screen flex items-center justify-center text-gray-400">Loading...</div>
  }

  return (
    <Routes>
      <Route path="/" element={user ? <Navigate to="/dashboard" /> : <Login />} />
      <Route
        path="/dashboard"
        element={user ? <Dashboard user={user} /> : <Navigate to="/" />}
      />
      <Route
        path="/dashboard/repo/:repoId"
        element={user ? <RepoDetail user={user} /> : <Navigate to="/" />}
      />
      <Route
        path="/dashboard/overall"
        element={user ? <OverallProfile user={user} /> : <Navigate to="/" />}
      />
      {/* Public: works with or without being signed in */}
      <Route path="/analyze" element={<LinkAnalysis user={user} />} />
      <Route path="/analyze/batch" element={<BatchAnalysis user={user} />} />
      {/* Public: recruiter picks a job role, analyzes repos, sees the ones related to the job */}
      <Route path="/recruiter" element={<RecruiterMatch user={user} />} />
      <Route path="/recruiter/results" element={user ? <QuizResults user={user} /> : <Navigate to="/" />} />
      {/* Candidate opens this from the emailed link */}
      <Route path="/access" element={user ? <Access user={user} /> : <Navigate to="/" />} />
      <Route path="/privacy" element={<Privacy />} />
      <Route path="/apply/:token" element={<ApplyPage />} />
      <Route path="/quiz/:token" element={<JobQuizPage />} />
      {/* Public: ownership quiz for a repo that was analyzed from a pasted link */}
      <Route path="/analyze/quiz/:repoId" element={<QuizPage user={user} publicMode />} />
      <Route
        path="/dashboard/repo/:repoId/quiz"
        element={user ? <QuizPage user={user} /> : <Navigate to="/" />}
      />
    </Routes>
  )
}
