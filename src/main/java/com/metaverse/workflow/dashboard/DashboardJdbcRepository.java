package com.metaverse.workflow.dashboard;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class DashboardJdbcRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    // Participants = program_participant links (a participant attending two
    // programs counts twice, matching the per-program counts elsewhere).
    // Expenditure = direct program expenditure + bulk items allocated to the program.
    private static final String SELECT = """
        SELECT
            p.agency_id                          AS agency_id,
            ag.agency_name                       AS agency_name,
            p.activity_id                        AS activity_id,
            ac.activity_name                     AS activity_name,
            p.sub_activity_id                    AS sub_activity_id,
            sa.sub_activity_name                 AS sub_activity_name,
            loc.district                         AS district,
            p.status                             AS status,
            DATE_FORMAT(p.start_date, '%Y-%m')   AS month,
            COUNT(*)                             AS programs,
            COALESCE(SUM(pp.cnt), 0)             AS participants,
            COALESCE(SUM(pe.amt), 0) + COALESCE(SUM(bt.amt), 0) AS expenditure
        FROM program p
        LEFT JOIN agency ag        ON ag.agency_id = p.agency_id
        LEFT JOIN activity ac      ON ac.activity_id = p.activity_id
        LEFT JOIN sub_activity sa  ON sa.sub_activity_id = p.sub_activity_id
        LEFT JOIN location loc     ON loc.location_id = p.location_id
        LEFT JOIN (SELECT program_id, COUNT(*) AS cnt
                   FROM program_participant GROUP BY program_id) pp ON pp.program_id = p.program_id
        LEFT JOIN (SELECT program_id, SUM(cost) AS amt
                   FROM program_expenditure GROUP BY program_id) pe ON pe.program_id = p.program_id
        LEFT JOIN (SELECT program_id, SUM(allocated_cost) AS amt
                   FROM bulk_expenditure_transaction GROUP BY program_id) bt ON bt.program_id = p.program_id
        WHERE 1 = 1
        """;

    private static final String GROUP_BY = """
         GROUP BY p.agency_id, ag.agency_name, p.activity_id, ac.activity_name,
                  p.sub_activity_id, sa.sub_activity_name, loc.district, p.status,
                  DATE_FORMAT(p.start_date, '%Y-%m')
        """;

    // Same counting rule as findFacts: one row per program_participant link.
    private static final String PARTICIPANT_SELECT = """
        SELECT
            p.agency_id                                AS agency_id,
            ag.agency_name                             AS agency_name,
            UPPER(TRIM(pa.gender))                     AS gender,
            TRIM(pa.category)                          AS category,
            UPPER(TRIM(pa.disability))                 AS disability,
            CASE WHEN pa.organization_id IS NULL THEN 1 ELSE 0 END AS aspirant,
            TRIM(org.organization_type)                AS organization_type,
            COUNT(*)                                   AS participants
        FROM program_participant pp
        JOIN program p          ON p.program_id = pp.program_id
        JOIN participant pa     ON pa.participant_id = pp.participant_id
        LEFT JOIN agency ag     ON ag.agency_id = p.agency_id
        LEFT JOIN organization org ON org.organization_id = pa.organization_id
        WHERE 1 = 1
        """;

    private static final String PARTICIPANT_GROUP_BY = """
         GROUP BY p.agency_id, ag.agency_name, UPPER(TRIM(pa.gender)), TRIM(pa.category),
                  UPPER(TRIM(pa.disability)), CASE WHEN pa.organization_id IS NULL THEN 1 ELSE 0 END,
                  TRIM(org.organization_type)
        """;

    private static final String SCHEDULE_SELECT = """
        SELECT
            p.program_id                               AS program_id,
            p.program_title                            AS program_title,
            ag.agency_name                             AS agency_name,
            ac.activity_name                           AS activity_name,
            sa.sub_activity_name                       AS sub_activity_name,
            DATE_FORMAT(p.start_date, '%Y-%m-%d')      AS start_date,
            DATE_FORMAT(p.end_date, '%Y-%m-%d')        AS end_date,
            p.start_time                               AS start_time,
            p.end_time                                 AS end_time,
            loc.location_name                          AS location_name,
            loc.district                               AS district,
            p.status                                   AS status,
            p.spoc_name                                AS spoc_name,
            p.spoc_contact_no                          AS spoc_contact_no,
            p.overdue                                  AS overdue,
            COALESCE(pp.cnt, 0)                        AS participants
        FROM program p
        LEFT JOIN agency ag        ON ag.agency_id = p.agency_id
        LEFT JOIN activity ac      ON ac.activity_id = p.activity_id
        LEFT JOIN sub_activity sa  ON sa.sub_activity_id = p.sub_activity_id
        LEFT JOIN location loc     ON loc.location_id = p.location_id
        LEFT JOIN (SELECT program_id, COUNT(*) AS cnt
                   FROM program_participant GROUP BY program_id) pp ON pp.program_id = p.program_id
        WHERE 1 = 1
        """;

    public List<DashboardProgramRow> findSchedule(Long agencyId, Date fromDate, Date toDate) {
        StringBuilder sql = new StringBuilder(SCHEDULE_SELECT);
        MapSqlParameterSource params = filters(sql, agencyId, fromDate, toDate);
        sql.append(" ORDER BY p.start_date DESC, p.program_id DESC");

        return jdbcTemplate.query(sql.toString(), params, (rs, i) -> new DashboardProgramRow(
                rs.getLong("program_id"),
                rs.getString("program_title"),
                rs.getString("agency_name"),
                rs.getString("activity_name"),
                rs.getString("sub_activity_name"),
                rs.getString("start_date"),
                rs.getString("end_date"),
                rs.getString("start_time"),
                rs.getString("end_time"),
                rs.getString("location_name"),
                rs.getString("district"),
                rs.getString("status"),
                rs.getString("spoc_name"),
                rs.getString("spoc_contact_no"),
                rs.getBoolean("overdue"),
                rs.getLong("participants")
        ));
    }

    // Direct program bills and bulk items allocated to programs, tied to the program for agency/date filters.
    private static final String EXPENDITURE_SELECT = """
        SELECT
            ag.agency_name                               AS agency_name,
            ac.activity_name                             AS activity_name,
            h.expense_name                               AS expense_head,
            x.source                                     AS source,
            x.expenditure_type                           AS expenditure_type,
            x.bill_status                                AS bill_status,
            TRIM(x.payment_mode)                         AS payment_mode,
            DATE_FORMAT(p.start_date, '%Y-%m')           AS month,
            COUNT(*)                                     AS bills,
            COALESCE(SUM(x.amount), 0)                   AS amount
        FROM (
            SELECT pe.program_id, pe.expense_id, 'Program bill' AS source,
                   CAST(pe.expenditure_type AS CHAR) AS expenditure_type, CAST(pe.status AS CHAR) AS bill_status,
                   pe.mode_of_payment AS payment_mode, pe.cost AS amount
            FROM program_expenditure pe
            UNION ALL
            SELECT bt.program_id, bt.expense_id, 'Bulk allocation' AS source,
                   NULL AS expenditure_type, CAST(bt.status AS CHAR) AS bill_status,
                   be.mode_of_payment AS payment_mode, bt.allocated_cost AS amount
            FROM bulk_expenditure_transaction bt
            LEFT JOIN bulk_expenditure be ON be.bulk_expenditure_id = bt.bulk_expenditure_id
        ) x
        JOIN program p             ON p.program_id = x.program_id
        LEFT JOIN agency ag        ON ag.agency_id = p.agency_id
        LEFT JOIN activity ac      ON ac.activity_id = p.activity_id
        LEFT JOIN head_of_expense h ON h.expense_id = x.expense_id
        WHERE 1 = 1
        """;

    private static final String EXPENDITURE_GROUP_BY = """
         GROUP BY ag.agency_name, ac.activity_name, h.expense_name, x.source, x.expenditure_type,
                  x.bill_status, TRIM(x.payment_mode), DATE_FORMAT(p.start_date, '%Y-%m')
        """;

    public List<DashboardExpenditureRow> findExpenditure(Long agencyId, Date fromDate, Date toDate) {
        StringBuilder sql = new StringBuilder(EXPENDITURE_SELECT);
        MapSqlParameterSource params = filters(sql, agencyId, fromDate, toDate);
        sql.append(EXPENDITURE_GROUP_BY);

        return jdbcTemplate.query(sql.toString(), params, (rs, i) -> new DashboardExpenditureRow(
                rs.getString("agency_name"),
                rs.getString("activity_name"),
                rs.getString("expense_head"),
                rs.getString("source"),
                rs.getString("expenditure_type"),
                rs.getString("bill_status"),
                rs.getString("payment_mode"),
                rs.getString("month"),
                rs.getLong("bills"),
                rs.getDouble("amount")
        ));
    }

    // Non-training spend from the same sources the progress-monitoring screens total, plus bulk consumables.
    // Agency comes from the row itself when stored, otherwise from the sub-activity's activity.
    private static final String NON_TRAINING_SELECT = """
        SELECT
            ag.agency_name                               AS agency_name,
            nta.activity_name                            AS activity_name,
            ntsa.sub_activity_name                       AS sub_activity_name,
            x.category                                   AS category,
            x.bill_status                                AS bill_status,
            TRIM(x.payment_mode)                         AS payment_mode,
            DATE_FORMAT(x.spend_date, '%Y-%m')           AS month,
            COUNT(*)                                     AS entries,
            COALESCE(SUM(x.amount), 0)                   AS amount
        FROM (
            SELECT nte.sub_activity_id, nte.agency_id, 'Expenditure bills' AS category,
                   CAST(nte.status AS CHAR) AS bill_status, nte.mode_of_payment AS payment_mode,
                   COALESCE(nte.bill_date, nte.payment_date, nte.created_on) AS spend_date, nte.expenditure_amount AS amount
            FROM non_training_expenditure nte
            UNION ALL
            SELECT ntr.sub_activity_id, NULL, 'Resource salaries',
                   CAST(nre.status AS CHAR), NULL, nre.date_of_payment, nre.amount
            FROM non_training_resource_expenditure nre
            JOIN non_training_resources ntr ON ntr.resource_id = nre.resource_id
            UNION ALL
            SELECT tt.sub_activity_id, NULL, 'Travel & transport',
                   CAST(tt.status AS CHAR), CAST(tt.mode_of_payment AS CHAR), tt.bill_date, tt.amount
            FROM travel_and_transport tt
            UNION ALL
            SELECT cb.sub_activity_id, cb.agency_id, 'Consumables',
                   CAST(cb.bill_status AS CHAR), cb.mode_of_payment, COALESCE(cb.bill_date, cb.purchase_date), cb.total_cost
            FROM non_training_consumables_bulk cb
        ) x
        LEFT JOIN non_training_sub_activity ntsa ON ntsa.sub_activity_id = x.sub_activity_id
        LEFT JOIN non_training_activity nta      ON nta.activity_id = ntsa.activity_id
        LEFT JOIN agency ag                      ON ag.agency_id = COALESCE(x.agency_id, nta.agency_id)
        WHERE 1 = 1
        """;

    private static final String NON_TRAINING_GROUP_BY = """
         GROUP BY ag.agency_name, nta.activity_name, ntsa.sub_activity_name, x.category, x.bill_status,
                  TRIM(x.payment_mode), DATE_FORMAT(x.spend_date, '%Y-%m')
        """;

    private static final String BUDGET_SELECT = """
        SELECT
            ag.agency_name                               AS agency_name,
            nta.activity_name                            AS activity_name,
            ntsa.sub_activity_name                       AS sub_activity_name,
            t.financial_year                             AS financial_year,
            COALESCE(SUM(COALESCE(t.q1_budget, 0) + COALESCE(t.q2_budget, 0)
                       + COALESCE(t.q3_budget, 0) + COALESCE(t.q4_budget, 0)), 0) AS budget
        FROM non_training_targets t
        LEFT JOIN non_training_sub_activity ntsa ON ntsa.sub_activity_id = t.sub_activity_id
        LEFT JOIN non_training_activity nta      ON nta.activity_id = t.activity_id
        LEFT JOIN agency ag                      ON ag.agency_id = nta.agency_id
        WHERE 1 = 1
        """;

    public List<DashboardNonTrainingRow> findNonTraining(Long agencyId, Date fromDate, Date toDate) {
        StringBuilder sql = new StringBuilder(NON_TRAINING_SELECT);
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (agencyId != null && agencyId != -1) {
            sql.append(" AND COALESCE(x.agency_id, nta.agency_id) = :agencyId");
            params.addValue("agencyId", agencyId);
        }
        if (fromDate != null) {
            sql.append(" AND x.spend_date >= :fromDate");
            params.addValue("fromDate", fromDate);
        }
        if (toDate != null) {
            sql.append(" AND x.spend_date <= :toDate");
            params.addValue("toDate", toDate);
        }
        sql.append(NON_TRAINING_GROUP_BY);

        return jdbcTemplate.query(sql.toString(), params, (rs, i) -> new DashboardNonTrainingRow(
                rs.getString("agency_name"),
                rs.getString("activity_name"),
                rs.getString("sub_activity_name"),
                rs.getString("category"),
                rs.getString("bill_status"),
                rs.getString("payment_mode"),
                rs.getString("month"),
                rs.getLong("entries"),
                rs.getDouble("amount")
        ));
    }

    public List<DashboardBudgetRow> findNonTrainingBudgets(Long agencyId) {
        StringBuilder sql = new StringBuilder(BUDGET_SELECT);
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (agencyId != null && agencyId != -1) {
            sql.append(" AND nta.agency_id = :agencyId");
            params.addValue("agencyId", agencyId);
        }
        sql.append(" GROUP BY ag.agency_name, nta.activity_name, ntsa.sub_activity_name, t.financial_year");

        return jdbcTemplate.query(sql.toString(), params, (rs, i) -> new DashboardBudgetRow(
                rs.getString("agency_name"),
                rs.getString("activity_name"),
                rs.getString("sub_activity_name"),
                rs.getString("financial_year"),
                rs.getDouble("budget")
        ));
    }

    public List<DashboardFactRow> findFacts(Long agencyId, Date fromDate, Date toDate) {
        StringBuilder sql = new StringBuilder(SELECT);
        MapSqlParameterSource params = filters(sql, agencyId, fromDate, toDate);
        sql.append(GROUP_BY);

        return jdbcTemplate.query(sql.toString(), params, (rs, i) -> new DashboardFactRow(
                rs.getObject("agency_id", Long.class),
                rs.getString("agency_name"),
                rs.getObject("activity_id", Long.class),
                rs.getString("activity_name"),
                rs.getObject("sub_activity_id", Long.class),
                rs.getString("sub_activity_name"),
                rs.getString("district"),
                rs.getString("status"),
                rs.getString("month"),
                rs.getLong("programs"),
                rs.getLong("participants"),
                rs.getDouble("expenditure")
        ));
    }

    public List<DashboardParticipantRow> findParticipantDemographics(Long agencyId, Date fromDate, Date toDate) {
        StringBuilder sql = new StringBuilder(PARTICIPANT_SELECT);
        MapSqlParameterSource params = filters(sql, agencyId, fromDate, toDate);
        sql.append(PARTICIPANT_GROUP_BY);

        return jdbcTemplate.query(sql.toString(), params, (rs, i) -> new DashboardParticipantRow(
                rs.getObject("agency_id", Long.class),
                rs.getString("agency_name"),
                rs.getString("gender"),
                rs.getString("category"),
                rs.getString("disability"),
                rs.getInt("aspirant") == 1,
                rs.getString("organization_type"),
                rs.getLong("participants")
        ));
    }

    /** Appends the shared program filters (alias p) and returns their bind values. */
    private MapSqlParameterSource filters(StringBuilder sql, Long agencyId, Date fromDate, Date toDate) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (agencyId != null && agencyId != -1) {
            sql.append(" AND p.agency_id = :agencyId");
            params.addValue("agencyId", agencyId);
        }
        if (fromDate != null) {
            sql.append(" AND p.start_date >= :fromDate");
            params.addValue("fromDate", fromDate);
        }
        if (toDate != null) {
            sql.append(" AND p.start_date <= :toDate");
            params.addValue("toDate", toDate);
        }
        return params;
    }
}
