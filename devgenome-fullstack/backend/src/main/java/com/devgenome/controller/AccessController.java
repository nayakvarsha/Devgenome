package com.devgenome.controller;

import com.devgenome.config.RecruiterAccessConfig;
import com.devgenome.entity.RecruiterAccess;
import com.devgenome.repository.RecruiterAccessRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

/** Recruiters ask for access here; admins (ADMINS env variable) approve them. Sign-in required. */
@RestController
@RequestMapping("/api/access")
public class AccessController {

    public record AccessRequest(String company) {}
    public record Decision(boolean approve) {}

    private final RecruiterAccessRepository requests;
    private final RecruiterAccessConfig access;

    public AccessController(RecruiterAccessRepository requests, RecruiterAccessConfig access) {
        this.requests = requests;
        this.access = access;
    }

    @GetMapping("/me")
    public Map<String, Object> me(Authentication auth) {
        String login = login(auth);
        String status = access.isRecruiter(login) ? "APPROVED"
                : requests.findByLoginIgnoreCase(login).map(r -> r.status).orElse("NONE");
        return Map.of("status", status, "admin", access.isAdmin(login));
    }

    @PostMapping("/request")
    public void request(@RequestBody AccessRequest req, Authentication auth) {
        String company = req.company() == null ? "" : req.company().trim();
        if (company.isEmpty() || company.length() > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String login = login(auth);
        if (requests.findByLoginIgnoreCase(login).isPresent()) return; // one request per account
        RecruiterAccess row = new RecruiterAccess();
        row.login = login;
        row.company = company;
        row.status = "PENDING";
        requests.save(row);
    }

    @GetMapping("/requests")
    public List<RecruiterAccess> all(Authentication auth) {
        requireAdmin(auth);
        return requests.findAll();
    }

    @PostMapping("/requests/{id}")
    public void decide(@PathVariable Long id, @RequestBody Decision decision, Authentication auth) {
        requireAdmin(auth);
        RecruiterAccess row = requests.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        row.status = decision.approve() ? "APPROVED" : "REJECTED";
        requests.save(row);
    }

    private void requireAdmin(Authentication auth) {
        if (!access.isAdmin(login(auth))) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    private static String login(Authentication auth) {
        if (auth != null && auth.getPrincipal() instanceof OAuth2User u && u.getAttribute("login") != null) {
            return u.getAttribute("login");
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }
}
