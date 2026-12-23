package com.defectflow.bug.repository;

import com.defectflow.bug.Bug;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface BugRepository extends JpaRepository<Bug, Long> {

    Optional<Bug> findByCode(String code);

    boolean existsByCode(String code);

    List<Bug> findByProjectIdIn(List<Long> projectIds);

    long countByProjectId(Long projectId);

    List<Bug> findByAssigneeId(Long assigneeId);

    List<Bug> findByProjectIdAndAssigneeId(Long projectId, Long assigneeId);

    long countByProjectIdAndStatusNot(Long projectId, String status);

    long countByProjectIdAndAssigneeIsNull(Long projectId);

    @Query("""
            select bug.status, count(bug)
            from Bug bug
            group by bug.status
            """)
    List<Object[]> countStatuses();

    @Query("""
            select bug.status, count(bug)
            from Bug bug
            where bug.project.id = :projectId
            group by bug.status
            """)
    List<Object[]> countStatusesByProjectId(@Param("projectId") Long projectId);

    @Query("""
            select bug.priority, count(bug)
            from Bug bug
            where bug.project.id = :projectId
            group by bug.priority
            """)
    List<Object[]> countPrioritiesByProjectId(@Param("projectId") Long projectId);

    @Query("""
            select bug.severity, count(bug)
            from Bug bug
            where bug.project.id = :projectId
            group by bug.severity
            """)
    List<Object[]> countSeveritiesByProjectId(@Param("projectId") Long projectId);

    @Query(value = """
            select (created_at at time zone 'UTC')::date, count(*)
            from bugs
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
            from bugs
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
