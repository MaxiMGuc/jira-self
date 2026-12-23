package com.defectflow.testsuite.repository;

import com.defectflow.testsuite.TestSuiteCase;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TestSuiteCaseRepository extends JpaRepository<TestSuiteCase, Long> {

    boolean existsByTestCaseId(Long testCaseId);

    List<TestSuiteCase> findBySuiteIdOrderByPositionAsc(Long suiteId);

    @Query("""
            select membership
            from TestSuiteCase membership
            join fetch membership.suite
            join fetch membership.testCase
            where membership.suite.id in :suiteIds
            order by membership.suite.id, membership.position
            """)
    List<TestSuiteCase> findBySuiteIdInWithTestCase(@Param("suiteIds") List<Long> suiteIds);
}
