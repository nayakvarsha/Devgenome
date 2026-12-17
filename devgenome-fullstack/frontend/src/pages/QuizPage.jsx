import { useEffect, useRef, useState } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { startQuiz, submitQuiz } from '../api/client'
import Header from '../components/Header'
import ProctorPanel from '../components/ProctorPanel'
import useProctoring from '../lib/useProctoring'

// What to tell the person when the quiz page ended the attempt early.
const VIOLATION_TITLES = {
  TAB_SWITCH: 'Verification Failed — Tab Switch Detected',
  CAMERA_OFF: 'Verification Failed — Camera Turned Off',
  MIC_OFF: 'Verification Failed — Microphone Turned Off',
}

const prevent = (e) => e.preventDefault()

export default function QuizPage({ user, publicMode = false }) {
  const { repoId } = useParams()
  const navigate = useNavigate()

  // intro -> starting -> active -> submitting -> result   (error can happen from starting/submitting)
  const [status, setStatus] = useState('intro')
  const [quizSessionId, setQuizSessionId] = useState(null)
  const [questions, setQuestions] = useState([])
  const [timeLeft, setTimeLeft] = useState(0)
  const [answers, setAnswers] = useState({}) // { questionId: optionIndex }
  const [result, setResult] = useState(null)
  const [violation, setViolation] = useState(null)
  const [timedOut, setTimedOut] = useState(false)
  const [errorMsg, setErrorMsg] = useState('')

  const answersRef = useRef(answers)
  answersRef.current = answers
  const submittedRef = useRef(false)
  const submitRef = useRef(null)

  const quizRunning = status === 'active'

  // Camera + microphone: must be switched on before the quiz starts and stay on until it ends.
  const proctor = useProctoring({
    monitoring: quizRunning,
    onViolation: (code) => submitRef.current?.(code),
  })

  const beginQuiz = async () => {
    setStatus('starting')
    try {
      const data = await startQuiz(repoId, publicMode)
      setQuizSessionId(data.quizSessionId)
      setQuestions(data.questions)
      setTimeLeft(data.timeLimitSeconds)
      setStatus('active')
    } catch (err) {
      const code = err.response?.status
      setErrorMsg(
        code === 409
          ? 'No quiz is needed for this repository right now (it is not flagged, or it is already verified).'
          : code === 400
          ? 'The repository files are no longer on the server. Go back, analyze the link again, then retry the quiz.'
          : code === 429
          ? 'Too many quiz attempts from your network. Please wait a few minutes and try again.'
          : 'Could not generate a quiz for this repository — it may not have enough code to build questions from.'
      )
      proctor.stop()
      setStatus('error')
    }
  }

  const handleSubmit = async (reason = null, ranOutOfTime = false) => {
    if (submittedRef.current) return
    submittedRef.current = true
    setViolation(reason)
    setTimedOut(ranOutOfTime)
    setStatus('submitting')

    const answerList = Object.entries(answersRef.current).map(([questionId, selectedOptionIndex]) => ({
      questionId: Number(questionId),
      selectedOptionIndex,
    }))

    try {
      const data = await submitQuiz(repoId, quizSessionId, answerList, reason === 'TAB_SWITCH', publicMode, reason)
      setResult(data)
      setStatus('result')
    } catch {
      setErrorMsg('Something went wrong submitting your answers.')
      setStatus('error')
    } finally {
      proctor.stop() // camera and mic go off as soon as the quiz is over
    }
  }
  submitRef.current = handleSubmit

  // Countdown timer
  useEffect(() => {
    if (!quizRunning) return
    if (timeLeft <= 0) {
      handleSubmit(null, true)
      return
    }
    const timer = setTimeout(() => setTimeLeft((t) => t - 1), 1000)
    return () => clearTimeout(timer)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [quizRunning, timeLeft])

  // Tab-switch / window-blur detection: ends the quiz immediately as a violation.
  useEffect(() => {
    if (!quizRunning) return
    const onViolation = () => submitRef.current?.('TAB_SWITCH')
    const onVisibility = () => {
      if (document.hidden) onViolation()
    }
    document.addEventListener('visibilitychange', onVisibility)
    window.addEventListener('blur', onViolation)
    // Reloading or closing mid-quiz would lose the attempt, so ask first.
    const onBeforeUnload = (e) => {
      e.preventDefault()
      e.returnValue = ''
    }
    window.addEventListener('beforeunload', onBeforeUnload)
    return () => {
      document.removeEventListener('visibilitychange', onVisibility)
      window.removeEventListener('blur', onViolation)
      window.removeEventListener('beforeunload', onBeforeUnload)
    }
  }, [quizRunning])

  const selectAnswer = (questionId, optionIndex) => {
    setAnswers((prev) => ({ ...prev, [questionId]: optionIndex }))
  }

  // Where "back" goes: signed-in dashboard page, or the public analyzer (history -1 keeps the ?url=)
  const goBack = () => (publicMode ? navigate(-1) : navigate(`/dashboard/repo/${repoId}`))

  const minutes = Math.floor(timeLeft / 60)
  const seconds = timeLeft % 60
  const deviceReady = !!proctor.stream

  const resultTitle = () => {
    if (violation && VIOLATION_TITLES[violation]) return VIOLATION_TITLES[violation]
    if (result.passed) return 'Ownership Verified'
    return timedOut ? 'Verification Failed — Time Ran Out' : 'Verification Failed'
  }

  return (
    <div className="min-h-screen">
      <Header user={user} />
      <main className="max-w-2xl mx-auto p-8 pb-44">
        {/* ---- 1. Before the quiz: rules, then camera + mic check ---- */}
        {(status === 'intro' || status === 'starting') && (
          <div>
            <h1 className="text-2xl font-bold tracking-tight">Ownership Verification</h1>
            <p className="text-slate-400 mt-2">
              This repository was flagged as possibly copied. Answer a short quiz about its code to confirm
              the work is yours.
            </p>

            <ul className="mt-6 space-y-2.5 text-sm text-slate-300">
              <li className="flex gap-3">
                <span className="text-dna-accentSoft" aria-hidden="true">1</span>
                Your <strong className="text-white">camera and microphone must be on</strong> for the whole quiz.
                Turning either off ends it.
              </li>
              <li className="flex gap-3">
                <span className="text-dna-accentSoft" aria-hidden="true">2</span>
                <span>
                  <strong className="text-white">Do not switch tabs</strong>, minimize the window or open another
                  app. That ends the quiz immediately.
                </span>
              </li>
              <li className="flex gap-3">
                <span className="text-dna-accentSoft" aria-hidden="true">3</span>
                The quiz is <strong className="text-white">timed</strong>. The clock starts when you press Start.
              </li>
              <li className="flex gap-3">
                <span className="text-dna-accentSoft" aria-hidden="true">4</span>
                Every question comes from <strong className="text-white">this repository’s own files and functions</strong>.
              </li>
            </ul>

            <p className="mt-5 text-xs text-slate-500">
              Privacy: your camera and microphone stay in your browser. Nothing is recorded or uploaded; the page
              only checks that both stay switched on.
            </p>

            <div className="mt-6 flex flex-col sm:flex-row sm:items-start gap-5">
              {deviceReady && <ProctorPanel stream={proctor.stream} micLevel={proctor.micLevel} />}

              <div className="flex-1">
                {proctor.error && (
                  <p role="alert" className="text-sm text-red-400 mb-3">
                    {proctor.error}
                  </p>
                )}

                {!deviceReady ? (
                  <button onClick={proctor.request} disabled={proctor.requesting} className="btn-primary">
                    {proctor.requesting ? 'Waiting for permission…' : 'Turn on camera and microphone'}
                  </button>
                ) : (
                  <>
                    <p className="text-sm text-emerald-400 mb-3">
                      Camera and microphone are working. Speak or tap your desk to see the mic bar move.
                    </p>
                    <button onClick={beginQuiz} disabled={status === 'starting'} className="btn-primary">
                      {status === 'starting' ? 'Preparing your quiz…' : 'Start quiz'}
                    </button>
                  </>
                )}

                <div>
                  <button onClick={goBack} className="mt-4 text-sm text-slate-400 hover:text-white underline">
                    Not now, go back
                  </button>
                </div>
              </div>
            </div>
          </div>
        )}

        {status === 'error' && (
          <div>
            <p className="text-red-400 mb-4">{errorMsg}</p>
            <button onClick={goBack} className="text-dna-accent underline">
              Back to repository
            </button>
          </div>
        )}

        {/* ---- 2. The quiz ---- */}
        {(status === 'active' || status === 'submitting') && (
          <div onCopy={prevent} onCut={prevent} onPaste={prevent} onContextMenu={prevent}>
            <div className="flex items-center justify-between mb-2">
              <h1 className="text-xl font-bold tracking-tight">Ownership Verification</h1>
              <div
                className={`text-lg font-mono font-bold px-3 py-1 rounded-lg ${
                  timeLeft <= 30 ? 'bg-red-500/20 text-red-400' : 'bg-dna-panel text-dna-accent'
                }`}
              >
                {minutes}:{seconds.toString().padStart(2, '0')}
              </div>
            </div>
            <div className="bg-amber-950/30 border border-amber-700/40 rounded-lg p-3 mb-6 text-sm text-amber-200/80">
              ⚠ Keep your camera and microphone on, and do not switch tabs, minimize this window or open another
              application. Doing either ends the quiz immediately and fails verification, regardless of score.
            </div>

            <div className="space-y-5">
              {questions.map((q, qi) => (
                <div key={q.id} className="bg-dna-panel border border-dna-panelBorder rounded-xl p-4">
                  <p className="font-medium mb-3">
                    {qi + 1}. {q.prompt}
                  </p>
                  <div className="space-y-2">
                    {q.options.map((opt, oi) => (
                      <button
                        key={oi}
                        onClick={() => selectAnswer(q.id, oi)}
                        disabled={status === 'submitting'}
                        className={`w-full text-left px-4 py-2 rounded-lg border transition-colors font-mono text-sm ${
                          answers[q.id] === oi
                            ? 'border-dna-accent bg-dna-accent/10 text-dna-accent'
                            : 'border-dna-panelBorder hover:border-gray-500'
                        }`}
                      >
                        {opt}
                      </button>
                    ))}
                  </div>
                </div>
              ))}
            </div>

            <button
              onClick={() => handleSubmit(null)}
              disabled={status === 'submitting'}
              className="w-full mt-6 bg-dna-accent hover:bg-dna-accentDark disabled:opacity-50 transition-colors rounded-xl py-3 font-semibold"
            >
              {status === 'submitting' ? 'Submitting...' : 'Submit Answers'}
            </button>
          </div>
        )}

        {/* ---- 3. Result ---- */}
        {status === 'result' && result && (
          <div className="text-center py-10">
            <div className={`text-4xl mb-4 ${result.passed ? 'text-emerald-400' : 'text-red-400'}`}>
              {result.passed ? '✓' : '✕'}
            </div>
            <h1 className="text-2xl font-bold mb-2">{resultTitle()}</h1>
            <p className="text-gray-400 mb-6">
              {result.correctCount} of {result.totalQuestions} correct ({result.score}%)
            </p>
            <button
              onClick={goBack}
              className="bg-dna-panel border border-dna-panelBorder hover:border-dna-accent/50 transition-colors rounded-lg px-5 py-2.5 text-sm font-medium inline-block"
            >
              Back to {publicMode ? 'analysis' : 'repository'}
            </button>
          </div>
        )}
      </main>

      {/* Live camera + mic indicator stays visible while the quiz runs */}
      {(status === 'active' || status === 'submitting') && proctor.stream && (
        <div className="fixed bottom-4 right-4 z-30">
          <ProctorPanel stream={proctor.stream} micLevel={proctor.micLevel} compact />
        </div>
      )}
    </div>
  )
}
