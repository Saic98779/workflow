package com.metaverse.workflow.nontraining.service;

import com.metaverse.workflow.ProgramMonitoring.service.SubActivityParticipantCountDTO;
import com.metaverse.workflow.activity.repository.ActivityRepository;
import com.metaverse.workflow.enums.BillRemarksStatus;
import com.metaverse.workflow.expenditure.repository.BulkExpenditureTransactionRepository;
import com.metaverse.workflow.expenditure.repository.ProgramExpenditureRepository;
import com.metaverse.workflow.model.*;
import com.metaverse.workflow.nontraining.dto.*;

import com.metaverse.workflow.nontraining.repository.NonTrainingAchievementRepository;
import com.metaverse.workflow.nontraining.repository.NonTrainingActivityRepository;
import com.metaverse.workflow.nontrainingExpenditures.Dto.CorpusDebitFinancing;
import com.metaverse.workflow.nontrainingExpenditures.repository.*;
import com.metaverse.workflow.nontrainingExpenditures.service.WeHubService;
import com.metaverse.workflow.trainingandnontrainingtarget.repository.NonTrainingTargetRepository;
import com.metaverse.workflow.trainingandnontrainingtarget.repository.TrainingTargetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProgressMonitoringServiceImpl implements ProgressMonitoringService {

    private final NonTrainingProgramMapper nonTrainingProgramMapper;
    private final ProgramExpenditureRepository programExpenditureRepository;
    private final BulkExpenditureTransactionRepository bulkExpenditureTransactionRepository;
    private final NonTrainingExpenditureRepository nonTrainingExpenditureRepository;
    private final NonTrainingTargetRepository nonTrainingTargetRepository;
    private final TrainingTargetRepository trainingTargetRepository;
    private final NonTrainingResourceRepository nonTrainingResourcesRepository;
    private final ActivityRepository activityRepository;
    private final TravelAndTransportRepository travelAndTransportRepository;

    private final WeHubService service;

    private final NonTrainingActivityRepository nonTrainingActivityRepository;
    private final NonTrainingAchievementRepository nonTrainingAchievementRepository;
    private final ListingOnNSERepository listingOnNSERepository;
    private final NIMSMEVendorDetailsRepository nimsmeVendorDetailsRepository;
    private final NIMSMEContentDetailsRepository nimsmeContentDetailsRepository;

    /*
        --- Non-Training Programs ---
        1. Fetch all non-training targets for the given agency and group them by activity.
        2. Sum up the expenditures for each sub-activity under the agency.
        3. For each activity, calculate total targets, total budget, and total expenditure.
        4. Handle special case for "Contingency Fund" by fetching expenditure from resources repository.
        5. Combine all the data into NonTrainingProgramDto objects and return the summary.
     */

    @Override
    public ProgressMonitoringDto getAllNonTrainingsSummary(Long agencyId) {
        List<NonTrainingProgramDto> nonTrainingPrograms = new ArrayList<>();

        // --- Non-Training Programs ---
        Map<Long, Double> nonTrainingExp = ProgressMonitoringUtils.toDoubleMap(
                nonTrainingExpenditureRepository.sumExpenditureByAgencyGroupedBySubActivity(agencyId)
        );

        Map<Long, ProgressMonitoringUtils.TargetSummary<NonTrainingTargets>> nonTrainingSummary =
                ProgressMonitoringUtils.buildSummary(
                        nonTrainingTargetRepository
                                .findByNonTrainingSubActivity_NonTrainingActivity_Agency_AgencyId(agencyId),
                        t -> t.getNonTrainingSubActivity() != null
                                ? t.getNonTrainingSubActivity().getSubActivityId()
                                : null
                );

        nonTrainingSummary.forEach((key, summary) -> {
            NonTrainingTargets target = summary.activityName;
            double expenditure = nonTrainingExp.getOrDefault(key, 0.0);

            if (target.getNonTrainingSubActivity() != null &&
                    target.getNonTrainingSubActivity().getNonTrainingActivity() != null) {

                String activityName = target.getNonTrainingSubActivity()
                        .getNonTrainingActivity()
                        .getActivityName()
                        .trim();

                String subActivityName = target.getNonTrainingSubActivity()
                        .getSubActivityName()
                        .trim();

                // Normalize to lower case for safe comparison
                String activityKey = activityName.toLowerCase();
                String subActivityKey = subActivityName.toLowerCase();

                switch (activityKey) {
                    case "staff" -> {
                        // Handle staff differently per sub-activity if needed
                        switch (subActivityKey) {
                            case "staff - ceo", "staff - designers", "staff - project manager",
                                 "interns for certifications", "r&d" -> {
                                System.out.println("Fetching Staff expenditure (" + subActivityName + ") from resources repository");
                                Double resourceExp = nonTrainingResourcesRepository
                                        .sumExpenditureByActivityAndSubActivity(
                                                target.getNonTrainingSubActivity().getNonTrainingActivity().getActivityId(),
                                                target.getNonTrainingSubActivity().getSubActivityId()
                                        );
                                expenditure = resourceExp != null ? resourceExp : 0.0;
                            }
                            default -> {
                                System.out.println("Default Staff handling for: " + subActivityName);
                                expenditure = nonTrainingExp.getOrDefault(key, 0.0);
                            }
                        }
                    }

                    case "contingency fund" -> {
                        System.out.println("Fetching " + activityName + " expenditure from resources repository");
                        Double resourceExp = nonTrainingResourcesRepository
                                .sumExpenditureByActivityAndSubActivity(
                                        target.getNonTrainingSubActivity().getNonTrainingActivity().getActivityId(),
                                        target.getNonTrainingSubActivity().getSubActivityId()
                                );
                        expenditure = resourceExp != null ? resourceExp : 0.0;
                    }

                    case "project team", "setting up call center services for validation" -> {
                        // All treated as Staff
                        System.out.println("Fetching Staff expenditure (" + activityName + " - " + subActivityName + ")");
                        switch (subActivityKey) {
                            case "staff", "technology firm" -> {
                                Double resourceExp = nonTrainingResourcesRepository
                                        .sumExpenditureByActivityAndSubActivity(
                                                target.getNonTrainingSubActivity().getNonTrainingActivity().getActivityId(),
                                                target.getNonTrainingSubActivity().getSubActivityId()
                                        );
                                expenditure = resourceExp != null ? resourceExp : 0.0;
                            }
                        }
                    }

                    case "hiring of technology platform" -> {
                        // Map to Technology firm
                        System.out.println("Fetching Technology firm expenditure");
                        Double resourceExp = nonTrainingResourcesRepository
                                .sumExpenditureByActivityAndSubActivity(
                                        target.getNonTrainingSubActivity().getNonTrainingActivity().getActivityId(),
                                        target.getNonTrainingSubActivity().getSubActivityId()
                                );
                        expenditure = resourceExp != null ? resourceExp : 0.0;
                    }


                    case "travel & transport" -> {
                        System.out.println("Fetching Travel & Transport expenditure for " + subActivityName);
                        Double resourceExp = travelAndTransportRepository
                                .sumTravelAndTransportByActivityAndSubActivity(
                                        target.getNonTrainingSubActivity().getNonTrainingActivity().getActivityId(),
                                        target.getNonTrainingSubActivity().getSubActivityId()
                                );
                        expenditure = resourceExp != null ? resourceExp : 0.0;
                    }

                    default -> {
                        System.out.println("Using default expenditure from nonTrainingExp map for " + activityName + " - " + subActivityName);
                        expenditure = nonTrainingExp.getOrDefault(key, 0.0);
                    }
                }
            }

            nonTrainingPrograms.add(
                    nonTrainingProgramMapper.nonTrainingProgramDtoMapper(
                            target,
                            summary.totalTargets,
                            summary.totalBudget,
                            expenditure
                    )
            );
        });

        return ProgressMonitoringDto.builder()
                .nonTrainingPrograms(nonTrainingPrograms)
                .build();
    }




    /*
        --- Training Programs ---
        1. Fetch all activities for the given agency.
        2. For each activity, fetch its sub-activities and map their names.
        3. Fetch training targets for these sub-activities and sum them up.
        4. Fetch participant counts for these sub-activities.
        5. Fetch program expenditures for these sub-activities and sum them up.
        6. Combine all the data into TrainingProgramDto objects and return the list.
     */

    @Override
    public List<TrainingProgramDto> getAllTrainingProgressMonitoringProgress(Long agencyId) {

        List<TrainingProgramDto> trainingProgressData = new ArrayList<>();
        Map<Long, String> activityNames = new HashMap<>();
        Map<Long, String> subActivityNames = new HashMap<>();
        Map<Long, Long> target = new HashMap<>();
        Map<Long, Long> countOfParticipants = new HashMap<>();
        Map<Long, Double> programExpApproved = new HashMap<>();
        Map<Long, Double> programExpPending = new HashMap<>();

        List<Activity> byAgencyAgencyId = activityRepository.findByAgencyAgencyId(agencyId);
        String agencyName = byAgencyAgencyId.get(0).getAgency().getAgencyName();

        for (Activity a : byAgencyAgencyId) {
            List<SubActivity> subActivities = a.getSubActivities();
            for (SubActivity sb : subActivities) {
                activityNames.put(sb.getSubActivityId(), a.getActivityName());
                subActivityNames.put(sb.getSubActivityId(), sb.getSubActivityName());
            }
        }

        Set<Long> longs = subActivityNames.keySet();

        List<TrainingTargets> allById = trainingTargetRepository.findBySubActivity_SubActivityIdInAndAgency_AgencyId(longs, agencyId);
        for (TrainingTargets targets : allById) {
            Long subActivityId = targets.getSubActivity().getSubActivityId();
            long total = nz(targets.getQ1Target()) + nz(targets.getQ2Target()) + nz(targets.getQ3Target()) + nz(targets.getQ4Target());
            target.merge(subActivityId, total, Long::sum);
        }
        List<SubActivityParticipantCountDTO> participantCountByAgencyId = activityRepository.findProgramCountByAgencyId(agencyId);

        for (SubActivityParticipantCountDTO dto : participantCountByAgencyId) {
            countOfParticipants.put(dto.getSubActivityId(), Long.valueOf(dto.getParticipantCount()));
        }

        Map<Long, Double> budgetAllocated = new HashMap<>();
        for (TrainingTargets targets : allById) {
            Double ifTargetPresent = budgetAllocated.getOrDefault(targets.getSubActivity().getSubActivityId(), 0.0);
            budgetAllocated.put(targets.getSubActivity().getSubActivityId(), (nz(targets.getQ1Budget()) + nz(targets.getQ2Budget()) + nz(targets.getQ3Budget()) + nz(targets.getQ4Budget())) + ifTargetPresent);
        }

        Iterable<ProgramExpenditure> bySubActivitySubActivityId = programExpenditureRepository.findBySubActivity_SubActivityIdInAndAgency_AgencyId(subActivityNames.keySet(), agencyId);

        for (ProgramExpenditure p : bySubActivitySubActivityId) {
            if(p.getStatus() != null){
                if(BillRemarksStatus.APPROVED.equals(p.getStatus()))
                    addOrUpdate(programExpApproved, p.getSubActivity().getSubActivityId(), p.getCost());
                else
                    addOrUpdate(programExpPending, p.getSubActivity().getSubActivityId(), p.getCost());
            }else {
                addOrUpdate(programExpPending, p.getSubActivity().getSubActivityId(), p.getCost());
            }
        }

        Set<Long> commonKeys = new HashSet<>(subActivityNames.keySet());
        for (Long key : commonKeys) {
            Double target1 = Double.valueOf(target.getOrDefault(key, 0L));
            Long countOfParticipants1 = countOfParticipants.getOrDefault(key, 0L);

            Double bud = budgetAllocated.getOrDefault(key, 0.0);
            Double programExpApproved0 = programExpApproved.getOrDefault(key, 0.0);
            Double programExpPending0 = programExpPending.getOrDefault(key, 0.0);

            trainingProgressData.add(TrainingProgramDto.builder().agency(agencyName)
                    .activity(activityNames.get(key))
                    .subActivityId(key)
                    .subActivity(subActivityNames.get(key))
                    .trainingTarget(target1)
                    .trainingAchievement(countOfParticipants1)
                    .trainingPercentage((target1 != 0 ? Math.round((countOfParticipants1 / target1) * 100 * 1000.0) / 1000.0 : 0.0))
                    .budgetAllocated(bud)
                    .approvedExpenditure(Math.floor(programExpApproved0))
                    .pendingExpenditure(Math.floor(programExpPending0))
                    .expenditure(Math.floor(programExpApproved0+programExpPending0))
                    .expenditurePercentage((bud != 0.0) ? Math.round(((programExpApproved0+programExpPending0) / bud) * 100 * 1000.0) / 1000.0 : 0.0)
                    .build());
        }
        return trainingProgressData;
    }

    private static long nz(Long value) {
        return value != null ? value : 0L;
    }

    private static double nz(Double value) {
        return value != null ? value : 0.0;
    }

    private static void addOrUpdate(Map<Long, Double> map, Long key, Double value) {
        map.merge(key, value, Double::sum);
    }


    public List<NonTrainingProgramDto> nonTrainingProgressMonitoring(Long agencyId) {

        List<NonTrainingProgramDto> nonTrainingProgramDtoList = new ArrayList<>();

        List<NonTrainingActivity> byAgencyAgencyId =
                nonTrainingActivityRepository.findByAgency_AgencyId(agencyId);

        for (NonTrainingActivity activity : byAgencyAgencyId) {
            long activityId = activity.getActivityId();

            switch ((int) activityId) {
                case 13, 16, 17, 18, 22, 23, 24, 25, 27, 30, 31, 6, 8, 9, 11, 12, 20, 21, 106, 1, 2, 3, 4, 5, 32, 33,
                     34, 35, 36, 37, 28, 29, 107, 104 -> {
                    List<NonTrainingSubActivity> subActivities = activity.getSubActivities();

                    for (NonTrainingSubActivity subActivity : subActivities) {
                        NonTrainingProgramDto nonTrainingProgramDto = new NonTrainingProgramDto();
                        nonTrainingProgramDto.setNonTrainingActivity(activity.getActivityName());
                        nonTrainingProgramDto.setNonTrainingSubActivity(subActivity.getSubActivityName());

                        long subActivityId = subActivity.getSubActivityId();

                        List<NonTrainingTargets> nonTrainingSubActivity = nonTrainingTargetRepository.findByNonTrainingSubActivity_subActivityId(subActivityId);
                        long physicalTarget = nonTrainingSubActivity.stream()
                                .mapToLong(r -> nz(r.getQ1Target()) + nz(r.getQ2Target()) + nz(r.getQ3Target()) + nz(r.getQ4Target()))
                                .sum();
                        double financialTarget = nonTrainingSubActivity.stream()
                                .mapToDouble(r -> nz(r.getQ1Budget()) + nz(r.getQ2Budget()) + nz(r.getQ3Budget()) + nz(r.getQ4Budget()))
                                .sum();
                        nonTrainingProgramDto.setPhysicalTarget((int) physicalTarget);
                        nonTrainingProgramDto.setFinancialTarget(financialTarget);

                        Object[] objects = progressMonitoringSubActivityWiseAchievements(subActivityId);
                        nonTrainingProgramDto.setPhysicalAchievement((String) objects[0]);
                        double approved = (double) objects[1];
                        double pending = (double) objects[2];
                        nonTrainingProgramDto.setFinancialExpenditure(approved+pending);
                        nonTrainingProgramDto.setFinancialExpenditurePending(pending);
                        nonTrainingProgramDto.setFinancialExpenditureApproved(approved);
                        nonTrainingProgramDto.setPercentage((financialTarget != 0.0) ? Math.round(((approved+pending) / financialTarget) * 100 * 100.0) / 100.0 : 0.0);
                        try {
                            nonTrainingProgramDto.setPhysicalPercentage(String.valueOf(Math.round(((physicalTarget != 0.0) ? (Double.parseDouble((String) objects[0]) / physicalTarget) * 100 : 0.0) * 100.0) / 100.0));
                        } catch (Exception ee) {
                            nonTrainingProgramDto.setPhysicalPercentage("0");
                        }
                        nonTrainingProgramDtoList.add(nonTrainingProgramDto);
                    }
                }

            }
        }
        return nonTrainingProgramDtoList;
    }


    public Object[] progressMonitoringSubActivityWiseAchievements(Long subActivityId) {
        NonTrainingProgramDto nonTrainingProgramDto = new NonTrainingProgramDto();
        long subActivityId1 = subActivityId;
        switch ((int) subActivityId1) {
            // TIHCL sub activities
            case 67 -> { // 67  Corpus-Debt Financing
                List<CorpusDebitFinancing> list = service.corpusDebitFinancing();
                if (list.isEmpty()) {
                    nonTrainingProgramDto.setFinancialExpenditure(0.0);
                }
                Double financialAchieved = list.stream().mapToDouble(r -> r.getTotalDisbursedAmount()).sum();
                String.valueOf(list.size());
                Object[] objects = {String.valueOf(list.size()), financialAchieved,0.0};
                return objects;
            }
            case 76 -> { // 76 Corpus-Listing on NSE from corpusListingOnNSE
                Optional<List<ListingOnNSE>> corpusListingOnNSE = listingOnNSERepository.findByNonTrainingSubActivity_SubActivityId(subActivityId);
                if (corpusListingOnNSE.isPresent()) {
                    List<ListingOnNSE> listingOnNSES = corpusListingOnNSE.get();
                    Double financialAchieved = listingOnNSES.stream().mapToDouble(r -> r.getAmountOfLoanProvided()).sum();
                    Object[] objects = {String.valueOf(listingOnNSES.size()), financialAchieved,0.0};
                    return objects;
                } else {
                    Object[] objects = {String.valueOf(0), 0.0,0.0};
                    return objects;
                }
            }
            /*
            Resource table
             COI     ->  26  : Staff
             CODE    ->  14  : Staff - CEO, 15 : Staff - Designers, 16 : Staff - Designers, 17 : Staff - Project Manager,
                         74  : Interns for certifications, 75 : R&D,
             RICH_6B ->  125 : Conducting study & dashboards
             CITD    ->  6   : RAMP Team Salaries
             NIMSME  ->  82  : Staff (EDC Managers), 84 : Training on Thematic Areas - EDC Asst Managers
             ALEAP   ->  72  : Human Resource

             */
            case 26, 14, 15, 16, 17, 74, 125, 6, 62, 82, 84, 72, 111 ,94 ,75, 41, 45, 54 -> { //
                List<NonTrainingResource> nonTrainingSubActivity =
                        nonTrainingResourcesRepository.findByNonTrainingSubActivity_subActivityId(subActivityId);

                if (nonTrainingSubActivity != null && !nonTrainingSubActivity.isEmpty()) {
                    Map<String, Double> result = nonTrainingSubActivity.stream()
                            .flatMap(r -> r.getNonTrainingResourceExpenditures().stream())
                            .collect(Collectors.groupingBy(
                                    exp -> exp.getStatus() == BillRemarksStatus.APPROVED ? "APPROVED" : "OTHER",
                                    Collectors.summingDouble(NonTrainingResourceExpenditure::getAmount)
                            ));

                    double approved = result.getOrDefault("APPROVED", 0.0);
                    double pending = result.getOrDefault("OTHER", 0.0);

                    String physicalAchievement = nonTrainingAchievementRepository.findByNonTrainingSubActivity_SubActivityId(subActivityId).map(d -> d.getPhysicalTargetAchievement()).orElse("0");
                    Object[] objects = {physicalAchievement, approved, pending};
                    return objects;
                } else {
                    Object[] objects = {"0", 0.0, 0.0, 0.0};
                    return objects;
                }
            }
            /*
            WEHUB  -> 63  : Single Window Platform
            NIMSME -> 79  : LMS, 80 : CMS, 81 : Website Development / Virtual EDC / Smart Search
            ALEAP  -> 69  : Dashboard/ Central Management System
            */
            case 63, 79, 80, 81, 69 -> { //
                List<NIMSMEVendorDetails> nonTrainingSubActivity =
                        nimsmeVendorDetailsRepository.findByNonTrainingSubActivity_subActivityId(subActivityId);

                if (nonTrainingSubActivity != null && !nonTrainingSubActivity.isEmpty()) {

                    Optional<List<NonTrainingExpenditure>> byNonTrainingSubActivity =
                            nonTrainingExpenditureRepository.findByNonTrainingSubActivity_SubActivityId(subActivityId);
                    double approved = 0.0;
                    double pending = 0.0;

                    if (byNonTrainingSubActivity.isPresent()) {

                        List<NonTrainingExpenditure> expenditureList = byNonTrainingSubActivity.get();
                        // Group APPROVED vs OTHER
                        Map<String, Double> result = expenditureList.stream()
                                .collect(Collectors.groupingBy(
                                        exp -> exp.getStatus() == BillRemarksStatus.APPROVED ? "APPROVED" : "OTHER",
                                        Collectors.summingDouble(NonTrainingExpenditure::getExpenditureAmount)
                                ));

                        approved = result.getOrDefault("APPROVED", 0.0);
                        pending = result.getOrDefault("OTHER", 0.0);
                    }
                    String physicalAchievement = nonTrainingAchievementRepository.findByNonTrainingSubActivity_SubActivityId(subActivityId).map(d -> d.getPhysicalTargetAchievement()).orElse("0");
                    Object[] objects = {physicalAchievement, approved, pending};                    return objects;
                } else {
                    Object[] objects = {"0", 0.0, 0.0, 0.0};
                    return objects;
                }
            }
            /*
             NIMSME -> 77 : Video, 78 : Documents
            */
            case 77, 78 -> { //
                List<NIMSMEContentDetails> nonTrainingSubActivity =
                        nimsmeContentDetailsRepository.findByNonTrainingSubActivity_subActivityId(subActivityId);

                if (nonTrainingSubActivity != null && !nonTrainingSubActivity.isEmpty()) {

                    Optional<List<NonTrainingExpenditure>> byNonTrainingSubActivity =
                            nonTrainingExpenditureRepository.findByNonTrainingSubActivity_SubActivityId(subActivityId);

                    double approved = 0.0;
                    double pending = 0.0;

                    if (byNonTrainingSubActivity.isPresent()) {

                        List<NonTrainingExpenditure> expenditureList = byNonTrainingSubActivity.get();
                        Map<String, Double> result = expenditureList.stream()
                                .collect(Collectors.groupingBy(
                                        exp -> exp.getStatus() == BillRemarksStatus.APPROVED ? "APPROVED" : "OTHER",
                                        Collectors.summingDouble(NonTrainingExpenditure::getExpenditureAmount)
                                ));

                        approved = result.getOrDefault("APPROVED", 0.0);
                        pending = result.getOrDefault("OTHER", 0.0);
                    }

                    String physicalAchievement = nonTrainingAchievementRepository.findByNonTrainingSubActivity_SubActivityId(subActivityId).map(d -> d.getPhysicalTargetAchievement()).orElse("0");
                    Object[] objects = {physicalAchievement, approved, pending};                    return objects;
                } else {

                    Object[] objects = {"0",0.0, 0.0};
                    return objects;
                }
            }

            /*
            Expenditure Table
                COI     ->  27  : Technology firm, 28 : Staff - Call center Agency, 132,133
                CODE    ->  73  : IT Infrastructure Setup
                CITD    ->  4   : Administration Exp,  90 : Operating Expenses
                CIPET   ->  12  : Other Administrative / Operating Expenses
                WEHUB   ->  38  : Training Kit for ToT,	39 : Training Manuals, 	40 : Curriculum and Course Material, 64	: RFPs - Tendering Processes & Miscellaneous Expn
                            37  : Admin Cost
                ALEAP   ->  128 : Miscellaneous
                TGTPC-4 ->  110 : Admin Cost , Logistic
                TGTPC-10->  124 : Admn Cost including logistics etc.
            */
            case 27, 28, 73, 90, 12, 38, 39, 40, 64, 37, 110, 124 ,132, 133, 112, 113, 114, 115, 95, 96, 97, 98,99, 100, 101, 102, 103, 104, 105, 106, 107, 108,109,
                 66, 20, 21, 22, 23, 24, 25, 163, 145, 146, 147, 148, 149, 150, 157, 158, 151, 152, 153, 154, 155, 156, 160, 161, 162, 2, 4, 8, 91,
                 10, 11, 13, 92, 61, 29, 30, 31, 36, 55, 56, 57, 58, 59, 60,  83, 142, 143, 144, 68, 71, 128-> { //
                Optional<List<NonTrainingExpenditure>> nonTrainingSubActivity = nonTrainingExpenditureRepository.findByNonTrainingSubActivity_SubActivityId(subActivityId);
                if (nonTrainingSubActivity.isPresent()) {
                    Map<String, Double> result =
                            nonTrainingSubActivity.get().stream()
                                    .collect(Collectors.groupingBy(
                                            p -> p.getStatus() == BillRemarksStatus.APPROVED ? "APPROVED" : "OTHER",
                                            Collectors.summingDouble(NonTrainingExpenditure::getExpenditureAmount)
                                    ));
                         Double approved = result.getOrDefault("APPROVED",0.0);
                         Double pending = result.getOrDefault("OTHER",0.0);

                    String physicalAchievement = nonTrainingAchievementRepository.findByNonTrainingSubActivity_SubActivityId(subActivityId).map(d -> d.getPhysicalTargetAchievement()).orElse("0");
                    Object[] objects = {physicalAchievement, approved, pending};
                    return objects;
                } else {
                    Object[] objects = {String.valueOf(0), 0.0,0.0};
                    return objects;
                }
            }
            /*
              CODE -> 19 : Travel - IITH
             */
            case 19 -> {
                List<TravelAndTransport> nonTrainingSubActivity = travelAndTransportRepository.findByNonTrainingSubActivity_SubActivityId(subActivityId);
                if (!nonTrainingSubActivity.isEmpty() && nonTrainingSubActivity != null) {
                    Map<String, Double> result =
                            nonTrainingSubActivity.stream()
                                    .collect(Collectors.groupingBy(
                                            p -> p.getStatus() == BillRemarksStatus.APPROVED ? "APPROVED" : "OTHER",
                                            Collectors.summingDouble(TravelAndTransport::getAmount)
                                    ));
                    Double approved = result.getOrDefault("APPROVED",0.0);
                    Double pending = result.getOrDefault("OTHER",0.0);

                    String physicalAchievement = nonTrainingAchievementRepository.findByNonTrainingSubActivity_SubActivityId(subActivityId).map(d -> d.getPhysicalTargetAchievement()).orElse("0");
                    Object[] objects = {physicalAchievement, approved, pending};
                    return objects;
                } else {
                    Object[] objects = {String.valueOf(0), 0.0,0.0};
                    return objects;
                }
            }
            /*
 Combined: TravelAndTransport + NonTrainingExpenditure + NonTrainingResourceExpenditure
*/
            case 70, 134, 135, 136, 137, 138, 139, 140, 141,
                 117, 118, 119, 120, 121, 122, 123 -> {

                double approved = 0.0;
                double pending = 0.0;

                // 1. Travel and Transport
                List<TravelAndTransport> travelList =
                        travelAndTransportRepository.findByNonTrainingSubActivity_SubActivityId(subActivityId);
                if (travelList != null) {
                    for (TravelAndTransport t : travelList) {
                        double amt = t.getAmount() == null ? 0.0 : t.getAmount();
                        if (t.getStatus() == BillRemarksStatus.APPROVED) approved += amt;
                        else pending += amt;
                    }
                }

                // 2. Non Training Expenditure
                List<NonTrainingExpenditure> expList =
                        nonTrainingExpenditureRepository.findByNonTrainingSubActivity_SubActivityId(subActivityId)
                                .orElse(Collections.emptyList());
                for (NonTrainingExpenditure e : expList) {
                    double amt = e.getExpenditureAmount() == null ? 0.0 : e.getExpenditureAmount();
                    if (e.getStatus() == BillRemarksStatus.APPROVED) approved += amt;
                    else pending += amt;
                }

                // 3. Non Training Resource Expenditures
                List<NonTrainingResource> resourceList =
                        nonTrainingResourcesRepository.findByNonTrainingSubActivity_subActivityId(subActivityId);
                if (resourceList != null) {
                    for (NonTrainingResource r : resourceList) {
                        if (r.getNonTrainingResourceExpenditures() == null) continue;
                        for (NonTrainingResourceExpenditure x : r.getNonTrainingResourceExpenditures()) {
                            double amt = x.getAmount() == null ? 0.0 : x.getAmount();
                            if (x.getStatus() == BillRemarksStatus.APPROVED) approved += amt;
                            else pending += amt;
                        }
                    }
                }

                String physicalAchievement = nonTrainingAchievementRepository
                        .findByNonTrainingSubActivity_SubActivityId(subActivityId)
                        .map(d -> d.getPhysicalTargetAchievement())
                        .orElse("0");

                return new Object[]{physicalAchievement, approved, pending};
            }
            default -> {
                return new Object[]{String.valueOf(0), 0.0,0.0};
            }
        }
    }


    @Override
    public List<TrainingProgramDto> getAllTrainingProgress(Long agencyId) {

        List<TrainingProgramDto> trainingProgressData = new ArrayList<>();

        // Maps for names
        Map<Long, String> activityNames = new HashMap<>();
        Map<Long, String> subActivityNames = new HashMap<>();
        Map<Long, Long> subActivityToAgency = new HashMap<>();
        Map<Long, String> agencyNames = new HashMap<>();

        // Maps for data (subActivity-wise)
        Map<Long, Long> target = new HashMap<>();
        Map<Long, Long> countOfParticipants = new HashMap<>();
        Map<Long, Double> programExp = new HashMap<>();
        Map<Long, Double> budgetAllocated = new HashMap<>();

        // Fetch activities
        List<Activity> activities;
        if (agencyId == -1) {
            activities = activityRepository.findAll();
        } else {
            activities = activityRepository.findByAgencyAgencyId(agencyId);
        }

        if (activities.isEmpty()) {
            return trainingProgressData;
        }

        // Build base maps
        for (Activity activity : activities) {
            String agencyName = activity.getAgency().getAgencyName();
            Long agencyIdVal = activity.getAgency().getAgencyId();

            for (SubActivity sb : activity.getSubActivities()) {
                subActivityNames.put(sb.getSubActivityId(), sb.getSubActivityName());
                activityNames.put(sb.getSubActivityId(), activity.getActivityName());
                subActivityToAgency.put(sb.getSubActivityId(), agencyIdVal);
                agencyNames.put(agencyIdVal, agencyName);
            }
        }

        Set<Long> subActivityIds = subActivityNames.keySet();
        if (subActivityIds.isEmpty()) {
            return trainingProgressData;
        }

        // Training targets
        List<TrainingTargets> allTargets;
        if (agencyId == -1) {
            allTargets = trainingTargetRepository.findBySubActivity_SubActivityIdIn(subActivityIds);
        } else {
            allTargets = trainingTargetRepository.findBySubActivity_SubActivityIdInAndAgency_AgencyId(subActivityIds, agencyId);
        }

        for (TrainingTargets t : allTargets) {
            Long subActivityId = t.getSubActivity().getSubActivityId();
            long total = nz(t.getQ1Target()) + nz(t.getQ2Target()) + nz(t.getQ3Target()) + nz(t.getQ4Target());
            target.merge(subActivityId, total, Long::sum);

            double totalBudget = nz(t.getQ1Budget()) + nz(t.getQ2Budget()) + nz(t.getQ3Budget()) + nz(t.getQ4Budget());
            budgetAllocated.merge(subActivityId, totalBudget, Double::sum);
        }

        // Participant counts
        List<SubActivityParticipantCountDTO> participantCounts;
        if (agencyId == -1) {
            participantCounts = activityRepository.findProgramCountForAllAgencies();
        } else {
            participantCounts = activityRepository.findProgramCountByAgencyId(agencyId);
        }

        for (SubActivityParticipantCountDTO dto : participantCounts) {
            countOfParticipants.put(dto.getSubActivityId(), (long) dto.getParticipantCount());
        }

        // Expenditure
        Iterable<ProgramExpenditure> expenditures;
        if (agencyId == -1) {
            expenditures = programExpenditureRepository.findBySubActivity_SubActivityIdIn(subActivityIds);
        } else {
            expenditures = programExpenditureRepository.findBySubActivity_SubActivityIdInAndAgency_AgencyId(subActivityIds, agencyId);
        }

        for (ProgramExpenditure p : expenditures) {
            programExp.merge(p.getSubActivity().getSubActivityId(), p.getCost(), Double::sum);
        }

        // 🔹 Aggregate all subActivity-level data into activity+agency-level
        Map<String, AggregatedActivityData> activitySummary = new HashMap<>();

        for (Long subActId : subActivityIds) {
            String activityName = activityNames.get(subActId);
            Long agId = subActivityToAgency.get(subActId);
            String agencyName = agencyNames.get(agId);

            if (activityName == null || agencyName == null) continue;

            // Use "agencyName|activityName" as unique key
            String key = agencyName + "|" + activityName;
            AggregatedActivityData data = activitySummary.computeIfAbsent(key, k -> new AggregatedActivityData(agencyName, activityName));

            data.totalTarget += target.getOrDefault(subActId, 0L);
            data.totalAchievement += countOfParticipants.getOrDefault(subActId, 0L);
            data.totalBudget += budgetAllocated.getOrDefault(subActId, 0.0);
            data.totalExpenditure += programExp.getOrDefault(subActId, 0.0);
        }

        // Build final DTO list (activity + agency wise)
        for (AggregatedActivityData data : activitySummary.values()) {
            double targetVal = data.totalTarget;
            double achievementVal = data.totalAchievement;

            double trainingPercentage = (targetVal != 0)
                    ? Math.round((achievementVal / targetVal) * 100 * 1000.0) / 1000.0
                    : 0.0;

            double expPercentage = (data.totalBudget != 0)
                    ? Math.round((data.totalExpenditure / data.totalBudget) * 100 * 1000.0) / 1000.0
                    : 0.0;

            trainingProgressData.add(TrainingProgramDto.builder()
                    .agency(data.agencyName)
                    .activity(data.activityName)
                    .trainingTarget(targetVal)
                    .trainingAchievement((long) achievementVal)
                    .trainingPercentage(trainingPercentage)
                    .budgetAllocated(data.totalBudget)
                    .expenditure(Math.floor(data.totalExpenditure))
                    .expenditurePercentage(expPercentage)
                    .build());
        }

        return trainingProgressData;
    }

    // Helper inner class for aggregation
    static class AggregatedActivityData {
        String agencyName;
        String activityName;
        long totalTarget = 0L;
        long totalAchievement = 0L;
        double totalBudget = 0.0;
        double totalExpenditure = 0.0;

        public AggregatedActivityData(String agencyName, String activityName) {
            this.agencyName = agencyName;
            this.activityName = activityName;
        }
    }
    // -------------------------------------------------------------------------
    //  Expenditure Summary (Training + Non-Training, agency-wise)
    // -------------------------------------------------------------------------

    @Override
    public ExpenditureSummaryResponse getExpenditureSummary(Long agencyId) {
        List<TrainingExpenditureRowDto> trainingRows = buildTrainingSummaryRows(agencyId);
        List<NonTrainingExpenditureRowDto> nonTrainingRows = buildNonTrainingSummaryRows(agencyId);

        long totalPhysTarget = 0L;
        double totalFinTarget = 0.0;
        long totalPhysAchievement = 0L;
        double totalFinAchievement = 0.0;

        for (TrainingExpenditureRowDto r : trainingRows) {
            totalPhysTarget += r.getPhysicalTarget() != null ? r.getPhysicalTarget() : 0L;
            totalFinTarget += r.getFinancialTarget() != null ? r.getFinancialTarget() : 0.0;
            if (r.getPhysicalAchievement() != null && r.getPhysicalAchievement().getParticipantCount() != null)
                totalPhysAchievement += r.getPhysicalAchievement().getParticipantCount();
            if (r.getFinancialAchievement() != null && r.getFinancialAchievement().getSumOfAllThree() != null)
                totalFinAchievement += r.getFinancialAchievement().getSumOfAllThree();
        }
        for (NonTrainingExpenditureRowDto r : nonTrainingRows) {
            totalPhysTarget += r.getPhysicalTarget() != null ? r.getPhysicalTarget() : 0L;
            totalFinTarget += r.getFinancialTarget() != null ? r.getFinancialTarget() : 0.0;
            if (r.getPhysicalAchievement() != null && r.getPhysicalAchievement().getParticipantCount() != null)
                totalPhysAchievement += r.getPhysicalAchievement().getParticipantCount();
            if (r.getFinancialAchievement() != null && r.getFinancialAchievement().getSumOfAllThree() != null)
                totalFinAchievement += r.getFinancialAchievement().getSumOfAllThree();
        }

        return ExpenditureSummaryResponse.builder()
                .totalTarget(TotalTargetDto.builder()
                        .physicalTarget(totalPhysTarget)
                        .financialTarget(totalFinTarget)
                        .build())
                .totalAchievement(TotalAchievementDto.builder()
                        .physicalAchievement(totalPhysAchievement)
                        .financialAchievement(totalFinAchievement)
                        .build())
                .trainingExpenditure(trainingRows)
                .nonTrainingExpenditure(nonTrainingRows)
                .build();
    }

    private List<TrainingExpenditureRowDto> buildTrainingSummaryRows(Long agencyId) {
        List<TrainingExpenditureRowDto> rows = new ArrayList<>();

        Map<Long, String> activityNames = new HashMap<>();
        Map<Long, String> subActivityNames = new HashMap<>();
        Map<Long, Long> subActivityToAgency = new HashMap<>();
        Map<Long, String> agencyNamesMap = new HashMap<>();

        List<Activity> activities = (agencyId == -1)
                ? activityRepository.findAllWithSubActivities()
                : activityRepository.findByAgencyAgencyIdWithSubActivities(agencyId);

        if (activities.isEmpty()) return rows;

        for (Activity activity : activities) {
            Long agId = activity.getAgency().getAgencyId();
            String agName = activity.getAgency().getAgencyName();
            for (SubActivity sb : activity.getSubActivities()) {
                activityNames.put(sb.getSubActivityId(), activity.getActivityName());
                subActivityNames.put(sb.getSubActivityId(), sb.getSubActivityName());
                subActivityToAgency.put(sb.getSubActivityId(), agId);
                agencyNamesMap.put(agId, agName);
            }
        }

        Set<Long> subActivityIds = subActivityNames.keySet();
        if (subActivityIds.isEmpty()) return rows;

        // Physical targets
        Map<Long, Long> physicalTargetMap = new HashMap<>();
        Map<Long, Double> financialTargetMap = new HashMap<>();

        List<TrainingTargets> allTargets = (agencyId == -1)
                ? trainingTargetRepository.findBySubActivity_SubActivityIdIn(subActivityIds)
                : trainingTargetRepository.findBySubActivity_SubActivityIdInAndAgency_AgencyId(subActivityIds, agencyId);

        for (TrainingTargets t : allTargets) {
            Long subActId = t.getSubActivity().getSubActivityId();
            physicalTargetMap.merge(subActId,
                    nz(t.getQ1Target()) + nz(t.getQ2Target()) + nz(t.getQ3Target()) + nz(t.getQ4Target()),
                    Long::sum);
            financialTargetMap.merge(subActId,
                    nz(t.getQ1Budget()) + nz(t.getQ2Budget()) + nz(t.getQ3Budget()) + nz(t.getQ4Budget()),
                    Double::sum);
        }

        // Program counts (distinct programs per sub-activity)
        Map<Long, Long> programCountMap = new HashMap<>();
        List<SubActivityParticipantCountDTO> programCounts = (agencyId == -1)
                ? activityRepository.findProgramCountForAllAgencies()
                : activityRepository.findProgramCountByAgencyId(agencyId);
        for (SubActivityParticipantCountDTO dto : programCounts)
            programCountMap.merge(dto.getSubActivityId(), (long) dto.getParticipantCount(), Long::sum);

        // Participant counts (actual participants per sub-activity)
        Map<Long, Long> participantCountMap = new HashMap<>();
        List<SubActivityParticipantCountDTO> participantCounts = (agencyId == -1)
                ? activityRepository.findParticipantCountForAllAgencies()
                : activityRepository.findParticipantCountByAgencyId(agencyId);
        for (SubActivityParticipantCountDTO dto : participantCounts)
            participantCountMap.merge(dto.getSubActivityId(), (long) dto.getParticipantCount(), Long::sum);

        // Financial achievement from ProgramExpenditure — aggregate query (no entity loading)
        Map<Long, double[]> progFinData = new HashMap<>();
        List<Object[]> progRows = (agencyId == -1)
                ? programExpenditureRepository.sumBySubActivityIdsGroupedByStatus(subActivityIds)
                : programExpenditureRepository.sumBySubActivityIdsAndAgencyGroupedByStatus(subActivityIds, agencyId);
        applyStatusRows(progRows, progFinData);

        // Financial achievement from BulkExpenditureTransaction — aggregate query (no entity loading)
        Map<Long, double[]> bulkFinData = new HashMap<>();
        List<Object[]> bulkRows = (agencyId == -1)
                ? bulkExpenditureTransactionRepository.sumBySubActivityIdsGroupedByStatus(subActivityIds)
                : bulkExpenditureTransactionRepository.sumBySubActivityIdsAndAgencyGroupedByStatus(subActivityIds, agencyId);
        applyStatusRows(bulkRows, bulkFinData);

        // Build rows
        for (Long subActId : subActivityIds) {
            Long agId = subActivityToAgency.get(subActId);
            double[] prog = progFinData.getOrDefault(subActId, new double[3]);
            double[] bulk = bulkFinData.getOrDefault(subActId, new double[3]);
            double approved = prog[0] + bulk[0];
            double rejected = prog[1] + bulk[1];
            double needClar = prog[2] + bulk[2];

            rows.add(TrainingExpenditureRowDto.builder()
                    .agencyName(agencyNamesMap.get(agId))
                    .activityName(activityNames.get(subActId))
                    .subActivityName(subActivityNames.get(subActId))
                    .physicalTarget(physicalTargetMap.getOrDefault(subActId, 0L))
                    .physicalAchievement(PhysicalAchievementDto.builder()
                            .programCount(programCountMap.getOrDefault(subActId, 0L))
                            .participantCount(participantCountMap.getOrDefault(subActId, 0L))
                            .build())
                    .financialTarget(financialTargetMap.getOrDefault(subActId, 0.0))
                    .financialAchievement(FinancialAchievementDto.builder()
                            .approved(approved)
                            .rejected(rejected)
                            .needClarification(needClar)
                            .sumOfAllThree(approved + rejected + needClar)
                            .build())
                    .build());
        }
        return rows;
    }

    // Sub-activity IDs that use NonTrainingResource expenditures (from switch-case)
    private static final Set<Integer> RESOURCE_SUBACT_IDS = Set.of(
            26, 14, 15, 16, 17, 74, 125, 6, 62, 82, 84, 72, 111, 94, 75, 41, 45, 54);
    // Sub-activity IDs that need all three tables combined
    private static final Set<Integer> COMBINED_SUBACT_IDS = Set.of(
            70, 134, 135, 136, 137, 138, 139, 140, 141, 117, 118, 119, 120, 121, 122, 123);

    private List<NonTrainingExpenditureRowDto> buildNonTrainingSummaryRows(Long agencyId) {
        // ── 1. Load activities + sub-activities in ONE query (JOIN FETCH avoids N+1) ──
        List<NonTrainingActivity> activities = (agencyId == -1)
                ? nonTrainingActivityRepository.findAllWithSubActivities()
                : nonTrainingActivityRepository.findByAgencyIdWithSubActivities(agencyId);
        if (activities.isEmpty()) return Collections.emptyList();

        // ── 2. Build lookup maps & categorise sub-activities by financial data source ──
        Map<Long, String> agencyNamesMap    = new HashMap<>();
        Map<Long, String> activityNamesMap  = new HashMap<>();
        Map<Long, String> subActNamesMap    = new HashMap<>();
        Map<Long, Long>   subActToActivityId = new HashMap<>();

        Set<Long> expenditureIds = new HashSet<>();  // → non_training_expenditure
        Set<Long> travelIds      = new HashSet<>();  // → travel_and_transport
        Set<Long> resourceIds    = new HashSet<>();  // → non_training_resource_expenditure
        Set<Long> combinedIds    = new HashSet<>();  // → all three tables
        Set<Long> nseListingIds  = new HashSet<>();  // → listing_on_nse (subAct 76)
        boolean[] hasCorpusDebt = {false};           // subAct 67 → WeHub call

        for (NonTrainingActivity act : activities) {
            String agName  = act.getAgency() != null ? act.getAgency().getAgencyName() : "";
            String actName = act.getActivityName() != null ? act.getActivityName() : "";
            String actKey  = actName.trim().toLowerCase();
            boolean isTravelAct    = actKey.equals("travel & transport");
            boolean isResourceAct  = actKey.equals("contingency fund")
                    || actKey.equals("hiring of technology platform")
                    || actKey.startsWith("project team")
                    || actKey.startsWith("setting up call center");

            if (act.getAgency() != null)
                agencyNamesMap.put(act.getAgency().getAgencyId(), agName);

            for (NonTrainingSubActivity sa : act.getSubActivities()) {
                Long saId   = sa.getSubActivityId();
                int  saInt  = saId.intValue();
                activityNamesMap.put(saId, actName);
                subActNamesMap.put(saId, sa.getSubActivityName() != null ? sa.getSubActivityName() : "");
                subActToActivityId.put(saId, act.getActivityId());

                if (saInt == 67)                              { hasCorpusDebt[0] = true; }
                else if (saInt == 76)                         { nseListingIds.add(saId); }
                else if (COMBINED_SUBACT_IDS.contains(saInt)) { combinedIds.add(saId); }
                else if (RESOURCE_SUBACT_IDS.contains(saInt) || isResourceAct) { resourceIds.add(saId); }
                else if (isTravelAct)                         { travelIds.add(saId); }
                else                                          { expenditureIds.add(saId); }
            }
        }

        Set<Long> allSubActIds = new HashSet<>();
        allSubActIds.addAll(expenditureIds); allSubActIds.addAll(travelIds);
        allSubActIds.addAll(resourceIds);    allSubActIds.addAll(combinedIds);
        allSubActIds.addAll(nseListingIds);
        if (hasCorpusDebt[0]) allSubActIds.add(67L);

        // ── 3. Bulk-load targets (1 query) ──
        Map<Long, Long>   physTargetMap = new HashMap<>();
        Map<Long, Double> finTargetMap  = new HashMap<>();
        if (!allSubActIds.isEmpty()) {
            for (NonTrainingTargets t : nonTrainingTargetRepository
                    .findByNonTrainingSubActivity_subActivityIdIn(allSubActIds)) {
                Long saId = t.getNonTrainingSubActivity().getSubActivityId();
                physTargetMap.merge(saId,
                        nz(t.getQ1Target()) + nz(t.getQ2Target()) + nz(t.getQ3Target()) + nz(t.getQ4Target()),
                        Long::sum);
                finTargetMap.merge(saId,
                        nz(t.getQ1Budget()) + nz(t.getQ2Budget()) + nz(t.getQ3Budget()) + nz(t.getQ4Budget()),
                        Double::sum);
            }
        }

        // ── 4. Bulk-load physical achievements (1 query) ──
        Map<Long, Long> physAchievementMap = new HashMap<>(); // key = activityId*10^9 + subActId (unique pair)
        Set<Long> activityIds = new HashSet<>();
        activities.forEach(a -> activityIds.add(a.getActivityId()));
        for (NonTrainingAchievement ach : nonTrainingAchievementRepository
                .findByNonTrainingActivity_ActivityIdIn(activityIds)) {
            if (ach.getNonTrainingSubActivity() == null) continue;
            Long saId = ach.getNonTrainingSubActivity().getSubActivityId();
            long val  = 0L;
            try { val = Long.parseLong(ach.getPhysicalTargetAchievement() != null
                    ? ach.getPhysicalTargetAchievement().trim() : "0"); } catch (Exception ignored) {}
            physAchievementMap.put(pairKey(ach.getNonTrainingActivity().getActivityId(), saId), val);
        }

        // ── 5. Bulk-load financial data ──
        // approved[0], rejected[1], needClar[2] per subActivityId
        Map<Long, double[]> finData = new HashMap<>();

        // 5a. NonTrainingExpenditure for expenditure + combined
        Set<Long> expQueryIds = new HashSet<>(expenditureIds); expQueryIds.addAll(combinedIds);
        if (!expQueryIds.isEmpty())
            applyStatusRows(nonTrainingExpenditureRepository.sumBySubActivityIdsGroupedByStatus(expQueryIds), finData);

        // 5b. TravelAndTransport for travel + combined
        Set<Long> travQueryIds = new HashSet<>(travelIds); travQueryIds.addAll(combinedIds);
        if (!travQueryIds.isEmpty())
            applyStatusRows(travelAndTransportRepository.sumBySubActivityIdsGroupedByStatus(travQueryIds), finData);

        // 5c. Resource expenditures for resource + combined
        Set<Long> resQueryIds = new HashSet<>(resourceIds); resQueryIds.addAll(combinedIds);
        if (!resQueryIds.isEmpty())
            applyStatusRows(nonTrainingResourcesRepository
                    .sumResourceExpendituresBySubActivityIdsGroupedByStatus(resQueryIds), finData);

        // 5d. ListingOnNSE (subAct 76) — approved-only, one call
        if (!nseListingIds.isEmpty()) {
            for (Long nseSaId : nseListingIds) {
                double nseSum = listingOnNSERepository.findByNonTrainingSubActivity_SubActivityId(nseSaId)
                        .map(l -> l.stream().mapToDouble(r -> r.getAmountOfLoanProvided() != null ? r.getAmountOfLoanProvided() : 0.0).sum())
                        .orElse(0.0);
                finData.computeIfAbsent(nseSaId, k -> new double[3])[0] += nseSum;
            }
        }

        // 5e. Corpus debt financing (subAct 67) — WeHub external call, once with timeout
        if (hasCorpusDebt[0]) {
            double corpusApproved = 0.0;
            try {
                List<com.metaverse.workflow.nontrainingExpenditures.Dto.CorpusDebitFinancing> corpusList =
                        java.util.concurrent.CompletableFuture
                                .supplyAsync(() -> service.corpusDebitFinancing())
                                .get(10, java.util.concurrent.TimeUnit.SECONDS);
                if (corpusList != null)
                    corpusApproved = corpusList.stream()
                            .mapToDouble(r -> r.getTotalDisbursedAmount() != null ? r.getTotalDisbursedAmount() : 0.0).sum();
            } catch (Exception e) {
                // External call timed out or failed — return 0 for corpus debit in summary
            }
            finData.computeIfAbsent(67L, k -> new double[3])[0] += corpusApproved;
        }

        // ── 6. Build result rows ──
        List<NonTrainingExpenditureRowDto> rows = new ArrayList<>();
        for (NonTrainingActivity act : activities) {
            String agName = act.getAgency() != null ? act.getAgency().getAgencyName() : "";
            for (NonTrainingSubActivity sa : act.getSubActivities()) {
                Long saId   = sa.getSubActivityId();
                long actKey = pairKey(act.getActivityId(), saId);
                double[] fin = finData.getOrDefault(saId, new double[3]);
                rows.add(NonTrainingExpenditureRowDto.builder()
                        .agencyName(agName)
                        .activityName(activityNamesMap.getOrDefault(saId, ""))
                        .subActivityName(subActNamesMap.getOrDefault(saId, ""))
                        .physicalTarget(physTargetMap.getOrDefault(saId, 0L))
                        .physicalAchievement(PhysicalAchievementDto.builder()
                                .programCount(null)
                                .participantCount(physAchievementMap.getOrDefault(actKey, 0L))
                                .build())
                        .financialTarget(finTargetMap.getOrDefault(saId, 0.0))
                        .financialAchievement(FinancialAchievementDto.builder()
                                .approved(fin[0])
                                .rejected(fin[1])
                                .needClarification(fin[2])
                                .sumOfAllThree(fin[0] + fin[1] + fin[2])
                                .build())
                        .build());
            }
        }
        return rows;
    }

    /** Accumulates (subActivityId, status, sum) Object[] rows into the finData map. */
    private void applyStatusRows(List<Object[]> rows, Map<Long, double[]> finData) {
        for (Object[] row : rows) {
            Long saId = ((Number) row[0]).longValue();
            BillRemarksStatus status = (BillRemarksStatus) row[1];
            double amount = row[2] != null ? ((Number) row[2]).doubleValue() : 0.0;
            double[] arr = finData.computeIfAbsent(saId, k -> new double[3]);
            if (status == BillRemarksStatus.APPROVED)           arr[0] += amount;
            else if (status == BillRemarksStatus.REJECTED)      arr[1] += amount;
            else                                                 arr[2] += amount;
        }
    }

    /** Encodes an (activityId, subActivityId) pair into a single long for use as a map key. */
    private static long pairKey(long activityId, long subActivityId) {
        return activityId * 1_000_000L + subActivityId;
    }

    /**
     * Returns approved / rejected / needClarification breakdown for a non-training sub-activity.
     * Mirrors the logic of progressMonitoringSubActivityWiseAchievements() but with 3-way status split.
     */
    private FinancialAchievementDto getNonTrainingFinancialAchievementDto(Long subActivityId, NonTrainingActivity activity) {
        double approved = 0.0, rejected = 0.0, needClar = 0.0;

        String activityKey = activity.getActivityName().trim().toLowerCase();
        int subActInt = subActivityId.intValue();

        switch (subActInt) {
            // ---- Corpus: Debt Financing (WeHub external service, treat all as approved) ----
            case 67 -> {
                List<com.metaverse.workflow.nontrainingExpenditures.Dto.CorpusDebitFinancing> list = service.corpusDebitFinancing();
                approved = list.stream().mapToDouble(r -> r.getTotalDisbursedAmount()).sum();
            }
            // ---- Corpus: Listing on NSE ----
            case 76 -> {
                listingOnNSERepository.findByNonTrainingSubActivity_SubActivityId(subActivityId)
                        .ifPresent(l -> {});
                approved = listingOnNSERepository.findByNonTrainingSubActivity_SubActivityId(subActivityId)
                        .map(l -> l.stream().mapToDouble(r -> r.getAmountOfLoanProvided()).sum())
                        .orElse(0.0);
            }
            // ---- Resource-based sub-activities ----
            case 26, 14, 15, 16, 17, 74, 125, 6, 62, 82, 84, 72, 111, 94, 75, 41, 45, 54 -> {
                List<NonTrainingResource> resources =
                        nonTrainingResourcesRepository.findByNonTrainingSubActivity_subActivityId(subActivityId);
                if (resources != null) {
                    for (NonTrainingResource r : resources) {
                        if (r.getNonTrainingResourceExpenditures() == null) continue;
                        for (NonTrainingResourceExpenditure x : r.getNonTrainingResourceExpenditures()) {
                            double amt = x.getAmount() != null ? x.getAmount() : 0.0;
                            if (x.getStatus() == BillRemarksStatus.APPROVED) approved += amt;
                            else if (x.getStatus() == BillRemarksStatus.REJECTED) rejected += amt;
                            else needClar += amt;
                        }
                    }
                }
            }
            // ---- Resource-based via activity name (Staff, Contingency Fund, etc.) that
            //      aren't caught by the subActivity-id cases above ----
            default -> {
                boolean handledByActivity = false;

                if (activityKey.equals("contingency fund")
                        || activityKey.equals("hiring of technology platform")
                        || activityKey.startsWith("project team")
                        || activityKey.startsWith("setting up call center")) {
                    List<NonTrainingResource> resources =
                            nonTrainingResourcesRepository.findByNonTrainingSubActivity_subActivityId(subActivityId);
                    if (resources != null && !resources.isEmpty()) {
                        handledByActivity = true;
                        for (NonTrainingResource r : resources) {
                            if (r.getNonTrainingResourceExpenditures() == null) continue;
                            for (NonTrainingResourceExpenditure x : r.getNonTrainingResourceExpenditures()) {
                                double amt = x.getAmount() != null ? x.getAmount() : 0.0;
                                if (x.getStatus() == BillRemarksStatus.APPROVED) approved += amt;
                                else if (x.getStatus() == BillRemarksStatus.REJECTED) rejected += amt;
                                else needClar += amt;
                            }
                        }
                    }
                } else if (activityKey.equals("travel & transport")) {
                    handledByActivity = true;
                    List<TravelAndTransport> travels =
                            travelAndTransportRepository.findByNonTrainingSubActivity_SubActivityId(subActivityId);
                    for (TravelAndTransport t : travels) {
                        double amt = t.getAmount() != null ? t.getAmount() : 0.0;
                        if (t.getStatus() == BillRemarksStatus.APPROVED) approved += amt;
                        else if (t.getStatus() == BillRemarksStatus.REJECTED) rejected += amt;
                        else needClar += amt;
                    }
                }

                if (!handledByActivity) {
                    // Fall through to NonTrainingExpenditure (default for most sub-activities)
                    List<NonTrainingExpenditure> expList =
                            nonTrainingExpenditureRepository.findByNonTrainingSubActivity_SubActivityId(subActivityId)
                                    .orElse(Collections.emptyList());
                    for (NonTrainingExpenditure e : expList) {
                        double amt = e.getExpenditureAmount() != null ? e.getExpenditureAmount() : 0.0;
                        if (e.getStatus() == BillRemarksStatus.APPROVED) approved += amt;
                        else if (e.getStatus() == BillRemarksStatus.REJECTED) rejected += amt;
                        else needClar += amt;
                    }
                }
            }
        }

        // For the combined sub-activities (travel + expenditure + resource) override above
        if (isCombinedSubActivity(subActInt)) {
            approved = 0.0; rejected = 0.0; needClar = 0.0;

            List<TravelAndTransport> travels =
                    travelAndTransportRepository.findByNonTrainingSubActivity_SubActivityId(subActivityId);
            for (TravelAndTransport t : travels) {
                double amt = t.getAmount() != null ? t.getAmount() : 0.0;
                if (t.getStatus() == BillRemarksStatus.APPROVED) approved += amt;
                else if (t.getStatus() == BillRemarksStatus.REJECTED) rejected += amt;
                else needClar += amt;
            }

            List<NonTrainingExpenditure> expList =
                    nonTrainingExpenditureRepository.findByNonTrainingSubActivity_SubActivityId(subActivityId)
                            .orElse(Collections.emptyList());
            for (NonTrainingExpenditure e : expList) {
                double amt = e.getExpenditureAmount() != null ? e.getExpenditureAmount() : 0.0;
                if (e.getStatus() == BillRemarksStatus.APPROVED) approved += amt;
                else if (e.getStatus() == BillRemarksStatus.REJECTED) rejected += amt;
                else needClar += amt;
            }

            List<NonTrainingResource> resources =
                    nonTrainingResourcesRepository.findByNonTrainingSubActivity_subActivityId(subActivityId);
            if (resources != null) {
                for (NonTrainingResource r : resources) {
                    if (r.getNonTrainingResourceExpenditures() == null) continue;
                    for (NonTrainingResourceExpenditure x : r.getNonTrainingResourceExpenditures()) {
                        double amt = x.getAmount() != null ? x.getAmount() : 0.0;
                        if (x.getStatus() == BillRemarksStatus.APPROVED) approved += amt;
                        else if (x.getStatus() == BillRemarksStatus.REJECTED) rejected += amt;
                        else needClar += amt;
                    }
                }
            }
        }

        return FinancialAchievementDto.builder()
                .approved(approved)
                .rejected(rejected)
                .needClarification(needClar)
                .sumOfAllThree(approved + rejected + needClar)
                .build();
    }

    private static boolean isCombinedSubActivity(int subActId) {
        return switch (subActId) {
            case 70, 134, 135, 136, 137, 138, 139, 140, 141,
                 117, 118, 119, 120, 121, 122, 123 -> true;
            default -> false;
        };
    }

    private static Set<Integer> getQuartersBetween(Date from, Date to) {
        Calendar cal = Calendar.getInstance();
        Set<Integer> quarters = new HashSet<>();

        cal.setTime(from);
        while (!cal.getTime().after(to)) {
            int month = cal.get(Calendar.MONTH) + 1;

            if (month <= 3) quarters.add(1);
            else if (month <= 6) quarters.add(2);
            else if (month <= 9) quarters.add(3);
            else quarters.add(4);

            cal.add(Calendar.MONTH, 1);
        }
        return quarters;
    }

    @Override
    public List<TrainingProgramDto> getAllTrainingProgressMonitoringProgress(
            Long agencyId,
            Date fromDate,
            Date toDate
    ) {

        List<TrainingProgramDto> result = new ArrayList<>();

        Map<Long, String> activityNames = new HashMap<>();
        Map<Long, String> subActivityNames = new HashMap<>();
        Map<Long, Long> participantCountMap = new HashMap<>();
        Map<Long, Double> expenditureMap = new HashMap<>();

        // -------------------- ACTIVITIES & SUB ACTIVITIES --------------------
        List<Activity> activities = activityRepository.findByAgencyAgencyId(agencyId);
        if (activities.isEmpty()) {
            return result;
        }

        String agencyName = activities.get(0).getAgency().getAgencyName();

        for (Activity activity : activities) {
            for (SubActivity subActivity : activity.getSubActivities()) {
                activityNames.put(subActivity.getSubActivityId(), activity.getActivityName());
                subActivityNames.put(subActivity.getSubActivityId(), subActivity.getSubActivityName());
            }
        }

        Set<Long> subActivityIds = subActivityNames.keySet();

        // -------------------- PARTICIPANT COUNT --------------------
        List<SubActivityParticipantCountDTO> participantCounts =
                activityRepository.findProgramCountByAgencyId(agencyId);

        for (SubActivityParticipantCountDTO dto : participantCounts) {
            participantCountMap.put(
                    dto.getSubActivityId(),
                    Long.valueOf(dto.getParticipantCount())
            );
        }

        // -------------------- EXPENDITURE (APPROVED + PENDING) --------------------
        Iterable<ProgramExpenditure> expenditures =
                programExpenditureRepository
                        .findBySubActivity_SubActivityIdInAndAgency_AgencyIdAndBillDateBetween(
                                subActivityIds,
                                agencyId,
                                fromDate,
                                toDate
                        );

        for (ProgramExpenditure p : expenditures) {
            Long subActivityId = p.getSubActivity().getSubActivityId();
            expenditureMap.merge(subActivityId, p.getCost(), Double::sum);
        }

        // -------------------- FINAL DTO BUILD --------------------
        for (Long key : subActivityIds) {

            long achievement = participantCountMap.getOrDefault(key, 0L);
            double expenditure = expenditureMap.getOrDefault(key, 0.0);

            result.add(
                    TrainingProgramDto.builder()
                            .agency(agencyName)
                            .activity(activityNames.get(key))
                            .subActivityId(key)
                            .subActivity(subActivityNames.get(key))
                            .trainingAchievement(achievement)
                            .expenditure(Math.floor(expenditure))
                            .build()
            );
        }

        return result;
    }


}
/*
18		Consumable : not done from code
Not Done SubActivities
CITD : Final Report Submission,Visit to MSMEs of respective Clusters,
       Benchmark Study of latest Technology
CIPET :
    10		Visit to MSMEs of respective Clusters
    11		RAMPExclusive Team Hiring Expenses
    13		Benchmark Study of latest Technology
    92		Final Report Submission
    93		TA / DA Charges for Manpower visiting for Units
WEHUB
	61		Online MooCs sessions- Online MooCs sessions
 */