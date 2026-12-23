package com.defectflow.release;

import com.defectflow.release.ReleaseDtos.CreateReleaseRequest;
import com.defectflow.release.ReleaseDtos.QualityGateResponse;
import com.defectflow.release.ReleaseDtos.ReleaseQualityResponse;
import com.defectflow.release.ReleaseDtos.ReleaseResponse;
import com.defectflow.release.ReleaseDtos.UpdateQualityGateRequest;
import com.defectflow.release.ReleaseDtos.UpdateReleaseRequest;
import com.defectflow.release.ReleaseDtos.UpdateReleaseStatusRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/releases")
public class ReleaseController {

    private final ReleaseService releaseService;

    public ReleaseController(ReleaseService releaseService) {
        this.releaseService = releaseService;
    }

    @GetMapping
    public List<ReleaseResponse> findAll(@RequestParam(required = false) String projectCode) {
        return releaseService.findVisible(projectCode).stream()
                .map(ReleaseResponse::from)
                .toList();
    }

    @GetMapping("/{code}")
    public ReleaseResponse findByCode(@PathVariable String code) {
        return ReleaseResponse.from(releaseService.requireVisible(code));
    }

    @GetMapping("/{code}/quality")
    public ReleaseQualityResponse quality(@PathVariable String code) {
        return releaseService.quality(code);
    }

    @GetMapping("/{code}/quality-gate")
    public QualityGateResponse qualityGate(@PathVariable String code) {
        return releaseService.qualityGate(code);
    }

    @PutMapping("/{code}/quality-gate")
    public QualityGateResponse updateQualityGate(
            @PathVariable String code,
            @RequestBody UpdateQualityGateRequest request
    ) {
        if (request == null) {
            throw new IllegalArgumentException("Quality gate is required.");
        }
        return releaseService.updateQualityGate(
                code,
                request.minimumPassRatePercent(),
                request.maximumFailed(),
                request.maximumBlocked(),
                request.maximumNotRun(),
                request.maximumInProgressRuns(),
                request.minimumCompletedRuns()
        );
    }

    @PostMapping
    public ResponseEntity<ReleaseResponse> create(@RequestBody CreateReleaseRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Release is required.");
        }
        Release created = releaseService.create(
                request.version(),
                request.name(),
                request.description(),
                request.projectId(),
                request.targetDate()
        );
        URI location = URI.create("/api/releases/" + created.getCode());
        return ResponseEntity.created(location).body(ReleaseResponse.from(created));
    }

    @PutMapping("/{code}")
    public ReleaseResponse update(@PathVariable String code, @RequestBody UpdateReleaseRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Release is required.");
        }
        return ReleaseResponse.from(releaseService.update(
                code,
                request.version(),
                request.name(),
                request.description(),
                request.targetDate()
        ));
    }

    @PatchMapping("/{code}/status")
    public ReleaseResponse changeStatus(
            @PathVariable String code,
            @RequestBody UpdateReleaseStatusRequest request
    ) {
        if (request == null) {
            throw new IllegalArgumentException("Release status is required.");
        }
        return ReleaseResponse.from(releaseService.changeStatus(code, request.status()));
    }
}
