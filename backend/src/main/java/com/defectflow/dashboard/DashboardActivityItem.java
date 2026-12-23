package com.defectflow.dashboard;

import java.time.Instant;

public record DashboardActivityItem(
        String bugCode,
        String eventType,
        String fieldName,
        String actorName,
        Instant createdAt
) {
}
