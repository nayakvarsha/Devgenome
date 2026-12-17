package com.devgenome.service.quality;

import com.devgenome.util.FileTreeScanner;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * A deliberately simple, self-contained static-analysis pass, cross-language
 * by design (most repos in this system aren't pure Java, so a Java-only tool
 * like PMD would score nothing for them). Measures:
 *  - comment density (comment lines / total lines)
 *  - long-line ratio (lines over 120 chars)
 *  - average function/method length (proxy for complexity)
 * and combines them into a 0-100 Code Quality Score.
 *
 * This is not PMD/Checkstyle — it's a hand-written analogue chosen
 * specifically to work across TypeScript/JavaScript/Python/Java repos
 * without depending on a Java-only library's exact API.
 */
@Service
public class CodeQualityService {

    private static final Set<String> ANALYZABLE_EXTENSIONS = Set.of(
            ".java", ".js", ".jsx", ".ts", ".tsx", ".py", ".go", ".rb", ".c", ".cpp", ".cs"
    );

    private static final Set<String> IGNORED_DIR_NAMES = Set.of(
            "node_modules", ".git", "target", "build", "dist", "out", "venv", "__pycache__",
            "coverage", ".next", ".nuxt", ".cache", ".vite", ".idea", ".vscode"
    );

    private static final long MAX_FILE_SIZE_BYTES = 150_000;
    private static final int MAX_FILES = 500;

    private static final int LONG_LINE_THRESHOLD = 120;
    private static final int LONG_FUNCTION_LINE_THRESHOLD = 60;

    public record QualityResult(double score, int filesAnalyzed, double commentDensity, double longLineRatio) {}

    public QualityResult analyze(File repoDir) throws IOException {
        long totalLines = 0;
        long commentLines = 0;
        long longLines = 0;
        int filesAnalyzed = 0;
        int longFunctionCount = 0;
        int totalFunctionCount = 0;

        List<Path> files = FileTreeScanner.scan(
                repoDir,
                IGNORED_DIR_NAMES,
                p -> isAnalyzable(p) && isUnderSizeLimit(p),
                MAX_FILES
        );

        for (Path path : files) {
            List<String> lines;
            try {
                lines = Files.readAllLines(path);
            } catch (Exception e) {
                continue; // skip unreadable/binary-ish files
            }

            filesAnalyzed++;
            totalLines += lines.size();

            int currentFunctionLength = 0;
            boolean insideFunction = false;

            for (String line : lines) {
                String trimmed = line.trim();

                if (trimmed.startsWith("//") || trimmed.startsWith("#")
                        || trimmed.startsWith("*") || trimmed.startsWith("/*")) {
                    commentLines++;
                }
                if (line.length() > LONG_LINE_THRESHOLD) {
                    longLines++;
                }

                if (trimmed.matches(".*\\b(function|def|public|private|protected|static)\\b.*\\(.*\\).*[{:]?\\s*$")) {
                    if (insideFunction && currentFunctionLength > 0) {
                        totalFunctionCount++;
                        if (currentFunctionLength > LONG_FUNCTION_LINE_THRESHOLD) {
                            longFunctionCount++;
                        }
                    }
                    insideFunction = true;
                    currentFunctionLength = 0;
                } else if (insideFunction) {
                    currentFunctionLength++;
                }
            }
            if (insideFunction && currentFunctionLength > 0) {
                totalFunctionCount++;
                if (currentFunctionLength > LONG_FUNCTION_LINE_THRESHOLD) {
                    longFunctionCount++;
                }
            }
        }

        if (filesAnalyzed == 0 || totalLines == 0) {
            return new QualityResult(0.0, 0, 0.0, 0.0);
        }

        double commentDensity = (double) commentLines / totalLines;
        double longLineRatio = (double) longLines / totalLines;
        double longFunctionRatio = totalFunctionCount == 0 ? 0.0 : (double) longFunctionCount / totalFunctionCount;

        double commentBonus = Math.min(commentDensity, 0.20) / 0.20 * 20;
        double longLinePenalty = longLineRatio * 40;
        double longFunctionPenalty = longFunctionRatio * 30;

        double score = 70 + commentBonus - longLinePenalty - longFunctionPenalty;
        score = Math.max(0, Math.min(100, score));

        return new QualityResult(
                Math.round(score * 10.0) / 10.0,
                filesAnalyzed,
                Math.round(commentDensity * 1000.0) / 1000.0,
                Math.round(longLineRatio * 1000.0) / 1000.0
        );
    }

    private boolean isAnalyzable(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        return ANALYZABLE_EXTENSIONS.stream().anyMatch(name::endsWith);
    }

    private boolean isUnderSizeLimit(Path path) {
        try {
            return Files.size(path) <= MAX_FILE_SIZE_BYTES;
        } catch (IOException e) {
            return false;
        }
    }
}
