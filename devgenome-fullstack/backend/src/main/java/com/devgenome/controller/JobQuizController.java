package com.devgenome.controller;

import com.devgenome.entity.JobQuiz;
import com.devgenome.repository.JobQuizRepository;
import com.devgenome.util.SimpleRateLimiter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Job-related quiz. /api/recruiter/** needs sign-in; /api/public/job-quiz/** is reached through
 * an unguessable token. Candidate code is never executed on the server: it runs in the candidate's
 * browser, which sends back outputs that are compared here with the expected values.
 */
@RestController
public class JobQuizController {

    private static final int MINUTES = 30;
    private static final Duration LINK_LIFE = Duration.ofDays(7);
    private static final String[] LEVELS = {"Easy", "Medium", "Hard"};

    private record Mcq(String skill, int level, String text, List<String> options) {} // options[0] is correct
    private record Code(String id, int level, String prompt, List<String> args, List<String> expected) {}

    public record Invite(String to, String role, List<String> skills, Long repoId, Double fitScore) {}
    public record CodeAnswer(String id, String code, List<JsonNode> outputs, String lang) {}
    public record Submission(Map<Integer, String> answers, List<CodeAnswer> code, int tabSwitches) {}

    private final JobQuizRepository quizzes;
    private final com.devgenome.service.CodeRunner runner;
    private final com.devgenome.repository.JobPostRepository jobs;
    private final com.devgenome.service.github.GitHubApiClient github;
    private final com.devgenome.repository.GitRepositoryRepository repos;
    private final ObjectProvider<JavaMailSender> mailSender;
    private final SimpleRateLimiter rateLimiter;
    private final ObjectMapper json;
    private final List<Mcq> bank;
    private final List<Code> coding;
    @Value("${spring.mail.host:}") private String mailHost;
    @Value("${devgenome.mail.from:}") private String from;
    @Value("${devgenome.app-url}") private String appUrl;

    public JobQuizController(JobQuizRepository quizzes, ObjectProvider<JavaMailSender> mailSender,
                             SimpleRateLimiter rateLimiter, ObjectMapper json,
                             com.devgenome.repository.GitRepositoryRepository repos,
                             com.devgenome.service.github.GitHubApiClient github,
                             com.devgenome.repository.JobPostRepository jobs,
                             com.devgenome.service.CodeRunner runner,
                             @Value("${devgenome.quiz-dir:private}") String quizDir) throws IOException {
        this.coding = List.of(json.readValue(read(quizDir, "coding.json"), Code[].class));
        this.runner = runner;
        this.jobs = jobs;
        this.github = github;
        this.repos = repos;
        this.quizzes = quizzes;
        this.mailSender = mailSender;
        this.rateLimiter = rateLimiter;
        this.json = json;
        this.bank = read(quizDir, "quiz-bank.txt")
                .lines().filter(l -> !l.isBlank()).map(l -> l.split("\\|"))
                .map(p -> new Mcq(p[0], Integer.parseInt(p[1]), p[2], List.of(p).subList(3, p.length))).toList();
    }

    /** The real questions live outside Git (QUIZ_DIR); the repository only ships samples. */
    private static String read(String dir, String name) throws IOException {
        var file = java.nio.file.Path.of(dir, name);
        if (java.nio.file.Files.exists(file)) return java.nio.file.Files.readString(file);
        org.slf4j.LoggerFactory.getLogger(JobQuizController.class).warn("{} not found, using SAMPLE questions", file);
        return new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8);
    }

    @PostMapping("/api/recruiter/quiz/invite")
    public Map<String, Object> invite(@RequestBody Invite req, Authentication auth) {
        String to = req.to() == null ? "" : req.to().trim();
        boolean isEmail = to.matches("[^@\\s,;<>]+@[^@\\s,;<>]+\\.[^@\\s,;<>]+");
        String login = to.startsWith("@") ? to.substring(1) : to;
        if (!isEmail && !login.matches("[A-Za-z0-9][A-Za-z0-9-]{0,38}")) {
            throw bad("Enter an email address or a GitHub username.");
        }
        if (!rateLimiter.tryAcquire("mail:" + auth.getName(), 20, Duration.ofHours(1))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        JobQuiz quiz = new JobQuiz();
        quiz.token = UUID.randomUUID().toString();
        quiz.recruiterLogin = auth.getName();
        if (!isEmail) {
            String found = github.fetchPublicEmail(login);
            to = found != null ? found : "@" + login; // "@login" means no public email
        }
        quiz.candidateEmail = to;
        quiz.repoId = req.repoId();
        quiz.fitScore = req.fitScore();
        if (auth.getPrincipal() instanceof org.springframework.security.oauth2.core.user.OAuth2User u) {
            quiz.recruiterEmail = u.getAttribute("email");
        }
        String role = req.role() == null ? "" : req.role().replaceAll("[\\r\\n]+", " ").trim();
        quiz.role = role.isEmpty() || role.length() > 100 ? "Software developer" : role;
        quiz.questionIds = pick(req.skills() == null ? List.of() : req.skills());
        quiz.createdAt = Instant.now();
        quizzes.save(quiz);

        return deliver(quiz, "");
    }

    public record NewJob(String role, List<String> skills) {}
    public record Application(String github, String email, String linkedin, boolean consent) {}
    public record Contact(String email, String linkedin) {}

    /** Returns a clean https://linkedin.com/in/... link, or null when the text is not a LinkedIn profile. */
    private static String cleanLinkedin(String in) {
        if (in == null || in.isBlank()) return null;
        String s = in.trim();
        if (!s.toLowerCase().startsWith("http")) s = "https://" + s;
        s = s.replaceAll("(?i)^https?://", "https://").replaceAll("[?#].*$", "").replaceAll("/+$", "");
        return s.matches("(?i)https://([a-z]{2,3}\\.)?linkedin\\.com/in/[A-Za-z0-9%_-]{3,100}") ? s : null;
    }

    @PostMapping("/api/recruiter/quiz/job")
    public Map<String, String> createJob(@RequestBody NewJob req, Authentication auth) {
        var job = new com.devgenome.entity.JobPost();
        job.token = UUID.randomUUID().toString();
        job.recruiterLogin = auth.getName();
        if (auth.getPrincipal() instanceof org.springframework.security.oauth2.core.user.OAuth2User u) {
            job.recruiterEmail = u.getAttribute("email");
        }
        String role = req.role() == null ? "" : req.role().replaceAll("[\\r\\n]+", " ").trim();
        job.role = role.isEmpty() || role.length() > 100 ? "Software developer" : role;
        job.skills = req.skills() == null ? "" : String.join(",", req.skills());
        jobs.save(job);
        return Map.of("link", appUrl + "/apply/" + job.token);
    }

    @GetMapping("/api/public/apply/{token}")
    public Map<String, String> job(@PathVariable String token) {
        return Map.of("role", post(token).role);
    }

    /** The quiz link goes only to the applicant's inbox, never back in this response. */
    @PostMapping("/api/public/apply/{token}")
    public Map<String, Boolean> apply(@PathVariable String token, @RequestBody Application req) {
        var job = post(token);
        String email = req.email() == null ? "" : req.email().trim();
        String login = req.github() == null ? "" : req.github().trim();
        if (!req.consent() || !email.matches("[^@\\s,;<>]+@[^@\\s,;<>]+\\.[^@\\s,;<>]+")
                || !login.matches("[A-Za-z0-9][A-Za-z0-9-]{0,38}")) {
            throw bad("Check your details.");
        }
        if (quizzes.existsByJobIdAndCandidateEmailIgnoreCase(job.id, email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        String linkedin = cleanLinkedin(req.linkedin());
        if (req.linkedin() != null && !req.linkedin().isBlank() && linkedin == null) {
            throw bad("Enter your LinkedIn profile link, like linkedin.com/in/your-name.");
        }
        // Public endpoint that sends mail, so cap it per job and overall.
        if (!rateLimiter.tryAcquire("apply:" + token, 30, Duration.ofHours(1))
                || !rateLimiter.tryAcquire("apply:all", 100, Duration.ofHours(1))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        JobQuiz quiz = new JobQuiz();
        quiz.token = UUID.randomUUID().toString();
        quiz.jobId = job.id;
        quiz.recruiterLogin = job.recruiterLogin;
        quiz.recruiterEmail = job.recruiterEmail;
        quiz.candidateEmail = email;
        quiz.githubUsername = login;
        quiz.candidateLinkedin = linkedin;
        quiz.role = job.role;
        quiz.questionIds = pick(List.of(job.skills.split(",")));
        quiz.createdAt = Instant.now();
        quizzes.save(quiz);
        return Map.of("sent", (Boolean) deliver(quiz, "").get("sent"));
    }

    private com.devgenome.entity.JobPost post(String token) {
        return jobs.findByToken(token).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** Also serves as the reminder: same link, with a fresh 7 days if it was never opened. */
    @PostMapping("/api/recruiter/quiz/{id}/resend")
    public Map<String, Object> resend(@PathVariable Long id, Authentication auth) {
        JobQuiz quiz = owned(id, auth);
        if (quiz.submittedAt != null || Boolean.TRUE.equals(quiz.cancelled) || Boolean.TRUE.equals(quiz.cancelled)) throw bad("This quiz is closed.");
        if (!rateLimiter.tryAcquire("mail:" + auth.getName(), 20, Duration.ofHours(1))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        if (quiz.startedAt == null) quiz.createdAt = Instant.now();
        quizzes.save(quiz);
        return deliver(quiz, "Reminder: ");
    }

    @PostMapping("/api/recruiter/quiz/{id}/cancel")
    public void cancel(@PathVariable Long id, Authentication auth) {
        JobQuiz quiz = owned(id, auth);
        quiz.cancelled = true;
        quizzes.save(quiz);
    }

    private record Message(String subject, String body) {}

    private Message decisionMessage(JobQuiz quiz, String value) {
        boolean shortlisted = value.equals("SHORTLISTED");
        String body = "Hello,\n\n" + (shortlisted
                ? "Good news: you have been shortlisted for the " + quiz.role + " role. The recruiter will contact you about the next steps."
                : "Thank you for your time and interest in the " + quiz.role + " role. We will not be moving forward with your application. We wish you the best.")
                + "\n";
        return new Message("Your application for the " + quiz.role + " role", body);
    }

    /** notify=false only records the decision, so the recruiter can message the candidate from Gmail or LinkedIn instead. */
    @PostMapping("/api/recruiter/quiz/{id}/decision")
    public Map<String, Object> decide(@PathVariable Long id, @RequestParam String value,
                                      @RequestParam(defaultValue = "true") boolean notify, Authentication auth) {
        if (!Set.of("SHORTLISTED", "REJECTED").contains(value)) throw bad("Unknown decision.");
        JobQuiz quiz = owned(id, auth);
        if (value.equals(quiz.decision)) return Map.of(); // never email the same decision twice
        quiz.decision = value;
        quiz.notifiedAt = null;
        quiz = quizzes.save(quiz);
        return notify ? sendDecision(quiz) : Map.of();
    }

    /** Emails the decision from the server (needs the mail settings). */
    @PostMapping("/api/recruiter/quiz/{id}/notify")
    public Map<String, Object> notifyCandidate(@PathVariable Long id, Authentication auth) {
        JobQuiz quiz = owned(id, auth);
        if (quiz.decision == null) throw bad("Shortlist or reject the candidate first.");
        if (!rateLimiter.tryAcquire("mail:" + auth.getName(), 20, Duration.ofHours(1))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        return sendDecision(quiz);
    }

    /** The recruiter sent the message themselves (Gmail, LinkedIn...), so the candidate now waits for the next step. */
    @PostMapping("/api/recruiter/quiz/{id}/messaged")
    public void messaged(@PathVariable Long id, Authentication auth) {
        JobQuiz quiz = owned(id, auth);
        if (quiz.decision == null) throw bad("Shortlist or reject the candidate first.");
        quiz.notifiedAt = Instant.now();
        quizzes.save(quiz);
    }

    private Map<String, Object> sendDecision(JobQuiz quiz) {
        Message m = decisionMessage(quiz, quiz.decision);
        String to = quiz.candidateEmail.startsWith("@") ? null : quiz.candidateEmail;
        boolean sent = mail(to, m.subject(), m.body());
        if (sent) {
            quiz.notifiedAt = Instant.now();
            quizzes.save(quiz);
        }
        return Map.of("sent", sent);
    }

    @PostMapping("/api/recruiter/quiz/{id}/delete")
    public void delete(@PathVariable Long id, Authentication auth) {
        quizzes.delete(owned(id, auth));
    }

    /** Candidate data is kept for 180 days at most. Runs daily. */
    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 86_400_000)
    public void purgeOld() {
        Instant cutoff = Instant.now().minus(Duration.ofDays(180));
        quizzes.deleteAll(quizzes.findByCreatedAtBefore(cutoff));
    }

    @GetMapping(value = "/api/recruiter/quiz/{id}/report", produces = "application/pdf")
    public org.springframework.http.ResponseEntity<byte[]> report(@PathVariable Long id, Authentication auth) {
        JobQuiz q = owned(id, auth);
        var repo = q.repoId == null ? null : repos.findById(q.repoId).orElse(null);
        var out = new java.io.ByteArrayOutputStream();
        var doc = new com.lowagie.text.Document();
        com.lowagie.text.pdf.PdfWriter.getInstance(doc, out);
        doc.open();
        for (String line : new String[]{
                "Candidate report", "",
                "Candidate: " + (q.githubUsername != null ? "@" + q.githubUsername + ", " : "") + q.candidateEmail,
                "Role: " + q.role,
                "Repository: " + (repo == null ? "not linked" : repo.getFullName()),
                "Job fit: " + (q.fitScore == null ? "not available" : Math.round(q.fitScore)),
                "Ownership check: " + (repo == null ? "not available" : repo.getOwnershipVerificationStatus()),
                "Quiz score: " + (q.score == null ? "not completed" : q.score + "%"),
                "By level: " + (q.breakdown == null ? "-" : q.breakdown),
                "Tab switches: " + (q.tabSwitches == null ? "-" : q.tabSwitches),
                "Decision: " + (q.decision == null ? "none" : q.decision),
                "", "Submitted code", q.code == null ? "-" : q.code,
                "Scores are indicators to support a decision, not a verdict on ability."}) {
            doc.add(new com.lowagie.text.Paragraph(line.isEmpty() ? " " : line));
        }
        doc.close();
        return org.springframework.http.ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=candidate-" + id + ".pdf")
                .body(out.toByteArray());
    }

    private JobQuiz owned(Long id, Authentication auth) {
        return quizzes.findById(id).filter(q -> auth.getName().equals(q.recruiterLogin))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private Map<String, Object> deliver(JobQuiz quiz, String prefix) {
        String subject = prefix + "Quiz for the " + quiz.role + " role";
        String body = "Hello,\n\nPlease take this " + MINUTES + " minute quiz for the " + quiz.role
                + " role. It has multiple choice and coding questions. You get one attempt, and the link works for 7 days:\n\n"
                + appUrl + "/quiz/" + quiz.token + "\n\nYour score and code will be shared with the recruiter."
                + "\nBefore you start, please enter your email ID and LinkedIn profile link on the quiz page (or reply to this message with them) so the recruiter can contact you.\n";
        String email = quiz.candidateEmail.startsWith("@") ? "" : quiz.candidateEmail;
        return Map.of("sent", !email.isEmpty() && mail(email, subject, body), "email", email, "link", appUrl + "/quiz/" + quiz.token, "subject", subject, "body", body);
    }

    private boolean mail(String to, String subject, String body) {
        JavaMailSender sender = mailSender.getIfAvailable();
        var log = org.slf4j.LoggerFactory.getLogger(JobQuizController.class);
        if (to == null) return false;
        if (sender == null || mailHost.isBlank() || from.isBlank()) {
            log.warn("Email not sent: MAIL_HOST or MAIL_FROM/MAIL_USERNAME is not set");
            return false;
        }
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(from);
            msg.setTo(to);
            msg.setSubject(subject);
            msg.setText(body);
            sender.send(msg);
            return true;
        } catch (org.springframework.mail.MailException e) {
            log.warn("Email not sent: {}", e.getMessage());
            return false;
        }
    }

    /** 3 multiple choice per level (job skills first, then general) plus 1 coding task per level. */
    private String pick(List<String> skills) {
        Set<String> wanted = new HashSet<>();
        for (String s : skills) wanted.add("postgresql".equals(s) || "mysql".equals(s) ? "sql" : s);
        List<String> ids = new ArrayList<>();
        Random random = new Random();
        for (int level = 1; level <= 3; level++) {
            List<Integer> own = new ArrayList<>(), general = new ArrayList<>();
            for (int i = 0; i < bank.size(); i++) {
                if (bank.get(i).level() != level) continue;
                if (wanted.contains(bank.get(i).skill())) own.add(i);
                else if (bank.get(i).skill().equals("general")) general.add(i);
            }
            Collections.shuffle(own);
            Collections.shuffle(general);
            own.addAll(general);
            own.stream().limit(3).forEach(i -> ids.add(String.valueOf(i)));
            int l = level;
            List<Code> tasks = coding.stream().filter(c -> c.level() == l).toList();
            ids.add(tasks.get(random.nextInt(tasks.size())).id());
        }
        return String.join(",", ids);
    }

    @GetMapping("/api/recruiter/quiz/results")
    public List<Map<String, Object>> results(Authentication auth) {
        return quizzes.findByRecruiterLoginOrderByCreatedAtDesc(auth.getName()).stream().map(q -> {
            Map<String, Object> m = new HashMap<>();
            m.put("id", q.id);
            m.put("email", q.candidateEmail);
            m.put("role", q.role);
            m.put("status", q.submittedAt != null ? "Completed" : q.startedAt != null ? "Started" : "Invited");
            m.put("score", q.score);
            m.put("breakdown", q.breakdown);
            m.put("tabSwitches", q.tabSwitches);
            m.put("late", q.late);
            m.put("code", q.code);
            m.put("github", q.githubUsername);
            m.put("linkedin", q.candidateLinkedin);
            m.put("link", appUrl + "/quiz/" + q.token);
            var repo = q.repoId == null ? null : repos.findById(q.repoId).orElse(null);
            m.put("repo", repo == null ? null : repo.getFullName());
            String check = repo == null ? null : repo.getOwnershipVerificationStatus();
            m.put("cloneWarning", check != null && !check.equals("NOT_REQUIRED") && !check.equals("PASSED"));
            m.put("fitScore", q.fitScore);
            m.put("decision", q.decision);
            m.put("notified", q.notifiedAt != null);
            if (q.decision != null) {
                Message msg = decisionMessage(q, q.decision);
                m.put("messageSubject", msg.subject());
                m.put("messageBody", msg.body());
            }
            if (Boolean.TRUE.equals(q.cancelled)) m.put("status", "Cancelled");
            return m;
        }).toList();
    }

    @PostMapping("/api/public/job-quiz/{token}/start")
    public Map<String, Object> start(@PathVariable String token, @RequestBody(required = false) Contact contact) throws IOException {
        JobQuiz quiz = open(token);
        boolean changed = false;
        if (quiz.startedAt == null) {
            quiz.startedAt = Instant.now();
            changed = true;
        }
        if (contact != null) {
            String linkedin = cleanLinkedin(contact.linkedin());
            if (linkedin != null) { quiz.candidateLinkedin = linkedin; changed = true; }
            // Only fills in a missing email (invited by GitHub username); never replaces one the recruiter already has.
            String email = contact.email() == null ? "" : contact.email().trim();
            if (quiz.candidateEmail.startsWith("@") && email.matches("[^@\\s,;<>]+@[^@\\s,;<>]+\\.[^@\\s,;<>]+")) {
                quiz.candidateEmail = email;
                changed = true;
            }
        }
        if (changed) quiz = quizzes.save(quiz);
        List<Map<String, Object>> questions = new ArrayList<>();
        for (String id : quiz.questionIds.split(",")) {
            if (id.startsWith("c")) {
                Code c = task(id);
                List<JsonNode> args = new ArrayList<>();
                for (String a : c.args()) args.add(json.readTree(a));
                questions.add(Map.of("id", id, "level", LEVELS[c.level() - 1], "prompt", c.prompt(), "tests", args));
            } else {
                Mcq q = bank.get(Integer.parseInt(id));
                List<String> options = new ArrayList<>(q.options());
                Collections.shuffle(options);
                questions.add(Map.of("id", id, "level", LEVELS[q.level() - 1], "prompt", q.text(), "options", options));
            }
        }
        long left = Duration.between(Instant.now(), quiz.startedAt.plus(Duration.ofMinutes(MINUTES))).toSeconds();
        return Map.of("role", quiz.role, "secondsLeft", Math.max(0, left), "questions", questions,
                "languages", runner.enabled() ? List.of("javascript", "java", "python") : List.of("javascript"));
    }

    @PostMapping("/api/public/job-quiz/{token}/submit")
    public Map<String, String> submit(@PathVariable String token, @RequestBody Submission sub) throws IOException {
        JobQuiz quiz = open(token);
        if (quiz.startedAt == null) throw bad("Start the quiz first.");
        double[] got = new double[3], max = new double[3];
        StringBuilder code = new StringBuilder();
        for (String id : quiz.questionIds.split(",")) {
            if (id.startsWith("c")) {
                Code c = task(id);
                int level = c.level() - 1;
                double weight = c.level() * 2; // coding counts double
                max[level] += weight;
                CodeAnswer a = sub.code() == null ? null
                        : sub.code().stream().filter(x -> id.equals(x.id())).findFirst().orElse(null);
                if (a == null) continue;
                int passed = 0;
                String source = a.code() == null ? "" : a.code();
                String lang = a.lang() == null ? "javascript" : a.lang();
                List<JsonNode> outputs = a.outputs();
                if (lang.equals("java") || lang.equals("python")) {
                    try {
                        if (!runner.enabled() || source.length() > 5000) throw new IllegalStateException();
                        outputs = runner.run(lang, source, c.args());
                    } catch (Exception e) {
                        max[level] -= weight; // don't score a runner outage as zero
                        code.append("// ").append(LEVELS[level]).append(" (").append(lang).append("): could not be run, review by hand\n")
                                .append(source, 0, Math.min(source.length(), 5000)).append("\n\n");
                        continue;
                    }
                }
                for (int i = 0; i < c.expected().size(); i++) {
                    if (outputs != null && i < outputs.size()
                            && json.readTree(c.expected().get(i)).equals(outputs.get(i))) passed++;
                }
                got[level] += weight * passed / c.expected().size();
                code.append("// ").append(LEVELS[level]).append(" (").append(lang).append("): ").append(passed).append("/").append(c.expected().size())
                        .append(" tests passed\n").append(source, 0, Math.min(source.length(), 5000)).append("\n\n");
            } else {
                int i = Integer.parseInt(id);
                Mcq q = bank.get(i);
                max[q.level() - 1] += q.level();
                if (sub.answers() != null && q.options().get(0).equals(sub.answers().get(i))) got[q.level() - 1] += q.level();
            }
        }
        quiz.submittedAt = Instant.now();
        quiz.late = quiz.submittedAt.isAfter(quiz.startedAt.plus(Duration.ofMinutes(MINUTES)).plusSeconds(60));
        quiz.score = quiz.late ? 0.0 : Math.round(1000 * (got[0] + got[1] + got[2]) / (max[0] + max[1] + max[2])) / 10.0;
        List<String> parts = new ArrayList<>();
        for (int l = 0; l < 3; l++) parts.add(LEVELS[l] + " " + Math.round(100 * got[l] / Math.max(1, max[l])) + "%");
        quiz.breakdown = String.join(" · ", parts);
        quiz.tabSwitches = Math.max(0, sub.tabSwitches());
        quiz.code = code.toString();
        quizzes.save(quiz);
        mail(quiz.recruiterEmail, "Quiz completed: " + quiz.candidateEmail,
                quiz.candidateEmail + " scored " + quiz.score + "% for " + quiz.role + ".\n\n" + appUrl + "/recruiter/results\n");
        return Map.of("status", "submitted");
    }

    /** A quiz that can still be taken: exists, not submitted, not expired. */
    private JobQuiz open(String token) {
        JobQuiz quiz = quizzes.findByToken(token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (quiz.submittedAt != null || quiz.createdAt.plus(LINK_LIFE).isBefore(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.GONE);
        }
        return quiz;
    }

    private Code task(String id) {
        return coding.stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
