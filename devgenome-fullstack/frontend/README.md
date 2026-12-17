# DevGenome — Frontend

React (Vite) frontend for the DevGenome backend scaffold. Talks to the
Spring Boot API and subscribes to the live analysis-progress WebSocket
channel that the backend's `AnalysisOrchestrationService` pushes to.

## What's wired

- **Login page** → redirects to `/oauth2/authorization/github`
  (Spring Security's OAuth2 login entry point)
- **Dashboard** → calls `GET /api/analysis/user/{userId}/repos` and
  `POST /api/analysis/{repoId}/start`
- **Live progress** → subscribes to `/topic/analysis/{userId}` over
  STOMP/SockJS, matching `WebSocketConfig.java` and
  `AnalysisOrchestrationService.pushProgress(...)` in the backend
- **Radar chart + DNA Card** → render the score fields already present on
  `GitRepository` (consistencyScore, codeQualityScore, testingDisciplineScore,
  refactoringScore, personalityType, careerPathSuggestion)

## Setup

```
npm install
npm run dev
```

Runs on `http://localhost:5173`. The Vite dev server proxies `/api`, `/ws`,
`/oauth2`, and `/login` to `http://localhost:8080` (see `vite.config.js`),
so make sure the Spring Boot backend is running first.

## One thing you still need to wire on the backend

This frontend currently uses a **hardcoded `CURRENT_USER_ID = 1`**
(`src/pages/Dashboard.jsx`) as a placeholder. To make this real:

1. Finish the backend's `OAuth2SuccessHandler` (noted in the backend
   scaffold's README) so a logged-in GitHub user is persisted as an
   `AppUser` row.
2. Add a `GET /api/auth/me` endpoint on the backend returning the
   current session's `AppUser` (id, githubUsername, avatarUrl).
3. On the frontend, call that endpoint on app load (e.g. in `App.jsx`),
   store the returned user id in context or a small state store, and
   replace `CURRENT_USER_ID` in `Dashboard.jsx` with it.
4. Add a redirect: if `/api/auth/me` returns 401 (not logged in), route
   to `/`; if logged in and on `/`, route to `/dashboard`.

## Styling

Tailwind CSS, dark theme by default (`tailwind.config.js` defines the
`dna` color palette used throughout). Swap these values to restyle without
touching component logic.

## Next frontend pieces (not yet built)

- Clone/plagiarism results view (once the backend's JPlag module —
  `service/clone/` — is implemented and exposes an endpoint)
- Commit-activity timeline chart (data already available via
  `CommitRecordRepository`; needs a backend endpoint to expose it)
- Auth-gated route guard (see step 4 above)
