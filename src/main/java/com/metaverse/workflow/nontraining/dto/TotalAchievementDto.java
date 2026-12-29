package com.metaverse.workflow.nontraining.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class TotalAchievementDto {
    private Long physicalAchievement;
    private Double financialAchievement;
}
