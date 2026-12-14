package com.resumescreening.repository;

import com.resumescreening.model.Candidate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CandidateRepository extends JpaRepository<Candidate, Long> {
    List<Candidate> findAllByOrderByUploadedAtDesc();
    List<Candidate> findAllByOwnerIdOrderByUploadedAtDesc(Long ownerId);
    java.util.Optional<Candidate> findByIdAndOwnerId(Long id, Long ownerId);
    boolean existsByOwnerIdAndResumeSha256(Long ownerId, String resumeSha256);
    List<Candidate> findAllByOwnerIsNull();
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update Candidate c set c.owner = :owner where c.owner is null")
    int claimUnowned(@org.springframework.data.repository.query.Param("owner") com.resumescreening.model.User owner);
}
