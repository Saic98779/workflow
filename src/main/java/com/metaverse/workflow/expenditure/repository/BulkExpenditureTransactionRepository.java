package com.metaverse.workflow.expenditure.repository;

import com.metaverse.workflow.model.BulkExpenditureTransaction;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface BulkExpenditureTransactionRepository extends JpaRepository<BulkExpenditureTransaction,Long> {

    List<BulkExpenditureTransaction> findByProgram_ProgramId(Long programId);
    void deleteByExpenditureBulkExpenditureId(Long expenditureId);
    void deleteByProgramProgramId(Long programId);

    List<BulkExpenditureTransaction> findByProgram_ProgramIdIn(List<Long> programId);
    List<BulkExpenditureTransaction> findByExpenditure_BulkExpenditureId(Long bulkExpenditureId);

    @Query("select t from BulkExpenditureTransaction t where t.id = :transactionId")
    Optional<BulkExpenditureTransaction> findByIdForUpdate(@Param("transactionId") Long transactionId);

    List<BulkExpenditureTransaction> findBySubActivity_SubActivityIdInAndAgency_AgencyId(Set<Long> subActivityIds, Long agencyId);

    List<BulkExpenditureTransaction> findBySubActivity_SubActivityIdIn(Set<Long> subActivityIds);

    @Query("SELECT t.subActivity.subActivityId, t.status, SUM(t.allocatedCost) " +
           "FROM BulkExpenditureTransaction t " +
           "WHERE t.subActivity IS NOT NULL AND t.subActivity.subActivityId IN :subActivityIds " +
           "GROUP BY t.subActivity.subActivityId, t.status")
    List<Object[]> sumBySubActivityIdsGroupedByStatus(@Param("subActivityIds") Set<Long> subActivityIds);

    @Query("SELECT t.subActivity.subActivityId, t.status, SUM(t.allocatedCost) " +
           "FROM BulkExpenditureTransaction t " +
           "WHERE t.subActivity IS NOT NULL AND t.subActivity.subActivityId IN :subActivityIds AND t.agency.agencyId = :agencyId " +
           "GROUP BY t.subActivity.subActivityId, t.status")
    List<Object[]> sumBySubActivityIdsAndAgencyGroupedByStatus(@Param("subActivityIds") Set<Long> subActivityIds, @Param("agencyId") Long agencyId);
}
