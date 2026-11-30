package com.metaverse.workflow.dashboard;

/** Annual non-training budget (q1..q4 budgets summed) per agency x activity x sub-activity x financial year. */
public record DashboardBudgetRow(
        String agencyName,
        String activityName,
        String subActivityName,
        String financialYear,
        double budget
) {
}
