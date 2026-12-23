package com.defectflow.testcase;

import java.util.List;

public record CreateTestCaseRequest(
        String code,
        String title,
        String description,
        String preconditions,
        String expectedResult,
        String priority,
        Long projectId,
        Long authorId,
        Long relatedBugId,
        List<TestStepRequest> steps
) {
}
