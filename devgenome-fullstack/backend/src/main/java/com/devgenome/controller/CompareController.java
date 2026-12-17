package com.devgenome.controller;

import com.devgenome.service.clone.CloneDetectionService;
import com.devgenome.util.SimpleRateLimiter;
import org.eclipse.jgit.api.Git;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.util.FileSystemUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.nio.file.Files;
import java.time.Duration;
import java.util.*;

/** Direct two-repo comparison, so a check never depends on what happens to be in the database. */
@RestController
public class CompareController {

    public record Request(String repo, String original) {}

    private final CloneDetectionService clones;
    private final SimpleRateLimiter rateLimiter;

    public CompareController(CloneDetectionService clones, SimpleRateLimiter rateLimiter) {
        this.clones = clones;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/api/recruiter/compare")
    public Map<String, Object> compare(@RequestBody Request req, Authentication auth) throws Exception {
        String a = url(req.repo()), b = url(req.original());
        if (a.equalsIgnoreCase(b)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter two different repos.");
        if (!rateLimiter.tryAcquire("compare:" + auth.getName(), 10, Duration.ofHours(1))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        var matches = clones.compareAgainstStored(fingerprint(a), Map.of("original", fingerprint(b)));
        double similarity = matches.isEmpty() ? 0 : matches.get(0).similarityScore();
        return Map.of("similarity", similarity, "copied", similarity >= CloneDetectionService.QUIZ_TRIGGER_SIMILARITY);
    }

    /** Only public github.com repositories, so the server can't be pointed at other hosts. */
    private static String url(String input) {
        String s = input == null ? "" : input.trim().replaceAll("/+$", "").replaceAll("\\.git$", "");
        if (!s.matches("https://github\\.com/[A-Za-z0-9-]+/[A-Za-z0-9._-]+")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use links like https://github.com/owner/repo");
        }
        return s + ".git";
    }

    private Set<Long> fingerprint(String url) throws Exception {
        File dir = Files.createTempDirectory("compare").toFile();
        try {
            // Only the latest files are compared, so skip history; give up on very large downloads.
            long deadline = System.currentTimeMillis() + 90_000;
            Git.cloneRepository().setURI(url).setDirectory(dir).setDepth(1).setTimeout(30)
                    .setProgressMonitor(new org.eclipse.jgit.lib.EmptyProgressMonitor() {
                        @Override
                        public boolean isCancelled() {
                            return System.currentTimeMillis() > deadline;
                        }
                    })
                    .call().close();
            return clones.fingerprintRepo(dir);
        } finally {
            FileSystemUtils.deleteRecursively(dir);
        }
    }
}
