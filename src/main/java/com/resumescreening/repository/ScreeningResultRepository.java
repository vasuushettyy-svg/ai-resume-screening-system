package com.resumescreening.repository;

import com.resumescreening.model.ScreeningResult;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
public interface ScreeningResultRepository extends JpaRepository<ScreeningResult, Long> {
    List<ScreeningResult> findByJobDescriptionIdAndJobDescriptionOwnerIdAndCandidateOwnerIdOrderByRankPositionAsc(Long jobDescriptionId, Long ownerId, Long candidateOwnerId);
    long countByCandidateOwnerIdAndJobDescriptionOwnerId(Long ownerId, Long jobOwnerId);
    Optional<ScreeningResult> findTopByCandidateOwnerIdAndJobDescriptionOwnerIdOrderByOverallScoreDescScreenedAtDesc(Long ownerId, Long jobOwnerId);

    @Modifying @Transactional
    void deleteByJobDescriptionIdAndJobDescriptionOwnerId(Long jobDescriptionId, Long ownerId);

    @Modifying @Transactional
    void deleteByCandidateIdAndCandidateOwnerId(Long candidateId, Long ownerId);
}
