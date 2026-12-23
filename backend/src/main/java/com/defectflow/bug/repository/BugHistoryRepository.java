package com.defectflow.bug.repository;

import com.defectflow.bug.BugHistory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface BugHistoryRepository extends JpaRepository<BugHistory, Long> {

    @Query("""
            select history
            from BugHistory history
            join fetch history.actor
            where history.bug.id = :bugId
            order by history.createdAt asc, history.id asc
            """)
    List<BugHistory> findByBugIdOrdered(@Param("bugId") Long bugId);

    @Query("""
            select history
            from BugHistory history
            join fetch history.actor
            join fetch history.bug
            where history.bug.project.id in :projectIds
            order by history.createdAt desc, history.id desc
            """)
    List<BugHistory> findRecentByProjectIds(@Param("projectIds") List<Long> projectIds, Pageable pageable);
}
