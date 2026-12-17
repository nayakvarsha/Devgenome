package com.devgenome.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "repositories")
public class GitRepository {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser owner;

    @Column(nullable = false)
    private String fullName; // e.g. "octocat/Hello-World"

    private String cloneUrl;

    private String primaryLanguage;

    // ETag from the last GitHub API response, used for conditional requests
    private String lastEtag;

    private Instant lastAnalyzedAt;

    // Scores populated once analysis completes
    private Double consistencyScore;
    private Double codeQualityScore;
    private Double testingDisciplineScore;
    private Double refactoringScore;

    private boolean suspiciousCommitPattern = false;

    // True when GitHub reports this repo as a fork of another repo (set by link analysis).
    // Boxed + nullable so existing rows keep working with ddl-auto=update.
    private Boolean forkedFromGitHub;

    // "owner/name" of the repo this was forked from, when GitHub reports it.
    @Column(length = 300)
    private String forkParent;

    // Newline-separated originality signals found during analysis (authorship, bulk import, ...).
    @Column(length = 2000)
    private String provenanceNotes;

    // Comma-separated technologies found in the repo's files (e.g. "java,spring-boot,maven,junit").
    // Used by the recruiter job-matching feature. Nullable so rows analysed before this
    // column existed keep working with ddl-auto=update; "Re-analyze" fills it in.
    @Column(length = 1000)
    private String detectedTechnologies;

    private String personalityType;   // Architect / Hacker / Craftsman / Researcher
    private String careerPathSuggestion; // Backend / Frontend / DevOps / Data Engineering

    // NOT_REQUIRED (default) -> flagged repos become PENDING -> PASSED / FAILED / FLAGGED_TAB_SWITCH
    private String ownershipVerificationStatus = "NOT_REQUIRED";
    private Double ownershipQuizScore;

    public GitRepository() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public AppUser getOwner() {
        return owner;
    }

    public void setOwner(AppUser owner) {
        this.owner = owner;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getCloneUrl() {
        return cloneUrl;
    }

    public void setCloneUrl(String cloneUrl) {
        this.cloneUrl = cloneUrl;
    }

    public String getPrimaryLanguage() {
        return primaryLanguage;
    }

    public void setPrimaryLanguage(String primaryLanguage) {
        this.primaryLanguage = primaryLanguage;
    }

    public String getLastEtag() {
        return lastEtag;
    }

    public void setLastEtag(String lastEtag) {
        this.lastEtag = lastEtag;
    }

    public Instant getLastAnalyzedAt() {
        return lastAnalyzedAt;
    }

    public void setLastAnalyzedAt(Instant lastAnalyzedAt) {
        this.lastAnalyzedAt = lastAnalyzedAt;
    }

    public Double getConsistencyScore() {
        return consistencyScore;
    }

    public void setConsistencyScore(Double consistencyScore) {
        this.consistencyScore = consistencyScore;
    }

    public Double getCodeQualityScore() {
        return codeQualityScore;
    }

    public void setCodeQualityScore(Double codeQualityScore) {
        this.codeQualityScore = codeQualityScore;
    }

    public Double getTestingDisciplineScore() {
        return testingDisciplineScore;
    }

    public void setTestingDisciplineScore(Double testingDisciplineScore) {
        this.testingDisciplineScore = testingDisciplineScore;
    }

    public Double getRefactoringScore() {
        return refactoringScore;
    }

    public void setRefactoringScore(Double refactoringScore) {
        this.refactoringScore = refactoringScore;
    }

    public boolean isSuspiciousCommitPattern() {
        return suspiciousCommitPattern;
    }

    public void setSuspiciousCommitPattern(boolean suspiciousCommitPattern) {
        this.suspiciousCommitPattern = suspiciousCommitPattern;
    }

    public String getDetectedTechnologies() {
        return detectedTechnologies;
    }

    public void setDetectedTechnologies(String detectedTechnologies) {
        this.detectedTechnologies = detectedTechnologies;
    }

    public String getPersonalityType() {
        return personalityType;
    }

    public void setPersonalityType(String personalityType) {
        this.personalityType = personalityType;
    }

    public String getCareerPathSuggestion() {
        return careerPathSuggestion;
    }

    public void setCareerPathSuggestion(String careerPathSuggestion) {
        this.careerPathSuggestion = careerPathSuggestion;
    }

    public String getForkParent() {
        return forkParent;
    }

    public void setForkParent(String forkParent) {
        this.forkParent = forkParent;
    }

    public String getProvenanceNotes() {
        return provenanceNotes;
    }

    public void setProvenanceNotes(String provenanceNotes) {
        this.provenanceNotes = provenanceNotes;
    }

    public Boolean getForkedFromGitHub() {
        return forkedFromGitHub;
    }

    public void setForkedFromGitHub(Boolean forkedFromGitHub) {
        this.forkedFromGitHub = forkedFromGitHub;
    }

    public String getOwnershipVerificationStatus() {
        return ownershipVerificationStatus;
    }

    public void setOwnershipVerificationStatus(String ownershipVerificationStatus) {
        this.ownershipVerificationStatus = ownershipVerificationStatus;
    }

    public Double getOwnershipQuizScore() {
        return ownershipQuizScore;
    }

    public void setOwnershipQuizScore(Double ownershipQuizScore) {
        this.ownershipQuizScore = ownershipQuizScore;
    }
}
