package com.devgenome.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
public class JobQuiz {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Version public Long version; // stops two simultaneous submits
    @Column(unique = true, nullable = false) public String token;
    public String recruiterLogin;
    public String candidateEmail;
    public String role;
    public String questionIds;
    public Instant createdAt;
    public Instant startedAt;
    public Instant submittedAt;
    public Double score;
    public String breakdown;
    public Integer tabSwitches;
    public boolean late;
    public Long repoId;
    public Long jobId;
    public String githubUsername;
    public String candidateLinkedin;
    public Double fitScore;
    public String recruiterEmail;
    public String decision;
    public Instant notifiedAt; // when the candidate was messaged about the decision
    public Boolean cancelled;
    @Column(columnDefinition = "text") public String code;
}
