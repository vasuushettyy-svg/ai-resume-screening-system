package com.resumescreening.dto;

import jakarta.validation.constraints.NotBlank;

public class JobDescriptionRequest {

    @NotBlank(message = "Job title is required")
    private String title;

    @NotBlank(message = "Job description text is required")
    private String descriptionText;

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getDescriptionText() { return descriptionText; }
    public void setDescriptionText(String descriptionText) { this.descriptionText = descriptionText; }
}
