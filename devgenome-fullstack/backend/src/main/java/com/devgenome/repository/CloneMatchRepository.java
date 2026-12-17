package com.devgenome.repository;

import com.devgenome.entity.CloneMatch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface CloneMatchRepository extends JpaRepository<CloneMatch, Long> {
    List<CloneMatch> findByRepositoryIdOrderBySimilarityScoreDesc(Long repositoryId);

    java.util.Optional<CloneMatch> findFirstByRepositoryIdOrderBySimilarityScoreDesc(Long repositoryId);

    @Transactional
    void deleteByRepositoryId(Long repositoryId);
}
