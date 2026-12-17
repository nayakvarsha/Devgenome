package com.devgenome.service.quiz;

import com.devgenome.util.FileTreeScanner;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds multiple-choice questions from a repository's real function names
 * and file names — the correct answer is always something that genuinely
 * exists in the repo being verified. Distractors are pulled from OTHER
 * repos already in the system where possible (real code, just not from
 * this repo), falling back to a small generic pool only when no other
 * repos are available yet (e.g. the very first repo ever analyzed).
 */
@Service
public class QuizGenerationService {

    private static final Set<String> ANALYZABLE_EXTENSIONS = Set.of(
            ".java", ".js", ".jsx", ".ts", ".tsx", ".py"
    );
    private static final Set<String> IGNORED_DIR_NAMES = Set.of(
            "node_modules", ".git", "target", "build", "dist", "out", "venv", "__pycache__",
            "coverage", ".next", ".nuxt", ".cache", ".vite", ".idea", ".vscode"
    );
    private static final long MAX_FILE_SIZE_BYTES = 150_000;
    private static final int MAX_FILES = 300;

    private static final Pattern FUNCTION_NAME_PATTERN = Pattern.compile(
            "\\b(?:function|def)\\s+([a-zA-Z_][a-zA-Z0-9_]{2,30})\\s*\\(" +
            "|\\bconst\\s+([a-zA-Z_][a-zA-Z0-9_]{2,30})\\s*=\\s*(?:async\\s*)?\\(" +
            "|\\b(?:public|private|protected|static)\\s+[\\w<>\\[\\],\\s]+\\s+([a-zA-Z_][a-zA-Z0-9_]{2,30})\\s*\\("
    );

    private static final List<String> GENERIC_FALLBACK_NAMES = List.of(
            "processQueue", "handleTimeout", "validatePayload", "syncCache",
            "resolveDependency", "flushBuffer", "normalizePath", "computeChecksum"
    );

    // Files a quiz may ask about. Wider than ANALYZABLE_EXTENSIONS so that small repos made of
    // HTML/CSS/Markdown/config (no functions at all) can still be quizzed.
    private static final Set<String> QUIZ_FILE_EXTENSIONS = Set.of(
            ".java", ".js", ".jsx", ".ts", ".tsx", ".py", ".html", ".htm", ".css", ".scss", ".md",
            ".json", ".xml", ".yml", ".yaml", ".txt", ".sh", ".go", ".rb", ".php", ".c", ".cpp", ".h",
            ".cs", ".kt", ".rs", ".swift", ".vue", ".sql", ".gradle", ".toml", ".properties"
    );

    private static final List<String> GENERIC_FALLBACK_FILE_NAMES = List.of(
            "config.json", "utils.js", "main.py", "server.js", "helpers.py", "routes.js",
            "database.js", "settings.xml", "Main.java", "app.config"
    );

    private static final List<String> GENERIC_FALLBACK_LINES = List.of(
            "const result = await fetch(url);", "return new ArrayList<>();", "console.log('Server started');",
            "app.listen(PORT, () => start());", "if (value == null) return false;", "import os, sys, json"
    );

    public record GeneratedQuestion(String prompt, List<String> options, int correctOptionIndex) {}

    public List<GeneratedQuestion> generate(File repoDir, List<File> otherRepoDirs) throws IOException {
        return generate(repoDir, otherRepoDirs, 3, 2, 2, 2);
    }

    /**
     * @param functionQuestions "which function name exists here?" (code repos only)
     * @param fileQuestions     "which file name exists here?"
     * @param locationQuestions "in which file is function X defined?" (needs real familiarity
     *                          with the repo's structure, so it is the harder check)
     * @param lineQuestions     "which of these lines appears in file F?" — works for any text file,
     *                          so HTML/CSS/Markdown-only repos can still be quizzed
     */
    public List<GeneratedQuestion> generate(File repoDir, List<File> otherRepoDirs,
                                            int functionQuestions, int fileQuestions,
                                            int locationQuestions, int lineQuestions) throws IOException {
        List<Path> files = FileTreeScanner.scan(repoDir, IGNORED_DIR_NAMES, this::isQuizFile, MAX_FILES);

        Set<String> realFunctionNames = new LinkedHashSet<>();
        List<String> realFileNames = new ArrayList<>();
        Map<String, Set<String>> functionFiles = new HashMap<>(); // function name -> files defining it
        Map<String, List<String>> linesByFile = new LinkedHashMap<>(); // file name -> candidate lines
        Map<String, Integer> lineCount = new HashMap<>();             // how many times a line occurs in the repo

        for (Path path : files) {
            String fileName = path.getFileName().toString();
            realFileNames.add(fileName);
            String content;
            try {
                content = Files.readString(path);
            } catch (Exception e) {
                continue; // unreadable / binary-ish file
            }

            if (isCodeFile(fileName)) {
                Matcher m = FUNCTION_NAME_PATTERN.matcher(content);
                while (m.find() && realFunctionNames.size() < 200) {
                    String name = firstNonNull(m.group(1), m.group(2), m.group(3));
                    if (name != null) {
                        realFunctionNames.add(name);
                        functionFiles.computeIfAbsent(name, k -> new LinkedHashSet<>()).add(fileName);
                    }
                }
            }

            for (String raw : content.split("\\R")) {
                String line = raw.trim();
                if (!isQuizLine(line)) continue;
                lineCount.merge(line, 1, Integer::sum);
                linesByFile.computeIfAbsent(fileName, k -> new ArrayList<>()).add(line);
            }
        }

        List<String> otherFunctionNames = new ArrayList<>();
        List<String> otherFileNames = new ArrayList<>();
        List<String> otherLines = new ArrayList<>();
        if (otherRepoDirs != null) {
            for (File otherDir : otherRepoDirs) {
                try {
                    List<Path> otherFiles = FileTreeScanner.scan(otherDir, IGNORED_DIR_NAMES, this::isQuizFile, 100);
                    for (Path p : otherFiles) {
                        String otherName = p.getFileName().toString();
                        otherFileNames.add(otherName);
                        String content = Files.readString(p);
                        if (isCodeFile(otherName)) {
                            Matcher m = FUNCTION_NAME_PATTERN.matcher(content);
                            while (m.find()) {
                                String name = firstNonNull(m.group(1), m.group(2), m.group(3));
                                if (name != null && !realFunctionNames.contains(name)) otherFunctionNames.add(name);
                            }
                        }
                        for (String raw : content.split("\\R")) {
                            String line = raw.trim();
                            if (isQuizLine(line) && !lineCount.containsKey(line) && otherLines.size() < 400) {
                                otherLines.add(line);
                            }
                        }
                    }
                } catch (Exception ignored) {
                    // one bad "other" repo shouldn't sink the whole quiz
                }
            }
        }

        List<String> functionPool = new ArrayList<>(realFunctionNames);
        List<String> filePool = new ArrayList<>(new LinkedHashSet<>(realFileNames));
        Collections.shuffle(functionPool);
        Collections.shuffle(filePool);

        List<GeneratedQuestion> questions = new ArrayList<>();

        buildUpTo(functionQuestions, functionPool, otherFunctionNames, GENERIC_FALLBACK_NAMES,
                "Which of these function names actually appears in this repository?", questions);
        buildUpTo(fileQuestions, filePool, otherFileNames, GENERIC_FALLBACK_FILE_NAMES,
                "Which of these file names actually exists in this repository?", questions);

        buildLocationQuestions(locationQuestions, functionFiles, filePool, questions);
        buildLineQuestions(lineQuestions, linesByFile, lineCount, otherLines, questions);

        Collections.shuffle(questions);
        return questions;
    }

    /**
     * "Which of these lines appears in file F?" The correct line occurs in exactly one file of the
     * repo; distractors are real lines from OTHER files (same repo first, then other repos), so the
     * answer can't be spotted by style alone. Works for HTML/CSS/Markdown/config as well as code.
     */
    private void buildLineQuestions(int target, Map<String, List<String>> linesByFile,
                                    Map<String, Integer> lineCount, List<String> otherLines,
                                    List<GeneratedQuestion> out) {
        if (target <= 0) return;
        List<String> fileNames = new ArrayList<>(linesByFile.keySet());
        Collections.shuffle(fileNames);

        int built = 0;
        for (String fileName : fileNames) {
            if (built >= target) break;

            List<String> unique = new ArrayList<>();
            for (String l : linesByFile.get(fileName)) {
                if (lineCount.get(l) == 1 && !unique.contains(l)) unique.add(l);
            }
            if (unique.isEmpty()) continue;
            String correct = unique.get(new Random().nextInt(unique.size()));
            Set<String> inThisFile = new HashSet<>(linesByFile.get(fileName));

            List<String> sameRepoOthers = new ArrayList<>();
            for (Map.Entry<String, List<String>> e : linesByFile.entrySet()) {
                if (e.getKey().equals(fileName)) continue;
                for (String l : e.getValue()) {
                    if (!inThisFile.contains(l) && !sameRepoOthers.contains(l)) sameRepoOthers.add(l);
                }
            }
            Collections.shuffle(sameRepoOthers);

            List<String> distractors = new ArrayList<>();
            for (String l : sameRepoOthers) { if (distractors.size() < 3) distractors.add(l); }
            List<String> more = new ArrayList<>(otherLines);
            Collections.shuffle(more);
            for (String l : more) {
                if (distractors.size() < 3 && !inThisFile.contains(l) && !distractors.contains(l)) distractors.add(l);
            }
            List<String> generic = new ArrayList<>(GENERIC_FALLBACK_LINES);
            Collections.shuffle(generic);
            for (String l : generic) {
                if (distractors.size() < 3 && !inThisFile.contains(l) && !distractors.contains(l)) distractors.add(l);
            }
            if (distractors.size() < 3) continue;

            out.add(buildQuestion("Which of these lines appears in \"" + fileName + "\"?", correct, distractors));
            built++;
        }
    }

    /** A line worth asking about: meaningful text, no '|' (options are stored '|'-separated). */
    private boolean isQuizLine(String line) {
        if (line.length() < 15 || line.length() > 80) return false;
        if (line.indexOf('|') >= 0) return false;
        int letters = 0;
        for (int i = 0; i < line.length(); i++) if (Character.isLetter(line.charAt(i))) letters++;
        return letters >= 8;
    }

    private boolean isCodeFile(String fileName) {
        String lower = fileName.toLowerCase();
        return ANALYZABLE_EXTENSIONS.stream().anyMatch(lower::endsWith);
    }

    private boolean isQuizFile(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        if (QUIZ_FILE_EXTENSIONS.stream().noneMatch(name::endsWith)) return false;
        try {
            return Files.size(path) <= MAX_FILE_SIZE_BYTES;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * "In which file is `fn` defined?" Only uses functions defined in exactly one file, and
     * distractors are other real files from the SAME repo — so the answer can't be guessed
     * by spotting a foreign-looking name.
     */
    private void buildLocationQuestions(int target, Map<String, Set<String>> functionFiles,
                                        List<String> allFiles, List<GeneratedQuestion> out) {
        if (target <= 0 || allFiles.size() < 4) return;
        List<String> candidates = new ArrayList<>();
        for (Map.Entry<String, Set<String>> e : functionFiles.entrySet()) {
            if (e.getValue().size() == 1) candidates.add(e.getKey());
        }
        Collections.shuffle(candidates);

        int built = 0;
        for (String fn : candidates) {
            if (built >= target) break;
            Set<String> definingFiles = functionFiles.get(fn);
            String correctFile = definingFiles.iterator().next();

            List<String> others = new ArrayList<>(allFiles);
            others.removeAll(definingFiles);
            Collections.shuffle(others);
            if (others.size() < 3) continue;

            out.add(buildQuestion("In which file is the function \"" + fn + "\" defined?",
                    correctFile, new ArrayList<>(others.subList(0, 3))));
            built++;
        }
    }

    private void buildUpTo(int target, List<String> pool, List<String> otherPool, List<String> fallbackPool,
                           String prompt, List<GeneratedQuestion> out) {
        int idx = 0, built = 0;
        while (built < target && idx < pool.size()) {
            String correct = pool.get(idx++);
            List<String> distractors = pickDistractors(correct, pool, otherPool, fallbackPool, 3);
            if (distractors.size() == 3) {
                out.add(buildQuestion(prompt, correct, distractors));
                built++;
            }
        }
    }

    private GeneratedQuestion buildQuestion(String prompt, String correct, List<String> distractors) {
        List<String> options = new ArrayList<>(distractors);
        int insertAt = new Random().nextInt(options.size() + 1);
        options.add(insertAt, correct);
        return new GeneratedQuestion(prompt, options, insertAt);
    }

    private List<String> pickDistractors(String correct, List<String> sameRepoPool, List<String> otherPool, List<String> fallbackPool, int count) {
        List<String> candidates = new ArrayList<>();

        List<String> shuffledOther = new ArrayList<>(otherPool);
        Collections.shuffle(shuffledOther);
        for (String s : shuffledOther) {
            if (candidates.size() >= count) break;
            if (!s.equals(correct) && !sameRepoPool.contains(s)) candidates.add(s);
        }

        List<String> shuffledFallback = new ArrayList<>(fallbackPool);
        Collections.shuffle(shuffledFallback);
        for (String s : shuffledFallback) {
            if (candidates.size() >= count) break;
            if (!s.equals(correct) && !sameRepoPool.contains(s) && !candidates.contains(s)) candidates.add(s);
        }

        return candidates.size() >= count ? candidates.subList(0, count) : candidates;
    }

    private String firstNonNull(String... vals) {
        for (String v : vals) if (v != null) return v;
        return null;
    }

    private boolean isAnalyzableAndSized(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        if (ANALYZABLE_EXTENSIONS.stream().noneMatch(name::endsWith)) return false;
        try {
            return Files.size(path) <= MAX_FILE_SIZE_BYTES;
        } catch (IOException e) {
            return false;
        }
    }
}
