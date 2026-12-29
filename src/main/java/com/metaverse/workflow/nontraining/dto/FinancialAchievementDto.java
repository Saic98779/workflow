package com.metaverse.workflow.nontraining.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class FinancialAchievementDto {
    private Double approved;
    private Double rejected;
    private Double needClarification;
    private Double sumOfAllThree;
}
