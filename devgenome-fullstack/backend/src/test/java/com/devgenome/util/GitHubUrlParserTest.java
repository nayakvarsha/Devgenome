package com.devgenome.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GitHubUrlParserTest {

    private static void assertRepo(String input, String owner, String repo) {
        GitHubUrlParser.Target t = GitHubUrlParser.parse(input);
        assertEquals(owner, t.owner(), input);
        assertEquals(repo, t.repo(), input);
    }

    private static void assertRejected(String input) {
        assertThrows(IllegalArgumentException.class, () -> GitHubUrlParser.parse(input), input);
    }

    @Test
    void parsesProfileLinks() {
        assertRepo("https://github.com/octocat", "octocat", null);
        assertRepo("github.com/octocat/", "octocat", null);
        assertRepo("  octocat  ", "octocat", null);
        assertRepo("https://www.github.com/octocat", "octocat", null);
    }

    @Test
    void parsesRepositoryLinks() {
        assertRepo("https://github.com/octocat/Hello-World", "octocat", "Hello-World");
        assertRepo("https://github.com/octocat/Hello-World.git", "octocat", "Hello-World");
        assertRepo("https://github.com/octocat/Hello-World/tree/main/src?tab=readme#x", "octocat", "Hello-World");
        assertRepo("git@github.com:octocat/Hello-World.git", "octocat", "Hello-World");
        assertRepo("octocat/Hello-World", "octocat", "Hello-World");
        assertRepo("HTTP://GitHub.com/Octocat/repo.GIT", "Octocat", "repo");
    }

    @Test
    void rejectsEmptyInput() {
        assertRejected("");
        assertRejected("   ");
        assertRejected(null);
    }

    @Test
    void rejectsOtherHostsAndSchemes() {
        assertRejected("file:///etc/passwd");
        assertRejected("ssh://git@github.com/octocat/x");
        assertRejected("https://gitlab.com/octocat/x");
        assertRejected("https://evil.com/github.com/octocat");
        assertRejected("https://github.com.evil.com/octocat");
        assertRejected("http://127.0.0.1:8080/x");
        assertRejected("https://localhost/octocat/x");
        assertRejected("javascript:alert(1)");
    }

    @Test
    void rejectsPathTraversalAndInvalidNames() {
        assertRejected("https://github.com/octocat/..");
        assertRejected("https://github.com/octocat/../../etc");
        assertRejected("https://github.com/octocat/re po");
        assertRejected("https://github.com/-bad");
        assertRejected("https://github.com/" + "a".repeat(40));
    }

    @Test
    void rejectsGithubSitePagesThatAreNotUsers() {
        assertRejected("https://github.com/settings/profile");
        assertRejected("https://github.com/orgs/foo");
        assertRejected("https://github.com/");
    }
}
