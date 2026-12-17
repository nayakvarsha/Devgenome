package com.devgenome.service.git;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Service
public class ConsistencyScoreService {

    public record ConsistencyResult(double score, boolean suspiciousPattern, String reason) {}

    private static final int SUSPICIOUS_COMMIT_COUNT_THRESHOLD = 3;
    private static final int SUSPICIOUS_FIRST_COMMIT_LINES_THRESHOLD = 500;

    /**
     * Computes a 0-100 consistency score from commit timestamps:
     * higher score = more regular commit intervals + sustained activity over time.
     * Also flags the "huge first commit, almost no history" plagiarism-adjacent signal.
     */
    public ConsistencyResult calculate(List<JGitService.CommitData> commits) {
        if (commits.isEmpty()) {
            return new ConsistencyResult(0, false, "No commits found");
        }

        // --- Suspicious pattern check ---
        if (commits.size() <= SUSPICIOUS_COMMIT_COUNT_THRESHOLD) {
            JGitService.CommitData first = commits.get(0);
            if (first.linesAdded() >= SUSPICIOUS_FIRST_COMMIT_LINES_THRESHOLD) {
                return new ConsistencyResult(
                        20.0, // low consistency score too — no real development history
                        true,
                        "Only " + commits.size() + " commit(s) total, with the first commit "
                                + "adding " + first.linesAdded() + " lines — no incremental "
                                + "development history detected."
                );
            }
        }

        // --- Regularity score based on gap variance between consecutive commits ---
        List<Instant> times = commits.stream().map(JGitService.CommitData::commitTime).toList();
        long totalSpanDays = Duration.between(times.get(0), times.get(times.size() - 1)).toDays();

        if (times.size() < 2 || totalSpanDays == 0) {
            return new ConsistencyResult(50.0, false, "Not enough history to judge regularity");
        }

        double[] gapsInDays = new double[times.size() - 1];
        for (int i = 1; i < times.size(); i++) {
            gapsInDays[i - 1] = Duration.between(times.get(i - 1), times.get(i)).toHours() / 24.0;
        }

        double mean = average(gapsInDays);
        double variance = variance(gapsInDays, mean);
        double stdDev = Math.sqrt(variance);

        // Lower variance relative to mean gap = more regular = higher score.
        // Normalize into a 0-100 range (heuristic weighting — tune with real data).
        double regularityPenalty = Math.min(stdDev / (mean + 1), 5.0) * 10; // 0-50
        double activityBonus = Math.min(commits.size(), 50);               // 0-50, rewards sustained activity

        double score = Math.max(0, 100 - regularityPenalty - (50 - activityBonus));
        score = Math.min(100, Math.max(0, score));

        return new ConsistencyResult(Math.round(score * 10.0) / 10.0, false, "Regular development pattern");
    }

    private double average(double[] values) {
        double sum = 0;
        for (double v : values) sum += v;
        return sum / values.length;
    }

    private double variance(double[] values, double mean) {
        double sum = 0;
        for (double v : values) sum += Math.pow(v - mean, 2);
        return sum / values.length;
    }
}
