package com.devgenome.repository;

import com.devgenome.entity.CommitRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface CommitRecordRepository extends JpaRepository<CommitRecord, Long> {
    List<CommitRecord> findByRepositoryIdOrderByCommitTimeAsc(Long repositoryId);

    // Called before re-analysis so a repeat run replaces old commit data
    // instead of colliding with the commit_hash unique constraint.
    @Transactional
    void deleteByRepositoryId(Long repositoryId);
}
