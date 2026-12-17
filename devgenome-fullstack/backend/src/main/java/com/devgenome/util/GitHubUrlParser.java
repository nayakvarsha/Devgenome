package com.devgenome.util;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * Turns whatever a person pastes into the "analyze a link" box into a safe
 * (owner, repo?) pair.
 *
 * Accepted shapes:
 *   https://github.com/octocat                      -> profile
 *   github.com/octocat/                             -> profile
 *   octocat                                         -> profile
 *   https://github.com/octocat/Hello-World          -> repo
 *   https://github.com/octocat/Hello-World.git      -> repo
 *   https://github.com/octocat/Hello-World/tree/main/src?tab=x -> repo
 *   git@github.com:octocat/Hello-World.git          -> repo
 *   octocat/Hello-World                             -> repo
 *
 * Security note: the rest of the system NEVER clones the raw string the user
 * typed. It only uses the validated owner/repo from here to build
 * "https://github.com/{owner}/{repo}.git" itself, so this class is what stops
 * file://, other hosts, internal addresses and path-traversal names.
 */
public final class GitHubUrlParser {

    /** repo == null means "whole profile". */
    public record Target(String owner, String repo) {
        public boolean isRepo() {
            return repo != null;
        }
    }

    // GitHub usernames: alphanumeric + single hyphens, max 39 chars.
    private static final Pattern OWNER = Pattern.compile("^[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})$");
    // Repo names: letters, digits, dot, underscore, hyphen, max 100 chars.
    private static final Pattern REPO = Pattern.compile("^[A-Za-z0-9._-]{1,100}$");

    // First path segments on github.com that are site pages, not user names.
    private static final Set<String> RESERVED = Set.of(
            "orgs", "settings", "marketplace", "topics", "explore", "features", "pricing",
            "login", "join", "about", "sponsors", "notifications", "pulls", "issues", "search",
            "collections", "trending", "apps", "enterprise", "events", "codespaces", "new",
            "organizations", "readme", "security", "customer-stories", "team", "site"
    );

    private GitHubUrlParser() {
    }

    public static boolean isValidUsername(String s) {
        return s != null && OWNER.matcher(s).matches();
    }

    public static Target parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Please paste a GitHub profile or repository link.");
        }

        String s = raw.trim();
        boolean hadScheme = false;

        if (s.regionMatches(true, 0, "git@github.com:", 0, 15)) {
            s = s.substring(15);
        } else {
            if (s.regionMatches(true, 0, "http://", 0, 7)) {
                s = s.substring(7);
                hadScheme = true;
            } else if (s.regionMatches(true, 0, "https://", 0, 8)) {
                s = s.substring(8);
                hadScheme = true;
            }
            // Any scheme still present here (file://, ssh://, ftp://, javascript:...) is rejected.
            if (s.contains("://") || s.indexOf(':') >= 0) {
                throw new IllegalArgumentException("Only github.com links are supported.");
            }
            if (s.regionMatches(true, 0, "www.", 0, 4)) {
                s = s.substring(4);
            }
        }

        // Drop query string and fragment.
        int cut = indexOfAny(s, '?', '#');
        if (cut >= 0) {
            s = s.substring(0, cut);
        }

        String[] parts = s.split("/");
        int i = 0;

        // Skip leading empties ("/octocat") defensively.
        while (i < parts.length && parts[i].isEmpty()) {
            i++;
        }
        if (i >= parts.length) {
            throw new IllegalArgumentException("That link doesn't contain a GitHub username.");
        }

        // If a scheme was typed, or the first segment looks like a host, that segment
        // is the host and it must be exactly github.com (so "https://localhost/x/y"
        // is rejected instead of being misread as user "localhost").
        if (hadScheme || parts[i].contains(".")) {
            if (!parts[i].equalsIgnoreCase("github.com")) {
                throw new IllegalArgumentException("Only github.com links are supported.");
            }
            i++;
        }
        if (i >= parts.length || parts[i].isEmpty()) {
            throw new IllegalArgumentException("That link doesn't contain a GitHub username.");
        }

        String owner = parts[i++];
        if (!OWNER.matcher(owner).matches() || RESERVED.contains(owner.toLowerCase())) {
            throw new IllegalArgumentException("\"" + owner + "\" doesn't look like a valid GitHub username.");
        }

        String repo = null;
        if (i < parts.length && !parts[i].isEmpty()) {
            repo = parts[i];
            if (repo.toLowerCase().endsWith(".git")) {
                repo = repo.substring(0, repo.length() - 4);
            }
            if (repo.equals(".") || repo.equals("..") || !REPO.matcher(repo).matches()) {
                throw new IllegalArgumentException("\"" + parts[i] + "\" doesn't look like a valid repository name.");
            }
        }

        return new Target(owner, repo);
    }

    private static int indexOfAny(String s, char a, char b) {
        int ia = s.indexOf(a);
        int ib = s.indexOf(b);
        if (ia < 0) return ib;
        if (ib < 0) return ia;
        return Math.min(ia, ib);
    }
}
