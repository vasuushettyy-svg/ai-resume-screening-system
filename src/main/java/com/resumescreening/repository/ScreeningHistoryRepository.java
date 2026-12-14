package com.resumescreening.repository;

import com.resumescreening.model.ScreeningHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ScreeningHistoryRepository extends JpaRepository<ScreeningHistory, Long> {
    List<ScreeningHistory> findTop10ByOwnerIdOrderByCreatedAtDesc(Long ownerId);
}
