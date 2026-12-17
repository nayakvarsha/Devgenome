# DevGenome — Backend Scaffold (Phases 0–2)

Working Spring Boot skeleton covering:

- GitHub OAuth2 login (Spring Security)
- GitHub API client with ETag-based conditional caching
- JGit-based repo cloning + full commit history extraction
- Consistency score + suspicious-commit-pattern detection
- WebSocket infrastructure for real-time analysis progress
- GitHub webhook endpoint (HMAC-verified) for push-triggered re-analysis
- JavaParser-based AST/import extraction (feeds career-path + refactoring signals)
- Rule-based personality + career-path classifier

## What's stubbed / left for you to extend

- `JGitService.countLinesInTree()` — currently returns 0; implement a
  TreeWalk-based blob line counter for accurate "huge first commit" detection.
- PMD/Checkstyle integration (Phase 4) — not wired yet.
- JPlag integration (Phase 9) — not wired yet; `service/clone/` package is
  empty and ready for it.
- LLM hint service (Phase 10) — not included; add a `WebClient`-based call
  to Claude/Gemini's REST API in a new `service/llm/` package.
- React frontend — not included in this scaffold; connect to:
  - `GET /api/analysis/user/{userId}/repos`
  - `POST /api/analysis/{repoId}/start?userId={userId}`
  - WebSocket: `/ws` (SockJS), subscribe to `/topic/analysis/{userId}`

## Setup

1. **PostgreSQL**: create a database named `devgenome`.
   ```
   createdb devgenome
   ```

2. **GitHub OAuth App**: register one at
   https://github.com/settings/developers
   - Authorization callback URL: `http://localhost:8080/login/oauth2/code/github`
   - Note the Client ID and Client Secret.

3. **Environment variables** (or edit `application.yml` directly):
   ```
   export GITHUB_CLIENT_ID=your_client_id
   export GITHUB_CLIENT_SECRET=your_client_secret
   export DB_USERNAME=postgres
   export DB_PASSWORD=postgres
   export GITHUB_WEBHOOK_SECRET=some_random_secret
   export CLONE_WORKSPACE=/tmp/devgenome-clones
   ```

4. **Run**:
   ```
   mvn spring-boot:run
   ```

5. **Test OAuth login**: visit `http://localhost:8080/oauth2/authorization/github`

6. **Webhook testing (for real-time re-analysis)**: use ngrok to expose your
   local server, then register the ngrok URL + `/api/webhooks/github` as a
   webhook on a test repo in GitHub, with content type `application/json`
   and the same secret as `GITHUB_WEBHOOK_SECRET`.

## Note on the OAuth2 success handler

This scaffold wires Spring Security's OAuth2 login but does not yet include
the `OAuth2SuccessHandler` that persists the logged-in GitHub user into the
`AppUser` table and fetches their repos on first login — add a
`@Component` implementing `AuthenticationSuccessHandler`, call
`GitHubApiClient.fetchUserRepos(...)`, and save the resulting `AppUser` and
`GitRepository` rows. This was left out of the scaffold since it's a good
next piece to build yourself with the pieces already provided.
