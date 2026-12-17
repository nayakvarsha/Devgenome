package com.devgenome.entity;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Stores the token-fingerprint set computed for a repository during its
 * last analysis, as a comma-separated list of hash values. This is the fix
 * for clone detection being slow: without this, comparing a newly-analyzed
 * repo against every other repo in the system meant re-reading and
 * re-tokenizing every other repo's files from disk, every single time.
 * With this, each repo's fingerprint is computed once (when it's analyzed)
 * and reused for every future comparison against it.
 */
@Entity
@Table(name = "repo_fingerprints")
public class RepoFingerprint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne
    @JoinColumn(name = "repository_id", nullable = false, unique = true)
    private GitRepository repository;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String fingerprintData; // comma-separated hash values

    private Instant computedAt = Instant.now();

    public RepoFingerprint() {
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

    public String getFingerprintData() {
        return fingerprintData;
    }

    public void setFingerprintData(String fingerprintData) {
        this.fingerprintData = fingerprintData;
    }

    public Instant getComputedAt() {
        return computedAt;
    }

    public void setComputedAt(Instant computedAt) {
        this.computedAt = computedAt;
    }
}
