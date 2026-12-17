package com.devgenome.service.clone;

import com.devgenome.util.FileTreeScanner;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Self-contained token-fingerprinting similarity detector — the same
 * underlying technique JPlag/MOSS use (tokenize -> k-gram fingerprint ->
 * compare), implemented directly rather than depending on JPlag's library
 * API.
 *
 * Fingerprints are computed once per repo (see fingerprintRepo) and meant
 * to be persisted by the caller (AnalysisOrchestrationService) via
 * RepoFingerprint, so comparing against other repos is a fast in-memory
 * set operation on previously-computed data — not a re-scan of every other
 * repo's files on every single analysis run.
 */
@Service
public class CloneDetectionService {

    private static final int K_GRAM_SIZE = 20;
    private static final Set<String> KEYWORDS = Set.of(("abstract async await boolean break case catch char class const continue "
            + "def default do double elif else enum except export extends false final finally float for from func function "
            + "if implements import in int interface lambda let long new none null package private protected public return "
            + "self static struct super switch this throw throws true try type var void while with yield").split(" "));
    public static final double SIMILARITY_THRESHOLD = 30.0; // percent — below this, not worth reporting
    /** At or above this top-match similarity, the repo must pass the ownership quiz. */
    public static final double QUIZ_TRIGGER_SIMILARITY = 60.0;

    /**
     * Containment (how much of THIS repo's code also appears in the other one) is only trusted when both
     * fingerprints are big enough that a shared boilerplate snippet cannot account for the overlap.
     */
    static final int MIN_FINGERPRINT_FOR_CONTAINMENT = 300;

    // Performance guards for the one directory scan this service still does
    // per analysis run (the repo currently being analyzed).
    private static final long MAX_FILE_SIZE_BYTES = 150_000;
    private static final int MAX_FILES_PER_REPO = 400;

    private static final Set<String> ANALYZABLE_EXTENSIONS = Set.of(
            ".java", ".js", ".jsx", ".ts", ".tsx", ".py", ".go", ".rb", ".c", ".cpp", ".cs",
            ".h", ".hpp", ".kt", ".php", ".rs", ".swift", ".dart", ".scala", ".vue", ".svelte"
    );

    private static final Set<String> IGNORED_DIR_NAMES = Set.of(
            "node_modules", ".git", "target", "build", "dist", "out", "venv", "__pycache__",
            "coverage", ".next", ".nuxt", ".cache", ".vite", ".idea", ".vscode",
            // third-party code that legitimately appears in many repos and would cause false matches
            "vendor", "third_party", "bower_components", "site-packages", ".gradle"
    );

    private static final Set<String> IGNORED_FILE_NAMES = Set.of(
            "package-lock.json", "yarn.lock", "pnpm-lock.yaml"
    );

    public record MatchResult(String matchedRepoFullName, double similarityScore) {}

    /**
     * Computes the fingerprint for the repo currently being analyzed. This
     * is the one disk-scan this service does per analysis run — the
     * resulting Set<Long> should be serialized (see serialize()) and
     * persisted, then reused for comparisons instead of recomputed.
     */
    public Set<Long> fingerprintRepo(File repoDir) throws IOException {
        List<Path> files = FileTreeScanner.scan(
                repoDir,
                IGNORED_DIR_NAMES,
                p -> isAnalyzable(p) && isIgnoredFileName(p) && isUnderSizeLimit(p),
                MAX_FILES_PER_REPO
        );

        Set<Long> fingerprints = new HashSet<>();
        for (Path path : files) {
            String content;
            try {
                content = Files.readString(path);
            } catch (Exception e) {
                continue;
            }
            fingerprints.addAll(kGramHashes(tokenize(content)));
        }
        return fingerprints;
    }

    /** Compares a fingerprint against a list of (repoName, storedFingerprint) pairs — pure in-memory, no disk I/O. */
    public List<MatchResult> compareAgainstStored(Set<Long> currentFingerprint, Map<String, Set<Long>> otherFingerprints) {
        if (currentFingerprint.isEmpty()) return List.of();

        List<MatchResult> results = new ArrayList<>();
        for (Map.Entry<String, Set<Long>> entry : otherFingerprints.entrySet()) {
            double similarity = similarity(currentFingerprint, entry.getValue());
            if (similarity >= SIMILARITY_THRESHOLD) {
                results.add(new MatchResult(entry.getKey(), Math.round(similarity * 10.0) / 10.0));
            }
        }
        results.sort((a, b) -> Double.compare(b.similarityScore(), a.similarityScore()));
        return results;
    }

    public String serialize(Set<Long> fingerprint) {
        return fingerprint.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    public Set<Long> deserialize(String data) {
        if (data == null || data.isBlank()) return Set.of();
        Set<Long> result = new HashSet<>();
        for (String part : data.split(",")) {
            try {
                result.add(Long.parseLong(part.trim()));
            } catch (NumberFormatException ignored) {
                // skip malformed entries rather than fail the whole comparison
            }
        }
        return result;
    }

    /**
     * Strips comments and string/char literals, then splits into word tokens.
     * Deliberately a hand-written linear scan rather than a regex — Java's
     * regex engine implements repeated groups like (?:...)* recursively,
     * one stack frame per repetition, and a single long line (a minified
     * bundle, a huge string literal) can blow the call stack even on a
     * file well under our size cap. This scanner is O(n), single-pass, and
     * cannot recurse regardless of input length or shape.
     */
    private List<String> tokenize(String content) {
        StringBuilder cleaned = new StringBuilder(content.length());
        int i = 0;
        int n = content.length();

        while (i < n) {
            char c = content.charAt(i);
            char next = (i + 1 < n) ? content.charAt(i + 1) : '\0';

            if (c == '/' && next == '/') {
                while (i < n && content.charAt(i) != '\n') i++;
                cleaned.append(' ');
                continue;
            }
            if (c == '/' && next == '*') {
                i += 2;
                while (i + 1 < n && !(content.charAt(i) == '*' && content.charAt(i + 1) == '/')) i++;
                i = Math.min(i + 2, n);
                cleaned.append(' ');
                continue;
            }
            if (c == '#') {
                while (i < n && content.charAt(i) != '\n') i++;
                cleaned.append(' ');
                continue;
            }
            if (c == '"' || c == '\'') {
                char quote = c;
                i++;
                while (i < n && content.charAt(i) != quote) {
                    if (content.charAt(i) == '\\' && i + 1 < n) i++; // skip escaped char
                    i++;
                }
                i = Math.min(i + 1, n); // skip closing quote
                cleaned.append(' ');
                continue;
            }

            cleaned.append(c);
            i++;
        }

        // Every name becomes "id" and every number "num", so renaming variables no longer hides a copy.
        // Punctuation is kept as tokens so that the structure of the code still tells files apart.
        List<String> tokens = new ArrayList<>();
        var matcher = java.util.regex.Pattern.compile("[A-Za-z_]\\w*|\\d+|[^\\s\\w]").matcher(cleaned);
        while (matcher.find()) {
            String t = matcher.group();
            if (Character.isDigit(t.charAt(0))) tokens.add("num");
            else if (Character.isLetter(t.charAt(0)) || t.charAt(0) == '_') tokens.add(KEYWORDS.contains(t) ? t : "id");
            else tokens.add(t);
        }
        return tokens;
    }

    private Set<Long> kGramHashes(List<String> tokens) {
        Set<Long> hashes = new HashSet<>();
        if (tokens.size() < K_GRAM_SIZE) {
            if (!tokens.isEmpty()) {
                hashes.add((long) String.join(" ", tokens).hashCode());
            }
            return hashes;
        }
        for (int i = 0; i <= tokens.size() - K_GRAM_SIZE; i++) {
            String gram = String.join(" ", tokens.subList(i, i + K_GRAM_SIZE));
            hashes.add((long) gram.hashCode());
        }
        return hashes;
    }

    /**
     * Similarity of {@code current} to {@code other}, 0-100. Jaccard alone misses the common case of
     * a small project copied into (or built on top of) a bigger one: the union is huge so the score
     * stays low. So the larger of Jaccard and "share of current's code found in other" is used.
     */
    public static double similarity(Set<Long> current, Set<Long> other) {
        if (current.isEmpty() || other.isEmpty()) return 0.0;
        int common = intersectionSize(current, other);
        double jaccard = (double) common / (current.size() + other.size() - common) * 100.0;
        if (current.size() < MIN_FINGERPRINT_FOR_CONTAINMENT || other.size() < MIN_FINGERPRINT_FOR_CONTAINMENT) {
            return jaccard;
        }
        double containment = (double) common / current.size() * 100.0;
        return Math.max(jaccard, containment);
    }

    private static int intersectionSize(Set<Long> a, Set<Long> b) {
        Set<Long> small = a.size() <= b.size() ? a : b;
        Set<Long> large = small == a ? b : a;
        int n = 0;
        for (Long x : small) if (large.contains(x)) n++;
        return n;
    }

    private boolean isAnalyzable(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        return ANALYZABLE_EXTENSIONS.stream().anyMatch(name::endsWith);
    }

    private boolean isIgnoredFileName(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        return !IGNORED_FILE_NAMES.contains(name) && !name.endsWith(".min.js");
    }

    private boolean isUnderSizeLimit(Path path) {
        try {
            return Files.size(path) <= MAX_FILE_SIZE_BYTES;
        } catch (IOException e) {
            return false;
        }
    }
}
