package com.defectflow.testrun.repository;

import com.defectflow.testrun.TestRun;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TestRunRepository extends JpaRepository<TestRun, Long> {

    boolean existsByCode(String code);

    boolean existsBySuiteId(Long suiteId);

    long countByProjectId(Long projectId);

    long countByProjectIdAndStatus(Long projectId, String status);

    @Query("""
            select distinct run
            from TestRun run
            left join fetch run.project
            left join fetch run.suite
            left join fetch run.createdBy
            left join fetch run.release
            left join fetch run.results result
            left join fetch result.bug
            where run.code = :code
            """)
    Optional<TestRun> findByCodeWithResults(@Param("code") String code);

    @Query("""
            select distinct run
            from TestRun run
            left join fetch run.project
            left join fetch run.suite
            left join fetch run.createdBy
            left join fetch run.release
            where run.project.id in :projectIds
            """)
    List<TestRun> findByProjectIdIn(@Param("projectIds") List<Long> projectIds);

    @Query("""
            select distinct run
            from TestRun run
            left join fetch run.project
            left join fetch run.suite
            left join fetch run.createdBy
            left join fetch run.release
            where run.release.id = :releaseId
            """)
    List<TestRun> findByReleaseId(@Param("releaseId") Long releaseId);

    @Query("""
            select run.status, count(run)
            from TestRun run
            where run.release.id = :releaseId
            group by run.status
            """)
    List<Object[]> countStatusesByReleaseId(@Param("releaseId") Long releaseId);

    @Query("""
            select run.status, count(run)
            from TestRun run
            where run.project.id = :projectId
            group by run.status
            """)
    List<Object[]> countStatusesByProjectId(@Param("projectId") Long projectId);

    @Query("""
            select run.release.id, run.status, count(run)
            from TestRun run
            where run.project.id = :projectId
              and run.release is not null
            group by run.release.id, run.status
            """)
    List<Object[]> countStatusesByReleaseForProject(@Param("projectId") Long projectId);

    @Query(value = """
            select (created_at at time zone 'UTC')::date, count(*)
            from test_runs
            where project_id = :projectId
              and created_at >= :fromInstant
            group by 1
            order by 1
            """, nativeQuery = true)
    List<Object[]> countCreatedByDay(
            @Param("projectId") Long projectId,
            @Param("fromInstant") Instant fromInstant
    );

    @Query(value = """
            select date_trunc('week', created_at at time zone 'UTC')::date, count(*)
            from test_runs
            where project_id = :projectId
              and created_at >= :fromInstant
            group by 1
            order by 1
            """, nativeQuery = true)
    List<Object[]> countCreatedByWeek(
            @Param("projectId") Long projectId,
            @Param("fromInstant") Instant fromInstant
    );
}
