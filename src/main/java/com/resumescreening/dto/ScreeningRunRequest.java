package com.resumescreening.dto;

import jakarta.validation.constraints.NotNull;
import java.util.List;

public class ScreeningRunRequest {

    @NotNull(message = "jobDescriptionId is required")
    private Long jobDescriptionId;

    private List<Long> candidateIds;

    public Long getJobDescriptionId() { return jobDescriptionId; }
    public void setJobDescriptionId(Long jobDescriptionId) { this.jobDescriptionId = jobDescriptionId; }

    public List<Long> getCandidateIds() { return candidateIds; }
    public void setCandidateIds(List<Long> candidateIds) { this.candidateIds = candidateIds; }
}
