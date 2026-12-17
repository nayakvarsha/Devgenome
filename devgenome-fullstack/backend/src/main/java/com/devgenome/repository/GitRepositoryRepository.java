package com.devgenome.repository;

import com.devgenome.entity.GitRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GitRepositoryRepository extends JpaRepository<GitRepository, Long> {
    List<GitRepository> findByOwnerId(Long ownerId);
}
