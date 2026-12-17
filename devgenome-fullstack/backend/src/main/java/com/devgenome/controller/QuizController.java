package com.devgenome.controller;

import com.devgenome.entity.GitRepository;
import com.devgenome.entity.QuizQuestion;
import com.devgenome.entity.QuizSession;
import com.devgenome.repository.CloneMatchRepository;
import com.devgenome.repository.GitRepositoryRepository;
import com.devgenome.service.clone.CloneDetectionService;
import com.devgenome.repository.QuizQuestionRepository;
import com.devgenome.repository.QuizSessionRepository;
import com.devgenome.service.quiz.QuizGenerationService;
import com.devgenome.util.SimpleRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.File;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
// /api/analysis/repo = signed-in dashboard; /api/public/repo = quiz for repos analyzed by pasted link
// (no login). /api/public/** is permitted by SecurityConfig.
@RequestMapping({"/api/analysis/repo", "/api/public/repo"})
public class QuizController {

    private static final int MIN_TIME_LIMIT_SECONDS = 180; // 3 minutes
    private static final int SECONDS_PER_QUESTION = 25;
    private static final int MAX_QUIZ_STARTS_PER_WINDOW = 10;
    private static final java.time.Duration WINDOW = java.time.Duration.ofMinutes(10);
    private static final double PASS_THRESHOLD = 70.0;
    private static final java.util.Set<String> KNOWN_VIOLATIONS = java.util.Set.of("TAB_SWITCH", "CAMERA_OFF", "MIC_OFF");
    // Stricter quiz for repos that are highly similar to another repo in the system.
    private static final double STRICT_PASS_THRESHOLD = 80.0;
    private static final int STRICT_FUNCTION_QUESTIONS = 4;
    private static final int STRICT_FILE_QUESTIONS = 2;
    private static final int STRICT_LOCATION_QUESTIONS = 3;
    private static final int STRICT_LINE_QUESTIONS = 3;

    private final GitRepositoryRepository gitRepositoryRepository;
    private final QuizSessionRepository quizSessionRepository;
    private final QuizQuestionRepository quizQuestionRepository;
    private final QuizGenerationService quizGenerationService;
    private final CloneMatchRepository cloneMatchRepository;
    private final SimpleRateLimiter rateLimiter;

    @Value("${devgenome.clone.workspace-dir}")
    private String workspaceDir;

    public QuizController(GitRepositoryRepository gitRepositoryRepository,
                           QuizSessionRepository quizSessionRepository,
                           QuizQuestionRepository quizQuestionRepository,
                           QuizGenerationService quizGenerationService,
                           CloneMatchRepository cloneMatchRepository,
                           SimpleRateLimiter rateLimiter) {
        this.cloneMatchRepository = cloneMatchRepository;
        this.rateLimiter = rateLimiter;
        this.gitRepositoryRepository = gitRepositoryRepository;
        this.quizSessionRepository = quizSessionRepository;
        this.quizQuestionRepository = quizQuestionRepository;
        this.quizGenerationService = quizGenerationService;
    }

    public record QuestionDto(Long id, String prompt, List<String> options) {}
    public record StartQuizResponse(Long quizSessionId, int timeLimitSeconds, List<QuestionDto> questions) {}
    public record AnswerSubmission(Long questionId, int selectedOptionIndex) {}
    /**
     * {@code violation} is set by the quiz page when its proctoring checks end the attempt early:
     * TAB_SWITCH, CAMERA_OFF or MIC_OFF. {@code tabSwitchDetected} is kept for older clients.
     */
    public record SubmitRequest(List<AnswerSubmission> answers, boolean tabSwitchDetected, String violation) {}
    public record SubmitResponse(double score, boolean passed, int correctCount, int totalQuestions, String status) {}

    @PostMapping("/{repoId}/quiz/start")
    public ResponseEntity<StartQuizResponse> startQuiz(@PathVariable Long repoId,
                                                       HttpServletRequest request) throws Exception {
        if (!rateLimiter.tryAcquire("quiz:" + request.getRemoteAddr(), MAX_QUIZ_STARTS_PER_WINDOW, WINDOW)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }

        GitRepository repo = gitRepositoryRepository.findById(repoId)
                .orElseThrow(() -> new IllegalArgumentException("Repository not found: " + repoId));

        // A quiz is only for repos that were flagged — otherwise anyone could mark a clean
        // repo as "pending" — and a repo that already passed doesn't need another attempt.
        String currentStatus = repo.getOwnershipVerificationStatus();
        if (currentStatus == null || "NOT_REQUIRED".equals(currentStatus) || "PASSED".equals(currentStatus)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }

        File localDir = new File(workspaceDir, repo.getFullName().replace("/", "_"));
        if (!localDir.exists()) {
            return ResponseEntity.badRequest().build();
        }

        // A small set of other already-analyzed repos to source plausible distractors from.
        List<File> otherDirs = new ArrayList<>();
        for (GitRepository other : gitRepositoryRepository.findAll()) {
            if (other.getId().equals(repoId)) continue;
            File otherDir = new File(workspaceDir, other.getFullName().replace("/", "_"));
            if (otherDir.exists()) otherDirs.add(otherDir);
            if (otherDirs.size() >= 3) break;
        }

        List<QuizGenerationService.GeneratedQuestion> generated = isStrict(repo)
                ? quizGenerationService.generate(localDir, otherDirs,
                        STRICT_FUNCTION_QUESTIONS, STRICT_FILE_QUESTIONS, STRICT_LOCATION_QUESTIONS, STRICT_LINE_QUESTIONS)
                : quizGenerationService.generate(localDir, otherDirs);
        if (generated.isEmpty()) {
            return ResponseEntity.unprocessableEntity().build();
        }

        int timeLimitSeconds = Math.max(MIN_TIME_LIMIT_SECONDS, generated.size() * SECONDS_PER_QUESTION);

        QuizSession session = new QuizSession();
        session.setRepository(repo);
        session.setExpiresAt(Instant.now().plusSeconds(timeLimitSeconds));
        session = quizSessionRepository.save(session);

        List<QuestionDto> questionDtos = new ArrayList<>();
        for (QuizGenerationService.GeneratedQuestion gq : generated) {
            QuizQuestion q = new QuizQuestion();
            q.setQuizSession(session);
            q.setPrompt(gq.prompt());
            q.setOptionsData(String.join("|", gq.options()));
            q.setCorrectOptionIndex(gq.correctOptionIndex());
            q = quizQuestionRepository.save(q);

            // Client only ever sees the prompt and options — never the correct index.
            questionDtos.add(new QuestionDto(q.getId(), gq.prompt(), gq.options()));
        }

        repo.setOwnershipVerificationStatus("PENDING");
        gitRepositoryRepository.save(repo);

        return ResponseEntity.ok(new StartQuizResponse(session.getId(), timeLimitSeconds, questionDtos));
    }

    @PostMapping("/{repoId}/quiz/{sessionId}/submit")
    public ResponseEntity<SubmitResponse> submitQuiz(
            @PathVariable Long repoId,
            @PathVariable Long sessionId,
            @RequestBody SubmitRequest request
    ) {
        QuizSession session = quizSessionRepository.findById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("Quiz session not found: " + sessionId));

        if (session.isSubmitted()) {
            return ResponseEntity.badRequest().build();
        }
        // The session must belong to the repo in the URL — otherwise a session for one
        // repo could be used to set the verification result of a different one.
        if (session.getRepository() == null || !repoId.equals(session.getRepository().getId())) {
            return ResponseEntity.badRequest().build();
        }

        GitRepository repo = gitRepositoryRepository.findById(repoId)
                .orElseThrow(() -> new IllegalArgumentException("Repository not found: " + repoId));

        List<QuizQuestion> questions = quizQuestionRepository.findByQuizSessionId(sessionId);
        Map<Long, Integer> correctAnswers = questions.stream()
                .collect(java.util.stream.Collectors.toMap(QuizQuestion::getId, QuizQuestion::getCorrectOptionIndex));

        int correctCount = 0;
        for (AnswerSubmission ans : request.answers()) {
            Integer correctIndex = correctAnswers.get(ans.questionId());
            if (correctIndex != null && correctIndex == ans.selectedOptionIndex()) {
                correctCount++;
            }
        }

        double score = questions.isEmpty() ? 0.0 : (correctCount * 100.0 / questions.size());
        boolean timedOut = Instant.now().isAfter(session.getExpiresAt());
        // A tab switch or running out of time fails verification outright,
        // regardless of the score — the point is proving you stayed engaged
        // with your own material under the stated conditions.
        // Camera/mic switched off (or any other proctoring violation) fails it the same way.
        String violation = normalizeViolation(request);
        boolean tabSwitch = "TAB_SWITCH".equals(violation);
        boolean proctoringViolation = violation != null && !tabSwitch;
        double passMark = isStrict(repo) ? STRICT_PASS_THRESHOLD : PASS_THRESHOLD;
        boolean passed = score >= passMark && violation == null && !timedOut;

        session.setSubmitted(true);
        session.setTabSwitchDetected(tabSwitch);
        session.setViolationReason(violation);
        session.setScore(score);
        session.setPassed(passed);
        quizSessionRepository.save(session);

        String status;
        if (tabSwitch) {
            status = "FLAGGED_TAB_SWITCH";
        } else if (proctoringViolation) {
            status = "FLAGGED_PROCTORING";
        } else if (passed) {
            status = "PASSED";
        } else {
            status = "FAILED";
        }

        repo.setOwnershipVerificationStatus(status);
        repo.setOwnershipQuizScore(score);
        gitRepositoryRepository.save(repo);

        return ResponseEntity.ok(new SubmitResponse(
                Math.round(score * 10.0) / 10.0, passed, correctCount, questions.size(), status
        ));
    }

    /** Only accept violation codes the quiz page can send; the legacy flag maps to TAB_SWITCH. */
    private static String normalizeViolation(SubmitRequest request) {
        String v = request.violation() == null ? "" : request.violation().trim().toUpperCase();
        if (KNOWN_VIOLATIONS.contains(v)) return v;
        return request.tabSwitchDetected() ? "TAB_SWITCH" : null;
    }

    /** Strict quiz (more questions, 80% to pass) for forks and for high code similarity. */
    private boolean isStrict(GitRepository repo) {
        return Boolean.TRUE.equals(repo.getForkedFromGitHub()) || isHighSimilarity(repo.getId());
    }

    /** True when this repo's top clone match is at or above the quiz-trigger similarity. */
    private boolean isHighSimilarity(Long repoId) {
        return cloneMatchRepository.findFirstByRepositoryIdOrderBySimilarityScoreDesc(repoId)
                .map(m -> m.getSimilarityScore() >= CloneDetectionService.QUIZ_TRIGGER_SIMILARITY)
                .orElse(false);
    }
}
