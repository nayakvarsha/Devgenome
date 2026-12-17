package com.devgenome.service;

import com.devgenome.entity.CloneMatch;
import com.devgenome.entity.CommitRecord;
import com.devgenome.entity.GitRepository;
import com.devgenome.entity.RepoFingerprint;
import com.devgenome.repository.CloneMatchRepository;
import com.devgenome.repository.CommitRecordRepository;
import com.devgenome.repository.GitRepositoryRepository;
import com.devgenome.repository.RepoFingerprintRepository;
import com.devgenome.service.classifier.DeveloperClassifierService;
import com.devgenome.service.classifier.TechStackScanner;
import com.devgenome.service.clone.CloneDetectionService;
import com.devgenome.service.git.ConsistencyScoreService;
import com.devgenome.service.git.JGitService;
import com.devgenome.service.git.ProvenanceService;
import com.devgenome.service.git.RefactoringHeuristicService;
import com.devgenome.service.quality.CodeQualityService;
import com.devgenome.service.quality.TestingDisciplineService;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.File;
import java.time.Instant;
import java.util.List;

/**
 * Orchestrates the full analysis pipeline for one repository:
 * clone -> extract commits -> consistency -> testing discipline ->
 * code quality -> refactoring signal -> tech-stack scan -> classification
 * -> clone/similarity check against other repos in the system.
 * Runs asynchronously and pushes live progress over WebSocket so the frontend
 * shows real-time status instead of a blank spinner.
 */
@Service
public class AnalysisOrchestrationService {

    private final JGitService jGitService;
    private final ConsistencyScoreService consistencyScoreService;
    private final TestingDisciplineService testingDisciplineService;
    private final CodeQualityService codeQualityService;
    private final RefactoringHeuristicService refactoringHeuristicService;
    private final TechStackScanner techStackScanner;
    private final DeveloperClassifierService developerClassifierService;
    private final CloneDetectionService cloneDetectionService;
    private final GitRepositoryRepository gitRepositoryRepository;
    private final CommitRecordRepository commitRecordRepository;
    private final CloneMatchRepository cloneMatchRepository;
    private final RepoFingerprintRepository repoFingerprintRepository;
    private final SimpMessagingTemplate messagingTemplate;

    public AnalysisOrchestrationService(
            JGitService jGitService,
            ConsistencyScoreService consistencyScoreService,
            TestingDisciplineService testingDisciplineService,
            CodeQualityService codeQualityService,
            RefactoringHeuristicService refactoringHeuristicService,
            TechStackScanner techStackScanner,
            DeveloperClassifierService developerClassifierService,
            CloneDetectionService cloneDetectionService,
            GitRepositoryRepository gitRepositoryRepository,
            CommitRecordRepository commitRecordRepository,
            CloneMatchRepository cloneMatchRepository,
            RepoFingerprintRepository repoFingerprintRepository,
            SimpMessagingTemplate messagingTemplate
    ) {
        this.jGitService = jGitService;
        this.consistencyScoreService = consistencyScoreService;
        this.testingDisciplineService = testingDisciplineService;
        this.codeQualityService = codeQualityService;
        this.refactoringHeuristicService = refactoringHeuristicService;
        this.techStackScanner = techStackScanner;
        this.developerClassifierService = developerClassifierService;
        this.cloneDetectionService = cloneDetectionService;
        this.gitRepositoryRepository = gitRepositoryRepository;
        this.commitRecordRepository = commitRecordRepository;
        this.cloneMatchRepository = cloneMatchRepository;
        this.repoFingerprintRepository = repoFingerprintRepository;
        this.messagingTemplate = messagingTemplate;
    }

    @Async
    public void analyzeRepository(Long repoId, Long userId) {
        GitRepository repo = gitRepositoryRepository.findById(repoId)
                .orElseThrow(() -> new IllegalArgumentException("Repository not found: " + repoId));

        try {
            pushProgress(userId, "Cloning repository...");
            File localDir = jGitService.cloneRepository(repo.getCloneUrl(), repo.getFullName(), msg -> pushProgress(userId, msg));

            pushProgress(userId, "Analyzing commit history...");
            List<JGitService.CommitData> commits = jGitService.extractCommitHistory(localDir, msg -> pushProgress(userId, msg));

            if (commits.isEmpty()) {
                repo.setConsistencyScore(0.0);
                repo.setSuspiciousCommitPattern(false);
                repo.setCodeQualityScore(0.0);
                repo.setTestingDisciplineScore(0.0);
                repo.setRefactoringScore(0.0);
                repo.setPersonalityType("Unrated (no commits yet)");
                repo.setCareerPathSuggestion("Unrated (no commits yet)");
                repo.setLastAnalyzedAt(Instant.now());
                gitRepositoryRepository.save(repo);
                pushProgress(userId, "No commits found — nothing to analyze yet.");
                return;
            }

            commitRecordRepository.deleteByRepositoryId(repo.getId());
            pushProgress(userId, "Saving " + commits.size() + " commits...");
            List<CommitRecord> records = new java.util.ArrayList<>(commits.size());
            for (JGitService.CommitData c : commits) {
                CommitRecord record = new CommitRecord();
                record.setRepository(repo);
                record.setCommitHash(c.hash());
                record.setAuthorName(clip(c.authorName(), 255));
                record.setAuthorEmail(clip(c.authorEmail(), 255));
                // The commits.message column is varchar(1000); some repos have far longer messages
                // (pasted logs, squash-merge bodies). Only the stored copy is clipped: the scoring
                // below still uses the full messages from `commits`.
                record.setMessage(clip(c.message(), 1000));
                record.setCommitTime(c.commitTime());
                record.setLinesAdded(c.linesAdded());
                record.setLinesDeleted(c.linesDeleted());
                records.add(record);
            }
            commitRecordRepository.saveAll(records); // one transaction instead of one per commit

            pushProgress(userId, "Calculating consistency score...");
            ConsistencyScoreService.ConsistencyResult consistencyResult = consistencyScoreService.calculate(commits);
            repo.setConsistencyScore(consistencyResult.score());
            repo.setSuspiciousCommitPattern(consistencyResult.suspiciousPattern());

            // Ownership-verification status is decided after clone detection (below),
            // because a high similarity match also requires the quiz.

            pushProgress(userId, "Scanning testing discipline...");
            TestingDisciplineService.TestingResult testingResult = testingDisciplineService.analyze(localDir);
            repo.setTestingDisciplineScore(testingResult.score());

            pushProgress(userId, "Running code quality scan...");
            CodeQualityService.QualityResult qualityResult = codeQualityService.analyze(localDir);
            repo.setCodeQualityScore(qualityResult.score());

            pushProgress(userId, "Detecting refactoring patterns...");
            double refactoringScore = refactoringHeuristicService.calculate(commits);
            repo.setRefactoringScore(refactoringScore);

            pushProgress(userId, "Detecting tech stack...");
            TechStackScanner.TechSignals techSignals = techStackScanner.scan(localDir);
            repo.setDetectedTechnologies(String.join(",", techStackScanner.detectTechnologies(localDir)));

            pushProgress(userId, "Generating your DNA profile...");
            double techStackDiversityScore = computeTechStackDiversity(userId);

            DeveloperClassifierService.ScoreInputs scoreInputs = new DeveloperClassifierService.ScoreInputs(
                    consistencyResult.score(),
                    qualityResult.score(),
                    testingResult.score(),
                    refactoringScore,
                    techStackDiversityScore
            );
            String personalityType = developerClassifierService.classifyPersonality(scoreInputs);
            String careerPath = developerClassifierService.classifyCareerPath(
                    techSignals.usesBackendFramework(),
                    techSignals.usesFrontendFramework(),
                    techSignals.usesDocker(),
                    techSignals.usesDataTools()
            );

            // Clone detection and the quiz decision run BEFORE the repo is marked done
            // (personalityType != null), so the UI never shows a finished repo without
            // its "quiz required" flag.
            pushProgress(userId, "Checking code similarity against other repositories...");
            double topSimilarity = runCloneDetection(repo, localDir);

            // Signals that work on a single repo: who made the commits, was it imported in one go, is it a fork.
            ProvenanceService.Result provenance = ProvenanceService.analyze(
                    repo.getFullName(), commits, Boolean.TRUE.equals(repo.getForkedFromGitHub()),
                    repo.getForkParent(), topSimilarity);
            String provenanceText = String.join("\n", provenance.notes());
            repo.setProvenanceNotes(provenanceText.isEmpty() ? null : clip(provenanceText, 2000));

            // The ownership quiz is required if the repo is a GitHub fork (a copied repo link),
            // the commit history looks suspicious, OR the code is highly similar to another
            // repo in the system.
            boolean needsVerification = Boolean.TRUE.equals(repo.getForkedFromGitHub())
                    || repo.isSuspiciousCommitPattern()
                    || topSimilarity >= CloneDetectionService.QUIZ_TRIGGER_SIMILARITY
                    || provenance.flagged();
            String currentStatus = repo.getOwnershipVerificationStatus();
            if (needsVerification) {
                // Only initialize to PENDING the first time it's flagged — don't
                // clobber a PASSED/FAILED status from a previous verification attempt.
                if (currentStatus == null || "NOT_REQUIRED".equals(currentStatus)) {
                    repo.setOwnershipVerificationStatus("PENDING");
                }
            } else {
                repo.setOwnershipVerificationStatus("NOT_REQUIRED");
            }

            repo.setPersonalityType(personalityType);
            repo.setCareerPathSuggestion(careerPath);
            repo.setLastAnalyzedAt(Instant.now());
            gitRepositoryRepository.save(repo);

            pushProgress(userId, "Analysis complete.");

        } catch (Exception e) {
            pushProgress(userId, "Analysis failed: " + e.getMessage());
            throw new RuntimeException("Analysis failed for repo " + repoId, e);
        }
    }

    /**
     * Computes this repo's fingerprint once, persists it, then compares
     * against every OTHER repo's already-stored fingerprint — an in-memory
     * comparison, not a re-scan of every other repo's files on disk. This
     * is what makes repeated analysis runs fast: each repo's fingerprint is
     * computed exactly once (when it's analyzed) and reused from then on.
     */
    private double runCloneDetection(GitRepository repo, File localDir) throws Exception {
        var currentFingerprint = cloneDetectionService.fingerprintRepo(localDir);

        // Persist this repo's fingerprint for future comparisons against it.
        RepoFingerprint fingerprintEntity = repoFingerprintRepository.findByRepositoryId(repo.getId())
                .orElseGet(RepoFingerprint::new);
        fingerprintEntity.setRepository(repo);
        fingerprintEntity.setFingerprintData(cloneDetectionService.serialize(currentFingerprint));
        repoFingerprintRepository.save(fingerprintEntity);

        // Load every other repo's stored fingerprint — fast DB reads, no disk scanning.
        List<RepoFingerprint> others = repoFingerprintRepository.findByRepositoryIdNot(repo.getId());
        var otherFingerprints = others.stream().collect(java.util.stream.Collectors.toMap(
                f -> f.getRepository().getFullName(),
                f -> cloneDetectionService.deserialize(f.getFingerprintData())
        ));

        var matches = cloneDetectionService.compareAgainstStored(currentFingerprint, otherFingerprints);

        cloneMatchRepository.deleteByRepositoryId(repo.getId());
        for (CloneDetectionService.MatchResult match : matches) {
            CloneMatch entity = new CloneMatch();
            entity.setRepository(repo);
            entity.setMatchedRepoFullName(match.matchedRepoFullName());
            entity.setSimilarityScore(match.similarityScore());
            cloneMatchRepository.save(entity);
        }
        // matches are sorted by similarity, highest first
        return matches.isEmpty() ? 0.0 : matches.get(0).similarityScore();
    }

    /** Cuts text to the database column length so one long value can't fail a whole analysis. */
    private static String clip(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    private double computeTechStackDiversity(Long userId) {
        List<GitRepository> allRepos = gitRepositoryRepository.findByOwnerId(userId);
        if (allRepos.isEmpty()) return 0.0;

        long distinctLanguages = allRepos.stream()
                .map(GitRepository::getPrimaryLanguage)
                .filter(lang -> lang != null && !lang.isBlank())
                .distinct()
                .count();

        double diversity = ((double) distinctLanguages / allRepos.size()) * 100;
        return Math.min(100.0, diversity);
    }

    private void pushProgress(Long userId, String status) {
        messagingTemplate.convertAndSend("/topic/analysis/" + userId, status);
    }
}
