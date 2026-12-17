package com.devgenome.repository;

import com.devgenome.entity.RepoFingerprint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface RepoFingerprintRepository extends JpaRepository<RepoFingerprint, Long> {
    Optional<RepoFingerprint> findByRepositoryId(Long repositoryId);

    // Every OTHER repo's stored fingerprint — this is what makes comparison
    // fast: a DB read instead of re-scanning every other repo's files.
    List<RepoFingerprint> findByRepositoryIdNot(Long repositoryId);

    @Transactional
    void deleteByRepositoryId(Long repositoryId);
}
