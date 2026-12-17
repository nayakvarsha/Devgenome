package com.devgenome.service.git;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.NoHeadException;
import org.eclipse.jgit.diff.DiffEntry;
import org.eclipse.jgit.diff.DiffFormatter;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ProgressMonitor;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.util.io.DisabledOutputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Wraps JGit to clone a repository into a local workspace and extract
 * commit-level data (author, timestamp, message, lines changed).
 *
 * This is the foundation for:
 *  - Consistency Score (commit frequency / regularity)
 *  - Suspicious-commit-pattern flag (few commits + huge first commit)
 *  - Author-identity mismatch check (clone-with-history plagiarism signal)
 */
@Service
public class JGitService {

    @Value("${devgenome.clone.workspace-dir}")
    private String workspaceDir;

    /** Seconds before a stalled network operation is abandoned (protects against hanging on huge/slow repos). */
    private static final int NETWORK_TIMEOUT_SECONDS = 180;

    /**
     * Line counts (added/deleted) are only computed for the most recent commits. Diffing every
     * commit of a repo with tens of thousands of commits takes many minutes, and the scores only
     * use commit timing and messages; older commits keep their metadata with 0 lines.
     */
    private static final int MAX_DIFFED_COMMITS = 1500;

    /** Report commit-history progress every this many commits. */
    private static final int HISTORY_PROGRESS_EVERY = 500;

    public record CommitData(
            String hash,
            String authorName,
            String authorEmail,
            String message,
            Instant commitTime,
            int linesAdded,
            int linesDeleted
    ) {}

    /**
     * Clones a repo (shallow-ish; full history so we can read commit patterns)
     * into a per-repo folder under the workspace dir. Returns the local path.
     */
    public File cloneRepository(String cloneUrl, String repoFullName) throws Exception {
        return cloneRepository(cloneUrl, repoFullName, status -> {});
    }

    /** Same as above, but reports clone progress (e.g. "Receiving objects: 40%") through {@code status}. */
    public File cloneRepository(String cloneUrl, String repoFullName, Consumer<String> status) throws Exception {
        File targetDir = new File(workspaceDir, repoFullName.replace("/", "_"));
        if (targetDir.exists()) {
            File gitDir = new File(targetDir, ".git");
            if (gitDir.exists()) {
                // Already cloned previously — try to bring it up to date so a re-analysis
                // sees new commits. If the pull fails (offline, rate-limited, diverged),
                // fall back to the cached clone rather than failing the whole analysis.
                try (Git existing = Git.open(targetDir)) {
                    existing.pull().setTimeout(NETWORK_TIMEOUT_SECONDS).call();
                } catch (Exception ignored) {
                    // use cached clone
                }
                return targetDir;
            }
            // Stale/incomplete directory from a previous failed attempt — clean it up.
            deleteRecursively(targetDir);
        }
        targetDir.mkdirs();

        try (Git git = Git.cloneRepository()
                .setURI(cloneUrl)
                .setDirectory(targetDir)
                .setTimeout(NETWORK_TIMEOUT_SECONDS)
                // Only the default branch: analysis reads HEAD's history, and fetching every
                // branch makes big repos much slower to clone.
                .setCloneAllBranches(false)
                .setProgressMonitor(new ThrottledMonitor(status, "Cloning repository: "))
                .call()) {
            // clone done
        }
        return targetDir;
    }

    /**
     * Reads full commit history from a local clone and returns structured data
     * for each commit, including approximate lines added/deleted per commit.
     */
    public List<CommitData> extractCommitHistory(File localRepoDir) throws IOException, Exception {
        return extractCommitHistory(localRepoDir, status -> {});
    }

    public List<CommitData> extractCommitHistory(File localRepoDir, Consumer<String> status) throws IOException, Exception {
        List<CommitData> results = new ArrayList<>();

        try (Repository repository = Git.open(localRepoDir).getRepository();
             Git git = new Git(repository)) {

            Iterable<RevCommit> commits;
            try {
                commits = git.log().call();
            } catch (NoHeadException e) {
                // Genuinely empty repo — created on GitHub but never pushed to.
                // Not an error condition; there's just nothing to analyze yet.
                return results;
            }
            RevCommit previous = null;

            // We need commits oldest-first to diff each against its parent correctly,
            // so collect then reverse.
            List<RevCommit> commitList = new ArrayList<>();
            commits.forEach(commitList::add);
            java.util.Collections.reverse(commitList);

            int total = commitList.size();
            int firstDiffed = Math.max(0, total - MAX_DIFFED_COMMITS); // list is oldest-first
            status.accept("Reading " + total + " commits"
                    + (firstDiffed > 0 ? " (line counts for the latest " + MAX_DIFFED_COMMITS + ")" : "") + "...");

            for (int i = 0; i < total; i++) {
                RevCommit commit = commitList.get(i);
                int added = 0;
                int deleted = 0;

                if (i > 0 && i % HISTORY_PROGRESS_EVERY == 0) {
                    status.accept("Analyzing commit history: " + i + " of " + total);
                }

                if (commit.getParentCount() > 0 && i >= firstDiffed) {
                    ObjectId parentTree = commit.getParent(0).getTree();
                    ObjectId currentTree = commit.getTree();

                    try (DiffFormatter diffFormatter = new DiffFormatter(DisabledOutputStream.INSTANCE)) {
                        diffFormatter.setRepository(repository);
                        List<DiffEntry> diffs = diffFormatter.scan(parentTree, currentTree);
                        for (DiffEntry entry : diffs) {
                            var editList = diffFormatter.toFileHeader(entry).toEditList();
                            for (var edit : editList) {
                                added += edit.getEndB() - edit.getBeginB();
                                deleted += edit.getEndA() - edit.getBeginA();
                            }
                        }
                    }
                } else if (commit.getParentCount() == 0) {
                    // First commit: everything in it counts as "added" —
                    // this is exactly the signal we use for the
                    // "huge first commit = suspicious" plagiarism heuristic.
                    added = countLinesInTree(repository, commit);
                }

                results.add(new CommitData(
                        commit.getName(),
                        commit.getAuthorIdent().getName(),
                        commit.getAuthorIdent().getEmailAddress(),
                        commit.getFullMessage(),
                        Instant.ofEpochSecond(commit.getCommitTime()),
                        added,
                        deleted
                ));
            }
        }

        return results;
    }

    /** Lines of hand-written source in the first commit; dependencies, builds and binaries are skipped. */
    private int countLinesInTree(Repository repository, RevCommit commit) throws IOException {
        int lines = 0;
        try (org.eclipse.jgit.treewalk.TreeWalk walk = new org.eclipse.jgit.treewalk.TreeWalk(repository)) {
            walk.addTree(commit.getTree());
            walk.setRecursive(true);
            while (walk.next()) {
                String path = walk.getPathString().toLowerCase();
                if (!path.matches(".*\\.(java|js|jsx|ts|tsx|py|go|rb|c|cpp|cs|h|hpp|kt|php|rs|swift|dart|scala|vue|svelte|html|css)")
                        || path.matches("(.*/)?(node_modules|vendor|dist|build|target|venv)/.*")
                        || path.endsWith(".min.js") || path.endsWith(".min.css")
                        || walk.getFileMode(0).getObjectType() != org.eclipse.jgit.lib.Constants.OBJ_BLOB) {
                    continue;
                }
                var blob = repository.open(walk.getObjectId(0));
                if (blob.getSize() > 150_000) continue;
                byte[] bytes = blob.getBytes();
                if (org.eclipse.jgit.diff.RawText.isBinary(bytes)) continue;
                lines += new org.eclipse.jgit.diff.RawText(bytes).size();
            }
        }
        return lines;
    }

    /** Turns JGit's clone progress into occasional status lines instead of thousands of updates. */
    private static final class ThrottledMonitor implements ProgressMonitor {
        private final Consumer<String> status;
        private final String prefix;
        private String task = "";
        private int total;
        private int done;
        private int lastPercent = -1;
        private long lastAt;

        ThrottledMonitor(Consumer<String> status, String prefix) {
            this.status = status;
            this.prefix = prefix;
        }

        @Override public void start(int totalTasks) {}

        @Override public void beginTask(String title, int totalWork) {
            task = title;
            total = totalWork;
            done = 0;
            lastPercent = -1;
            emit(true);
        }

        @Override public void update(int completed) {
            done += completed;
            emit(false);
        }

        @Override public void endTask() {}

        @Override public boolean isCancelled() { return false; }

        @Override public void showDuration(boolean enabled) {}

        private void emit(boolean force) {
            int percent = total > 0 ? (int) (done * 100L / total) : -1;
            long now = System.currentTimeMillis();
            if (!force && (percent == lastPercent || now - lastAt < 2500)) return;
            lastPercent = percent;
            lastAt = now;
            status.accept(prefix + task + (percent >= 0 ? ": " + percent + "%" : ""));
        }
    }

    private void deleteRecursively(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }
}
