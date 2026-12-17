import axios from 'axios'

const api = axios.create({
  baseURL: '/api',
  withCredentials: true,
})

export const fetchCurrentUser = () =>
  api.get('/auth/me').then((res) => res.data)

export const fetchUserRepos = (userId) =>
  api.get(`/analysis/user/${userId}/repos`).then((res) => res.data)

export const fetchRepo = (repoId) =>
  api.get(`/analysis/repo/${repoId}`).then((res) => res.data)

export const fetchCommitStats = (repoId) =>
  api.get(`/analysis/repo/${repoId}/commit-stats`).then((res) => res.data)

export const fetchCloneMatches = (repoId) =>
  api.get(`/analysis/repo/${repoId}/clone-matches`).then((res) => res.data)

export const fetchOverallProfile = (userId) =>
  api.get(`/analysis/user/${userId}/overall-profile`).then((res) => res.data)

export const startAnalysis = (repoId, userId) =>
  api.post(`/analysis/${repoId}/start`, null, { params: { userId } }).then((res) => res.data)

export const reportDownloadUrl = (repoId) => `/api/analysis/repo/${repoId}/report.pdf`

export const overallReportDownloadUrl = (userId) => `/api/analysis/user/${userId}/overall-report.pdf`

// publicMode = quiz for a repo analysed by pasted link (no login) -> /api/public/repo/...
const quizBase = (publicMode) => (publicMode ? '/public/repo' : '/analysis/repo')

export const startQuiz = (repoId, publicMode = false) =>
  api.post(`${quizBase(publicMode)}/${repoId}/quiz/start`).then((res) => res.data)

// violation: null | 'TAB_SWITCH' | 'CAMERA_OFF' | 'MIC_OFF' (why the quiz page ended the attempt early)
export const submitQuiz = (repoId, sessionId, answers, tabSwitchDetected, publicMode = false, violation = null) =>
  api
    .post(`${quizBase(publicMode)}/${repoId}/quiz/${sessionId}/submit`, { answers, tabSwitchDetected, violation })
    .then((res) => res.data)

// ---- Link analysis (no login): paste a public GitHub profile/repo URL ----

export const analyzeByLink = (url, force = false) =>
  api.post('/public/analyze', { url, force }).then((res) => res.data)

export const analyzeBatch = (urls, force = false) =>
  api.post('/public/analyze-batch', { urls, force }).then((res) => res.data)

// Repos in a batch belong to different owners, so they are polled by id.
export const fetchReposByIds = (ids) =>
  api.get('/public/repos', { params: { ids: ids.join(',') } }).then((res) => res.data)

export const fetchPublicRepos = (username, ids) =>
  api
    .get(`/public/user/${encodeURIComponent(username)}/repos`, {
      params: ids && ids.length ? { ids: ids.join(',') } : {},
    })
    .then((res) => res.data)

export const fetchPublicOverall = (username) =>
  api.get(`/public/user/${encodeURIComponent(username)}/overall-profile`).then((res) => res.data)

export const publicOverallReportUrl = (username) =>
  `/api/public/user/${encodeURIComponent(username)}/overall-report.pdf`

// ---- Recruiter: which of these analysed repos fit a job role? ----

export const matchJobs = (role, skills, repoIds, description = '') =>
  api.post('/public/job-match', { role, description, skills, repoIds }).then((res) => res.data)

export default api

// Job quiz: recruiter invites and results (sign-in), candidate start/submit (token link)
export const inviteToQuiz = (to, role, skills, repoId, fitScore) =>
  api.post('/recruiter/quiz/invite', { to, role, skills, repoId, fitScore }).then((res) => res.data)
export const fetchQuizResults = () => api.get('/recruiter/quiz/results').then((res) => res.data)
export const startJobQuiz = (token, contact = {}) => api.post(`/public/job-quiz/${token}/start`, contact).then((res) => res.data)
export const submitJobQuiz = (token, payload) =>
  api.post(`/public/job-quiz/${token}/submit`, payload).then((res) => res.data)
export const resendQuiz = (id) => api.post(`/recruiter/quiz/${id}/resend`).then((res) => res.data)
export const cancelQuiz = (id) => api.post(`/recruiter/quiz/${id}/cancel`)
// notify=false: only record the decision; the recruiter sends the message (Gmail, LinkedIn...) themselves
export const decideQuiz = (id, value, notify = true) =>
  api.post(`/recruiter/quiz/${id}/decision`, null, { params: { value, notify } }).then((res) => res.data)
export const notifyCandidate = (id) => api.post(`/recruiter/quiz/${id}/notify`).then((res) => res.data)
export const markMessaged = (id) => api.post(`/recruiter/quiz/${id}/messaged`)
export const createApplyLink = (role, skills) =>
  api.post('/recruiter/quiz/job', { role, skills }).then((res) => res.data)
export const fetchJob = (token) => api.get(`/public/apply/${token}`).then((res) => res.data)
export const applyToJob = (token, payload) => api.post(`/public/apply/${token}`, payload).then((res) => res.data)
export const compareRepos = (repo, original) =>
  api.post('/recruiter/compare', { repo, original }).then((res) => res.data)
export const deleteQuiz = (id) => api.post(`/recruiter/quiz/${id}/delete`)
api.interceptors.response.use(undefined, (error) => {
  if (error.response?.status === 403 && error.config?.url?.startsWith('/recruiter')) {
    window.location.assign('/access')
  }
  return Promise.reject(error)
})
export const fetchAccess = () => api.get('/access/me').then((res) => res.data)
export const requestAccess = (company) => api.post('/access/request', { company })
export const fetchAccessRequests = () => api.get('/access/requests').then((res) => res.data)
export const decideAccess = (id, approve) => api.post(`/access/requests/${id}`, { approve })
