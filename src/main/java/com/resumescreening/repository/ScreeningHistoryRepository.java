package com.resumescreening.repository;

import com.resumescreening.model.ScreeningHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ScreeningHistoryRepository extends JpaRepository<ScreeningHistory, Long> {
    List<ScreeningHistory> findTop10ByOrderByCreatedAtDesc();
    List<ScreeningHistory> findTop10ByOwnerIdOrderByCreatedAtDesc(Long ownerId);
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update ScreeningHistory h set h.owner = :owner where h.owner is null")
    int claimUnowned(@org.springframework.data.repository.query.Param("owner") com.resumescreening.model.User owner);
}
