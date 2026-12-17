package com.devgenome.service.jobmatch;

import com.devgenome.entity.GitRepository;
import com.devgenome.repository.GitRepositoryRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Recruiter feature: given a job role (e.g. "Java developer") and optional required skills, rank
 * the analysed repositories by how well they fit, and split them into "related to the job" and
 * "not related".
 *
 * The score is explainable on purpose (no black box):
 *   relevance (65%) = how much of the role's languages / technologies / required skills the repo uses
 *   quality   (35%) = the existing DevGenome scores (code quality, testing, consistency, refactoring)
 * A repo flagged as copied whose ownership quiz is not passed is scaled down to 60% of its score
 * and labelled, so a recruiter never mistakes it for verified work.
 */
@Service
public class JobMatchService {

    public static final int MAX_REPOS = 50;
    public static final int MAX_SKILLS = 20;
    private static final int MAX_ROLE_LENGTH = 100;
    private static final int MAX_SKILL_LENGTH = 40;
    public static final int MAX_DESCRIPTION_LENGTH = 10_000;

    /** What a kind of role usually needs: languages and technologies, as the scanner's lower-case tokens. */
    private record RoleProfile(List<String> aliases, Set<String> languages, Set<String> tech) {}

    private static final List<RoleProfile> ROLES = List.of(
            new RoleProfile(List.of("java", "spring", "springboot", "spring boot", "jvm"),
                    Set.of("java"),
                    Set.of("spring-boot", "spring", "maven", "gradle", "hibernate", "junit", "postgresql", "mysql")),
            new RoleProfile(List.of("python", "django", "flask", "fastapi"),
                    Set.of("python"),
                    Set.of("django", "flask", "fastapi", "pytest", "postgresql")),
            new RoleProfile(List.of("javascript", "js", "node", "nodejs", "node js", "express", "typescript", "ts"),
                    Set.of("javascript", "typescript"),
                    Set.of("node", "express", "nestjs", "jest", "typescript", "mongodb")),
            new RoleProfile(List.of("frontend", "front end", "react", "vue", "angular", "ui"),
                    Set.of("javascript", "typescript"),
                    Set.of("react", "vue", "angular", "next", "tailwind", "typescript")),
            new RoleProfile(List.of("backend", "back end", "api"),
                    Set.of("java", "python", "go", "csharp", "javascript", "typescript", "php", "ruby"),
                    Set.of("spring-boot", "django", "flask", "fastapi", "express", "nestjs", "postgresql", "mysql", "mongodb", "docker")),
            new RoleProfile(List.of("fullstack", "full stack", "mern", "mean"),
                    Set.of("javascript", "typescript"),
                    Set.of("react", "vue", "angular", "spring-boot", "express", "nestjs", "django", "postgresql", "mongodb")),
            new RoleProfile(List.of("data", "ml", "machine learning", "ai", "analyst", "scientist"),
                    Set.of("python", "r", "sql"),
                    Set.of("pandas", "numpy", "scikit-learn", "tensorflow", "pytorch", "pyspark", "airflow", "jupyter")),
            new RoleProfile(List.of("devops", "sre", "cloud", "infrastructure", "platform"),
                    Set.of("shell", "go", "python"),
                    Set.of("docker", "ci-cd", "terraform", "kubernetes")),
            new RoleProfile(List.of("android", "mobile", "flutter", "ios"),
                    Set.of("kotlin", "java", "dart", "swift"),
                    Set.of("android", "gradle", "flutter")),
            new RoleProfile(List.of("dotnet", "net", "csharp", "c#", "asp"),
                    Set.of("csharp"),
                    Set.of("dotnet"))
    );

    /**
     * Everything the matcher can recognise in free text (a pasted job description, a skill phrase):
     * the scanner's token -> the spellings people actually write. Order does not matter.
     */
    private static final Map<String, List<String>> VOCAB = Map.ofEntries(
            // languages
            Map.entry("java", List.of("java", "core java", "j2ee", "jvm")),
            Map.entry("python", List.of("python", "python3", "python 3")),
            Map.entry("javascript", List.of("javascript", "java script", "js", "ecmascript", "es6")),
            Map.entry("typescript", List.of("typescript", "ts")),
            Map.entry("go", List.of("golang", "go lang", "go language")),
            Map.entry("csharp", List.of("c#", "c sharp", "csharp")),
            Map.entry("cpp", List.of("c++", "cpp")),
            Map.entry("rust", List.of("rust")),
            Map.entry("php", List.of("php")),
            Map.entry("ruby", List.of("ruby", "ruby on rails", "rails")),
            Map.entry("kotlin", List.of("kotlin")),
            Map.entry("swift", List.of("swiftui", "swift programming", "swift developer")),
            Map.entry("dart", List.of("dart")),
            Map.entry("sql", List.of("sql", "t-sql", "pl/sql", "plsql")),
            Map.entry("shell", List.of("bash", "shell scripting", "shell script", "shell")),
            // java ecosystem
            Map.entry("spring-boot", List.of("spring boot", "springboot", "spring-boot")),
            Map.entry("spring", List.of("spring", "spring mvc", "spring framework", "spring security", "spring data")),
            Map.entry("hibernate", List.of("hibernate", "jpa")),
            Map.entry("maven", List.of("maven")),
            Map.entry("gradle", List.of("gradle")),
            Map.entry("junit", List.of("junit", "junit5", "junit 5", "mockito")),
            // python ecosystem
            Map.entry("django", List.of("django", "django rest framework", "drf")),
            Map.entry("flask", List.of("flask")),
            Map.entry("fastapi", List.of("fastapi", "fast api")),
            Map.entry("pytest", List.of("pytest", "unittest")),
            Map.entry("pandas", List.of("pandas")),
            Map.entry("numpy", List.of("numpy")),
            Map.entry("scikit-learn", List.of("scikit-learn", "scikit learn", "sklearn")),
            Map.entry("tensorflow", List.of("tensorflow", "keras")),
            Map.entry("pytorch", List.of("pytorch", "torch")),
            Map.entry("pyspark", List.of("pyspark", "spark", "apache spark")),
            Map.entry("airflow", List.of("airflow", "apache airflow")),
            Map.entry("jupyter", List.of("jupyter", "jupyter notebook", "notebooks")),
            // javascript ecosystem
            Map.entry("node", List.of("node", "node.js", "nodejs", "node js")),
            Map.entry("express", List.of("express.js", "expressjs", "express js")),
            Map.entry("nestjs", List.of("nestjs", "nest.js", "nest js")),
            Map.entry("react", List.of("react", "react.js", "reactjs", "react native")),
            Map.entry("vue", List.of("vue", "vue.js", "vuejs")),
            Map.entry("angular", List.of("angular", "angularjs", "angular.js")),
            Map.entry("next", List.of("next.js", "nextjs", "next js")),
            Map.entry("tailwind", List.of("tailwind", "tailwindcss", "tailwind css")),
            Map.entry("jest", List.of("jest")),
            // data stores, infra, mobile, .net
            Map.entry("mongodb", List.of("mongodb", "mongo", "mongoose")),
            Map.entry("postgresql", List.of("postgresql", "postgres", "psql")),
            Map.entry("mysql", List.of("mysql", "mariadb")),
            Map.entry("kafka", List.of("kafka", "apache kafka")),
            Map.entry("docker", List.of("docker", "containers", "containerization", "containerisation")),
            Map.entry("kubernetes", List.of("kubernetes", "k8s")),
            Map.entry("terraform", List.of("terraform")),
            Map.entry("ci-cd", List.of("ci/cd", "ci cd", "cicd", "ci-cd", "jenkins", "github actions", "gitlab ci")),
            Map.entry("android", List.of("android")),
            Map.entry("flutter", List.of("flutter")),
            Map.entry("dotnet", List.of(".net", "dotnet", "asp.net", "asp.net core", "dotnet core")));

    /** The VOCAB tokens that are programming languages (the rest are frameworks, tools, databases). */
    private static final Set<String> LANGUAGE_TOKENS = Set.of("java", "python", "javascript", "typescript", "go", "csharp",
            "cpp", "rust", "php", "ruby", "kotlin", "swift", "dart", "sql", "shell");

    /** One precompiled whole-word pattern per token, so "java" never matches inside "javascript". */
    private static final Map<String, Pattern> VOCAB_PATTERNS = buildPatterns();

    private static Map<String, Pattern> buildPatterns() {
        Map<String, Pattern> out = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, List<String>> e : VOCAB.entrySet()) {
            StringBuilder alt = new StringBuilder();
            for (String alias : e.getValue()) {
                if (alt.length() > 0) alt.append('|');
                alt.append(Pattern.quote(alias));
            }
            out.put(e.getKey(), Pattern.compile("(?<![a-z0-9+#.])(?:" + alt + ")(?![a-z0-9+#]|\\.[a-z0-9])"));
        }
        return out;
    }

    /** Single words that are in the vocabulary, used to forgive typos such as "pythn" or "javscript". */
    private static final Map<String, String> FUZZY_WORDS = buildFuzzyWords();

    private static Map<String, String> buildFuzzyWords() {
        Map<String, String> out = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, List<String>> e : VOCAB.entrySet()) {
            for (String alias : e.getValue()) {
                if (alias.length() >= 5 && alias.matches("[a-z]+")) out.put(alias, e.getKey());
            }
        }
        return out;
    }

    /** Words in a job title that say nothing about technology. */
    private static final Set<String> FILLER_WORDS = Set.of(
            "developer", "engineer", "programmer", "software", "senior", "junior", "lead", "intern", "and",
            "with", "a", "the", "for", "of", "sde", "swe", "associate", "principal", "staff", "specialist", "architect",
            "sr", "jr", "dev", "ii", "iii", "iv", "coder", "trainee", "fresher", "role", "position", "job");

    /** Spellings recruiters use -> the scanner's token. Keys are lower-case with spaces turned into "-". */
    private static final Map<String, String> SYNONYMS = Map.ofEntries(
            Map.entry("springboot", "spring-boot"), Map.entry("js", "javascript"), Map.entry("ts", "typescript"),
            Map.entry("nodejs", "node"), Map.entry("node.js", "node"), Map.entry("reactjs", "react"),
            Map.entry("react.js", "react"), Map.entry("vuejs", "vue"), Map.entry("postgres", "postgresql"),
            Map.entry("c#", "csharp"), Map.entry("c++", "cpp"), Map.entry("k8s", "kubernetes"),
            Map.entry("golang", "go"), Map.entry("sklearn", "scikit-learn"), Map.entry("scikitlearn", "scikit-learn"),
            Map.entry("mongo", "mongodb"), Map.entry("jpa", "hibernate"), Map.entry("hibernate/jpa", "hibernate"),
            Map.entry("junit5", "junit"), Map.entry(".net", "dotnet"), Map.entry("ci/cd", "ci-cd"),
            Map.entry("cicd", "ci-cd"), Map.entry("angularjs", "angular"), Map.entry("torch", "pytorch"),
            Map.entry("next.js", "next"), Map.entry("nextjs", "next"), Map.entry("nest.js", "nestjs"),
            Map.entry("tailwindcss", "tailwind"), Map.entry("expressjs", "express"));

    public record MatchedRepo(
            Long id,
            String fullName,
            String owner,
            String primaryLanguage,
            /** 0-100, what the list is sorted by */
            double fitScore,
            /** 0-100, how much of the job's languages/technologies/skills the repo uses */
            double relevanceScore,
            /** 0-100, weighted DevGenome quality scores */
            double qualityScore,
            List<String> matchedSkills,
            /** skills the recruiter asked for that were not found in this repo */
            List<String> missingSkills,
            String personalityType,
            String verificationStatus,
            /** true when the repo looks copied and its ownership quiz has not been passed */
            boolean verificationRequired
    ) {}

    public record MatchResult(
            String role,
            List<String> languages,
            List<String> technologies,
            List<MatchedRepo> related,
            List<MatchedRepo> notRelated,
            /** repos whose analysis has not finished, so they could not be scored */
            List<Long> notReady,
            List<String> notes
    ) {}

    private final GitRepositoryRepository gitRepositoryRepository;

    public JobMatchService(GitRepositoryRepository gitRepositoryRepository) {
        this.gitRepositoryRepository = gitRepositoryRepository;
    }

    public MatchResult match(String role, List<String> skills, List<Long> repoIds) {
        return match(role, null, skills, repoIds);
    }

    public MatchResult match(String role, String description, List<String> skills, List<Long> repoIds) {
        if (repoIds == null || repoIds.isEmpty()) {
            throw new IllegalArgumentException("Analyze at least one repository first.");
        }
        if (repoIds.size() > MAX_REPOS) {
            throw new IllegalArgumentException("Up to " + MAX_REPOS + " repositories can be matched at once.");
        }
        return rank(role, description, skills, gitRepositoryRepository.findAllById(repoIds));
    }

    /** The scoring itself: no database access, so it can be unit-tested directly. */
    public MatchResult rank(String role, List<String> skills, List<GitRepository> repos) {
        return rank(role, null, skills, repos);
    }

    /**
     * @param description optional free-text job description. Any technology named in it (and in the
     *                    role and skill phrases) is recognised, so a pasted posting works as well as a short title.
     */
    public MatchResult rank(String role, String description, List<String> skills, List<GitRepository> repos) {
        if (role == null || role.isBlank()) {
            throw new IllegalArgumentException("Enter the job role, for example \"Java developer\".");
        }
        if (role.length() > MAX_ROLE_LENGTH) {
            throw new IllegalArgumentException("The job role is too long (max " + MAX_ROLE_LENGTH + " characters).");
        }
        if (description != null && description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException("The job description is too long (max " + MAX_DESCRIPTION_LENGTH + " characters).");
        }
        if (skills != null && skills.size() > MAX_SKILLS) {
            throw new IllegalArgumentException("Up to " + MAX_SKILLS + " required skills are allowed.");
        }

        Set<String> required = new LinkedHashSet<>();
        List<String> unrecognised = new ArrayList<>();
        if (skills != null) {
            for (String raw : skills) {
                if (raw == null || raw.isBlank()) continue;
                if (raw.length() > MAX_SKILL_LENGTH) {
                    throw new IllegalArgumentException("A skill name is too long (max " + MAX_SKILL_LENGTH + " characters).");
                }
                Set<String> resolved = resolveSkill(raw);
                if (resolved.isEmpty()) unrecognised.add(raw.trim()); // e.g. "REST APIs": not something we can detect in code
                else required.addAll(resolved);
            }
        }

        // What the job needs: union of every role profile the title matches, or the title's own words.
        Set<String> roleLangs = new LinkedHashSet<>();
        Set<String> roleTech = new LinkedHashSet<>();
        resolveRole(role, description, roleLangs, roleTech);
        boolean hasRoleCriteria = !roleLangs.isEmpty() || !roleTech.isEmpty();

        List<MatchedRepo> related = new ArrayList<>();
        List<MatchedRepo> notRelated = new ArrayList<>();
        List<Long> notReady = new ArrayList<>();
        int withoutTech = 0;

        for (GitRepository repo : repos) {
            if (repo.getPersonalityType() == null) {
                notReady.add(repo.getId()); // analysis still running (or failed)
                continue;
            }
            if (repo.getDetectedTechnologies() == null) withoutTech++;

            Set<String> have = technologiesOf(repo);
            String primary = normalizeLanguage(repo.getPrimaryLanguage());

            double lang = 0;
            if (!roleLangs.isEmpty()) {
                if (primary != null && roleLangs.contains(primary)) lang = 1.0;
                else if (intersects(have, roleLangs)) lang = 0.6;
            }
            Set<String> matchedTech = intersection(have, roleTech);
            double tech = roleTech.isEmpty() ? 0 : Math.min(1.0, matchedTech.size() / (double) Math.min(roleTech.size(), 4));

            double roleRelevance;
            if (!roleLangs.isEmpty() && !roleTech.isEmpty()) roleRelevance = 0.4 * lang + 0.6 * tech;
            else if (!roleLangs.isEmpty()) roleRelevance = lang;
            else roleRelevance = tech;

            Set<String> matchedRequired = intersection(have, required);
            double skillRelevance = required.isEmpty() ? 0 : matchedRequired.size() / (double) required.size();

            double relevance;
            if (hasRoleCriteria && !required.isEmpty()) relevance = 0.5 * roleRelevance + 0.5 * skillRelevance;
            else if (!required.isEmpty()) relevance = skillRelevance;
            else relevance = roleRelevance;
            relevance *= 100;

            double quality = 0.35 * nz(repo.getCodeQualityScore())
                    + 0.25 * nz(repo.getTestingDisciplineScore())
                    + 0.20 * nz(repo.getConsistencyScore())
                    + 0.20 * nz(repo.getRefactoringScore());

            String status = repo.getOwnershipVerificationStatus() == null ? "NOT_REQUIRED" : repo.getOwnershipVerificationStatus();
            boolean unverified = !"NOT_REQUIRED".equals(status) && !"PASSED".equals(status);

            double fit = (0.65 * relevance + 0.35 * quality) * (unverified ? 0.6 : 1.0);

            Set<String> matched = new LinkedHashSet<>();
            if (primary != null && roleLangs.contains(primary)) matched.add(primary);
            matched.addAll(intersection(have, roleLangs));
            matched.addAll(matchedTech);
            matched.addAll(matchedRequired);

            List<String> missing = new ArrayList<>();
            for (String r : required) if (!have.contains(r)) missing.add(r);

            String fullName = repo.getFullName();
            MatchedRepo row = new MatchedRepo(
                    repo.getId(), fullName,
                    fullName.contains("/") ? fullName.substring(0, fullName.indexOf('/')) : fullName,
                    repo.getPrimaryLanguage(),
                    round(fit), round(relevance), round(quality),
                    List.copyOf(matched), missing,
                    repo.getPersonalityType(), status, unverified);

            if (relevance > 0) related.add(row);
            else notRelated.add(row);
        }

        related.sort(Comparator.comparingDouble(MatchedRepo::fitScore).reversed());
        notRelated.sort(Comparator.comparingDouble(MatchedRepo::qualityScore).reversed());

        List<String> notes = new ArrayList<>();
        if (withoutTech > 0) {
            notes.add(withoutTech + (withoutTech == 1 ? " repository was" : " repositories were")
                    + " analysed before technology detection existed, so only the main language was used for them."
                    + " Use \"Re-analyze\" to match them on frameworks too.");
        }
        if (!unrecognised.isEmpty()) {
            notes.add("Not used for matching, because they cannot be detected in code: " + String.join(", ", unrecognised) + ".");
        }
        if (!hasRoleCriteria && required.isEmpty()) {
            notes.add("No recognisable technology was found in the job title, description or skills. Name a language or framework, for example \"Python\" or \"Spring Boot\".");
        }

        LinkedHashSet<String> techShown = new LinkedHashSet<>(roleTech);
        techShown.addAll(required);
        return new MatchResult(role.trim(), List.copyOf(roleLangs), List.copyOf(techShown),
                related, notRelated, notReady, notes);
    }

    // ---- helpers ----

    private static void resolveRole(String role, String description, Set<String> langs, Set<String> tech) {
        String normalized = role.toLowerCase().replaceAll("[-/_,]", " ").replaceAll("[^a-z0-9+# ]", "")
                .replaceAll("\\s+", " ").trim();
        String padded = " " + normalized + " ";
        boolean matchedProfile = false;
        for (RoleProfile profile : ROLES) {
            for (String alias : profile.aliases()) {
                if (padded.contains(" " + alias + " ")) {
                    langs.addAll(profile.languages());
                    tech.addAll(profile.tech());
                    matchedProfile = true;
                    break;
                }
            }
        }

        // Technologies named anywhere in the title or the pasted job description.
        Set<String> named = new LinkedHashSet<>(scanText(role));
        if (description != null && !description.isBlank()) named.addAll(scanText(description));
        for (String token : named) {
            if (LANGUAGE_TOKENS.contains(token)) langs.add(token);
            else tech.add(token);
        }

        if (!matchedProfile && named.isEmpty()) {
            // Unknown role (e.g. "Elixir developer"): treat the meaningful words as technologies to look for.
            for (String word : normalized.split(" ")) {
                if (word.isBlank() || FILLER_WORDS.contains(word)) continue;
                String fuzzy = fuzzyToken(word);
                tech.add(fuzzy != null ? fuzzy : normalizeSkill(word));
            }
        }
    }

    /** Every vocabulary token named in a piece of free text ("Python", "Spring Boot", "k8s", "C#", ...). */
    static Set<String> scanText(String text) {
        Set<String> found = new LinkedHashSet<>();
        if (text == null || text.isBlank()) return found;
        String lower = text.toLowerCase();
        for (Map.Entry<String, Pattern> e : VOCAB_PATTERNS.entrySet()) {
            if (e.getValue().matcher(lower).find()) found.add(e.getKey());
        }
        // forgive one-letter typos in single words ("pythn", "javscript", "kubernets")
        for (String word : lower.split("[^a-z]+")) {
            String fuzzy = fuzzyToken(word);
            if (fuzzy != null) found.add(fuzzy);
        }
        return found;
    }

    private static String fuzzyToken(String word) {
        if (word == null || word.length() < 5 || FUZZY_WORDS.containsKey(word)) return null;
        for (Map.Entry<String, String> e : FUZZY_WORDS.entrySet()) {
            if (Math.abs(e.getKey().length() - word.length()) <= 1 && editDistanceAtMostOne(e.getKey(), word)) {
                return e.getValue();
            }
        }
        return null;
    }

    private static boolean editDistanceAtMostOne(String a, String b) {
        if (a.equals(b)) return true;
        int i = 0, j = 0, edits = 0;
        while (i < a.length() && j < b.length()) {
            if (a.charAt(i) == b.charAt(j)) { i++; j++; continue; }
            if (++edits > 1) return false;
            if (a.length() > b.length()) i++;
            else if (a.length() < b.length()) j++;
            else { i++; j++; }
        }
        return edits + (a.length() - i) + (b.length() - j) <= 1;
    }

    /**
     * One required-skill entry -> the tokens to look for. "Spring Boot" -> spring-boot,
     * "3+ years of Python experience" -> python, "REST APIs" -> nothing (not detectable in code).
     */
    private static Set<String> resolveSkill(String raw) {
        String token = normalizeSkill(raw);
        Set<String> out = new LinkedHashSet<>();
        if (VOCAB.containsKey(token)) {
            out.add(token);
            return out;
        }
        out.addAll(scanText(raw));
        if (out.isEmpty() && !token.contains("-") && token.length() >= 2) {
            out.add(token); // a single unfamiliar word such as "elixir": still worth looking for
        }
        return out;
    }

    static String normalizeSkill(String raw) {
        String s = raw.trim().toLowerCase().replaceAll("[\\s_]+", "-");
        return SYNONYMS.getOrDefault(s, s);
    }

    private static String normalizeLanguage(String language) {
        if (language == null || language.isBlank()) return null;
        String s = language.trim().toLowerCase();
        return switch (s) {
            case "c#" -> "csharp";
            case "c++" -> "cpp";
            case "jupyter notebook" -> "jupyter";
            case "shell", "bash" -> "shell";
            default -> s;
        };
    }

    private static Set<String> technologiesOf(GitRepository repo) {
        Set<String> have = new LinkedHashSet<>();
        String detected = repo.getDetectedTechnologies();
        if (detected != null && !detected.isBlank()) {
            for (String t : detected.split(",")) {
                if (!t.isBlank()) have.add(t.trim().toLowerCase());
            }
        }
        String primary = normalizeLanguage(repo.getPrimaryLanguage());
        if (primary != null) have.add(primary);
        if (have.contains("jupyter")) have.add("python"); // notebooks are Python
        return have;
    }

    private static Set<String> intersection(Set<String> a, Set<String> b) {
        Set<String> out = new LinkedHashSet<>();
        for (String x : a) if (b.contains(x)) out.add(x);
        return out;
    }

    private static boolean intersects(Set<String> a, Set<String> b) {
        for (String x : a) if (b.contains(x)) return true;
        return false;
    }

    private static double nz(Double v) {
        return v == null ? 0.0 : v;
    }

    private static double round(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
