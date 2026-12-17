import { Link, NavLink } from 'react-router-dom'
import Logo from './Logo'
import api from '../api/client'

const navClass = ({ isActive }) =>
  `text-sm transition-colors ${isActive ? 'text-white' : 'text-slate-400 hover:text-white'}`

export default function Header({ user }) {
  const logOut = () =>
    api.post('/logout')
      .then(() => window.location.assign('/'))
      .catch(() => window.alert('Could not log out. Please try again.'))

  return (
    <header className="border-b border-dna-panelBorder bg-dna-bg/85 backdrop-blur sticky top-0 z-20">
      <div className="max-w-6xl mx-auto px-5 sm:px-8 h-16 flex items-center justify-between gap-6">
        <Link to={user ? '/dashboard' : '/'} className="flex items-center gap-2.5">
          <Logo />
          <span className="font-display font-bold text-lg tracking-tight text-white">DevGenome</span>
        </Link>

        <nav className="flex items-center gap-6 ml-auto">
          {user && (
            <NavLink to="/dashboard" end className={navClass}>
              Dashboard
            </NavLink>
          )}
          <NavLink to="/recruiter" className={navClass}>
            Recruiters
          </NavLink>
          <NavLink to="/analyze" className={navClass}>
            Analyze a link
          </NavLink>
          {!user && (
            <a
              href="/oauth2/authorization/github"
              className="text-sm font-medium border border-dna-panelBorder hover:border-dna-accent/60 rounded-lg px-3.5 py-1.5 text-slate-200 transition-colors"
            >
              Sign in
            </a>
          )}
        </nav>

        {user && (
          <div className="flex items-center gap-2.5 pl-6 border-l border-dna-panelBorder">
            {user.avatarUrl && (
              <img
                src={user.avatarUrl}
                alt=""
                className="w-8 h-8 rounded-full ring-1 ring-dna-panelBorder"
              />
            )}
            <span className="text-sm text-slate-300 hidden sm:inline">{user.githubUsername}</span>
            <button type="button" onClick={logOut} className="text-sm text-slate-400 hover:text-white transition-colors">
              Log out
            </button>
          </div>
        )}
      </div>
    </header>
  )
}
