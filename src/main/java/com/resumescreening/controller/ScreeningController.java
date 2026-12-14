package com.resumescreening.controller;

import com.resumescreening.dto.ScreeningResultDto;
import com.resumescreening.dto.ScreeningRunRequest;
import com.resumescreening.model.ScreeningHistory;
import com.resumescreening.repository.ScreeningHistoryRepository;
import com.resumescreening.service.CsvExportService;
import com.resumescreening.service.ScreeningService;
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

    public ScreeningController(ScreeningService screeningService,
                               ScreeningHistoryRepository screeningHistoryRepository,
                               CsvExportService csvExportService) {
        this.screeningService = screeningService;
        this.screeningHistoryRepository = screeningHistoryRepository;
        this.csvExportService = csvExportService;
    }

    @PostMapping("/run")
    public List<ScreeningResultDto> runScreening(@Valid @RequestBody ScreeningRunRequest request) {
        return screeningService.runScreening(request.getJobDescriptionId(), request.getCandidateIds());
    }

    @GetMapping("/results/{jobId}")
    public List<ScreeningResultDto> getResultsForJob(@PathVariable Long jobId) {
        return screeningService.getResultsForJob(jobId);
    }

    @GetMapping("/history")
    public List<ScreeningHistory> getScreeningHistory() {
        return screeningHistoryRepository.findTop10ByOrderByCreatedAtDesc();
    }

    @GetMapping("/export/{jobId}")
    public ResponseEntity<byte[]> exportCsv(@PathVariable Long jobId) {
        List<ScreeningResultDto> results = screeningService.getResultsForJob(jobId);
        String csv = csvExportService.exportScreeningResultsToCsv(results);
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"screening_results_job_" + jobId + ".csv\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(bytes);
    }
}
