package com.resumescreening.controller;

import com.resumescreening.dto.ScreeningResultDto;
import com.resumescreening.dto.ScreeningRunRequest;
import com.resumescreening.model.ScreeningHistory;
import com.resumescreening.repository.ScreeningHistoryRepository;
import com.resumescreening.service.CsvExportService;
import com.resumescreening.service.ScreeningService;
import com.resumescreening.service.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/screening")
public class ScreeningController {

    private final ScreeningService screeningService;
    private final ScreeningHistoryRepository screeningHistoryRepository;
    private final CsvExportService csvExportService;
    private final CurrentUser currentUser;

    public ScreeningController(ScreeningService screeningService,
                               ScreeningHistoryRepository screeningHistoryRepository,
                               CsvExportService csvExportService, CurrentUser currentUser) {
        this.screeningService = screeningService;
        this.screeningHistoryRepository = screeningHistoryRepository;
        this.csvExportService = csvExportService;
        this.currentUser = currentUser;
    }

    @PostMapping("/run")
    public List<ScreeningResultDto> runScreening(@Valid @RequestBody ScreeningRunRequest request) {
        return screeningService.runScreening(request.getJobDescriptionId(), request.getCandidateIds(), currentUser.require().getId());
    }

    @GetMapping("/results/{jobId}")
    public List<ScreeningResultDto> getResultsForJob(@PathVariable Long jobId) {
        return screeningService.getResultsForJob(jobId, currentUser.require().getId());
    }

    @GetMapping("/history")
    public List<ScreeningHistory> getScreeningHistory() {
        return screeningHistoryRepository.findTop10ByOwnerIdOrderByCreatedAtDesc(currentUser.require().getId());
    }

    @GetMapping("/export/{jobId}")
    public ResponseEntity<byte[]> exportCsv(@PathVariable Long jobId) {
        List<ScreeningResultDto> results = screeningService.getResultsForJob(jobId, currentUser.require().getId());
        String csv = csvExportService.exportScreeningResultsToCsv(results);
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"screening_results_job_" + jobId + ".csv\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(bytes);
    }
}
