package com.devgenome.controller;

import com.devgenome.entity.AppUser;
import com.devgenome.repository.AppUserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AppUserRepository appUserRepository;

    public AuthController(AppUserRepository appUserRepository) {
        this.appUserRepository = appUserRepository;
    }

    public record CurrentUserResponse(Long id, String githubUsername, String avatarUrl) {}

    /**
     * Reads the app-level user id that OAuth2SuccessHandler stored in the
     * session after login. Returns 401 if no session/user is present,
     * which the frontend treats as "not logged in, show the Login page."
     */
    @GetMapping("/me")
    public ResponseEntity<CurrentUserResponse> currentUser(HttpServletRequest request) {
        Object appUserId = request.getSession().getAttribute("appUserId");
        if (appUserId == null) {
            return ResponseEntity.status(401).build();
        }

        return appUserRepository.findById((Long) appUserId)
                .map(u -> ResponseEntity.ok(new CurrentUserResponse(u.getId(), u.getGithubUsername(), u.getAvatarUrl())))
                .orElseGet(() -> ResponseEntity.status(401).build());
    }
}
