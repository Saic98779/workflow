package com.metaverse.workflow.mprdata.controller;

import com.metaverse.workflow.common.response.WorkflowResponse;
import com.metaverse.workflow.mprdata.service.MonthlyMprService;
import lombok.RequiredArgsConstructor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/dashboard")
@RequiredArgsConstructor
public class ReportController {

    private static final Logger log = LogManager.getLogger(ReportController.class);

    private final MonthlyMprService mprService;

    /**
     * Returns the latest MPR insights data stored in the database.
     * This replaces the static assets/data/ramp-insights.json file on the frontend.
     *
     * GET /dashboard/insights
     */
    @GetMapping("/insights")
    public ResponseEntity<WorkflowResponse> getInsights() {
        Map<String, Object> data = mprService.getInsights();
        if (data == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(WorkflowResponse.error("No MPR insights data found. Please upload data via PUT /dashboard/insights."));
        }
        log.info("Dashboard insights fetched, period: {}", data.get("period"));
        return ResponseEntity.ok(WorkflowResponse.success("Dashboard insights", data));
    }

    /**
     * Saves (or replaces) the MPR insights data in the database.
     * The request body should be a valid InsightData JSON object (same structure as ramp-insights.json).
     *
     * PUT /dashboard/insights
     */
    @PutMapping("/insights")
    public ResponseEntity<WorkflowResponse> saveInsights(@RequestBody Map<String, Object> data) {
        try {
            mprService.saveInsights(data);
            return ResponseEntity.ok(WorkflowResponse.success("MPR insights data saved successfully."));
        } catch (Exception e) {
            log.error("Failed to save insights data", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(WorkflowResponse.serverError("Failed to save insights data: " + e.getMessage()));
        }
    }
}
