package com.resumescreening.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Candidate data transfer object separating extracted resume information
 * from AI-generated screening scores.
 */
public class CandidateDto {
    private Long id;
    private String fullName;
    private String originalFileName;
    private String fileType;
    private boolean hasPhoto;
    private String photoUrl;
    private String education;
    private List<String> technicalSkills;
    private String projects;
    private String workExperience;
    private double estimatedExperienceYears;
    private LocalDateTime uploadedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getOriginalFileName() { return originalFileName; }
    public void setOriginalFileName(String originalFileName) { this.originalFileName = originalFileName; }

    public String getFileType() { return fileType; }
    public void setFileType(String fileType) { this.fileType = fileType; }

    public boolean isHasPhoto() { return hasPhoto; }
    public void setHasPhoto(boolean hasPhoto) { this.hasPhoto = hasPhoto; }

    public String getPhotoUrl() { return photoUrl; }
    public void setPhotoUrl(String photoUrl) { this.photoUrl = photoUrl; }

    public String getEducation() { return education; }
    public void setEducation(String education) { this.education = education; }

    public List<String> getTechnicalSkills() { return technicalSkills; }
    public void setTechnicalSkills(List<String> technicalSkills) { this.technicalSkills = technicalSkills; }

    public String getProjects() { return projects; }
    public void setProjects(String projects) { this.projects = projects; }

    public String getWorkExperience() { return workExperience; }
    public void setWorkExperience(String workExperience) { this.workExperience = workExperience; }

    public double getEstimatedExperienceYears() { return estimatedExperienceYears; }
    public void setEstimatedExperienceYears(double estimatedExperienceYears) { this.estimatedExperienceYears = estimatedExperienceYears; }

    public LocalDateTime getUploadedAt() { return uploadedAt; }
    public void setUploadedAt(LocalDateTime uploadedAt) { this.uploadedAt = uploadedAt; }
}
