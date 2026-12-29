package com.metaverse.workflow.nontraining.repository;

import com.metaverse.workflow.model.NonTrainingAchievement;
import com.metaverse.workflow.model.NonTrainingActivity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface NonTrainingActivityRepository extends JpaRepository<NonTrainingActivity,Long> {
    List<NonTrainingActivity> findByAgency_AgencyId(Long agencyId);

    @Query("SELECT DISTINCT a FROM NonTrainingActivity a LEFT JOIN FETCH a.subActivities")
    List<NonTrainingActivity> findAllWithSubActivities();

    @Query("SELECT DISTINCT a FROM NonTrainingActivity a LEFT JOIN FETCH a.subActivities WHERE a.agency.agencyId = :agencyId")
    List<NonTrainingActivity> findByAgencyIdWithSubActivities(@Param("agencyId") Long agencyId);
}