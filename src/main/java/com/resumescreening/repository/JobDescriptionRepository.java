package com.resumescreening.repository;

import com.resumescreening.model.JobDescription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface JobDescriptionRepository extends JpaRepository<JobDescription, Long> {
    List<JobDescription> findAllByOrderByCreatedAtDesc();
    List<JobDescription> findAllByOwnerIdOrderByCreatedAtDesc(Long ownerId);
    java.util.Optional<JobDescription> findByIdAndOwnerId(Long id, Long ownerId);
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update JobDescription j set j.owner = :owner where j.owner is null")
    int claimUnowned(@org.springframework.data.repository.query.Param("owner") com.resumescreening.model.User owner);
}
