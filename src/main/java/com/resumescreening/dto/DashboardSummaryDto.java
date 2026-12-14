package com.resumescreening.dto;

import com.resumescreening.model.ScreeningHistory;
import java.util.List;

public class DashboardSummaryDto {
    private long totalResumesUploaded;
    private long totalCandidatesScreened;
    private long totalJobDescriptions;
    private String highestRankedCandidateName;
    private double highestRankedScore;
    private String highestRankedJobTitle;
    private String semanticEngineStatus;
    private boolean geminiConfigured;
    private List<ScreeningHistory> recentActivity;
    private List<ScreeningResultDto> latestTopResults;

    public long getTotalResumesUploaded() { return totalResumesUploaded; }
    public void setTotalResumesUploaded(long totalResumesUploaded) { this.totalResumesUploaded = totalResumesUploaded; }

    public long getTotalCandidatesScreened() { return totalCandidatesScreened; }
    public void setTotalCandidatesScreened(long totalCandidatesScreened) { this.totalCandidatesScreened = totalCandidatesScreened; }

    public long getTotalJobDescriptions() { return totalJobDescriptions; }
    public void setTotalJobDescriptions(long totalJobDescriptions) { this.totalJobDescriptions = totalJobDescriptions; }

    public String getHighestRankedCandidateName() { return highestRankedCandidateName; }
    public void setHighestRankedCandidateName(String highestRankedCandidateName) { this.highestRankedCandidateName = highestRankedCandidateName; }

    public double getHighestRankedScore() { return highestRankedScore; }
    public void setHighestRankedScore(double highestRankedScore) { this.highestRankedScore = highestRankedScore; }

    public String getHighestRankedJobTitle() { return highestRankedJobTitle; }
    public void setHighestRankedJobTitle(String highestRankedJobTitle) { this.highestRankedJobTitle = highestRankedJobTitle; }

    public String getSemanticEngineStatus() { return semanticEngineStatus; }
    public void setSemanticEngineStatus(String semanticEngineStatus) { this.semanticEngineStatus = semanticEngineStatus; }

    public boolean isGeminiConfigured() { return geminiConfigured; }
    public void setGeminiConfigured(boolean geminiConfigured) { this.geminiConfigured = geminiConfigured; }

    public List<ScreeningHistory> getRecentActivity() { return recentActivity; }
    public void setRecentActivity(List<ScreeningHistory> recentActivity) { this.recentActivity = recentActivity; }

    public List<ScreeningResultDto> getLatestTopResults() { return latestTopResults; }
    public void setLatestTopResults(List<ScreeningResultDto> latestTopResults) { this.latestTopResults = latestTopResults; }
}
