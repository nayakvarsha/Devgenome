import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import Logo from '../components/Logo'
import { archetypeColor } from '../lib/archetypes'

// A fixed sample profile, shown only to explain the colour-coded genome strip.
const SAMPLE = [
  'Architect', 'Architect', 'Craftsman', 'Hacker', 'Architect', 'Researcher', 'Craftsman', 'Architect',
  'Hacker', 'Hacker', 'Researcher', 'Architect', 'Craftsman', 'Craftsman', 'Architect', 'Hacker',
  'Architect', 'Researcher', 'Architect', 'Craftsman', 'Hacker', 'Architect', 'Architect', 'Researcher',
  'Craftsman', 'Architect', 'Hacker', 'Architect', 'Craftsman', 'Architect', 'Researcher', 'Architect',
]

export default function Login() {
  const navigate = useNavigate()
  const [link, setLink] = useState('')

  const handleLogin = () => {
    window.location.href = '/oauth2/authorization/github'
  }

  // No login needed: hand the pasted link to the public analysis page.
  const handleAnalyzeLink = (e) => {
    e.preventDefault()
    const value = link.trim()
    navigate(value ? `/analyze?url=${encodeURIComponent(value)}` : '/analyze')
  }

  return (
    <div className="min-h-screen grid lg:grid-cols-[1.1fr_1fr]">
      {/* Left: what the product does */}
      <section className="px-6 sm:px-12 lg:px-16 py-12 lg:py-16 flex flex-col justify-between border-b lg:border-b-0 lg:border-r border-dna-panelBorder">
        <div className="flex items-center gap-2.5">
          <Logo size={32} />
          <span className="font-display font-bold text-xl tracking-tight text-white">DevGenome</span>
        </div>

        <div className="my-14 lg:my-0 max-w-xl">
          <h1 className="font-display text-4xl sm:text-5xl font-extrabold tracking-tight leading-[1.08]">
            See how a developer really works.
          </h1>
          <p className="text-slate-400 text-lg mt-5 leading-relaxed">
            DevGenome reads commit history, code quality and testing habits straight from GitHub and
            turns them into a Developer DNA profile, across up to 100 repositories at a time.
          </p>

          <div className="mt-10">
            <div className="flex flex-wrap gap-1.5 max-w-xs">
              {SAMPLE.map((t, i) => (
                <span key={i} className="w-4 h-4 rounded-[3px]" style={{ background: archetypeColor(t) }} />
              ))}
            </div>
            <p className="text-sm text-slate-500 mt-3 max-w-sm">
              Every square is one repository, coloured by its archetype: Architect, Craftsman, Hacker or Researcher.
            </p>
          </div>
        </div>

        <p className="text-xs text-slate-500 max-w-md leading-relaxed">
          Scores are heuristic indicators of working habits, not a verdict on a person's ability.
        </p>
      </section>

      {/* Right: ways in */}
      <section className="px-6 sm:px-12 lg:px-16 py-12 lg:py-16 flex items-center">
        <div className="w-full max-w-md mx-auto">
          <div className="mb-8 rounded-xl border border-dna-accent/60 bg-dna-panel p-5">
            <h2 className="font-display text-xl font-bold">Hiring? For recruiters</h2>
            <p className="text-slate-400 text-sm mt-1.5 mb-4">
              Match repositories to a job, check for copied code, send quizzes and see scores.
            </p>
            <Link to="/recruiter" className="btn-primary w-full">I’m a recruiter</Link>
          </div>
          <h2 className="font-display text-2xl font-bold tracking-tight">Get started</h2>
          <p className="text-slate-400 text-sm mt-1.5 mb-7">
            Sign in to analyze your own repositories, including private ones.
          </p>

          <button onClick={handleLogin} className="btn-primary w-full py-3.5">
            <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
              <path d="M12 0C5.37 0 0 5.37 0 12c0 5.31 3.435 9.795 8.205 11.385.6.105.825-.255.825-.57 0-.285-.015-1.23-.015-2.235-3.015.555-3.795-.735-4.035-1.41-.135-.345-.72-1.41-1.23-1.695-.42-.225-1.02-.78-.015-.795.945-.015 1.62.87 1.845 1.23 1.08 1.815 2.805 1.305 3.495.99.105-.78.42-1.305.765-1.605-2.67-.3-5.46-1.335-5.46-5.925 0-1.305.465-2.385 1.23-3.225-.12-.3-.54-1.53.12-3.18 0 0 1.005-.315 3.3 1.23.96-.27 1.98-.405 3-.405s2.04.135 3 .405c2.295-1.56 3.3-1.23 3.3-1.23.66 1.65.24 2.88.12 3.18.765.84 1.23 1.905 1.23 3.225 0 4.605-2.805 5.625-5.475 5.925.435.375.81 1.095.81 2.22 0 1.605-.015 2.895-.015 3.3 0 .315.225.69.825.57A12.02 12.02 0 0 0 24 12c0-6.63-5.37-12-12-12z" />
            </svg>
            Sign in with GitHub
          </button>

          <div className="flex items-center gap-3 my-8 text-xs text-slate-500">
            <div className="flex-1 h-px bg-dna-panelBorder" />
            <span>or analyze a public link, no login</span>
            <div className="flex-1 h-px bg-dna-panelBorder" />
          </div>

          <form onSubmit={handleAnalyzeLink} className="space-y-3">
            <label htmlFor="link" className="block text-sm text-slate-300">
              GitHub profile or repository link
            </label>
            <input
              id="link"
              value={link}
              onChange={(e) => setLink(e.target.value)}
              placeholder="https://github.com/username"
              spellCheck={false}
              className="field"
            />
            <button type="submit" className="btn-quiet w-full py-3">
              Analyze this link
            </button>
            <p className="text-sm text-slate-500 pt-1">
              Checking a list of repositories?{' '}
              <Link to="/analyze/batch" className="text-dna-accentSoft hover:underline underline-offset-4">
                Paste many at once
              </Link>
            </p>
          </form>
        </div>
      </section>
    </div>
  )
}
