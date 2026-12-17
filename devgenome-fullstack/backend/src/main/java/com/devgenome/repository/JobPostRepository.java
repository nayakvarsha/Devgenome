package com.devgenome.repository;

import com.devgenome.entity.JobPost;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface JobPostRepository extends JpaRepository<JobPost, Long> {
    Optional<JobPost> findByToken(String token);
}
