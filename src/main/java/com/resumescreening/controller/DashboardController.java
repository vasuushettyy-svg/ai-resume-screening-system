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
import com.resumescreening.service.CurrentUser;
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
    private final CurrentUser currentUser;

    public DashboardController(CandidateRepository candidateRepository,
                               JobDescriptionRepository jobDescriptionRepository,
                               ScreeningResultRepository screeningResultRepository,
                               ScreeningHistoryRepository screeningHistoryRepository,
                               ScreeningService screeningService,
                               SemanticSimilarityService semanticSimilarityService,
                               GeminiChatbotService geminiChatbotService, CurrentUser currentUser) {
        this.candidateRepository = candidateRepository;
        this.jobDescriptionRepository = jobDescriptionRepository;
        this.screeningResultRepository = screeningResultRepository;
        this.screeningHistoryRepository = screeningHistoryRepository;
        this.screeningService = screeningService;
        this.semanticSimilarityService = semanticSimilarityService;
        this.geminiChatbotService = geminiChatbotService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public DashboardSummaryDto getDashboardSummary() {
        Long ownerId = currentUser.require().getId();
        DashboardSummaryDto dto = new DashboardSummaryDto();
        dto.setTotalResumesUploaded(candidateRepository.findAllByOwnerIdOrderByUploadedAtDesc(ownerId).size());
        dto.setTotalCandidatesScreened(screeningResultRepository.countByCandidateOwnerIdAndJobDescriptionOwnerId(ownerId, ownerId));
        dto.setTotalJobDescriptions(jobDescriptionRepository.findAllByOwnerIdOrderByCreatedAtDesc(ownerId).size());
        dto.setSemanticEngineStatus(semanticSimilarityService.getEngineStatus());
        dto.setGeminiConfigured(geminiChatbotService.isApiKeyConfigured());

        List<ScreeningHistory> recent = screeningHistoryRepository.findTop10ByOwnerIdOrderByCreatedAtDesc(ownerId);
        dto.setRecentActivity(recent);

        Optional<ScreeningResult> topOpt = screeningResultRepository.findTopByCandidateOwnerIdAndJobDescriptionOwnerIdOrderByOverallScoreDescScreenedAtDesc(ownerId, ownerId);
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
            dto.setLatestTopResults(screeningService.getResultsForJob(latestJobId, ownerId));
        } else {
            dto.setLatestTopResults(Collections.emptyList());
        }

        return dto;
    }
}
