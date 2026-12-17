package com.devgenome.service.git;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * "Does this repository look like the candidate's own work?" signals that need no other repository
 * to compare against, so a single repo can be judged on its own:
 *
 *  - authorship: are the commits made by the account that owns the repo, or by other people?
 *  - bulk import: was almost the whole project added in one commit (copied in, history thrown away)?
 *  - fork: GitHub itself says it was forked from another repository
 *  - similarity: the code overlaps with another analysed repository
 *
 * One signal alone is only noted. Two or more together mark the repo as needing ownership
 * verification (the quiz). Pure functions, no database or network.
 */
public final class ProvenanceService {

    private ProvenanceService() {}

    public record Result(boolean flagged, boolean authorshipMismatch, boolean bulkImport, List<String> notes) {}

    static final int MIN_COMMITS_FOR_AUTHORSHIP = 5;
    static final double OWNER_SHARE_THRESHOLD = 0.20;
    static final int BULK_IMPORT_MIN_LINES = 1000;
    static final double BULK_IMPORT_SHARE = 0.80;
    static final double SIMILARITY_SIGNAL = 30.0;

    public static Result analyze(String repoFullName, List<JGitService.CommitData> commits, boolean forked,
                                 String forkParent, double topSimilarity) {
        List<String> notes = new ArrayList<>();
        int signals = 0;

        String owner = repoFullName != null && repoFullName.contains("/")
                ? repoFullName.substring(0, repoFullName.indexOf('/')) : repoFullName;

        if (forked) {
            notes.add("GitHub reports this repository as a fork of "
                    + (forkParent == null || forkParent.isBlank() ? "another repository" : forkParent) + ".");
            signals++;
        }

        boolean authorshipMismatch = false;
        List<JGitService.CommitData> human = new ArrayList<>();
        if (commits != null) {
            for (JGitService.CommitData c : commits) if (!isBot(c)) human.add(c);
        }
        if (owner != null && human.size() >= MIN_COMMITS_FOR_AUTHORSHIP) {
            Map<String, Integer> byIdentity = new LinkedHashMap<>();
            Map<String, String> display = new LinkedHashMap<>();
            int ownerCommits = 0;
            for (JGitService.CommitData c : human) {
                String key = identityKey(c);
                byIdentity.merge(key, 1, Integer::sum);
                display.putIfAbsent(key, c.authorName() == null || c.authorName().isBlank() ? key : c.authorName().trim());
                if (matchesOwner(c.authorName(), c.authorEmail(), owner)) ownerCommits++;
            }
            double share = ownerCommits / (double) human.size();
            if (share < OWNER_SHARE_THRESHOLD) {
                List<String> top = byIdentity.entrySet().stream()
                        .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                        .limit(2).map(e -> display.get(e.getKey())).toList();
                if (byIdentity.size() >= 2) {
                    authorshipMismatch = true;
                    // The owner made none of the commits and several other people made all of them:
                    // that is a strong signal on its own, so it counts double.
                    signals += ownerCommits == 0 ? 2 : 1;
                    notes.add("Only " + ownerCommits + " of " + human.size() + " commits (" + Math.round(share * 100)
                            + "%) are made by the account \"" + owner + "\". Most come from "
                            + String.join(" and ", top) + "."
                            + (ownerCommits == 0 ? " (This can be normal for an organisation's repository.)" : ""));
                } else {
                    // One person, committing under a different name than their account: usually harmless.
                    notes.add("All commits are made as \"" + top.get(0) + "\", not under the account name \"" + owner
                            + "\". This is often just a different Git name, so it is noted but not counted against the repo.");
                }
            }
        }

        boolean bulkImport = false;
        // Longer histories are only partly line-counted, so the share would be misleading.
        if (commits != null && !commits.isEmpty() && commits.size() <= 1500) {
            long total = 0;
            for (JGitService.CommitData c : commits) total += c.linesAdded();
            int first = commits.get(0).linesAdded();
            if (first >= BULK_IMPORT_MIN_LINES && total > 0 && first >= BULK_IMPORT_SHARE * total) {
                bulkImport = true;
                signals += 2; // enough on its own to require the ownership quiz
                notes.add("The first commit adds " + first + " of " + total + " lines in the whole history ("
                        + Math.round(first * 100.0 / total) + "%). The project looks imported in one go rather than built up over time.");
            }
        }

        if (topSimilarity >= SIMILARITY_SIGNAL) {
            signals++;
            notes.add("About " + Math.round(topSimilarity) + "% of the code matches another repository that was analysed.");
        }

        return new Result(signals >= 2, authorshipMismatch, bulkImport, notes);
    }

    private static boolean isBot(JGitService.CommitData c) {
        String n = c.authorName() == null ? "" : c.authorName().toLowerCase(Locale.ROOT);
        String e = c.authorEmail() == null ? "" : c.authorEmail().toLowerCase(Locale.ROOT);
        return n.contains("[bot]") || n.contains("dependabot") || n.contains("renovate") || e.contains("[bot]");
    }

    private static String identityKey(JGitService.CommitData c) {
        String e = c.authorEmail() == null ? "" : c.authorEmail().trim().toLowerCase(Locale.ROOT);
        if (!e.isBlank()) return e;
        return c.authorName() == null ? "unknown" : c.authorName().trim().toLowerCase(Locale.ROOT);
    }

    /** True when the commit's name or e-mail clearly belongs to the GitHub account {@code owner}. */
    static boolean matchesOwner(String name, String email, String owner) {
        String o = squash(owner);
        if (o.isEmpty()) return false;
        String n = squash(name);
        String local = "";
        if (email != null && email.contains("@")) {
            local = email.substring(0, email.indexOf('@'));
            int plus = local.indexOf('+'); // 12345+login@users.noreply.github.com
            if (plus >= 0) local = local.substring(plus + 1);
            local = squash(local);
        }
        if (n.equals(o) || local.equals(o)) return true;
        if (o.length() >= 4 && (n.contains(o) || local.contains(o))) return true;
        return (n.length() >= 5 && o.contains(n)) || (local.length() >= 5 && o.contains(local));
    }

    private static String squash(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
