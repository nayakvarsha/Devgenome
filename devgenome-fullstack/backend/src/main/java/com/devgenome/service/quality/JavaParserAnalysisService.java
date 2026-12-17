package com.devgenome.service.quality;

import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Uses JavaParser to extract structural signals from a repository's source:
 *  - imports (feeds the career-path / tech-stack classifier)
 *  - method count / complexity proxy (feeds refactoring + quality signals)
 */
@Service
public class JavaParserAnalysisService {

    public record FileAnalysis(String filePath, List<String> imports, int methodCount) {}

    public List<FileAnalysis> analyzeRepository(File repoDir) throws IOException {
        List<FileAnalysis> results = new ArrayList<>();

        try (Stream<Path> paths = Files.walk(repoDir.toPath())) {
            List<Path> javaFiles = paths
                    .filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.toString().contains("/test/")) // exclude test sources from this pass
                    .toList();

            for (Path path : javaFiles) {
                try {
                    CompilationUnit cu = StaticJavaParser.parse(path);

                    List<String> imports = cu.getImports().stream()
                            .map(ImportDeclaration::getNameAsString)
                            .toList();

                    int methodCount = cu.findAll(MethodDeclaration.class).size();

                    results.add(new FileAnalysis(path.toString(), imports, methodCount));

                } catch (Exception parseError) {
                    // Skip files that fail to parse (e.g. non-standard syntax, generated code)
                    // rather than failing the whole repository analysis.
                }
            }
        }

        return results;
    }

    /**
     * Simple keyword-based framework detection from collected imports —
     * feeds directly into the career-path classifier (Backend/Frontend/DevOps/etc).
     */
    public boolean usesFramework(List<FileAnalysis> analysis, String importKeyword) {
        return analysis.stream()
                .flatMap(fa -> fa.imports().stream())
                .anyMatch(imp -> imp.contains(importKeyword));
    }
}
