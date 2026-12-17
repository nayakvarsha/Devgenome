import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { fetchOverallProfile, overallReportDownloadUrl } from '../api/client'
import Header from '../components/Header'
import ScoreRadarChart from '../components/ScoreRadarChart'
import DnaCard from '../components/DnaCard'

export default function OverallProfile({ user }) {
  const [profile, setProfile] = useState(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    fetchOverallProfile(user.id)
      .then(setProfile)
      .finally(() => setLoading(false))
  }, [user.id])

  if (loading) {
    return (
      <div className="min-h-screen">
        <Header user={user} />
        <div className="max-w-4xl mx-auto p-8 text-gray-400">Loading overall profile...</div>
      </div>
    )
  }

  const hasData = profile && profile.totalReposAnalyzed > 0

  // Shape averaged scores to match what ScoreRadarChart / DnaCard expect.
  const chartRepo = hasData
    ? {
        consistencyScore: profile.averageConsistencyScore,
        codeQualityScore: profile.averageCodeQualityScore,
        testingDisciplineScore: profile.averageTestingDisciplineScore,
        refactoringScore: profile.averageRefactoringScore,
        personalityType: profile.overallPersonalityType,
        careerPathSuggestion: profile.overallCareerPath,
      }
    : {}

  return (
    <div className="min-h-screen">
      <Header user={user} />

      <main className="max-w-4xl mx-auto p-8">
        <Link to="/dashboard" className="text-sm text-gray-500 hover:text-gray-300 transition-colors">
          ← Back to dashboard
        </Link>

        <div className="flex items-start justify-between mt-3 mb-8">
          <div>
            <h1 className="text-2xl font-bold tracking-tight">Overall Developer DNA</h1>
            <p className="text-gray-400 mt-1">
              {hasData
                ? `Combined profile across ${profile.totalReposAnalyzed} analyzed repositories`
                : 'Analyze a few repositories to build your overall profile'}
            </p>
          </div>
          {hasData && (
            <a
              href={overallReportDownloadUrl(user.id)}
              className="bg-dna-panel border border-dna-panelBorder hover:border-dna-accent/50 transition-colors rounded-lg px-4 py-2 text-sm font-medium flex items-center gap-2 shrink-0"
              download
            >
              ⬇ Download Full Report
            </a>
          )}
        </div>

        {!hasData ? (
          <p className="text-gray-400">
            No analyzed repositories yet — go back to the dashboard, analyze a repo or two, then come back here.
          </p>
        ) : (
          <>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4 mb-8">
              <ScoreRadarChart repo={chartRepo} />
              <DnaCard repo={chartRepo} />
            </div>

            <p className="text-xs text-gray-500 -mt-4 mb-8">
              The archetype above comes from averaging your scores across all analyzed repos and
              re-classifying as one profile. The career path is whichever suggestion appeared most
              often among them.
            </p>

            <h2 className="text-lg font-semibold mb-3 tracking-tight">Per-Repository Breakdown</h2>
            <div className="bg-dna-panel border border-dna-panelBorder rounded-xl overflow-hidden">
              <table className="w-full text-sm">
                <thead>
                  <tr className="border-b border-dna-panelBorder text-left text-gray-400">
                    <th className="p-3 font-medium">Repository</th>
                    <th className="p-3 font-medium">Archetype</th>
                    <th className="p-3 font-medium">Career Path</th>
                  </tr>
                </thead>
                <tbody>
                  {profile.perRepoBreakdown.map((r, i) => (
                    <tr key={r.fullName} className={i > 0 ? 'border-t border-dna-panelBorder' : ''}>
                      <td className="p-3">{r.fullName}</td>
                      <td className="p-3 text-pink-400 font-medium">{r.personalityType}</td>
                      <td className="p-3 text-dna-accent">{r.careerPathSuggestion}</td>
                    </tr>
                  ))}
                  <tr className="border-t-2 border-dna-accent/30 bg-dna-accent/5">
                    <td className="p-3 font-semibold">Overall</td>
                    <td className="p-3 text-pink-400 font-bold">{profile.overallPersonalityType}</td>
                    <td className="p-3 text-dna-accent font-bold">{profile.overallCareerPath}</td>
                  </tr>
                </tbody>
              </table>
            </div>
          </>
        )}
      </main>
    </div>
  )
}
