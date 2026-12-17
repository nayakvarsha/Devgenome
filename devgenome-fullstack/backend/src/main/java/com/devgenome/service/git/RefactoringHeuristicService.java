package com.devgenome.service.git;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Estimates refactoring frequency from commit messages, looking for
 * conventional refactor/cleanup language ("refactor", "cleanup", "rename",
 * "restructure", "simplify", "extract method", etc).
 *
 * This is a simpler substitute for full AST-diffing across commits (compare
 * pre/post method structure via JavaParser) — that's the more rigorous
 * version described in the project's design, and JavaParserAnalysisService
 * has the pieces to build it later. This heuristic ships now because it's
 * robust (no per-commit checkout/parse required) and still a genuine signal.
 */
@Service
public class RefactoringHeuristicService {

    private static final Pattern REFACTOR_PATTERN = Pattern.compile(
            "\\b(refactor|cleanup|clean up|rename|restructure|reorgani[sz]e|simplify|" +
            "extract method|extract function|dedupe|deduplicate|consolidat)\\w*\\b",
            Pattern.CASE_INSENSITIVE
    );

    public double calculate(List<JGitService.CommitData> commits) {
        if (commits.isEmpty()) {
            return 0.0;
        }

        long refactorCommits = commits.stream()
                .filter(c -> REFACTOR_PATTERN.matcher(c.message()).find())
                .count();

        double ratio = (double) refactorCommits / commits.size();
        // A healthy refactor-commit ratio is modest (10-20% of commits) —
        // scale so 15% hits 100, since 100% would actually be unusual/suspicious.
        double score = Math.min(100.0, (ratio / 0.15) * 100.0);

        return Math.round(score * 10.0) / 10.0;
    }
}
