package com.resumescreening.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Stores transparent, decision-support screening scores and explanations
 * comparing a Candidate against a JobDescription.
 */
@Entity
@Table(name = "screening_results")
public class ScreeningResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "job_description_id", nullable = false)
    private JobDescription jobDescription;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "candidate_id", nullable = false)
    private Candidate candidate;

    private double overallScore;
    private double skillMatchScore;
    private double tfidfScore;
    private double semanticScore;
    private double projectRelevanceScore;
    private double experienceRelevanceScore;
    private double wekaScore;

    @Column(columnDefinition = "TEXT")
    private String matchedSkillsJson;

    @Column(columnDefinition = "TEXT")
    private String missingSkillsJson;

    @Column(columnDefinition = "TEXT")
    private String explanation;

    private int rankPosition;

    private String semanticMethod;

    @Column(nullable = false)
    private LocalDateTime screenedAt;

    public ScreeningResult() {
        this.screenedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public JobDescription getJobDescription() { return jobDescription; }
    public void setJobDescription(JobDescription jobDescription) { this.jobDescription = jobDescription; }

    public Candidate getCandidate() { return candidate; }
    public void setCandidate(Candidate candidate) { this.candidate = candidate; }

    public double getOverallScore() { return overallScore; }
    public void setOverallScore(double overallScore) { this.overallScore = overallScore; }

    public double getSkillMatchScore() { return skillMatchScore; }
    public void setSkillMatchScore(double skillMatchScore) { this.skillMatchScore = skillMatchScore; }

    public double getTfidfScore() { return tfidfScore; }
    public void setTfidfScore(double tfidfScore) { this.tfidfScore = tfidfScore; }

    public double getSemanticScore() { return semanticScore; }
    public void setSemanticScore(double semanticScore) { this.semanticScore = semanticScore; }

    public double getProjectRelevanceScore() { return projectRelevanceScore; }
    public void setProjectRelevanceScore(double projectRelevanceScore) { this.projectRelevanceScore = projectRelevanceScore; }

    public double getExperienceRelevanceScore() { return experienceRelevanceScore; }
    public void setExperienceRelevanceScore(double experienceRelevanceScore) { this.experienceRelevanceScore = experienceRelevanceScore; }

    public double getWekaScore() { return wekaScore; }
    public void setWekaScore(double wekaScore) { this.wekaScore = wekaScore; }

    public String getMatchedSkillsJson() { return matchedSkillsJson; }
    public void setMatchedSkillsJson(String matchedSkillsJson) { this.matchedSkillsJson = matchedSkillsJson; }

    public String getMissingSkillsJson() { return missingSkillsJson; }
    public void setMissingSkillsJson(String missingSkillsJson) { this.missingSkillsJson = missingSkillsJson; }

    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }

    public int getRankPosition() { return rankPosition; }
    public void setRankPosition(int rankPosition) { this.rankPosition = rankPosition; }

    public String getSemanticMethod() { return semanticMethod; }
    public void setSemanticMethod(String semanticMethod) { this.semanticMethod = semanticMethod; }

    public LocalDateTime getScreenedAt() { return screenedAt; }
    public void setScreenedAt(LocalDateTime screenedAt) { this.screenedAt = screenedAt; }
}
