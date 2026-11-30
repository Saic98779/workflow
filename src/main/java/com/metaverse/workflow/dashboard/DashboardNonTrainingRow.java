package com.metaverse.workflow.dashboard;

/**
 * Non-training spend for the dashboard, grouped by agency x activity x sub-activity x category
 * (expenditure bills, resource salaries, travel & transport, consumables) x bill status x payment mode x spend month.
 * billStatus and paymentMode may be raw stored enum ordinals, decoded by the UI.
 */
public record DashboardNonTrainingRow(
        String agencyName,
        String activityName,
        String subActivityName,
        String category,
        String billStatus,
        String paymentMode,
        String month,
        long entries,
        double amount
) {
}
