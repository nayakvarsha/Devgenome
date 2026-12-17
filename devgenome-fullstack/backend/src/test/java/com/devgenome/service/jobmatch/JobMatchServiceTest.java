package com.devgenome.service.jobmatch;

import com.devgenome.entity.GitRepository;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JobMatchServiceTest {

    // rank() never touches the repository, so no database is needed here.
    private final JobMatchService service = new JobMatchService(null);

    private static GitRepository repo(long id, String name, String language, String tech, double quality) {
        GitRepository r = new GitRepository();
        r.setId(id);
        r.setFullName(name);
        r.setPrimaryLanguage(language);
        r.setDetectedTechnologies(tech);
        r.setCodeQualityScore(quality);
        r.setTestingDisciplineScore(quality);
        r.setConsistencyScore(quality);
        r.setRefactoringScore(quality);
        r.setPersonalityType("Architect"); // marks the analysis as finished
        return r;
    }

    @Test
    void javaRoleRanksJavaRepoFirstAndSplitsOutUnrelated() {
        var result = service.rank("Java developer", List.of(), List.of(
                repo(1, "a/shop-api", "Java", "java,spring-boot,maven,junit,postgresql", 80),
                repo(2, "a/portfolio", "JavaScript", "javascript,node,react", 90),
                repo(3, "a/java-notes", "Java", "java", 40)));

        assertEquals(List.of(1L, 3L), result.related().stream().map(JobMatchService.MatchedRepo::id).toList());
        assertEquals(List.of(2L), result.notRelated().stream().map(JobMatchService.MatchedRepo::id).toList());
        assertTrue(result.related().get(0).matchedSkills().contains("spring-boot"));
    }

    @Test
    void requiredSkillsAreMatchedAndMissingOnesReported() {
        var result = service.rank("Java developer", List.of("Spring Boot", "Kafka"), List.of(
                repo(1, "a/shop-api", "Java", "java,spring-boot,maven", 80)));

        var row = result.related().get(0);
        assertTrue(row.matchedSkills().contains("spring-boot"));
        assertEquals(List.of("kafka"), row.missingSkills());
    }

    @Test
    void unverifiedCopiedRepoIsScaledDownAndFlagged() {
        GitRepository copied = repo(1, "a/copied", "Java", "java,spring-boot,maven,junit", 80);
        copied.setOwnershipVerificationStatus("PENDING");
        GitRepository verified = repo(2, "b/own", "Java", "java,spring-boot,maven,junit", 80);
        verified.setOwnershipVerificationStatus("PASSED");

        var result = service.rank("Java developer", List.of(), List.of(copied, verified));

        assertEquals(2L, result.related().get(0).id());
        assertTrue(result.related().get(1).verificationRequired());
        assertFalse(result.related().get(0).verificationRequired());
        assertTrue(result.related().get(0).fitScore() > result.related().get(1).fitScore());
    }

    @Test
    void unknownRoleFallsBackToTheWordsInTheTitle() {
        var result = service.rank("Rust developer", List.of(), List.of(
                repo(1, "a/rusty", "Rust", "rust", 70),
                repo(2, "a/other", "Java", "java", 70)));

        assertEquals(List.of(1L), result.related().stream().map(JobMatchService.MatchedRepo::id).toList());
    }

    @Test
    void unfinishedAnalysesAreReportedNotScored() {
        GitRepository running = repo(1, "a/running", "Java", "java", 50);
        running.setPersonalityType(null);

        var result = service.rank("Java developer", List.of(), List.of(running));

        assertEquals(List.of(1L), result.notReady());
        assertTrue(result.related().isEmpty());
    }

    @Test
    void rejectsBlankRole() {
        assertThrows(IllegalArgumentException.class, () -> service.rank("  ", List.of(), List.of()));
    }

    // ---- regression: a real job description must not produce "0 repositories matched" ----

    private static List<Long> relatedIds(JobMatchService.MatchResult r) {
        return r.related().stream().map(JobMatchService.MatchedRepo::id).toList();
    }

    @Test
    void pastedJobDescriptionIsUnderstoodEvenWithAGenericTitle() {
        var result = service.rank("Software Engineer",
                "We are hiring a backend engineer. You will build REST services in Python using Flask and PostgreSQL. "
                        + "Experience with Docker is a plus.",
                List.of(), List.of(
                        repo(1, "a/flask-api", "Python", "python,flask,pytest", 70),
                        repo(2, "a/site", "JavaScript", "javascript,react", 90)));

        assertEquals(List.of(1L), relatedIds(result));
        assertTrue(result.languages().contains("python"));
    }

    @Test
    void skillPhrasesCopiedFromAPostingAreRecognised() {
        var result = service.rank("Software Engineer", null,
                List.of("Strong Python programming skills", "3+ years of Flask experience", "REST APIs"),
                List.of(repo(1, "a/flask-api", "Python", "python,flask", 70)));

        assertEquals(List.of(1L), relatedIds(result));
        assertTrue(result.related().get(0).missingSkills().isEmpty());
        // "REST APIs" cannot be detected in code, so it is reported instead of silently zeroing the match
        assertTrue(result.notes().stream().anyMatch(n -> n.contains("REST APIs")));
    }

    @Test
    void titleVariantsAndTyposStillMatchPython() {
        for (String title : List.of("Sr. Pythn Dev", "Python/Django Developer", "Software Developer - Python",
                "PYTHON PROGRAMMER (Remote)", "Python3 Engineer")) {
            var result = service.rank(title, List.of(), List.of(repo(1, "a/py", "Python", "python", 70)));
            assertEquals(List.of(1L), relatedIds(result), title);
        }
    }

    @Test
    void notebookOnlyRepoCountsAsPython() {
        var result = service.rank("Python developer", List.of(), List.of(repo(1, "a/ml", "Jupyter Notebook", "jupyter", 70)));
        assertEquals(List.of(1L), relatedIds(result));
    }

    @Test
    void javaIsNotFoundInsideJavascript() {
        var result = service.rank("Developer", "Looking for a JavaScript and React developer", List.of(), List.of(
                repo(1, "a/api", "Java", "java,spring-boot", 70),
                repo(2, "a/ui", "JavaScript", "javascript,react", 70)));
        assertEquals(List.of(2L), relatedIds(result));
        assertFalse(result.languages().contains("java"));
    }

    @Test
    void everyDayEnglishWordsAreNotTechnologies() {
        var found = JobMatchService.scanText("We value swift decisions and want you to express ideas clearly");
        assertTrue(found.isEmpty(), found.toString());
    }
}
