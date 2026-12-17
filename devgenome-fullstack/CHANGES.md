# What changed in this version

## 1. Clone / originality detection (backend)
Before: a repo could only be flagged if it was similar to another repo already stored in your own database, so a single
repo (or a copy of something you never analysed) was never flagged. The "author mismatch" check was only a comment.

Now `ProvenanceService` judges a repo on its own, using four signals. One signal is only noted; two together require the
ownership quiz (an owner with zero commits among several other authors counts as two):
- authorship: commits made by someone other than the account that owns the repo
- bulk import: the whole project added in one big commit
- fork: GitHub says it is a fork (now also records and shows the parent repo, e.g. "corp/shop")
- similarity: code overlaps another analysed repo

`CloneDetectionService`: similarity is now the larger of Jaccard and "share of this repo's code found in the other repo",
so a small project copied into a big one is caught. More languages are scanned, vendored folders are skipped.

New columns (created automatically by ddl-auto=update): `fork_parent`, `provenance_notes` on `git_repository`.

## 2. Job matching
Understands a pasted job description, tech names inside phrases, typos and abbreviations, and notebook-only Python repos.
New optional "Job description" box on the recruiter page.

## 3. UI
Repo detail page: "Code Originality Check" shows the signals found for the repo itself.

## 4. Shortlist message (Gmail / LinkedIn)
Shortlisting or rejecting a candidate now only records the decision. A message panel opens with the text (editable) and:
Open in Gmail, Copy message and open LinkedIn (paste the candidate's profile URL), Copy message, Send by server email,
and "I sent it". After the message is sent the candidate shows as "Shortlisted · awaiting next steps".
New column `notified_at` on `job_quiz` (created by ddl-auto=update). New endpoints: `POST /api/recruiter/quiz/{id}/notify`
and `/messaged`; `/decision` takes `notify` (default true, the old behaviour).
LinkedIn cannot be pre-filled with a message, so the message is copied and the profile opens for pasting.

Candidates are now asked for their email ID and LinkedIn profile: in the quiz email, on the apply form, and on the quiz
start page (required there). The LinkedIn link is saved (`candidate_linkedin` column) and pre-fills the shortlist panel.
An email entered on the start page is saved only when the recruiter invited by GitHub username and had no email.

## Files changed
backend: ProvenanceService (new), CloneDetectionService, AnalysisOrchestrationService, GitHubApiClient, GitRepository,
LinkAnalysisService, PublicAnalysisController, JobMatchService, JobMatchController
tests: ProvenanceServiceTest, CloneSimilarityTest (new), JobMatchServiceTest
frontend: RepoDetail.jsx, RecruiterMatch.jsx, api/client.js

## Known limits
- Renamed-variable copies are not normalised yet.
- Copies of repositories that are not in your database and are not GitHub forks are caught only by authorship / bulk-import signals.
