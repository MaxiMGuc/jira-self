package com.defectflow.dashboard;

import java.time.Instant;

public record DashboardTestRunItem(
        String code,
        String name,
        String status,
        Instant createdAt
) {
}
