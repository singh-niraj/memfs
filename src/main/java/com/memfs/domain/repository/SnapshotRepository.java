package com.memfs.domain.repository;

import com.memfs.domain.entity.Snapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Repository for filesystem snapshots. */
@Repository
public interface SnapshotRepository extends JpaRepository<Snapshot, UUID> {

    Optional<Snapshot> findByName(String name);

    boolean existsByName(String name);

    List<Snapshot> findAllByOrderByCreatedAtDesc();

    @Query("SELECT COUNT(s) FROM Snapshot s")
    long countAll();
}
