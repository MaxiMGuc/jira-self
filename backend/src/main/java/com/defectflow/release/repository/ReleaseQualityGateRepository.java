package com.defectflow.release.repository;

import com.defectflow.release.ReleaseQualityGate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReleaseQualityGateRepository extends JpaRepository<ReleaseQualityGate, Long> {

    Optional<ReleaseQualityGate> findByReleaseId(Long releaseId);

    @Query("""
            select gate
            from ReleaseQualityGate gate
            join fetch gate.release
            where gate.release.id in :releaseIds
            """)
    List<ReleaseQualityGate> findByReleaseIdIn(@Param("releaseIds") Collection<Long> releaseIds);
}
