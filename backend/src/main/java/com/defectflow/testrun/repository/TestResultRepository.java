package com.defectflow.testrun.repository;

import com.defectflow.testrun.TestResult;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TestResultRepository extends JpaRepository<TestResult, Long> {

    boolean existsByTestCaseId(Long testCaseId);

    @Query("""
            select result.run.id, result.status, count(result)
            from TestResult result
            where result.run.id in :runIds
            group by result.run.id, result.status
            """)
    List<Object[]> countStatusesByRunIds(@Param("runIds") List<Long> runIds);

    @Query("""
            select result.status, count(result)
            from TestResult result
            where result.run.release.id = :releaseId
              and result.run.status <> :excludedRunStatus
            group by result.status
            """)
    List<Object[]> countStatusesByReleaseIdExcludingRunStatus(
            @Param("releaseId") Long releaseId,
            @Param("excludedRunStatus") String excludedRunStatus
    );

    @Query("""
            select result.status, count(result)
            from TestResult result
            where result.run.project.id = :projectId
              and result.run.status <> :excludedRunStatus
            group by result.status
            """)
    List<Object[]> countStatusesByProjectIdExcludingRunStatus(
            @Param("projectId") Long projectId,
            @Param("excludedRunStatus") String excludedRunStatus
    );

    @Query("""
            select result.run.release.id, result.status, count(result)
            from TestResult result
            where result.run.project.id = :projectId
              and result.run.release is not null
              and result.run.status <> :excludedRunStatus
            group by result.run.release.id, result.status
            """)
    List<Object[]> countStatusesByReleaseForProjectExcludingRunStatus(
            @Param("projectId") Long projectId,
            @Param("excludedRunStatus") String excludedRunStatus
    );

    @Query("""
            select distinct result
            from TestResult result
            left join fetch result.steps
            left join fetch result.bug
            left join fetch result.executedBy
            where result.id = :id
            """)
    Optional<TestResult> findByIdWithSteps(@Param("id") Long id);
}
