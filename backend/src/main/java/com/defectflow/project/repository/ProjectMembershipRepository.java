package com.defectflow.project.repository;

import com.defectflow.project.ProjectMembership;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProjectMembershipRepository extends JpaRepository<ProjectMembership, Long> {

    Optional<ProjectMembership> findByProjectIdAndUserId(Long projectId, Long userId);

    List<ProjectMembership> findByProjectIdOrderByIdAsc(Long projectId);

    List<ProjectMembership> findByUserIdAndStatus(Long userId, String status);

    List<ProjectMembership> findByUserIdOrderByIdAsc(Long userId);

    boolean existsByProjectIdAndUserIdAndStatus(Long projectId, Long userId, String status);

    long countByProjectIdAndStatus(Long projectId, String status);

    @Query("""
            select membership.project.id
            from ProjectMembership membership
            where membership.user.id = :userId
              and membership.status = 'ACTIVE'
            """)
    List<Long> findActiveProjectIdsByUserId(@Param("userId") Long userId);
}
