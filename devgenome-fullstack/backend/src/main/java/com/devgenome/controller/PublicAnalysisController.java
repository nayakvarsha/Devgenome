package com.devgenome.controller;

import com.devgenome.entity.AppUser;
import com.devgenome.entity.GitRepository;
import com.devgenome.entity.CloneMatch;
import com.devgenome.repository.AppUserRepository;
import com.devgenome.repository.CloneMatchRepository;
import com.devgenome.service.clone.CloneDetectionService;
import com.devgenome.repository.GitRepositoryRepository;
import com.devgenome.service.LinkAnalysisService;
import com.devgenome.service.OverallProfileService;
import com.devgenome.service.ReportPdfService;
import com.devgenome.util.GitHubUrlParser;
import com.devgenome.util.SimpleRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * No-login endpoints: paste a GitHub profile or repo link and get the same
 * Developer DNA analysis the signed-in flow produces.
 *
 * Everything returned here is a purpose-built DTO — never a JPA entity — so
 * nothing like an OAuth token can leak through a public endpoint.
 * Mapped under /api/public/** which SecurityConfig permits without a session.
 */
@RestController
@RequestMapping("/api/public")
public class PublicAnalysisController {

    private static final int MAX_ANALYSES_PER_WINDOW = 10;
    private static final Duration WINDOW = Duration.ofMinutes(10);
    /** A batch can start many analyses, so batches get their own, tighter limit. */
    private static final int MAX_BATCHES_PER_WINDOW = 5;
    private static final int MAX_IDS_PER_LOOKUP = 500;

    private final LinkAnalysisService linkAnalysisService;
    private final AppUserRepository appUserRepository;
    private final GitRepositoryRepository gitRepositoryRepository;
    private final OverallProfileService overallProfileService;
    private final ReportPdfService reportPdfService;
    private final SimpleRateLimiter rateLimiter;
    private final CloneMatchRepository cloneMatchRepository;

    public PublicAnalysisController(LinkAnalysisService linkAnalysisService,
                                    AppUserRepository appUserRepository,
                                    GitRepositoryRepository gitRepositoryRepository,
                                    OverallProfileService overallProfileService,
                                    ReportPdfService reportPdfService,
                                    SimpleRateLimiter rateLimiter,
                                    CloneMatchRepository cloneMatchRepository) {
        this.cloneMatchRepository = cloneMatchRepository;
        this.linkAnalysisService = linkAnalysisService;
        this.appUserRepository = appUserRepository;
        this.gitRepositoryRepository = gitRepositoryRepository;
        this.overallProfileService = overallProfileService;
        this.reportPdfService = reportPdfService;
        this.rateLimiter = rateLimiter;
    }

    public record AnalyzeRequest(String url, Boolean force) {}

    public record UserView(String username, String avatarUrl) {}

    public record AnalyzeResponse(
            Long userId,
            UserView user,
            boolean singleRepo,
            List<Long> repoIds,
            List<String> notes
    ) {}

    public record BatchRequest(List<String> urls, Boolean force) {}

    public record FailedLink(String input, String reason) {}

    public record BatchResponse(int requested, List<Long> repoIds, List<FailedLink> failed, List<String> notes) {}

    public record RepoView(
            Long id,
            String owner,
            String fullName,
            String primaryLanguage,
            Double consistencyScore,
            Double codeQualityScore,
            Double testingDisciplineScore,
            Double refactoringScore,
            boolean suspiciousCommitPattern,
            String personalityType,
            String careerPathSuggestion,
            Instant lastAnalyzedAt,
            boolean done,
            // ---- ownership quiz ----
            String ownershipVerificationStatus,
            /** true while the person still has to attempt (or retake) the quiz */
            boolean quizRequired,
            /** why the quiz is required, e.g. "forked from another repository" */
            String quizReason,
            Double topSimilarity,
            String topMatchRepo
    ) {}

    @PostMapping("/analyze")
    public AnalyzeResponse analyze(@RequestBody AnalyzeRequest body, HttpServletRequest request) {
        if (!rateLimiter.tryAcquire("analyze:" + clientIp(request), MAX_ANALYSES_PER_WINDOW, WINDOW)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many analyses from your network. Please wait a few minutes and try again.");
        }

        LinkAnalysisService.Result r = linkAnalysisService.analyze(
                body == null ? null : body.url(),
                body != null && Boolean.TRUE.equals(body.force()));

        return new AnalyzeResponse(r.userId(), new UserView(r.username(), r.avatarUrl()),
                r.singleRepo(), r.repoIds(), r.notes());
    }

    /** Paste many different repository links at once (one per entry). */
    @PostMapping("/analyze-batch")
    public BatchResponse analyzeBatch(@RequestBody BatchRequest body, HttpServletRequest request) {
        if (!rateLimiter.tryAcquire("batch:" + clientIp(request), MAX_BATCHES_PER_WINDOW, WINDOW)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many batches from your network. Please wait a few minutes and try again.");
        }

        LinkAnalysisService.BatchResult r = linkAnalysisService.analyzeBatch(
                body == null ? null : body.urls(),
                body != null && Boolean.TRUE.equals(body.force()));

        return new BatchResponse(r.requested(), r.repoIds(),
                r.failed().stream().map(f -> new FailedLink(f.input(), f.reason())).toList(),
                r.notes());
    }

    /** Poll a batch: repos can belong to different owners, so look them up by id. */
    @GetMapping("/repos")
    public List<RepoView> reposByIds(@RequestParam List<Long> ids) {
        if (ids.size() > MAX_IDS_PER_LOOKUP) {
            throw new IllegalArgumentException("Too many ids (max " + MAX_IDS_PER_LOOKUP + ").");
        }
        return gitRepositoryRepository.findAllById(ids).stream()
                .map(this::toView)
                .toList();
    }

    /** Poll this to watch repos flip from "done: false" to "done: true". Pass ids to limit to one analysis run. */
    @GetMapping("/user/{username}/repos")
    public List<RepoView> repos(@PathVariable String username,
                                @RequestParam(required = false) List<Long> ids) {
        AppUser user = requireUser(username);
        return gitRepositoryRepository.findByOwnerId(user.getId()).stream()
                .filter(r -> ids == null || ids.isEmpty() || ids.contains(r.getId()))
                .map(this::toView)
                .toList();
    }

    @GetMapping("/user/{username}/overall-profile")
    public OverallProfileService.OverallProfile overall(@PathVariable String username) {
        return overallProfileService.computeOverallProfile(requireUser(username).getId());
    }

    @GetMapping("/user/{username}/overall-report.pdf")
    public ResponseEntity<byte[]> overallReport(@PathVariable String username) throws Exception {
        AppUser user = requireUser(username);
        byte[] pdf = reportPdfService.generateOverallReport(
                user.getGithubUsername(), overallProfileService.computeOverallProfile(user.getId()));

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(user.getGithubUsername() + "_devgenome_overall_report.pdf").build().toString())
                .body(pdf);
    }

    // ---- errors: always {"error": "..."} so the frontend can show the message ----

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badInput(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> statusError(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode())
                .body(Map.of("error", e.getReason() == null ? "Request failed." : e.getReason()));
    }

    // ---- helpers ----

    private AppUser requireUser(String username) {
        if (!GitHubUrlParser.isValidUsername(username)) {
            throw new IllegalArgumentException("Invalid GitHub username.");
        }
        return appUserRepository.findByGithubUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No analysis found for \"" + username + "\" yet."));
    }

    private RepoView toView(GitRepository r) {
        String fullName = r.getFullName();
        String status = r.getOwnershipVerificationStatus() == null ? "NOT_REQUIRED" : r.getOwnershipVerificationStatus();
        // Still has to attempt the quiz: never tried it (PENDING), or failed/violated and may retry.
        boolean quizRequired = !"NOT_REQUIRED".equals(status) && !"PASSED".equals(status);

        CloneMatch top = cloneMatchRepository.findFirstByRepositoryIdOrderBySimilarityScoreDesc(r.getId()).orElse(null);
        boolean highSimilarity = top != null && top.getSimilarityScore() >= CloneDetectionService.QUIZ_TRIGGER_SIMILARITY;

        List<String> reasons = new java.util.ArrayList<>();
        if (Boolean.TRUE.equals(r.getForkedFromGitHub())) reasons.add(r.getForkParent() != null ? "it is a fork of " + r.getForkParent() : "it is a fork of another repository");
        if (highSimilarity) reasons.add(Math.round(top.getSimilarityScore()) + "% of its code matches " + top.getMatchedRepoFullName());
        if (r.isSuspiciousCommitPattern()) reasons.add("its commit history looks unusual (very few commits for its size)");
        if (r.getProvenanceNotes() != null && !r.getProvenanceNotes().isBlank() && quizRequired) {
            reasons.add("its history shows signs of not being built by its owner (see Code Originality Check)");
        }
        String quizReason = reasons.isEmpty() ? null : String.join("; ", reasons);

        return new RepoView(
                r.getId(), fullName.contains("/") ? fullName.substring(0, fullName.indexOf('/')) : fullName, fullName, r.getPrimaryLanguage(),
                r.getConsistencyScore(), r.getCodeQualityScore(),
                r.getTestingDisciplineScore(), r.getRefactoringScore(),
                r.isSuspiciousCommitPattern(), r.getPersonalityType(), r.getCareerPathSuggestion(),
                r.getLastAnalyzedAt(), r.getPersonalityType() != null,
                status, quizRequired, quizReason,
                top == null ? null : top.getSimilarityScore(),
                top == null ? null : top.getMatchedRepoFullName());
    }

    /**
     * Client IP for rate limiting. Deliberately NOT reading X-Forwarded-For here: any
     * visitor can send that header with a random value and bypass the limit entirely.
     * If you deploy behind a reverse proxy you control, set
     * server.forward-headers-strategy=native in application.yml and Spring will make
     * getRemoteAddr() return the real client address in a trusted way.
     */
    private static String clientIp(HttpServletRequest request) {
        return request.getRemoteAddr();
    }
}
