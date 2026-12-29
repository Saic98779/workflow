package com.metaverse.workflow.nontraining.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ExpenditureSummaryResponse {
    private TotalTargetDto totalTarget;
    private TotalAchievementDto totalAchievement;
    private List<TrainingExpenditureRowDto> trainingExpenditure;
    private List<NonTrainingExpenditureRowDto> nonTrainingExpenditure;
}
