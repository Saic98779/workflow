package com.metaverse.workflow.dashboard;

/**
 * One program for the dashboard's schedule view. Dates are ISO strings (yyyy-MM-dd)
 * so they are unaffected by the global Jackson date format.
 */
public record DashboardProgramRow(
        Long programId,
        String programTitle,
        String agencyName,
        String activityName,
        String subActivityName,
        String startDate,
        String endDate,
        String startTime,
        String endTime,
        String locationName,
        String district,
        String status,
        String spocName,
        String spocContactNo,
        boolean overdue,
        long participants
) {
}
