package com.devgenome.controller;

import com.devgenome.service.jobmatch.JobMatchService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Recruiter job matching. The recruiter analyzes a few repositories through the normal
 * {@code POST /api/public/analyze-batch}, then asks which of them fit a role. Reads only
 * already-analyzed data and returns DTOs, so it is safe under /api/public/** (no login).
 */
@RestController
@RequestMapping("/api/public")
public class JobMatchController {

    private final JobMatchService jobMatchService;

    public JobMatchController(JobMatchService jobMatchService) {
        this.jobMatchService = jobMatchService;
    }

    public record MatchRequest(String role, String description, List<String> skills, List<Long> repoIds) {}

    @PostMapping("/job-match")
    public JobMatchService.MatchResult match(@RequestBody MatchRequest body) {
        if (body == null) {
            throw new IllegalArgumentException("Missing request body.");
        }
        return jobMatchService.match(body.role(), body.description(), body.skills(), body.repoIds());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badInput(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }
}
