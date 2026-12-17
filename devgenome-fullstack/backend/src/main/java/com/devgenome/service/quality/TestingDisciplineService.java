package com.devgenome.service.quality;

import com.devgenome.util.FileTreeScanner;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * Computes a Testing Discipline score by scanning the repository's file tree
 * for test files, relative to total source files. Works across languages
 * (not Java-specific) since it's based on filename/path conventions common
 * to most ecosystems.
 */
@Service
public class TestingDisciplineService {

    private static final Set<String> SOURCE_EXTENSIONS = Set.of(
            ".java", ".js", ".jsx", ".ts", ".tsx", ".py", ".go", ".rb", ".c", ".cpp", ".cs"
    );

    private static final Set<String> IGNORED_DIR_NAMES = Set.of(
            "node_modules", ".git", "target", "build", "dist", "out", "venv", "__pycache__",
            "coverage", ".next", ".nuxt", ".cache", ".vite", ".idea", ".vscode"
    );

    private static final int MAX_FILES = 1000;

    public record TestingResult(double score, int sourceFileCount, int testFileCount) {}

    public TestingResult analyze(File repoDir) throws IOException {
        List<Path> files = FileTreeScanner.scan(repoDir, IGNORED_DIR_NAMES, this::hasSourceExtension, MAX_FILES);

        int sourceCount = files.size();
        int testCount = (int) files.stream().filter(this::looksLikeTestFile).count();

        if (sourceCount == 0) {
            return new TestingResult(0.0, 0, 0);
        }

        double ratio = (double) testCount / sourceCount;
        double score = Math.min(100.0, (ratio / 0.35) * 100.0);

        return new TestingResult(Math.round(score * 10.0) / 10.0, sourceCount, testCount);
    }

    private boolean hasSourceExtension(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        return SOURCE_EXTENSIONS.stream().anyMatch(name::endsWith);
    }

    private boolean looksLikeTestFile(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        String pathStr = path.toString().toLowerCase().replace('\\', '/');

        return name.contains("test") || name.contains("spec")
                || pathStr.contains("/test/") || pathStr.contains("/tests/")
                || pathStr.contains("/__tests__/") || pathStr.contains("/spec/");
    }
}
