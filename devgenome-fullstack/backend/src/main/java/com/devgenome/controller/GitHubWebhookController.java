package com.devgenome.controller;

import com.devgenome.entity.GitRepository;
import com.devgenome.repository.GitRepositoryRepository;
import com.devgenome.service.AnalysisOrchestrationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

@RestController
@RequestMapping("/api/webhooks")
public class GitHubWebhookController {

    private final GitRepositoryRepository gitRepositoryRepository;
    private final AnalysisOrchestrationService analysisOrchestrationService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${devgenome.github.webhook-secret}")
    private String webhookSecret;

    public GitHubWebhookController(
            GitRepositoryRepository gitRepositoryRepository,
            AnalysisOrchestrationService analysisOrchestrationService
    ) {
        this.gitRepositoryRepository = gitRepositoryRepository;
        this.analysisOrchestrationService = analysisOrchestrationService;
    }

    @PostMapping("/github")
    public ResponseEntity<String> handleGitHubWebhook(
            @RequestHeader("X-Hub-Signature-256") String signatureHeader,
            @RequestHeader("X-GitHub-Event") String eventType,
            @RequestBody String rawPayload
    ) {
        if (!isValidSignature(rawPayload, signatureHeader)) {
            return ResponseEntity.status(401).body("Invalid signature");
        }

        if (!"push".equals(eventType)) {
            // Ignore non-push events for now (could handle pull_request, etc. later)
            return ResponseEntity.ok("Ignored event type: " + eventType);
        }

        try {
            JsonNode payload = objectMapper.readTree(rawPayload);
            String repoFullName = payload.path("repository").path("full_name").asText();

            Optional<GitRepository> repoOpt = gitRepositoryRepository.findAll().stream()
                    .filter(r -> r.getFullName().equals(repoFullName))
                    .findFirst();

            if (repoOpt.isEmpty()) {
                return ResponseEntity.ok("Repository not tracked, ignoring: " + repoFullName);
            }

            GitRepository repo = repoOpt.get();
            Long userId = repo.getOwner().getId();

            // Respond fast — GitHub times out slow webhook handlers.
            // Real analysis runs asynchronously via @Async.
            analysisOrchestrationService.analyzeRepository(repo.getId(), userId);

            return ResponseEntity.ok("Re-analysis triggered for " + repoFullName);

        } catch (Exception e) {
            return ResponseEntity.status(500).body("Error processing webhook: " + e.getMessage());
        }
    }

    /**
     * Verifies GitHub's HMAC-SHA256 webhook signature so random requests
     * can't fake push events and trigger fake re-analysis jobs.
     */
    private boolean isValidSignature(String payload, String signatureHeader) {
        try {
            if (signatureHeader == null || !signatureHeader.startsWith("sha256=")) {
                return false;
            }
            String expectedSignature = signatureHeader.substring("sha256=".length());

            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hash = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));

            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                hexString.append(String.format("%02x", b));
            }

            return hexString.toString().equals(expectedSignature);
        } catch (Exception e) {
            return false;
        }
    }
}
