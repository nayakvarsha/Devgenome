package com.devgenome.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "clone_matches")
public class CloneMatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "repository_id", nullable = false)
    private GitRepository repository;

    @Column(nullable = false)
    private String matchedRepoFullName;

    @Column(nullable = false)
    private double similarityScore;

    private Instant comparedAt = Instant.now();

    public CloneMatch() {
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

    public String getMatchedRepoFullName() {
        return matchedRepoFullName;
    }

    public void setMatchedRepoFullName(String matchedRepoFullName) {
        this.matchedRepoFullName = matchedRepoFullName;
    }

    public double getSimilarityScore() {
        return similarityScore;
    }

    public void setSimilarityScore(double similarityScore) {
        this.similarityScore = similarityScore;
    }

    public Instant getComparedAt() {
        return comparedAt;
    }

    public void setComparedAt(Instant comparedAt) {
        this.comparedAt = comparedAt;
    }
}
