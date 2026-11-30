package com.metaverse.workflow.dashboard;

/**
 * Training expenditure for the dashboard, grouped by agency x activity x head of expense x
 * source (direct program bill or bulk allocation) x expenditure type x bill status x payment mode x month.
 * expenditureType and billStatus are the raw stored enum values (ordinals), decoded by the UI.
 */
public record DashboardExpenditureRow(
        String agencyName,
        String activityName,
        String expenseHead,
        String source,
        String expenditureType,
        String billStatus,
        String paymentMode,
        String month,
        long bills,
        double amount
) {
}
