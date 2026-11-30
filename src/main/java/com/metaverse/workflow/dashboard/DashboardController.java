package com.metaverse.workflow.dashboard;

import com.metaverse.workflow.common.response.WorkflowResponse;
import com.metaverse.workflow.common.util.DateUtil;
import lombok.RequiredArgsConstructor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Date;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private static final Logger log = LogManager.getLogger(DashboardController.class);

    private final DashboardJdbcRepository dashboardRepository;

    /**
     * Aggregated program facts for the interactive dashboard.
     * agencyId = -1 means all agencies. Dates accept dd-MM-yyyy or yyyy-MM-dd
     * and filter on program start date (inclusive).
     */
    @GetMapping("/overview")
    public WorkflowResponse getOverview(@RequestParam(defaultValue = "-1") Long agencyId,
                                        @RequestParam(required = false) String fromDate,
                                        @RequestParam(required = false) String toDate) {
        Date from = DateUtil.covertStringToDate(fromDate);
        Date to = DateUtil.covertStringToDate(toDate);
        List<DashboardFactRow> rows = dashboardRepository.findFacts(agencyId, from, to);
        log.info("Dashboard overview agencyId={} from={} to={} -> {} fact rows", agencyId, fromDate, toDate, rows.size());
        return WorkflowResponse.success("Dashboard overview", Map.of("rows", rows));
    }

    /**
     * Training expenditure (direct program bills + bulk allocations) by agency, activity,
     * head of expense, type, bill status and payment mode, with the same agency/date filters as /overview.
     */
    @GetMapping("/expenditure")
    public WorkflowResponse getExpenditure(@RequestParam(defaultValue = "-1") Long agencyId,
                                           @RequestParam(required = false) String fromDate,
                                           @RequestParam(required = false) String toDate) {
        List<DashboardExpenditureRow> rows = dashboardRepository.findExpenditure(
                agencyId, DateUtil.covertStringToDate(fromDate), DateUtil.covertStringToDate(toDate));
        log.info("Dashboard expenditure agencyId={} from={} to={} -> {} rows", agencyId, fromDate, toDate, rows.size());
        return WorkflowResponse.success("Dashboard expenditure", Map.of("rows", rows));
    }

    /**
     * Non-training spend (bills, resource salaries, travel, consumables) filtered by agency and spend date,
     * plus annual non-training budgets per financial year (not date-filtered) for utilisation.
     */
    @GetMapping("/non-training")
    public WorkflowResponse getNonTraining(@RequestParam(defaultValue = "-1") Long agencyId,
                                           @RequestParam(required = false) String fromDate,
                                           @RequestParam(required = false) String toDate) {
        List<DashboardNonTrainingRow> rows = dashboardRepository.findNonTraining(
                agencyId, DateUtil.covertStringToDate(fromDate), DateUtil.covertStringToDate(toDate));
        List<DashboardBudgetRow> budgets = dashboardRepository.findNonTrainingBudgets(agencyId);
        log.info("Dashboard non-training agencyId={} from={} to={} -> {} rows, {} budgets", agencyId, fromDate, toDate, rows.size(), budgets.size());
        return WorkflowResponse.success("Dashboard non-training expenditure", Map.of("rows", rows, "budgets", budgets));
    }

    /**
     * Program-level schedule (title, dates, venue, status, SPOC, participant count)
     * with the same agency/date filters as /overview.
     */
    @GetMapping("/schedule")
    public WorkflowResponse getSchedule(@RequestParam(defaultValue = "-1") Long agencyId,
                                        @RequestParam(required = false) String fromDate,
                                        @RequestParam(required = false) String toDate) {
        List<DashboardProgramRow> rows = dashboardRepository.findSchedule(
                agencyId, DateUtil.covertStringToDate(fromDate), DateUtil.covertStringToDate(toDate));
        log.info("Dashboard schedule agencyId={} from={} to={} -> {} programs", agencyId, fromDate, toDate, rows.size());
        return WorkflowResponse.success("Dashboard schedule", Map.of("rows", rows));
    }

    /**
     * Participant demographics (gender, category, disability, organization type) per agency,
     * with the same agency/date filters as /overview.
     */
    @GetMapping("/participants")
    public WorkflowResponse getParticipantDemographics(@RequestParam(defaultValue = "-1") Long agencyId,
                                                       @RequestParam(required = false) String fromDate,
                                                       @RequestParam(required = false) String toDate) {
        List<DashboardParticipantRow> rows = dashboardRepository.findParticipantDemographics(
                agencyId, DateUtil.covertStringToDate(fromDate), DateUtil.covertStringToDate(toDate));
        log.info("Dashboard participants agencyId={} from={} to={} -> {} rows", agencyId, fromDate, toDate, rows.size());
        return WorkflowResponse.success("Dashboard participant demographics", Map.of("rows", rows));
    }
}
