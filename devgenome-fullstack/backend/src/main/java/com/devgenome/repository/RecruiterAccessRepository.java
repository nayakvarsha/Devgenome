package com.devgenome.repository;

import com.devgenome.entity.RecruiterAccess;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface RecruiterAccessRepository extends JpaRepository<RecruiterAccess, Long> {
    Optional<RecruiterAccess> findByLoginIgnoreCase(String login);
}
