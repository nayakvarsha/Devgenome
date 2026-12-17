package com.devgenome.service.github;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/**
 * Thin wrapper around GitHub's REST API. Handles conditional (ETag-based)
 * requests so re-fetching unchanged data doesn't burn rate-limit budget.
 */
@Service
public class GitHubApiClient {

    private final RestTemplate restTemplate = new RestTemplate();
    private static final String API_BASE = "https://api.github.com";

    /**
     * Optional server-side token used ONLY for reading public data when someone
     * pastes a link (no login). Without it GitHub allows ~60 requests/hour per
     * server IP; with it, 5000/hour. It needs no scopes — a token with zero
     * permissions is enough for public data.
     */
    @Value("${devgenome.github.api-token:}")
    private String serverApiToken;

    public record RepoSummary(String fullName, String cloneUrl, String primaryLanguage) {}

    /** Public GitHub account (user or organisation). */
    public record PublicUser(String login, String id, String avatarUrl, String type) {}

    /** Public repository metadata returned by the REST API. */
    public record PublicRepo(String fullName, String primaryLanguage, boolean fork,
                             boolean archived, long sizeKb, String pushedAt,
                             String ownerLogin, String ownerId, String ownerAvatarUrl,
                             /** full name of the repo this was forked from, when GitHub tells us (single-repo lookups only) */
                             String parentFullName) {}

    public record ConditionalResult<T>(T body, String etag, boolean notModified) {}

    /**
     * Fetches the authenticated user's repositories.
     * Pass the previously stored ETag (or null on first call) to make this
     * a conditional request — GitHub returns 304 (free, doesn't count
     * against the rate limit) if nothing changed since.
     */
    public ConditionalResult<List<RepoSummary>> fetchUserRepos(String accessToken, String previousEtag) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        headers.set("Accept", "application/vnd.github+json");
        if (previousEtag != null) {
            headers.setIfNoneMatch(previousEtag);
        }

        HttpEntity<Void> entity = new HttpEntity<>(headers);

        try {
            ResponseEntity<Map[]> response = restTemplate.exchange(
                    API_BASE + "/user/repos?per_page=100",
                    HttpMethod.GET,
                    entity,
                    Map[].class
            );

            String newEtag = response.getHeaders().getETag();
            List<RepoSummary> repos = java.util.Arrays.stream(response.getBody() == null ? new Map[0] : response.getBody())
                    .map(m -> new RepoSummary(
                            (String) m.get("full_name"),
                            (String) m.get("clone_url"),
                            (String) m.get("language")
                    ))
                    .toList();

            return new ConditionalResult<>(repos, newEtag, false);

        } catch (HttpClientErrorException e) {
            // 304 — nothing changed, doesn't count against rate limit.
            if (e.getStatusCode().value() == 304) {
                return new ConditionalResult<>(null, previousEtag, true);
            }
            throw e;
        }
    }

    // ------------------------------------------------------------------
    // Public (no-login) lookups — used by the "analyze a GitHub link" flow
    // ------------------------------------------------------------------

    public PublicUser fetchPublicUser(String username) {
        Map<?, ?> m = getForObject(API_BASE + "/users/" + username, Map.class);
        if (m == null || m.get("login") == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "GitHub user \"" + username + "\" was not found.");
        }
        return new PublicUser(
                String.valueOf(m.get("login")),
                String.valueOf(m.get("id")),
                m.get("avatar_url") == null ? null : String.valueOf(m.get("avatar_url")),
                m.get("type") == null ? "User" : String.valueOf(m.get("type"))
        );
    }

    /** The email a user chose to show on their public profile, or null. Commit emails are deliberately not used. */
    public String fetchPublicEmail(String username) {
        Map<?, ?> m = getForObject(API_BASE + "/users/" + username, Map.class);
        return m == null || m.get("email") == null ? null : String.valueOf(m.get("email"));
    }

    private static final int PER_PAGE = 100;
    private static final int MAX_PAGES = 10; // hard stop: 1,000 repos

    /**
     * Most recently pushed public repos owned by the account. GitHub returns at most
     * 100 per page, so this follows pages until {@code limit} repos are collected or
     * the account has no more. Callers filter forks/empty/huge repos afterwards, so
     * pass a limit with headroom above the number of repos you actually want.
     */
    public List<PublicRepo> fetchPublicRepos(String username, int limit) {
        List<PublicRepo> all = new java.util.ArrayList<>();
        for (int page = 1; page <= MAX_PAGES && all.size() < limit; page++) {
            Map<?, ?>[] arr = getForObject(
                    API_BASE + "/users/" + username + "/repos?per_page=" + PER_PAGE
                            + "&page=" + page + "&type=owner&sort=pushed&direction=desc",
                    Map[].class);
            if (arr == null || arr.length == 0) break;
            for (Map<?, ?> m : arr) all.add(toPublicRepo(m));
            if (arr.length < PER_PAGE) break; // last page
        }
        return all;
    }

    public PublicRepo fetchPublicRepo(String owner, String repo) {
        Map<?, ?> m = getForObject(API_BASE + "/repos/" + owner + "/" + repo, Map.class);
        if (m == null || m.get("full_name") == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Repository \"" + owner + "/" + repo + "\" was not found, or it is private.");
        }
        return toPublicRepo(m);
    }

    private static PublicRepo toPublicRepo(Map<?, ?> m) {
        Object size = m.get("size");
        Map<?, ?> owner = m.get("owner") instanceof Map<?, ?> o ? o : Map.of();
        return new PublicRepo(
                String.valueOf(m.get("full_name")),
                m.get("language") == null ? null : String.valueOf(m.get("language")),
                Boolean.TRUE.equals(m.get("fork")),
                Boolean.TRUE.equals(m.get("archived")),
                size instanceof Number n ? n.longValue() : 0L,
                m.get("pushed_at") == null ? null : String.valueOf(m.get("pushed_at")),
                owner.get("login") == null ? null : String.valueOf(owner.get("login")),
                owner.get("id") == null ? null : String.valueOf(owner.get("id")),
                owner.get("avatar_url") == null ? null : String.valueOf(owner.get("avatar_url")),
                m.get("parent") instanceof Map<?, ?> parent && parent.get("full_name") != null
                        ? String.valueOf(parent.get("full_name")) : null
        );
    }

    private <T> T getForObject(String url, Class<T> type) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Accept", "application/vnd.github+json");
        headers.set("User-Agent", "DevGenome");
        if (serverApiToken != null && !serverApiToken.isBlank()) {
            headers.setBearerAuth(serverApiToken);
        }
        try {
            return restTemplate.exchange(url, HttpMethod.GET, new HttpEntity<Void>(headers), type).getBody();
        } catch (HttpClientErrorException e) {
            int code = e.getStatusCode().value();
            if (code == 404) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Not found on GitHub. Check the link — private repositories can't be analyzed from a link.");
            }
            if (code == 403 || code == 429) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "GitHub's API rate limit was reached. Try again in a few minutes"
                                + (serverApiToken == null || serverApiToken.isBlank()
                                ? " (the server admin can raise the limit by setting GITHUB_API_TOKEN)." : "."));
            }
            throw e;
        }
    }
}
