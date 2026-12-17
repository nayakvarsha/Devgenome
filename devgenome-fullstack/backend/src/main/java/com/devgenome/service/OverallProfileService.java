package com.devgenome.service;

import com.devgenome.entity.GitRepository;
import com.devgenome.repository.GitRepositoryRepository;
import com.devgenome.service.classifier.DeveloperClassifierService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Combines every analyzed repo's scores into a single overall Developer DNA
 * profile — the answer to "if repo 1 came out Hacker and repo 2 came out
 * Architect, what's the overall verdict?"
 *
 * The four numeric scores are averaged across all analyzed repos and
 * re-classified as one unit (a real re-derivation, not just picking a
 * winner). Career path is decided by majority vote across each repo's
 * already-computed suggestion, since career signals are categorical
 * (frameworks detected) rather than something you can numerically average.
 */
@Service
public class OverallProfileService {

    private final GitRepositoryRepository gitRepositoryRepository;
    private final DeveloperClassifierService developerClassifierService;

    public OverallProfileService(GitRepositoryRepository gitRepositoryRepository,
                                  DeveloperClassifierService developerClassifierService) {
        this.gitRepositoryRepository = gitRepositoryRepository;
        this.developerClassifierService = developerClassifierService;
    }

    public record RepoSummary(
            String fullName,
            String personalityType,
            String careerPathSuggestion,
            Double consistencyScore,
            Double codeQualityScore,
            Double testingDisciplineScore,
            Double refactoringScore
    ) {}

    public record OverallProfile(
            int totalReposAnalyzed,
            double averageConsistencyScore,
            double averageCodeQualityScore,
            double averageTestingDisciplineScore,
            double averageRefactoringScore,
            double techStackDiversityScore,
            String overallPersonalityType,
            String overallCareerPath,
            List<RepoSummary> perRepoBreakdown
    ) {}

    public OverallProfile computeOverallProfile(Long userId) {
        List<GitRepository> allRepos = gitRepositoryRepository.findByOwnerId(userId);

        List<GitRepository> analyzed = allRepos.stream()
                .filter(r -> r.getConsistencyScore() != null
                        && r.getPersonalityType() != null
                        && !r.getPersonalityType().startsWith("Unrated"))
                .toList();

        if (analyzed.isEmpty()) {
            return new OverallProfile(0, 0, 0, 0, 0, 0,
                    "Not enough data yet", "Not enough data yet", List.of());
        }

        double avgConsistency = average(analyzed, GitRepository::getConsistencyScore);
        double avgQuality = average(analyzed, GitRepository::getCodeQualityScore);
        double avgTesting = average(analyzed, GitRepository::getTestingDisciplineScore);
        double avgRefactoring = average(analyzed, GitRepository::getRefactoringScore);

        long distinctLanguages = allRepos.stream()
                .map(GitRepository::getPrimaryLanguage)
                .filter(l -> l != null && !l.isBlank())
                .distinct()
                .count();
        double diversity = allRepos.isEmpty() ? 0.0
                : Math.min(100.0, ((double) distinctLanguages / allRepos.size()) * 100);

        DeveloperClassifierService.ScoreInputs inputs = new DeveloperClassifierService.ScoreInputs(
                avgConsistency, avgQuality, avgTesting, avgRefactoring, diversity
        );
        String overallPersonality = developerClassifierService.classifyPersonality(inputs);

        String overallCareer = analyzed.stream()
                .map(GitRepository::getCareerPathSuggestion)
                .filter(c -> c != null && !c.isBlank())
                .collect(Collectors.groupingBy(c -> c, Collectors.counting()))
                .entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("Not enough data yet");

        List<RepoSummary> breakdown = analyzed.stream()
                .map(r -> new RepoSummary(
                        r.getFullName(), r.getPersonalityType(), r.getCareerPathSuggestion(),
                        r.getConsistencyScore(), r.getCodeQualityScore(),
                        r.getTestingDisciplineScore(), r.getRefactoringScore()
                ))
                .toList();

        return new OverallProfile(
                analyzed.size(),
                round(avgConsistency), round(avgQuality), round(avgTesting), round(avgRefactoring),
                round(diversity),
                overallPersonality, overallCareer, breakdown
        );
    }

    private double average(List<GitRepository> repos, Function<GitRepository, Double> extractor) {
        return repos.stream()
                .mapToDouble(r -> {
                    Double v = extractor.apply(r);
                    return v != null ? v : 0.0;
                })
                .average().orElse(0.0);
    }

    private double round(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
