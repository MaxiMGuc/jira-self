package com.defectflow.release.repository;

import com.defectflow.release.Release;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ReleaseRepository extends JpaRepository<Release, Long> {

    boolean existsByCode(String code);

    @Query("""
            select count(release) > 0
            from Release release
            where release.project.id = :projectId
              and lower(release.version) = lower(:version)
            """)
    boolean existsSameVersionInProject(@Param("projectId") Long projectId, @Param("version") String version);

    @Query("""
            select count(release) > 0
            from Release release
            where release.project.id = :projectId
              and lower(release.version) = lower(:version)
              and release.id <> :id
            """)
    boolean existsSameVersionInProjectExcludingId(
            @Param("projectId") Long projectId,
            @Param("version") String version,
            @Param("id") Long id
    );

    @Query("""
            select release
            from Release release
            join fetch release.project project
            left join fetch project.owner
            join fetch release.createdBy
            where release.code = :code
            """)
    Optional<Release> findByCode(@Param("code") String code);

    @Query("""
            select release
            from Release release
            join fetch release.project project
            left join fetch project.owner
            join fetch release.createdBy
            where release.project.id in :projectIds
            order by release.id
            """)
    List<Release> findByProjectIdIn(@Param("projectIds") List<Long> projectIds);

    long countByProjectId(Long projectId);

    @Query("""
            select release.status, count(release)
            from Release release
            where release.project.id = :projectId
            group by release.status
            """)
    List<Object[]> countStatusesByProjectId(@Param("projectId") Long projectId);
}
