package com.devgenome.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "quiz_sessions")
public class QuizSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "repository_id", nullable = false)
    private GitRepository repository;

    private Instant createdAt = Instant.now();
    private Instant expiresAt;

    private boolean submitted = false;
    private boolean tabSwitchDetected = false;

    // Why the attempt was ended early by the proctoring checks, e.g. CAMERA_OFF / MIC_OFF / TAB_SWITCH.
    private String violationReason;

    private Double score;
    private Boolean passed;

    public QuizSession() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public GitRepository getRepository() {
        return repository;
    }

    public void setRepository(GitRepository repository) {
        this.repository = repository;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public boolean isSubmitted() {
        return submitted;
    }

    public void setSubmitted(boolean submitted) {
        this.submitted = submitted;
    }

    public boolean isTabSwitchDetected() {
        return tabSwitchDetected;
    }

    public void setTabSwitchDetected(boolean tabSwitchDetected) {
        this.tabSwitchDetected = tabSwitchDetected;
    }

    public String getViolationReason() {
        return violationReason;
    }

    public void setViolationReason(String violationReason) {
        this.violationReason = violationReason;
    }

    public Double getScore() {
        return score;
    }

    public void setScore(Double score) {
        this.score = score;
    }

    public Boolean getPassed() {
        return passed;
    }

    public void setPassed(Boolean passed) {
        this.passed = passed;
    }
}
