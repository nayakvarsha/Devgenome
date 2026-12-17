package com.devgenome.service.classifier;

import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Detects tech-stack signals by scanning the repo's file tree — dependency
 * manifests (package.json, pom.xml, requirements.txt) and marker files
 * (Dockerfile, CI configs) — to feed the career-path classifier. Chosen
 * over pure import-parsing (JavaParser is Java-only) since most repos in
 * this system are TypeScript/JavaScript, not Java.
 */
@Service
public class TechStackScanner {

    public record TechSignals(
            boolean usesBackendFramework,
            boolean usesFrontendFramework,
            boolean usesDocker,
            boolean usesDataTools
    ) {}

    public TechSignals scan(File repoDir) throws IOException {
        boolean[] backend = {false};
        boolean[] frontend = {false};
        boolean[] docker = {false};
        boolean[] data = {false};

        try (Stream<Path> paths = Files.walk(repoDir.toPath(), 4)) {
            paths.filter(Files::isRegularFile).forEach(path -> {
                String name = path.getFileName().toString().toLowerCase();

                if (name.equals("dockerfile") || name.equals("docker-compose.yml")
                        || name.equals("docker-compose.yaml")) {
                    docker[0] = true;
                }
                if (name.equals("pom.xml") || name.equals("build.gradle") || name.equals("build.gradle.kts")) {
                    backend[0] = true;
                }
                if (name.equals("requirements.txt") || name.equals("pipfile")) {
                    String content = safeRead(path);
                    if (containsAny(content, "pandas", "numpy", "scipy", "airflow", "pyspark", "dask")) {
                        data[0] = true;
                    }
                }
                if (name.endsWith(".ipynb")) {
                    data[0] = true;
                }
                if (name.equals("package.json")) {
                    String content = safeRead(path);
                    if (containsAny(content, "react", "vue", "angular", "next", "svelte")) {
                        frontend[0] = true;
                    }
                    if (containsAny(content, "express", "nestjs", "fastify", "koa")) {
                        backend[0] = true;
                    }
                }
                if (path.toString().toLowerCase().contains(".github/workflows")) {
                    docker[0] = true; // CI/CD pipeline presence — treat as DevOps signal too
                }
            });
        }

        return new TechSignals(backend[0], frontend[0], docker[0], data[0]);
    }

    private static final Set<String> SKIP_DIRS = Set.of(".git", "node_modules", "target", "build", "dist",
            "venv", ".venv", "__pycache__", ".idea", ".gradle", "vendor");
    private static final long MAX_MANIFEST_BYTES = 512 * 1024;

    /**
     * Names of the technologies a repository uses: languages (from file extensions) and
     * frameworks/tools (from dependency manifests and marker files), as lower-case tokens such as
     * "java", "spring-boot", "maven", "react", "docker". Used to match repositories to a job role.
     * Vendored and build folders (node_modules, target, ...) are skipped.
     */
    public Set<String> detectTechnologies(File repoDir) throws IOException {
        Set<String> found = new LinkedHashSet<>();
        Path root = repoDir.toPath();
        Files.walkFileTree(root, EnumSet.noneOf(FileVisitOption.class), 6, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                Path name = dir.getFileName();
                if (!dir.equals(root) && name != null && SKIP_DIRS.contains(name.toString().toLowerCase())) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                detectFromFile(file, attrs, found);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exc) {
                return FileVisitResult.CONTINUE;
            }
        });
        return found;
    }

    private void detectFromFile(Path file, BasicFileAttributes attrs, Set<String> found) {
        String name = file.getFileName().toString().toLowerCase();
        int dot = name.lastIndexOf('.');
        String ext = dot >= 0 ? name.substring(dot + 1) : "";

        switch (ext) {
            case "java" -> found.add("java");
            case "kt", "kts" -> found.add("kotlin");
            case "py" -> found.add("python");
            case "js", "jsx", "mjs" -> found.add("javascript");
            case "ts", "tsx" -> found.add("typescript");
            case "go" -> found.add("go");
            case "cs" -> found.add("csharp");
            case "rs" -> found.add("rust");
            case "php" -> found.add("php");
            case "rb" -> found.add("ruby");
            case "swift" -> found.add("swift");
            case "dart" -> found.add("dart");
            case "cpp", "cc", "cxx" -> found.add("cpp");
            case "r" -> found.add("r");
            case "sql" -> found.add("sql");
            case "sh" -> found.add("shell");
            case "ipynb" -> found.add("jupyter");
            case "tf" -> found.add("terraform");
            case "csproj" -> found.add("dotnet");
            default -> { }
        }

        if (name.equals("dockerfile") || name.equals("docker-compose.yml") || name.equals("docker-compose.yaml")) {
            found.add("docker");
        }
        if (name.equals("androidmanifest.xml")) found.add("android");
        if (name.equals("pubspec.yaml")) found.add("flutter");
        if (file.toString().replace('\\', '/').toLowerCase().contains(".github/workflows")) found.add("ci-cd");

        boolean small = attrs.size() <= MAX_MANIFEST_BYTES;
        if (name.equals("pom.xml") || name.equals("build.gradle") || name.equals("build.gradle.kts")) {
            found.add(name.equals("pom.xml") ? "maven" : "gradle");
            if (!small) return;
            String c = safeRead(file);
            if (c.contains("springframework") || c.contains("spring-boot")) found.add("spring");
            addIfContains(found, c, "spring-boot", "spring-boot");
            addIfContains(found, c, "hibernate", "hibernate", "spring-boot-starter-data-jpa",
                    "jakarta.persistence", "javax.persistence");
            addIfContains(found, c, "junit", "junit");
            addIfContains(found, c, "postgresql", "postgresql");
            addIfContains(found, c, "mysql", "mysql");
            addIfContains(found, c, "mongodb", "mongodb");
            addIfContains(found, c, "kafka", "kafka");
            addIfContains(found, c, "android", "com.android");
        } else if (name.equals("package.json")) {
            found.add("node");
            if (!small) return;
            String c = safeRead(file);
            addIfContains(found, c, "react", "\"react\"");
            addIfContains(found, c, "vue", "\"vue\"");
            addIfContains(found, c, "angular", "\"@angular/core\"");
            addIfContains(found, c, "next", "\"next\"");
            addIfContains(found, c, "express", "\"express\"");
            addIfContains(found, c, "nestjs", "\"@nestjs/core\"");
            addIfContains(found, c, "typescript", "\"typescript\"");
            addIfContains(found, c, "tailwind", "\"tailwindcss\"");
            addIfContains(found, c, "jest", "\"jest\"");
            addIfContains(found, c, "mongodb", "\"mongoose\"", "\"mongodb\"");
            addIfContains(found, c, "postgresql", "\"pg\"", "\"postgres\"");
            addIfContains(found, c, "mysql", "\"mysql\"", "\"mysql2\"");
        } else if (name.equals("requirements.txt") || name.equals("pipfile") || name.equals("pyproject.toml")) {
            if (!small) return;
            String c = safeRead(file);
            addIfContains(found, c, "django", "django");
            addIfContains(found, c, "flask", "flask");
            addIfContains(found, c, "fastapi", "fastapi");
            addIfContains(found, c, "pandas", "pandas");
            addIfContains(found, c, "numpy", "numpy");
            addIfContains(found, c, "scikit-learn", "scikit-learn", "sklearn");
            addIfContains(found, c, "tensorflow", "tensorflow");
            addIfContains(found, c, "pytorch", "torch");
            addIfContains(found, c, "pyspark", "pyspark");
            addIfContains(found, c, "airflow", "airflow");
            addIfContains(found, c, "pytest", "pytest");
            addIfContains(found, c, "postgresql", "psycopg", "asyncpg");
        }
    }

    private void addIfContains(Set<String> found, String content, String token, String... needles) {
        for (String n : needles) {
            if (content.contains(n)) {
                found.add(token);
                return;
            }
        }
    }

    private String safeRead(Path path) {
        try {
            return Files.readString(path).toLowerCase();
        } catch (Exception e) {
            return "";
        }
    }

    private boolean containsAny(String content, String... keywords) {
        for (String kw : keywords) {
            if (content.contains(kw)) return true;
        }
        return false;
    }
}
