package com.defectflow.testcase;

public record TestStepRequest(
        Integer stepNumber,
        String action,
        String expectedResult
) {
}
