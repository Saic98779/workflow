package com.metaverse.workflow.nontraining.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class NonTrainingExpenditureRowDto {
    private String agencyName;
    private String activityName;
    private String subActivityName;
    private Long physicalTarget;
    private PhysicalAchievementDto physicalAchievement;
    private Double financialTarget;
    private FinancialAchievementDto financialAchievement;
}
