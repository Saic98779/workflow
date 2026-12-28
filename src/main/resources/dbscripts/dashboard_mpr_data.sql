-- Table for storing the MPR (Monthly Progress Report) insights data
-- that was previously served from the static assets/data/ramp-insights.json file.
-- Designed to hold exactly one live record (id = 1); updated via PUT /dashboard/insights.

CREATE TABLE IF NOT EXISTS dashboard_mpr_data (
    id          BIGINT       NOT NULL DEFAULT 1,
    period      VARCHAR(100) NOT NULL,
    data        LONGTEXT     NOT NULL,
    updated_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT pk_dashboard_mpr_data PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- To seed the initial data, run:
--   INSERT INTO dashboard_mpr_data (id, period, data)
--   VALUES (1, 'October 2026', '<contents of src/assets/data/ramp-insights.json>');
-- Or use PUT /dashboard/insights with the JSON payload.
