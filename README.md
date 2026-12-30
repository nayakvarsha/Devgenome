# DevGenome

DevGenome analyzes public GitHub repositories and builds a **developer profile** from them: scores for coding habits, a developer type, a suggested career path, and signals about whether the code is the person's own work.

Paste a profile link, a repository link, or many links. DevGenome clones the code, reads the commit history, and shows the result on a dashboard with a radar chart.

## Features

- **Three ways to analyze:** a single repository, a whole profile (up to 100 original repositories), or a batch of up to 200 links.
- **Four scores (0-100):** consistency, code quality, testing and refactoring.
- **Developer type:** Architect, Craftsman, Researcher or Hacker.
- **Career path:** Backend, Frontend, Full-Stack, DevOps or Data Engineering, based on the tools found.
- **Clone detection:** compares code against repositories already analyzed.
- **Ownership checks:** flags forks, unusual commit history and heavily similar code, then requires a proctored quiz.
- **Recruiter tools:** job matching, candidate comparison and a two-repository copy check.
- **Live progress** over WebSocket and **PDF reports**.

## Tech stack

| Part | Technology |
|---|---|
| Backend | Java 17, Spring Boot, Spring Security, JPA |
| Database | PostgreSQL |
| Frontend | React, Vite, Tailwind CSS |
| Git handling | JGit, GitHub API |
| Login | GitHub OAuth2 |
| Live updates | WebSocket |

## How scoring works

| Signal | How it is measured |
|---|---|
| Consistency | Regularity of gaps between commits, and length of history |
| Code quality | Comment density, long lines and long functions |
| Testing | Share of files that are test files (35% or more scores 100) |
| Refactoring | Share of commit messages mentioning refactoring (15% or more scores 100) |

These are heuristics based on file text and commit messages. Code is not run, so scores show habits, not whether the code works.

## How clone detection works

1. Comments and strings are removed and the code is split into tokens.
2. Variable names and numbers are replaced with placeholders, so renaming does not hide copying.
3. Every run of 20 tokens is hashed into a fingerprint.
4. Fingerprints are compared using Jaccard similarity and containment.

A match of **30% or more** is reported. **60% or more** requires an ownership quiz.

## Getting started

### Requirements

- Java 17 and Maven
- Node.js 18 or newer
- PostgreSQL
- A GitHub OAuth App (callback URL `http://localhost:8080/login/oauth2/code/github`)

### 1. Database

```bash
createdb devgenome
```

### 2. Backend

```bash
cd backend
export GITHUB_CLIENT_ID=your_client_id
export GITHUB_CLIENT_SECRET=your_client_secret
export DB_USERNAME=postgres
export DB_PASSWORD=postgres
export GITHUB_API_TOKEN=your_token   # optional, no scopes needed
mvn spring-boot:run
```

You can also put private settings in `backend/mail.properties`, which Git ignores. The server runs on port 8080.

### 3. Frontend

```bash
cd frontend
npm install
npm run dev
```

Open http://localhost:5173.

## Configuration

| Variable | Purpose | Default |
|---|---|---|
| `GITHUB_CLIENT_ID` / `GITHUB_CLIENT_SECRET` | GitHub login | required |
| `GITHUB_API_TOKEN` | Raises the GitHub read limit from 60 to 5000 requests per hour | none |
| `DB_USERNAME` / `DB_PASSWORD` | Database login | `postgres` |
| `CLONE_WORKSPACE` | Folder for cloned repositories | `/tmp/devgenome-clones` |
| `GITHUB_WEBHOOK_SECRET` | Verifies push webhooks | `changeme` |
| `ADMINS` / `RECRUITERS` | Users with extra access | none |
| `APP_URL` | Frontend address | `http://localhost:5173` |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | Sending email | none |

Other limits, such as the maximum repositories per profile and cache time, are in `backend/src/main/resources/application.yml`.

## Project structure

```
devgenome/
├── backend/    Spring Boot API, analysis services, quiz bank
└── frontend/   React app (pages, charts, quiz and proctoring)
```

## API overview

| Endpoint | Purpose |
|---|---|
| `POST /api/public/analyze` | Analyze a profile or repository link |
| `POST /api/public/analyze-batch` | Analyze many links |
| `GET /api/public/repos?ids=...` | Fetch analysis results |
| `POST /api/public/job-match` | Match repositories to a job |
| `POST /api/recruiter/compare` | Compare two repositories for copying |
| `GET /api/analysis/repo/{id}/report.pdf` | Download a repository report |

## Limitations

- Similarity only covers repositories already analyzed or pasted in. It does not search all of GitHub.
- Clone detection reads Java, Python, JavaScript and TypeScript, among others, plus R and Julia. Code quality and testing scores do not yet cover R or Julia.
- A result of "no match" means nothing similar was found, not that the code is original.
- Ownership flags are warning signs. Organization repositories or imported projects can trigger false alarms.
- The quiz camera and microphone checks run in the browser and can be bypassed. Nothing is recorded or uploaded.
- Private repositories need GitHub sign-in.

## Future work

- Add R and Julia to the quality and testing scores.
- Add a fingerprint index for faster similarity search.
- Finish saving the signed-in user after GitHub login.

## License

Add your license here.
