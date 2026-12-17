package com.devgenome.controller;

import com.devgenome.entity.AppUser;
import com.devgenome.entity.CloneMatch;
import com.devgenome.entity.CommitRecord;
import com.devgenome.entity.GitRepository;
import com.devgenome.repository.AppUserRepository;
import com.devgenome.repository.CloneMatchRepository;
import com.devgenome.repository.CommitRecordRepository;
import com.devgenome.repository.GitRepositoryRepository;
import com.devgenome.service.AnalysisOrchestrationService;
import com.devgenome.service.OverallProfileService;
import com.devgenome.service.ReportPdfService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/analysis")
public class AnalysisController {

    private final GitRepositoryRepository gitRepositoryRepository;
    private final CommitRecordRepository commitRecordRepository;
    private final CloneMatchRepository cloneMatchRepository;
    private final AppUserRepository appUserRepository;
    private final AnalysisOrchestrationService analysisOrchestrationService;
    private final ReportPdfService reportPdfService;
    private final OverallProfileService overallProfileService;

    public AnalysisController(GitRepositoryRepository gitRepositoryRepository,
                               CommitRecordRepository commitRecordRepository,
                               CloneMatchRepository cloneMatchRepository,
                               AppUserRepository appUserRepository,
                               AnalysisOrchestrationService analysisOrchestrationService,
                               ReportPdfService reportPdfService,
                               OverallProfileService overallProfileService) {
        this.gitRepositoryRepository = gitRepositoryRepository;
        this.commitRecordRepository = commitRecordRepository;
        this.cloneMatchRepository = cloneMatchRepository;
        this.appUserRepository = appUserRepository;
        this.analysisOrchestrationService = analysisOrchestrationService;
        this.reportPdfService = reportPdfService;
        this.overallProfileService = overallProfileService;
    }

    @PostMapping("/{repoId}/start")
    public String startAnalysis(@PathVariable Long repoId, @RequestParam Long userId) {
        analysisOrchestrationService.analyzeRepository(repoId, userId);
        return "Analysis started for repo " + repoId + " — subscribe to /topic/analysis/" + userId + " for live progress.";
    }

    @GetMapping("/user/{userId}/repos")
    public List<GitRepository> listRepos(@PathVariable Long userId) {
        return gitRepositoryRepository.findByOwnerId(userId);
    }

    @GetMapping("/repo/{repoId}")
    public ResponseEntity<GitRepository> getRepo(@PathVariable Long repoId) {
        return gitRepositoryRepository.findById(repoId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    public record CommitStats(
            int totalCommits,
            Instant firstCommitDate,
            Instant lastCommitDate,
            int distinctAuthorCount
    ) {}

    @GetMapping("/repo/{repoId}/commit-stats")
    public ResponseEntity<CommitStats> getCommitStats(@PathVariable Long repoId) {
        List<CommitRecord> commits = commitRecordRepository.findByRepositoryIdOrderByCommitTimeAsc(repoId);

        if (commits.isEmpty()) {
            return ResponseEntity.ok(new CommitStats(0, null, null, 0));
        }

        Set<String> distinctAuthors = commits.stream()
                .map(CommitRecord::getAuthorEmail)
                .collect(Collectors.toSet());

        return ResponseEntity.ok(new CommitStats(
                commits.size(),
                commits.get(0).getCommitTime(),
                commits.get(commits.size() - 1).getCommitTime(),
                distinctAuthors.size()
        ));
    }

    @GetMapping("/repo/{repoId}/clone-matches")
    public List<CloneMatch> getCloneMatches(@PathVariable Long repoId) {
        return cloneMatchRepository.findByRepositoryIdOrderBySimilarityScoreDesc(repoId);
    }

    @GetMapping("/repo/{repoId}/report.pdf")
    public ResponseEntity<byte[]> downloadReport(@PathVariable Long repoId) throws Exception {
        GitRepository repo = gitRepositoryRepository.findById(repoId)
                .orElseThrow(() -> new IllegalArgumentException("Repository not found: " + repoId));

        List<CommitRecord> commits = commitRecordRepository.findByRepositoryIdOrderByCommitTimeAsc(repoId);
        ReportPdfService.CommitStatsForReport stats = commits.isEmpty()
                ? new ReportPdfService.CommitStatsForReport(0, null, null, 0)
                : new ReportPdfService.CommitStatsForReport(
                        commits.size(),
                        commits.get(0).getCommitTime(),
                        commits.get(commits.size() - 1).getCommitTime(),
                        (int) commits.stream().map(CommitRecord::getAuthorEmail).distinct().count()
                );

        List<ReportPdfService.CloneMatchForReport> cloneMatches = cloneMatchRepository
                .findByRepositoryIdOrderBySimilarityScoreDesc(repoId).stream()
                .map(m -> new ReportPdfService.CloneMatchForReport(m.getMatchedRepoFullName(), m.getSimilarityScore()))
                .toList();

        byte[] pdfBytes = reportPdfService.generate(repo, stats, cloneMatches);

        String fileName = repo.getFullName().replace("/", "_") + "_devgenome_report.pdf";

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName).build().toString())
                .body(pdfBytes);
    }

    @GetMapping("/user/{userId}/overall-profile")
    public OverallProfileService.OverallProfile getOverallProfile(@PathVariable Long userId) {
        return overallProfileService.computeOverallProfile(userId);
    }

    @GetMapping("/user/{userId}/overall-report.pdf")
    public ResponseEntity<byte[]> downloadOverallReport(@PathVariable Long userId) throws Exception {
        OverallProfileService.OverallProfile profile = overallProfileService.computeOverallProfile(userId);

        String githubUsername = appUserRepository.findById(userId)
                .map(AppUser::getGithubUsername)
                .orElse("developer");

        byte[] pdfBytes = reportPdfService.generateOverallReport(githubUsername, profile);
        String fileName = githubUsername + "_devgenome_overall_report.pdf";

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName).build().toString())
                .body(pdfBytes);
    }
}
