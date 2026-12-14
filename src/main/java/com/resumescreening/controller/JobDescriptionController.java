package com.resumescreening.controller;

import com.resumescreening.dto.JobDescriptionDto;
import com.resumescreening.dto.JobDescriptionRequest;
import com.resumescreening.repository.JobDescriptionRepository;
import com.resumescreening.repository.ScreeningResultRepository;
import com.resumescreening.service.JobDescriptionService;
import com.resumescreening.service.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/jobs")
public class JobDescriptionController {

    private final JobDescriptionService jobDescriptionService;
    private final JobDescriptionRepository jobDescriptionRepository;
    private final ScreeningResultRepository screeningResultRepository;
    private final CurrentUser currentUser;

    public JobDescriptionController(JobDescriptionService jobDescriptionService,
                                    JobDescriptionRepository jobDescriptionRepository,
                                    ScreeningResultRepository screeningResultRepository,
                                    CurrentUser currentUser) {
        this.jobDescriptionService = jobDescriptionService;
        this.jobDescriptionRepository = jobDescriptionRepository;
        this.screeningResultRepository = screeningResultRepository;
        this.currentUser = currentUser;
    }

    @PostMapping
    public JobDescriptionDto createJobDescription(@Valid @RequestBody JobDescriptionRequest request) {
        return jobDescriptionService.createJobDescription(request, currentUser.require());
    }

    @PostMapping("/extract-skills")
    public Map<String, List<String>> extractSkillsPreview(@RequestBody Map<String, String> payload) {
        String text = payload.getOrDefault("text", "");
        return Map.of("skills", jobDescriptionService.previewExtractedSkills(text));
    }

    @GetMapping
    public List<JobDescriptionDto> listJobDescriptions() {
        return jobDescriptionService.getAllJobDescriptions(currentUser.require().getId());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> deleteJobDescription(@PathVariable Long id) {
        Long ownerId = currentUser.require().getId();
        var job = jobDescriptionRepository.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> new IllegalArgumentException("Job description not found: " + id));
        screeningResultRepository.deleteByJobDescriptionIdAndJobDescriptionOwnerId(id, ownerId);
        jobDescriptionRepository.delete(job);
        return ResponseEntity.ok(Map.of("message", "Job description deleted"));
    }
}
