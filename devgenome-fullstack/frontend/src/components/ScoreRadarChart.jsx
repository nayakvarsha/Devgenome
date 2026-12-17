import {
  Radar,
  RadarChart,
  PolarGrid,
  PolarAngleAxis,
  PolarRadiusAxis,
  ResponsiveContainer,
} from 'recharts'

export default function ScoreRadarChart({ repo }) {
  const data = [
    { metric: 'Consistency', score: repo.consistencyScore ?? 0 },
    { metric: 'Code Quality', score: repo.codeQualityScore ?? 0 },
    { metric: 'Testing', score: repo.testingDisciplineScore ?? 0 },
    { metric: 'Refactoring', score: repo.refactoringScore ?? 0 },
  ]

  return (
    <div className="bg-dna-panel border border-dna-panelBorder rounded-xl p-4 h-72">
      <ResponsiveContainer width="100%" height="100%">
        <RadarChart data={data} outerRadius="72%">
          <PolarGrid stroke="#26384A" />
          <PolarAngleAxis dataKey="metric" tick={{ fill: '#B4C2D1', fontSize: 12 }} />
          <PolarRadiusAxis domain={[0, 100]} tick={{ fill: '#6B7C8F', fontSize: 10 }} axisLine={false} />
          <Radar
            name="Score"
            dataKey="score"
            stroke="#6B96F5"
            strokeWidth={2}
            fill="#3E6FE0"
            fillOpacity={0.35}
          />
        </RadarChart>
      </ResponsiveContainer>
    </div>
  )
}
