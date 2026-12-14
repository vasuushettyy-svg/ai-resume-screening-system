package com.resumescreening.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Audit trail of screening runs for dashboard activity and history tracking.
 */
@Entity
@Table(name = "screening_history")
public class ScreeningHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long jobDescriptionId;

    @Column(nullable = false)
    private String jobTitle;

    private int totalCandidatesScreened;
    private String topCandidateName;
    private double topScore;

    @Column(columnDefinition = "TEXT")
    private String summary;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    public ScreeningHistory() {
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getJobDescriptionId() { return jobDescriptionId; }
    public void setJobDescriptionId(Long jobDescriptionId) { this.jobDescriptionId = jobDescriptionId; }

    public String getJobTitle() { return jobTitle; }
    public void setJobTitle(String jobTitle) { this.jobTitle = jobTitle; }

    public int getTotalCandidatesScreened() { return totalCandidatesScreened; }
    public void setTotalCandidatesScreened(int totalCandidatesScreened) { this.totalCandidatesScreened = totalCandidatesScreened; }

    public String getTopCandidateName() { return topCandidateName; }
    public void setTopCandidateName(String topCandidateName) { this.topCandidateName = topCandidateName; }

    public double getTopScore() { return topScore; }
    public void setTopScore(double topScore) { this.topScore = topScore; }

    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
