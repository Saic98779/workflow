package com.metaverse.workflow.dashboard;

/**
 * One aggregated "fact" for the dashboard: programs grouped by
 * agency x activity x sub-activity x district x status x start-month.
 * The UI derives every KPI, chart and table from these rows, so it can
 * cross-filter on the client without further round trips.
 */
public record DashboardFactRow(
        Long agencyId,
        String agencyName,
        Long activityId,
        String activityName,
        Long subActivityId,
        String subActivityName,
        String district,
        String status,
        String month,
        long programs,
        long participants,
        double expenditure
) {
}
