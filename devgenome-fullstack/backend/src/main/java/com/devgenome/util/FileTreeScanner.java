package com.devgenome.util;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Walks a directory tree while skipping ignored directories entirely
 * (SKIP_SUBTREE) rather than walking into them and filtering results
 * afterward. This matters a lot in practice: Files.walk() alone will
 * fully traverse .git/objects (often thousands of files even for small
 * repos) and node_modules before any filter gets a chance to exclude them.
 */
public final class FileTreeScanner {

    private FileTreeScanner() {}

    public static List<Path> scan(
            File rootDir,
            Set<String> ignoredDirNames,
            Predicate<Path> fileFilter,
            int maxFiles
    ) throws IOException {
        List<Path> results = new ArrayList<>();

        Files.walkFileTree(rootDir.toPath(), new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (results.size() >= maxFiles) {
                    return FileVisitResult.TERMINATE;
                }
                Path nameComponent = dir.getFileName();
                String name = nameComponent != null ? nameComponent.toString() : "";
                if (ignoredDirNames.contains(name)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (results.size() >= maxFiles) {
                    return FileVisitResult.TERMINATE;
                }
                try {
                    if (fileFilter.test(file)) {
                        results.add(file);
                    }
                } catch (Exception ignored) {
                    // a filter predicate throwing (e.g. stat failure) just skips this file
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exc) {
                return FileVisitResult.CONTINUE; // unreadable file / broken symlink — skip, don't abort
            }
        });

        return results;
    }
}
