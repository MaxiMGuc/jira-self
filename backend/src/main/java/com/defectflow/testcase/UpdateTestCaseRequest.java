package com.defectflow.testcase;

import java.util.List;

public record UpdateTestCaseRequest(
        String title,
        String description,
        String preconditions,
        String expectedResult,
        String priority,
        Long projectId,
        Long relatedBugId,
        List<TestStepRequest> steps
) {
}
