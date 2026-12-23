package com.defectflow.bug.repository;

import com.defectflow.bug.BugComment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface BugCommentRepository extends JpaRepository<BugComment, Long> {

    @Query("""
            select comment
            from BugComment comment
            join fetch comment.author
            where comment.bug.id = :bugId
            order by comment.createdAt asc, comment.id asc
            """)
    List<BugComment> findByBugIdWithAuthorOrdered(@Param("bugId") Long bugId);
}
