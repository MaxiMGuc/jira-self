package com.defectflow.report;

import com.defectflow.report.ReportDtos.ProjectReportResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/overview")
    public ProjectReportResponse overview(
            @RequestParam(required = false) String projectCode,
            @RequestParam(required = false) String period
    ) {
        return reportService.overview(projectCode, period);
    }
}
