package com.devgenome.service;

import com.devgenome.entity.AppUser;
import com.devgenome.entity.GitRepository;
import com.devgenome.repository.AppUserRepository;
import com.devgenome.repository.GitRepositoryRepository;
import com.devgenome.service.github.GitHubApiClient;
import com.devgenome.util.GitHubUrlParser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * "Analyze a GitHub link" — no login, no password, no OAuth token.
 *
 * Takes a profile or repository URL, reads the PUBLIC data from GitHub's API,
 * creates (or reuses) the matching AppUser/GitRepository rows, and hands each
 * repository to the existing AnalysisOrchestrationService — so link analysis
 * produces exactly the same scores, DNA type and career path as the login flow.
 *
 * Deliberately NOT @Transactional: the async analysis job loads each repo by id
 * on another thread, so our saves must already be committed when it starts.
 */
@Service
public class LinkAnalysisService {

    public record Result(
            Long userId,
            String username,
            String avatarUrl,
            boolean singleRepo,
            List<Long> repoIds,
            List<String> notes
    ) {}

    private final GitHubApiClient gitHubApiClient;
    private final AppUserRepository appUserRepository;
    private final GitRepositoryRepository gitRepositoryRepository;
    private final AnalysisOrchestrationService analysisOrchestrationService;

    /** A profile link analyses at most this many repos (most recently pushed first). */
    @Value("${devgenome.link-analysis.max-repos:100}")
    private int maxRepos;

    /** Repos bigger than this (GitHub-reported size, KB) are skipped to protect the server. */
    @Value("${devgenome.link-analysis.max-repo-size-kb:1048576}")
    private long maxRepoSizeKb;

    /** A repo analysed more recently than this is served from the database, not re-cloned. */
    @Value("${devgenome.link-analysis.cache-hours:6}")
    private long cacheHours;

    /** Most repository links accepted in one batch request. */
    @Value("${devgenome.link-analysis.max-batch-links:200}")
    private int maxBatchLinks;

    public record Failure(String input, String reason) {}

    public record BatchResult(int requested, List<Long> repoIds, List<Failure> failed, List<String> notes) {}

    private record Queued(Long repoId, Long userId) {}

    private record Fetched(String input, GitHubApiClient.PublicRepo repo, String error) {}

    public LinkAnalysisService(GitHubApiClient gitHubApiClient,
                               AppUserRepository appUserRepository,
                               GitRepositoryRepository gitRepositoryRepository,
                               AnalysisOrchestrationService analysisOrchestrationService) {
        this.gitHubApiClient = gitHubApiClient;
        this.appUserRepository = appUserRepository;
        this.gitRepositoryRepository = gitRepositoryRepository;
        this.analysisOrchestrationService = analysisOrchestrationService;
    }

    /** @throws IllegalArgumentException for a malformed link (mapped to HTTP 400 by the controller). */
    public Result analyze(String rawUrl, boolean force) {
        GitHubUrlParser.Target target = GitHubUrlParser.parse(rawUrl);
        List<String> notes = new ArrayList<>();

        GitHubApiClient.PublicUser ghUser = gitHubApiClient.fetchPublicUser(target.owner());
        AppUser appUser = findOrCreateUser(ghUser);

        List<GitHubApiClient.PublicRepo> chosen = new ArrayList<>();
        if (target.isRepo()) {
            GitHubApiClient.PublicRepo repo = gitHubApiClient.fetchPublicRepo(target.owner(), target.repo());
            if (repo.sizeKb() > maxRepoSizeKb) {
                throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                        "That repository is too large to analyze here (limit " + formatLimit(maxRepoSizeKb) + ").");
            }
            if (repo.sizeKb() == 0) {
                notes.add("This repository looks empty, so there is nothing to analyze yet.");
            }
            chosen.add(repo);
        } else {
            int skippedForks = 0, skippedEmpty = 0, skippedLarge = 0, skippedLimit = 0;
            for (GitHubApiClient.PublicRepo r : gitHubApiClient.fetchPublicRepos(ghUser.login(), maxRepos * 3)) {
                if (r.fork()) { skippedForks++; continue; }          // forks are not the person's own work
                if (r.sizeKb() == 0) { skippedEmpty++; continue; }
                if (r.sizeKb() > maxRepoSizeKb) { skippedLarge++; continue; }
                if (chosen.size() >= maxRepos) { skippedLimit++; continue; }
                chosen.add(r);
            }
            if (chosen.isEmpty()) {
                notes.add("No analyzable public repositories were found (forks and empty repositories are skipped).");
            }
            if (skippedLimit > 0) {
                notes.add("Analyzing the " + maxRepos + " most recently updated repositories; "
                        + skippedLimit + " more were not included.");
            }
            if (skippedForks > 0) notes.add(skippedForks + " forked repositories skipped (not original work).");
            if (skippedLarge > 0) notes.add(skippedLarge + " repositories over " + formatLimit(maxRepoSizeKb) + " skipped.");
        }

        List<Long> repoIds = new ArrayList<>();
        List<Queued> toAnalyze = new ArrayList<>();
        register(appUser, chosen, force, repoIds, toAnalyze);

        if (toAnalyze.size() < repoIds.size()) {
            notes.add((repoIds.size() - toAnalyze.size())
                    + " repositories were analyzed recently, so saved results are shown.");
        }

        dispatch(toAnalyze);

        return new Result(appUser.getId(), appUser.getGithubUsername(), appUser.getAvatarUrl(),
                target.isRepo(), repoIds, notes);
    }

    /**
     * Analyze many different repositories in one request (one link per entry).
     * Bad links, private/missing repos and oversized repos are reported per entry in
     * {@code failed} instead of failing the whole batch.
     */
    public BatchResult analyzeBatch(List<String> rawUrls, boolean force) {
        List<String> inputs = rawUrls == null ? List.of() : rawUrls.stream()
                .filter(Objects::nonNull).map(String::trim).filter(x -> !x.isEmpty()).toList();
        if (inputs.isEmpty()) {
            throw new IllegalArgumentException("Paste at least one repository link.");
        }
        if (inputs.size() > maxBatchLinks) {
            throw new IllegalArgumentException("Too many links: up to " + maxBatchLinks
                    + " repositories per batch (you pasted " + inputs.size() + ").");
        }

        List<Failure> failed = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Map<String, GitHubApiClient.PublicRepo> valid = new LinkedHashMap<>(); // canonical name -> repo
        List<String> toFetch = new ArrayList<>();
        Map<String, GitHubUrlParser.Target> targets = new HashMap<>();
        int duplicates = 0;

        for (String input : inputs) {
            GitHubUrlParser.Target t;
            try {
                t = GitHubUrlParser.parse(input);
            } catch (IllegalArgumentException e) {
                failed.add(new Failure(input, e.getMessage()));
                continue;
            }
            if (!t.isRepo()) {
                failed.add(new Failure(input,
                        "This is a profile link. Batch mode needs repository links like owner/repo."));
                continue;
            }
            if (!seen.add((t.owner() + "/" + t.repo()).toLowerCase())) {
                duplicates++;
                continue;
            }
            toFetch.add(input);
            targets.put(input, t);
        }

        // Look repos up on GitHub in parallel; one lookup per repo (it also returns the owner).
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, Math.min(8, toFetch.size())));
        try {
            List<Future<Fetched>> futures = new ArrayList<>();
            for (String input : toFetch) {
                GitHubUrlParser.Target t = targets.get(input);
                futures.add(pool.submit(() -> {
                    try {
                        return new Fetched(input, gitHubApiClient.fetchPublicRepo(t.owner(), t.repo()), null);
                    } catch (ResponseStatusException e) {
                        return new Fetched(input, null, e.getReason());
                    } catch (Exception e) {
                        return new Fetched(input, null, "Could not read this repository from GitHub.");
                    }
                }));
            }
            for (Future<Fetched> f : futures) {
                Fetched r;
                try {
                    r = f.get();
                } catch (Exception e) {
                    continue;
                }
                if (r.repo() == null) {
                    failed.add(new Failure(r.input(), r.error()));
                } else if (r.repo().sizeKb() > maxRepoSizeKb) {
                    failed.add(new Failure(r.input(), "Larger than the " + formatLimit(maxRepoSizeKb) + " limit."));
                } else if (r.repo().sizeKb() == 0) {
                    failed.add(new Failure(r.input(), "The repository is empty."));
                } else if (r.repo().ownerLogin() == null) {
                    failed.add(new Failure(r.input(), "GitHub did not return the repository owner."));
                } else if (valid.putIfAbsent(r.repo().fullName().toLowerCase(), r.repo()) != null) {
                    duplicates++; // same repo reached through two different spellings
                }
            }
        } finally {
            pool.shutdown();
        }

        Map<String, List<GitHubApiClient.PublicRepo>> byOwner = new LinkedHashMap<>();
        for (GitHubApiClient.PublicRepo r : valid.values()) {
            byOwner.computeIfAbsent(r.ownerLogin(), k -> new ArrayList<>()).add(r);
        }

        List<Long> repoIds = new ArrayList<>();
        List<Queued> toAnalyze = new ArrayList<>();
        for (List<GitHubApiClient.PublicRepo> group : byOwner.values()) {
            GitHubApiClient.PublicRepo first = group.get(0);
            AppUser owner = findOrCreateUser(new GitHubApiClient.PublicUser(
                    first.ownerLogin(), first.ownerId(), first.ownerAvatarUrl(), "User"));
            register(owner, group, force, repoIds, toAnalyze);
        }

        int cached = repoIds.size() - toAnalyze.size();
        if (cached > 0) notes.add(cached + " repositories were analyzed recently, so saved results are shown.");
        if (duplicates > 0) notes.add(duplicates + " duplicate links were ignored.");

        dispatch(toAnalyze);
        return new BatchResult(inputs.size(), repoIds, failed, notes);
    }

    /** Saves/updates the GitRepository rows for one owner and decides which ones need a fresh run. */
    private void register(AppUser appUser, List<GitHubApiClient.PublicRepo> chosen, boolean force,
                          List<Long> repoIds, List<Queued> toAnalyze) {
        List<GitRepository> existing = gitRepositoryRepository.findByOwnerId(appUser.getId());
        Instant freshAfter = Instant.now().minus(Duration.ofHours(cacheHours));

        for (GitHubApiClient.PublicRepo pr : chosen) {
            GitRepository repo = existing.stream()
                    .filter(r -> r.getFullName().equalsIgnoreCase(pr.fullName()))
                    .findFirst()
                    .orElseGet(GitRepository::new);

            repo.setOwner(appUser);
            repo.setFullName(pr.fullName());
            // Built here from validated parts — we never clone a URL the visitor typed.
            repo.setCloneUrl("https://github.com/" + pr.fullName() + ".git");
            repo.setPrimaryLanguage(pr.primaryLanguage());
            repo.setForkedFromGitHub(pr.fork());
            if (pr.parentFullName() != null || !pr.fork()) repo.setForkParent(pr.parentFullName());

            boolean fresh = !force
                    && repo.getPersonalityType() != null
                    && repo.getLastAnalyzedAt() != null
                    && repo.getLastAnalyzedAt().isAfter(freshAfter);

            if (!fresh) {
                // Clear the old result so the UI can tell "still running" from "finished".
                repo.setPersonalityType(null);
                repo.setCareerPathSuggestion(null);
            }

            repo = gitRepositoryRepository.save(repo);
            repoIds.add(repo.getId());
            if (!fresh) {
                toAnalyze.add(new Queued(repo.getId(), appUser.getId()));
            }
        }
    }

    /** @Async — returns immediately; progress is pushed to /topic/analysis/{userId}. */
    private void dispatch(List<Queued> toAnalyze) {
        for (Queued q : toAnalyze) {
            analysisOrchestrationService.analyzeRepository(q.repoId(), q.userId());
        }
    }

    private static String formatLimit(long kb) {
        double mb = kb / 1024.0;
        return mb >= 1024 ? String.format("%.0f GB", mb / 1024.0) : String.format("%.0f MB", mb);
    }

    /**
     * Reuses the AppUser the OAuth login would use (matched on GitHub's canonical
     * login), so if this person later signs in for real, their link-analysed
     * repos are already there. Never overwrites a stored OAuth token.
     */
    private AppUser findOrCreateUser(GitHubApiClient.PublicUser ghUser) {
        AppUser user = appUserRepository.findByGithubUsername(ghUser.login()).orElseGet(AppUser::new);
        user.setGithubUsername(ghUser.login());
        user.setGithubUserId(ghUser.id());
        if (ghUser.avatarUrl() != null) {
            user.setAvatarUrl(ghUser.avatarUrl());
        }
        return appUserRepository.save(user);
    }
}
