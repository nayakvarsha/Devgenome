# DevGenome — Full-Stack Scaffold

Two independent projects, meant to run side by side:

- `backend/` — Spring Boot (Java 17, Maven). See backend/README.md.
- `frontend/` — React + Vite. See frontend/README.md.

## Quick start

1. Start PostgreSQL, create the `devgenome` database.
2. Register a GitHub OAuth App (callback: http://localhost:8080/login/oauth2/code/github).
3. In `backend/`: set the environment variables from backend/README.md, then `mvn spring-boot:run`.
4. In `frontend/`: `npm install && npm run dev`.
5. Visit http://localhost:5173 — click "Sign in with GitHub".

## Analyze a GitHub link (no login)

Besides "Sign in with GitHub", you can paste a **public** profile or repo link
on the login page (or at `/analyze`) and get the same Developer DNA analysis:

| You paste | What happens |
|---|---|
| `https://github.com/octocat` or just `octocat` | Analyzes up to 100 most recently pushed original repos (forks/empty/over-1 GB skipped) + an overall DNA profile and PDF |
| `https://github.com/octocat/Hello-World` | Analyzes that one repo |

- Private repos can't be analyzed from a link — that still needs "Sign in with GitHub".
- Optional: `export GITHUB_API_TOKEN=...` (a token with **no scopes**) raises GitHub's read limit
  from 60 to 5000 requests/hour. Without it, heavy use may show a "rate limit reached" message.
- Tunables in `application.yml`: `devgenome.link-analysis` (max repos = 100, max repo size = 1 GB, cache hours) and
  `devgenome.analysis` (how many repos are cloned at once, default 4; the rest queue).
- A 100-repo profile can need up to ~100 GB of free disk in `CLONE_WORKSPACE` in the worst case, and a 1 GB repo with
  long history needs a generous JVM heap (e.g. `-Xmx4g`). Lower `max-repo-size-kb` if the server is small.
- Results are cached for 6 hours per repo; "Re-analyze" forces a fresh run.
- The public endpoint is rate-limited (10 analyses / 10 min per client address). Behind a reverse
  proxy, set `server.forward-headers-strategy: native` so the real client IP is used.

## Analyze many repositories at once

Open **Analyze a link → Many repositories** (`/analyze/batch`) and paste up to 200 repository links, one per line
(full URLs, `owner/repo` or `git@` links; the repos can belong to different people). Each is analyzed and scored
separately. Bad, private, empty or over-1 GB links are listed with a reason instead of failing the batch.

- Backend: `POST /api/public/analyze-batch` and `GET /api/public/repos?ids=...`. Limit: `devgenome.link-analysis.max-batch-links`.
- **Set `GITHUB_API_TOKEN`.** Each link costs one GitHub API call, and unauthenticated access allows only 60 per hour.
- Batches are rate-limited to 5 per 10 minutes per client address.
- Repos are analyzed 4 at a time (`devgenome.analysis.concurrency`), so a 100-repo batch takes a while; results appear as they finish.

## What's real vs. what's next

Both READMEs list exactly what's wired and what's stubbed. The single
biggest next step, blocking a fully working login-to-dashboard flow, is
the backend's `OAuth2SuccessHandler` (persists the logged-in user) plus a
`GET /api/auth/me` endpoint the frontend can call instead of its current
hardcoded `CURRENT_USER_ID` placeholder.

## Ownership quiz for copied repositories

A repository pasted into **Analyze a link** (or the batch page) is flagged and must be verified with a quiz when any of these is true:

- GitHub reports it as a **fork** of another repository
- its code is **≥ 60% similar** to another analyzed repository (`CloneDetectionService.QUIZ_TRIGGER_SIMILARITY`)
- its commit history looks unusual (very few commits for its size)

Flagged repos show a "You have to attempt a quiz" reminder (a dialog for a single repo, a banner for several) and a
"Quiz required — take quiz" link in the repository list. The quiz is built from the repo's real files and functions
("which function exists here?", "which file exists here?", "in which file is function X defined?").
Forks and high-similarity repos get the strict version: more questions and an 80% pass mark. Quiz endpoints:
`/api/public/repo/{id}/quiz/...` (no login) and `/api/analysis/repo/{id}/quiz/...` (signed in).

**The quiz page is proctored.** When a single repo is identified as copied, its quiz page opens automatically
(several flagged repos get the banner instead). Before the quiz starts the person must turn on their **camera and
microphone** (live preview and mic-level bar). The quiz is timed, and the attempt ends and fails verification if:

- the tab or window is switched (status `FLAGGED_TAB_SWITCH`),
- the camera or microphone is turned off or stops for a few seconds (status `FLAGGED_PROCTORING`, reason `CAMERA_OFF` / `MIC_OFF`),
- or time runs out (status `FAILED`).

Notes: the camera/mic stream **never leaves the browser** (nothing is recorded or uploaded); the page only checks both
stay on. These are client-side deterrents, not tamper-proof proctoring. Browsers only allow camera/mic on **https or
`localhost`**. The violation reason is stored in `quiz_sessions.violation_reason`. Code: `frontend/src/pages/QuizPage.jsx`,
`frontend/src/lib/useProctoring.js`, `QuizController.submitQuiz`.

## Recruiter job matching

Open **Analyze a link -> For recruiters** (`/recruiter`). Enter the job role (e.g. `Java developer`), optional required
skills (e.g. `Spring Boot, PostgreSQL`) and paste the candidate repositories (up to 50, one per line). Each repo is
analyzed, then only the repositories **related to the job** are listed, best match first; the rest are collapsed
under "Not related to this role".

- Backend: `POST /api/public/job-match` with `{ role, skills, repoIds }` (repos are analyzed through the existing
  `POST /api/public/analyze-batch`). Logic: `service/jobmatch/JobMatchService`, tests in `JobMatchServiceTest`.
- **Job fit = 65% relevance + 35% quality.** Relevance = how much of the role's languages, technologies and the
  required skills the repo uses (detected from file extensions and `pom.xml` / `build.gradle` / `package.json` /
  `requirements.txt`, saved in `repositories.detected_technologies`). Quality = code quality 35%, testing 25%,
  consistency 20%, refactoring 20%.
- A repo that looks copied and has not passed the ownership quiz is scaled to 60% of its score and labelled
  "Possibly copied", so it never looks like verified work.
- Built-in role profiles: Java, Python, JavaScript/Node, Frontend, Backend, Full-stack, Data/ML, DevOps, Android/mobile,
  .NET. Any other title (e.g. "Rust developer") falls back to the technologies named in the title.
- Repos analyzed before this update have no technology list yet (only their main language is used). Use **Re-analyze** to
  fill it in.
