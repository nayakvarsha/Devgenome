import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'

/** Path of the public (no-login) quiz page for a repo analysed from a pasted link. */
export const quizPath = (repoId) => `/analyze/quiz/${repoId}`

// Remember which repos already opened the quiz by themselves, so "Back" from the quiz page
// does not bounce the person straight into it again.
const AUTO_OPENED_KEY = 'devgenome.quizAutoOpened'
const wasAutoOpened = (id) => {
  try {
    return JSON.parse(sessionStorage.getItem(AUTO_OPENED_KEY) || '[]').includes(id)
  } catch {
    return false
  }
}
const markAutoOpened = (id) => {
  try {
    const ids = JSON.parse(sessionStorage.getItem(AUTO_OPENED_KEY) || '[]')
    sessionStorage.setItem(AUTO_OPENED_KEY, JSON.stringify([...ids, id]))
  } catch {
    /* storage unavailable: the reminder dialog still works */
  }
}

function statusLine(repo) {
  if (repo.ownershipVerificationStatus === 'FAILED') return 'Your last attempt was not passed — you can retake the quiz.'
  if (repo.ownershipVerificationStatus === 'FLAGGED_TAB_SWITCH')
    return 'Your last attempt ended because the tab was switched — you can retake the quiz.'
  if (repo.ownershipVerificationStatus === 'FLAGGED_PROCTORING')
    return 'Your last attempt ended because the camera or microphone was turned off — you can retake the quiz.'
  return 'You have to attempt a short quiz about this repository to confirm you know its code.'
}

/**
 * Shown when pasted-link repositories are flagged (fork, high code similarity with another repo,
 * or unusual commit history). A single flagged repo also pops a modal; several get a banner only,
 * so a 100-repo profile doesn't open 100 dialogs.
 */
export default function QuizReminder({ repos }) {
  const navigate = useNavigate()
  const [dismissedModal, setDismissedModal] = useState(false)

  const pending = repos.filter((r) => r.done && r.quizRequired)
  const single = pending.length === 1 ? pending[0] : null
  const allDone = repos.length > 0 && repos.every((r) => r.done)

  // A repo that has just been identified as copied opens its quiz page by itself. Only for a
  // single flagged repo that has never been attempted, and only once the whole analysis has
  // finished (leaving earlier would cut off a profile that is still being analyzed). With several
  // flagged repos we show the banner instead of opening dozens of quiz pages.
  useEffect(() => {
    if (single && allDone && single.ownershipVerificationStatus === 'PENDING' && !wasAutoOpened(single.id)) {
      markAutoOpened(single.id)
      navigate(quizPath(single.id))
    }
  }, [single, allDone, navigate])

  if (pending.length === 0) return null

  return (
    <>
      <div className="mt-8 bg-amber-950/30 border border-amber-700/40 rounded-xl p-4" role="alert">
        <p className="text-amber-400 font-medium text-sm">
          ⚠ {single ? 'Quiz required' : `${pending.length} repositories need a quiz`}
        </p>
        {single ? (
          <>
            <p className="text-sm text-amber-200/80 mt-1">
              <span className="font-medium text-amber-200">{single.fullName}</span> was flagged because{' '}
              {single.quizReason || 'it needs ownership verification'}. {statusLine(single)}
            </p>
            <Link
              to={quizPath(single.id)}
              className="inline-block mt-3 bg-amber-500/20 hover:bg-amber-500/30 text-amber-300 transition-colors rounded-lg px-4 py-2 text-sm font-medium"
            >
              Take the quiz
            </Link>
          </>
        ) : (
          <>
            <p className="text-sm text-amber-200/80 mt-1">
              These repositories look copied (forked, matching another repository, or unusual commit history).
              Attempt the quiz for each one to confirm ownership.
            </p>
            <ul className="mt-3 space-y-2">
              {pending.slice(0, 8).map((r) => (
                <li key={r.id} className="flex items-center justify-between gap-3 text-sm">
                  <span className="min-w-0 truncate text-amber-100">{r.fullName}</span>
                  <Link
                    to={quizPath(r.id)}
                    className="shrink-0 bg-amber-500/20 hover:bg-amber-500/30 text-amber-300 transition-colors rounded-lg px-3 py-1.5 text-xs font-medium"
                  >
                    Take quiz
                  </Link>
                </li>
              ))}
            </ul>
            {pending.length > 8 && (
              <p className="text-xs text-amber-200/60 mt-2">
                …and {pending.length - 8} more — use the “Take quiz” link in the repository list.
              </p>
            )}
          </>
        )}
      </div>

      {single && !dismissedModal && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4"
          role="dialog"
          aria-modal="true"
          aria-labelledby="quiz-reminder-title"
        >
          <div className="bg-dna-panel border border-amber-700/50 rounded-2xl p-6 max-w-md w-full">
            <h2 id="quiz-reminder-title" className="text-lg font-bold text-amber-300">
              You have to attempt a quiz
            </h2>
            <p className="text-sm text-slate-300 mt-2">
              <span className="font-medium text-white">{single.fullName}</span> was flagged because{' '}
              {single.quizReason || 'it needs ownership verification'}.
            </p>
            <p className="text-sm text-slate-400 mt-2">
              The questions are built from the repository’s real files and functions. You’ll need your
              camera and microphone on, and switching tabs or turning either off fails the quiz.
            </p>
            <div className="flex justify-end gap-2 mt-5">
              <button onClick={() => setDismissedModal(true)} className="btn-quiet">
                Remind me later
              </button>
              <button onClick={() => navigate(quizPath(single.id))} className="btn-primary !py-2">
                Start quiz
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  )
}
