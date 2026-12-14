package com.resumescreening.controller;

import com.resumescreening.dto.DashboardSummaryDto;
import com.resumescreening.dto.ScreeningResultDto;
import com.resumescreening.model.ScreeningHistory;
import com.resumescreening.model.ScreeningResult;
import com.resumescreening.repository.CandidateRepository;
import com.resumescreening.repository.JobDescriptionRepository;
import com.resumescreening.repository.ScreeningHistoryRepository;
import com.resumescreening.repository.ScreeningResultRepository;
import com.resumescreening.service.GeminiChatbotService;
import com.resumescreening.service.ScreeningService;
import com.resumescreening.service.SemanticSimilarityService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final CandidateRepository candidateRepository;
    private final JobDescriptionRepository jobDescriptionRepository;
    private final ScreeningResultRepository screeningResultRepository;
    private final ScreeningHistoryRepository screeningHistoryRepository;
    private final ScreeningService screeningService;
    private final SemanticSimilarityService semanticSimilarityService;
    private final GeminiChatbotService geminiChatbotService;

    public DashboardController(CandidateRepository candidateRepository,
                               JobDescriptionRepository jobDescriptionRepository,
                               ScreeningResultRepository screeningResultRepository,
                               ScreeningHistoryRepository screeningHistoryRepository,
                               ScreeningService screeningService,
                               SemanticSimilarityService semanticSimilarityService,
                               GeminiChatbotService geminiChatbotService) {
        this.candidateRepository = candidateRepository;
        this.jobDescriptionRepository = jobDescriptionRepository;
        this.screeningResultRepository = screeningResultRepository;
        this.screeningHistoryRepository = screeningHistoryRepository;
        this.screeningService = screeningService;
        this.semanticSimilarityService = semanticSimilarityService;
        this.geminiChatbotService = geminiChatbotService;
    }

    @GetMapping
    public DashboardSummaryDto getDashboardSummary() {
        DashboardSummaryDto dto = new DashboardSummaryDto();
        dto.setTotalResumesUploaded(candidateRepository.count());
        dto.setTotalCandidatesScreened(screeningResultRepository.count());
        dto.setTotalJobDescriptions(jobDescriptionRepository.count());
        dto.setSemanticEngineStatus(semanticSimilarityService.getEngineStatus());
        dto.setGeminiConfigured(geminiChatbotService.isApiKeyConfigured());

        List<ScreeningHistory> recent = screeningHistoryRepository.findTop10ByOrderByCreatedAtDesc();
        dto.setRecentActivity(recent);

        Optional<ScreeningResult> topOpt = screeningResultRepository.findTopByOrderByOverallScoreDescScreenedAtDesc();
        if (topOpt.isPresent()) {
            ScreeningResult top = topOpt.get();
            dto.setHighestRankedCandidateName(top.getCandidate().getFullName());
            dto.setHighestRankedScore(top.getOverallScore());
            dto.setHighestRankedJobTitle(top.getJobDescription().getTitle());
        } else {
            dto.setHighestRankedCandidateName("N/A");
            dto.setHighestRankedScore(0.0);
            dto.setHighestRankedJobTitle("No screening run yet");
        }

        if (!recent.isEmpty()) {
            Long latestJobId = recent.get(0).getJobDescriptionId();
            dto.setLatestTopResults(screeningService.getResultsForJob(latestJobId));
        } else {
            dto.setLatestTopResults(Collections.emptyList());
        }

        return dto;
    }
}
