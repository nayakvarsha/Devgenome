package com.devgenome.repository;

import com.devgenome.entity.JobQuiz;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface JobQuizRepository extends JpaRepository<JobQuiz, Long> {
    Optional<JobQuiz> findByToken(String token);
    boolean existsByJobIdAndCandidateEmailIgnoreCase(Long jobId, String candidateEmail);
    List<JobQuiz> findByCreatedAtBefore(java.time.Instant cutoff);
    List<JobQuiz> findByRecruiterLoginOrderByCreatedAtDesc(String recruiterLogin);
}
