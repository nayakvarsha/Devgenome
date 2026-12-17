import { NavLink } from 'react-router-dom'

const tab = ({ isActive }) =>
  `px-4 py-2 text-sm font-medium rounded-md transition-colors ${
    isActive ? 'bg-dna-raised text-white' : 'text-slate-400 hover:text-white'
  }`

/** Switches between the public analysis modes. */
export default function AnalyzeTabs() {
  return (
    <div className="inline-flex gap-1 p-1 mb-8 bg-dna-panel border border-dna-panelBorder rounded-lg" role="tablist">
      <NavLink to="/analyze" end className={tab}>
        One link
      </NavLink>
      <NavLink to="/analyze/batch" className={tab}>
        Many repositories
      </NavLink>
      <NavLink to="/recruiter" className={tab}>
        For recruiters
      </NavLink>
    </div>
  )
}
