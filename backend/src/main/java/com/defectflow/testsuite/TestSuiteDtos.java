package com.defectflow.testsuite;

import com.defectflow.testcase.TestCase;

import java.time.Instant;
import java.util.List;

public final class TestSuiteDtos {

    private TestSuiteDtos() {
    }

    public record CreateTestSuiteRequest(
            String name,
            String description,
            Long projectId,
            List<Long> testCaseIds
    ) {
    }

    public record UpdateTestSuiteRequest(
            String name,
            String description,
            List<Long> testCaseIds
    ) {
    }

    public record SuiteCaseResponse(Long id, String code, String title, int position) {
        static SuiteCaseResponse from(TestSuiteCase membership) {
            TestCase testCase = membership.getTestCase();
            return new SuiteCaseResponse(
                    testCase.getId(),
                    testCase.getCode(),
                    testCase.getTitle(),
                    membership.getPosition()
            );
        }
    }

    public record TestSuiteResponse(
            Long id,
            String code,
            String name,
            String description,
            Long projectId,
            String projectCode,
            String projectName,
            String createdByName,
            Instant createdAt,
            Instant updatedAt,
            List<String> testCaseIds,
            List<SuiteCaseResponse> testCases
    ) {
        public static TestSuiteResponse from(TestSuite suite) {
            return from(suite, suite.getCases());
        }

        public static TestSuiteResponse from(TestSuite suite, List<TestSuiteCase> memberships) {
            List<SuiteCaseResponse> cases = memberships.stream()
                    .map(SuiteCaseResponse::from)
                    .toList();
            return new TestSuiteResponse(
                    suite.getId(),
                    suite.getCode(),
                    suite.getName(),
                    suite.getDescription(),
                    suite.getProject().getId(),
                    suite.getProject().getCode(),
                    suite.getProject().getName(),
                    suite.getCreatedBy().getFullName(),
                    suite.getCreatedAt(),
                    suite.getUpdatedAt(),
                    cases.stream().map(SuiteCaseResponse::code).toList(),
                    cases
            );
        }
    }
}
