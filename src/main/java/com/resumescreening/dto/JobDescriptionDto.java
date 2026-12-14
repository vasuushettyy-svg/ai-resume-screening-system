package com.resumescreening.dto;

import java.time.LocalDateTime;
import java.util.List;

public class JobDescriptionDto {
    private Long id;
    private String title;
    private String descriptionText;
    private List<String> extractedSkills;
    private double requiredExperienceYears;
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getDescriptionText() { return descriptionText; }
    public void setDescriptionText(String descriptionText) { this.descriptionText = descriptionText; }

    public List<String> getExtractedSkills() { return extractedSkills; }
    public void setExtractedSkills(List<String> extractedSkills) { this.extractedSkills = extractedSkills; }

    public double getRequiredExperienceYears() { return requiredExperienceYears; }
    public void setRequiredExperienceYears(double requiredExperienceYears) { this.requiredExperienceYears = requiredExperienceYears; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
