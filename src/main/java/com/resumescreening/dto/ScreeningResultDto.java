package com.resumescreening.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Screening result DTO containing transparent AI-generated decision-support scores
 * and extracted candidate summary. Never represents probability of hiring success.
 */
public class ScreeningResultDto {
    private Long id;
    private Long jobDescriptionId;
    private String jobTitle;
    private Long candidateId;
    private String candidateName;
    private boolean hasPhoto;
    private String photoUrl;
    private String education;
    private List<String> candidateSkills;
    private String projects;
    private String workExperience;
    private double estimatedExperienceYears;

    private int rankPosition;
    private double overallScore;
    private double skillMatchScore;
    private double tfidfScore;
    private double semanticScore;
    private double projectRelevanceScore;
    private double experienceRelevanceScore;
    private double wekaScore;

    private List<String> matchedSkills;
    private List<String> missingSkills;
    private String explanation;
    private String semanticMethod;
    private LocalDateTime screenedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getJobDescriptionId() { return jobDescriptionId; }
    public void setJobDescriptionId(Long jobDescriptionId) { this.jobDescriptionId = jobDescriptionId; }

    public String getJobTitle() { return jobTitle; }
    public void setJobTitle(String jobTitle) { this.jobTitle = jobTitle; }

    public Long getCandidateId() { return candidateId; }
    public void setCandidateId(Long candidateId) { this.candidateId = candidateId; }

    public String getCandidateName() { return candidateName; }
    public void setCandidateName(String candidateName) { this.candidateName = candidateName; }

    public boolean isHasPhoto() { return hasPhoto; }
    public void setHasPhoto(boolean hasPhoto) { this.hasPhoto = hasPhoto; }

    public String getPhotoUrl() { return photoUrl; }
    public void setPhotoUrl(String photoUrl) { this.photoUrl = photoUrl; }

    public String getEducation() { return education; }
    public void setEducation(String education) { this.education = education; }

    public List<String> getCandidateSkills() { return candidateSkills; }
    public void setCandidateSkills(List<String> candidateSkills) { this.candidateSkills = candidateSkills; }

    public String getProjects() { return projects; }
    public void setProjects(String projects) { this.projects = projects; }

    public String getWorkExperience() { return workExperience; }
    public void setWorkExperience(String workExperience) { this.workExperience = workExperience; }

    public double getEstimatedExperienceYears() { return estimatedExperienceYears; }
    public void setEstimatedExperienceYears(double estimatedExperienceYears) { this.estimatedExperienceYears = estimatedExperienceYears; }

    public int getRankPosition() { return rankPosition; }
    public void setRankPosition(int rankPosition) { this.rankPosition = rankPosition; }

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

    public List<String> getMatchedSkills() { return matchedSkills; }
    public void setMatchedSkills(List<String> matchedSkills) { this.matchedSkills = matchedSkills; }

    public List<String> getMissingSkills() { return missingSkills; }
    public void setMissingSkills(List<String> missingSkills) { this.missingSkills = missingSkills; }

    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }

    public String getSemanticMethod() { return semanticMethod; }
    public void setSemanticMethod(String semanticMethod) { this.semanticMethod = semanticMethod; }

    public LocalDateTime getScreenedAt() { return screenedAt; }
    public void setScreenedAt(LocalDateTime screenedAt) { this.screenedAt = screenedAt; }
}
