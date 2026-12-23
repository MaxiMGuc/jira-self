package com.defectflow.dashboard;

import java.util.List;
import java.util.Map;

public record DashboardResponse(
        String role,
        Map<String, Long> stats,
        List<DashboardActivityItem> recentActivity,
        List<DashboardTestRunItem> recentTestRuns
) {
}
