package com.metaverse.workflow.mprdata.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.metaverse.workflow.mprdata.repository.MonthlyMprRepository;
import lombok.RequiredArgsConstructor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class MonthlyMprService {

    private static final Logger log = LogManager.getLogger(MonthlyMprService.class);

    private final MonthlyMprRepository repository;
    private final ObjectMapper objectMapper;

    /**
     * Returns the latest InsightData record as a parsed object, or null if none has been saved yet.
     */
    public Map<String, Object> getInsights() {
        Optional<String> json = repository.findLatestData();
        if (json.isEmpty()) {
            log.warn("No MPR insights data found in dashboard_mpr_data table.");
            return null;
        }
        try {
            return objectMapper.readValue(json.get(), new TypeReference<>() {});
        } catch (Exception e) {
            log.error("Failed to parse insights JSON from DB", e);
            return null;
        }
    }

    /**
     * Persists the insights payload supplied by an admin.
     * The period field is extracted from the payload (falls back to "Unknown" when absent).
     */
    public void saveInsights(Map<String, Object> data) throws Exception {
        String period = data.getOrDefault("period", "Unknown").toString();
        String json = objectMapper.writeValueAsString(data);
        repository.upsert(period, json);
        log.info("Saved MPR insights data for period: {}", period);
    }
}
