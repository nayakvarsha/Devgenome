package com.devgenome.config;

import com.devgenome.entity.AppUser;
import com.devgenome.entity.GitRepository;
import com.devgenome.repository.AppUserRepository;
import com.devgenome.repository.GitRepositoryRepository;
import com.devgenome.service.github.GitHubApiClient;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;

/**
 * Runs once, right after Spring Security completes the GitHub OAuth2 flow.
 * Responsible for turning "GitHub says this person is logged in" into
 * "we have an AppUser row and their repos in our own database" —
 * this is the piece that was previously stubbed out.
 */
@Component
public class OAuth2SuccessHandler extends SimpleUrlAuthenticationSuccessHandler {

    private final AppUserRepository appUserRepository;
    private final GitRepositoryRepository gitRepositoryRepository;
    private final GitHubApiClient gitHubApiClient;
    private final OAuth2AuthorizedClientService authorizedClientService;

    public OAuth2SuccessHandler(
            AppUserRepository appUserRepository,
            GitRepositoryRepository gitRepositoryRepository,
            GitHubApiClient gitHubApiClient,
            OAuth2AuthorizedClientService authorizedClientService
    ) {
        this.appUserRepository = appUserRepository;
        this.gitRepositoryRepository = gitRepositoryRepository;
        this.gitHubApiClient = gitHubApiClient;
        this.authorizedClientService = authorizedClientService;
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication
    ) throws IOException, ServletException {

        OAuth2AuthenticationToken oauthToken = (OAuth2AuthenticationToken) authentication;
        OAuth2User oauthUser = oauthToken.getPrincipal();

        String githubUsername = oauthUser.getAttribute("login");
        Object githubIdAttribute = oauthUser.getAttribute("id");
        String githubUserId = String.valueOf(githubIdAttribute);
        String avatarUrl = oauthUser.getAttribute("avatar_url");

        // The access token Spring Security got from GitHub during the OAuth
        // handshake — needed to call the GitHub API on this user's behalf.
        String accessToken = authorizedClientService
                .loadAuthorizedClient(oauthToken.getAuthorizedClientRegistrationId(), oauthToken.getName())
                .getAccessToken()
                .getTokenValue();

        // Find existing user or create a new one.
        AppUser user = appUserRepository.findByGithubUsername(githubUsername)
                .orElseGet(AppUser::new);

        user.setGithubUsername(githubUsername);
        user.setGithubUserId(githubUserId);
        user.setAvatarUrl(avatarUrl);
        user.setGithubAccessToken(accessToken);
        user = appUserRepository.save(user);

        // On first login (or any login), sync their repo list.
        // Uses the ETag-caching GitHubApiClient already built — pass null
        // as the previous ETag since we don't have a stored one for a
        // freshly-created user; for returning users you'd look up their
        // stored ETag from GitRepository/github_cache_meta first.
        GitHubApiClient.ConditionalResult<List<GitHubApiClient.RepoSummary>> result =
                gitHubApiClient.fetchUserRepos(accessToken, null);

        if (!result.notModified() && result.body() != null) {
            for (GitHubApiClient.RepoSummary summary : result.body()) {
                boolean alreadyExists = gitRepositoryRepository.findByOwnerId(user.getId()).stream()
                        .anyMatch(r -> r.getFullName().equals(summary.fullName()));

                if (!alreadyExists) {
                    GitRepository repo = new GitRepository();
                    repo.setOwner(user);
                    repo.setFullName(summary.fullName());
                    repo.setCloneUrl(summary.cloneUrl());
                    repo.setPrimaryLanguage(summary.primaryLanguage());
                    repo.setLastEtag(result.etag());
                    gitRepositoryRepository.save(repo);
                }
            }
        }

        // Store the app's own user id in the session so /api/auth/me
        // and the frontend can identify "who is currently logged in"
        // without re-parsing the OAuth2 principal on every request.
        request.getSession().setAttribute("appUserId", user.getId());

        // Send the browser to the SPA's dashboard route instead of a
        // default Spring landing page.
        getRedirectStrategy().sendRedirect(request, response, "http://localhost:5173/dashboard");
    }
}
