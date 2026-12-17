package com.devgenome.service.classifier;

import org.springframework.stereotype.Service;

/**
 * Rule-based classification (deliberately not a black-box ML model —
 * explainable thresholds so every result can be justified with evidence).
 */
@Service
public class DeveloperClassifierService {

    public record ScoreInputs(
            double consistencyScore,
            double codeQualityScore,
            double testingDisciplineScore,
            double refactoringScore,
            double techStackDiversityScore
    ) {}

    public String classifyPersonality(ScoreInputs s) {
        int architectPoints = 0, hackerPoints = 0, craftsmanPoints = 0, researcherPoints = 0;

        if (s.codeQualityScore() > 70) architectPoints++;
        if (s.consistencyScore() > 70) architectPoints++;

        if (s.testingDisciplineScore() < 30) hackerPoints++;
        if (s.consistencyScore() < 40) hackerPoints++;

        if (s.testingDisciplineScore() > 70) craftsmanPoints++;
        if (s.refactoringScore() > 60) craftsmanPoints++;

        if (s.techStackDiversityScore() > 70) researcherPoints++;

        int max = Math.max(Math.max(architectPoints, hackerPoints),
                            Math.max(craftsmanPoints, researcherPoints));

        if (max == architectPoints) return "Architect";
        if (max == craftsmanPoints) return "Craftsman";
        if (max == researcherPoints) return "Researcher";
        return "Hacker";
    }

    public String classifyCareerPath(boolean usesSpringOrDjango, boolean usesReactOrVue,
                                      boolean usesDocker, boolean usesPandasOrSpark) {
        if (usesDocker) return "DevOps";
        if (usesPandasOrSpark) return "Data Engineering";
        if (usesSpringOrDjango && usesReactOrVue) return "Full-Stack";
        if (usesSpringOrDjango) return "Backend";
        if (usesReactOrVue) return "Frontend";
        return "Backend"; // default fallback — tune based on real distribution
    }
}
