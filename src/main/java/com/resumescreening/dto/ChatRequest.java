package com.resumescreening.dto;

import jakarta.validation.constraints.NotBlank;

public class ChatRequest {

    @NotBlank(message = "Question cannot be empty")
    private String message;

    private Long jobDescriptionId;

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }

    public Long getJobDescriptionId() { return jobDescriptionId; }
    public void setJobDescriptionId(Long jobDescriptionId) { this.jobDescriptionId = jobDescriptionId; }
}
