import { useEffect, useRef, useState } from 'react'
import { useParams } from 'react-router-dom'
import { startJobQuiz, submitJobQuiz } from '../api/client'

// Runs the candidate's code in a Web Worker so an endless loop can be stopped.
function runTests(code, tests) {
  const source = `onmessage = ({ data }) => {
    let solve
    try { solve = new Function(data.code + '; return solve')() } catch (e) {}
    postMessage(data.tests.map((args) => {
      try { const out = solve(...args); return out === undefined ? null : JSON.parse(JSON.stringify(out)) }
      catch (e) { return 'Error: ' + e.message }
    }))
  }`
  const url = URL.createObjectURL(new Blob([source], { type: 'text/javascript' }))
  const worker = new Worker(url)
  return new Promise((resolve) => {
    const done = (out) => { clearTimeout(timer); worker.terminate(); URL.revokeObjectURL(url); resolve(out) }
    const timer = setTimeout(() => done([]), 3000)
    worker.onmessage = (e) => done(e.data)
    worker.postMessage({ code, tests })
  })
}

const STARTER = 'function solve(input) {\n  \n}'
const PY_STARTER = 'def solve(*args):\n    pass'

// Java needs typed signatures, chosen by task id.
const JAVA_SIGNATURES = {
  c1: 'int solve(int[] numbers)', c2: 'String solve(String text)', c3: 'String solve(String text)',
  c4: 'int[] solve(int[] numbers, int target)', c5: 'int solve(String text)', c6: 'int[][] solve(int[][] intervals)',
}
const starter = (lang, id) =>
  lang === 'python' ? PY_STARTER
    : lang === 'java' ? `class Solution {\n  static ${JAVA_SIGNATURES[id]} {\n    \n  }\n}`
      : STARTER

export default function JobQuizPage() {
  const { token } = useParams()
  const [quiz, setQuiz] = useState(null)
  const [left, setLeft] = useState(0)
  const [answers, setAnswers] = useState({})
  const [code, setCode] = useState({})
  const [langs, setLangs] = useState({})
  const [output, setOutput] = useState({})
  const [message, setMessage] = useState('')
  const [email, setEmail] = useState('')
  const [linkedin, setLinkedin] = useState('')
  const [finished, setFinished] = useState(false)
  const switches = useRef(0)
  const latest = useRef()
  latest.current = { quiz, answers, code, langs }

  const start = async () => {
    try {
      const data = await startJobQuiz(token, { email: email.trim(), linkedin: linkedin.trim() })
      setLeft(data.secondsLeft)
      setQuiz({ ...data, endsAt: Date.now() + data.secondsLeft * 1000 })
    } catch {
      setMessage('This quiz link is invalid, expired or already used.')
    }
  }

  const submit = async () => {
    const { quiz, answers, code, langs } = latest.current
    setFinished(true)
    setMessage('Submitting…')
    const results = []
    for (const q of quiz.questions.filter((x) => x.tests)) {
      const lang = langs[q.id] ?? 'javascript'
      const src = code[`${q.id}-${lang}`] ?? starter(lang, q.id)
      results.push({ id: q.id, lang, code: src, outputs: lang === 'javascript' ? await runTests(src, q.tests) : [] })
    }
    try {
      await submitJobQuiz(token, { answers, code: results, tabSwitches: switches.current })
      setMessage('Thank you. Your answers were sent to the recruiter.')
    } catch {
      setFinished(false)
      setMessage('Could not submit. Check your connection and try again.')
    }
  }

  useEffect(() => {
    if (!quiz || finished) return
    const tick = setInterval(() => {
      const seconds = Math.max(0, Math.round((quiz.endsAt - Date.now()) / 1000))
      setLeft(seconds)
      if (seconds === 0) { clearInterval(tick); submit() }
    }, 1000)
    const onHide = () => document.hidden && switches.current++
    document.addEventListener('visibilitychange', onHide)
    return () => { clearInterval(tick); document.removeEventListener('visibilitychange', onHide) }
  }, [quiz, finished])

  return (
    <main className="max-w-3xl mx-auto px-5 py-10 space-y-6">
      {!quiz && (
        <>
          <h1 className="font-display text-3xl font-bold">Job quiz</h1>
          <p className="text-slate-400">30 minutes, one attempt. Tab switches are recorded, and your score and code go to the recruiter. <a className="underline" href="/privacy" target="_blank">Privacy note</a></p>
          <p className="text-slate-300 text-sm">Share your email ID and LinkedIn profile so the recruiter can contact you about the next steps.</p>
          <input className="field" type="email" placeholder="Your email ID" aria-label="Email ID" value={email} onChange={(e) => setEmail(e.target.value)} />
          <input className="field" type="url" placeholder="Your LinkedIn profile, like linkedin.com/in/your-name" aria-label="LinkedIn profile" value={linkedin} onChange={(e) => setLinkedin(e.target.value)} />
          <button onClick={start} className="btn-primary" disabled={!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email.trim()) || !/linkedin\.com\/in\//i.test(linkedin)}>Start quiz</button>
        </>
      )}
      {quiz && !finished && (
        <>
          <p className="sticky top-0 bg-dna-panel border border-dna-panelBorder rounded-lg p-3">
            {quiz.role} · {Math.floor(left / 60)}:{String(left % 60).padStart(2, '0')} left
          </p>
          {quiz.questions.map((q, i) => (
            <section key={q.id} className="bg-dna-panel border border-dna-panelBorder rounded-xl p-5 space-y-3">
              <p className="text-xs text-slate-500">Question {i + 1} · {q.level}{q.tests ? ' · Coding' : ''}</p>
              <p>{q.prompt}</p>
              {q.options?.map((o) => (
                <label key={o} className="flex gap-2 text-sm">
                  <input type="radio" name={q.id} checked={answers[q.id] === o} onChange={() => setAnswers({ ...answers, [q.id]: o })} />
                  {o}
                </label>
              ))}
              {q.tests && (
                <>
                  <select className="field" aria-label="Language" value={langs[q.id] ?? 'javascript'}
                    onChange={(e) => setLangs({ ...langs, [q.id]: e.target.value })}>
                    {quiz.languages.map((l) => <option key={l} value={l}>{l}</option>)}
                  </select>
                  <textarea rows={8} spellCheck={false} className="field font-mono !text-[13px]" aria-label="Your code"
                    value={code[`${q.id}-${langs[q.id] ?? 'javascript'}`] ?? starter(langs[q.id], q.id)}
                    onChange={(e) => setCode({ ...code, [`${q.id}-${langs[q.id] ?? 'javascript'}`]: e.target.value })} />
                  {(langs[q.id] ?? 'javascript') === 'javascript' && (
                    <button className="btn-quiet" onClick={async () => {
                      const [out] = await runTests(code[`${q.id}-javascript`] ?? STARTER, q.tests.slice(0, 1))
                      setOutput({ ...output, [q.id]: out === undefined ? 'Timed out' : JSON.stringify(out) })
                    }}>Run first test</button>
                  )}
                  {output[q.id] && <p className="text-xs text-slate-400">solve(...{JSON.stringify(q.tests[0])}) → {output[q.id]}</p>}
                </>
              )}
            </section>
          ))}
          <button onClick={submit} className="btn-primary">Submit quiz</button>
        </>
      )}
      {message && <p role="status" className="text-slate-300">{message}</p>}
    </main>
  )
}
