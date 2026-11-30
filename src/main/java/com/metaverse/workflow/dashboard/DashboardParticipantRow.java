package com.metaverse.workflow.dashboard;

/**
 * Participant demographics for the dashboard: program-participant links grouped by
 * agency x gender x category x disability x organization type (aspirant = no organization).
 */
public record DashboardParticipantRow(
        Long agencyId,
        String agencyName,
        String gender,
        String category,
        String disability,
        boolean aspirant,
        String organizationType,
        long participants
) {
}
