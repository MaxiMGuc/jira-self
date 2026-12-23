package com.defectflow.testcase;

public record TestStepResponse(
        Long id,
        Integer stepNumber,
        String action,
        String expectedResult
) {

    public static TestStepResponse from(TestStep step) {
        return new TestStepResponse(
                step.getId(),
                step.getStepNumber(),
                step.getAction(),
                step.getExpectedResult()
        );
    }
}
