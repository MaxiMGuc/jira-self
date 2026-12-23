package com.defectflow.project.repository;

import com.defectflow.project.Project;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProjectRepository extends JpaRepository<Project, Long> {

    boolean existsByCode(String code);

    @Query("select project from Project project left join fetch project.owner where project.code = :code")
    Optional<Project> findByCode(@Param("code") String code);

    @Query("select project from Project project left join fetch project.owner where project.owner.id = :ownerId")
    List<Project> findByOwnerId(@Param("ownerId") Long ownerId);

    @Query("select project from Project project left join fetch project.owner where project.id in :ids")
    List<Project> findByIdIn(@Param("ids") List<Long> ids);
}
