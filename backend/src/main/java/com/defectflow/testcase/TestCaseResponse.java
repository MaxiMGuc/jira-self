package com.defectflow.testcase;

import com.defectflow.bug.Bug;
import com.defectflow.project.Project;
import com.defectflow.user.User;

import java.time.Instant;
import java.util.List;

public record TestCaseResponse(
        Long id,
        String code,
        String title,
        String description,
        String preconditions,
        String expectedResult,
        String priority,
        String status,
        Long projectId,
        Long authorId,
        String authorName,
        Long relatedBugId,
        Instant createdAt,
        Instant updatedAt,
        List<TestStepResponse> steps
) {

    public static TestCaseResponse from(TestCase testCase) {
        return from(testCase, true);
    }

    public static TestCaseResponse summary(TestCase testCase) {
        return from(testCase, false);
    }

    private static TestCaseResponse from(TestCase testCase, boolean includeSteps) {
        Project project = testCase.getProject();
        User author = testCase.getAuthor();
        Bug relatedBug = testCase.getRelatedBug();
        List<TestStepResponse> steps = includeSteps
                ? testCase.getSteps().stream().map(TestStepResponse::from).toList()
                : List.of();
        return new TestCaseResponse(
                testCase.getId(),
                testCase.getCode(),
                testCase.getTitle(),
                testCase.getDescription(),
                testCase.getPreconditions(),
                testCase.getExpectedResult(),
                testCase.getPriority(),
                testCase.getStatus(),
                project == null ? null : project.getId(),
                author == null ? null : author.getId(),
                author == null ? null : author.getFullName(),
                relatedBug == null ? null : relatedBug.getId(),
                testCase.getCreatedAt(),
                testCase.getUpdatedAt(),
                steps
        );
    }
}
