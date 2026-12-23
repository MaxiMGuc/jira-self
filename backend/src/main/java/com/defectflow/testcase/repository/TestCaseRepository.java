package com.defectflow.testcase.repository;

import com.defectflow.testcase.TestCase;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TestCaseRepository extends JpaRepository<TestCase, Long> {

    boolean existsByCode(String code);

    @Query("""
            select distinct testCase
            from TestCase testCase
            left join fetch testCase.steps
            left join fetch testCase.author
            order by testCase.id
            """)
    List<TestCase> findAllWithSteps();

    @Query("""
            select testCase
            from TestCase testCase
            left join fetch testCase.steps
            left join fetch testCase.author
            where testCase.code = :code
            """)
    Optional<TestCase> findByCodeWithSteps(@Param("code") String code);

    @Query("""
            select testCase
            from TestCase testCase
            left join fetch testCase.steps
            left join fetch testCase.author
            where testCase.id = :id
            """)
    Optional<TestCase> findByIdWithSteps(@Param("id") Long id);

    @Query("""
            select distinct testCase
            from TestCase testCase
            left join fetch testCase.author
            left join fetch testCase.project
            left join fetch testCase.relatedBug
            where testCase.project.id in :projectIds
            order by testCase.id
            """)
    List<TestCase> findByProjectIdInForList(@Param("projectIds") List<Long> projectIds);

    long countByAuthorId(Long authorId);

    long countByProjectId(Long projectId);

    List<TestCase> findByProjectIdIn(List<Long> projectIds);
}
