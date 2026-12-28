package com.metaverse.workflow.mprdata.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class MonthlyMprRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    /** Returns the JSON string of the latest insights record, or empty if the table has no rows. */
    public Optional<String> findLatestData() {
        String sql = "SELECT data FROM dashboard_mpr_data ORDER BY updated_at DESC LIMIT 1";
        List<String> rows = jdbcTemplate.queryForList(sql, Map.of(), String.class);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    /**
     * Inserts the first row (id = 1) or updates it in place.
     * The table is designed to hold exactly one live record.
     */
    public void upsert(String period, String dataJson) {
        String sql = """
                INSERT INTO dashboard_mpr_data (id, period, data)
                VALUES (1, :period, :data)
                ON DUPLICATE KEY UPDATE period = :period, data = :data,
                                        updated_at = CURRENT_TIMESTAMP
                """;
        jdbcTemplate.update(sql, new MapSqlParameterSource()
                .addValue("period", period)
                .addValue("data", dataJson));
    }
}
