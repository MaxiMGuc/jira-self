package com.defectflow.testsuite.repository;

import com.defectflow.testsuite.TestSuite;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TestSuiteRepository extends JpaRepository<TestSuite, Long> {

    boolean existsByCode(String code);

    long countByProjectId(Long projectId);

    @Query("""
            select distinct suite
            from TestSuite suite
            left join fetch suite.project
            left join fetch suite.createdBy
            left join fetch suite.cases membership
            left join fetch membership.testCase
            where suite.code = :code
            """)
    Optional<TestSuite> findByCodeWithCases(@Param("code") String code);

    @Query("""
            select distinct suite
            from TestSuite suite
            left join fetch suite.project
            left join fetch suite.createdBy
            where suite.project.id in :projectIds
            order by suite.id
            """)
    List<TestSuite> findByProjectIdIn(@Param("projectIds") List<Long> projectIds);
}
