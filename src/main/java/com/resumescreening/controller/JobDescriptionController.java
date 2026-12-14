package com.resumescreening.controller;

import com.resumescreening.dto.JobDescriptionDto;
import com.resumescreening.dto.JobDescriptionRequest;
import com.resumescreening.repository.JobDescriptionRepository;
import com.resumescreening.repository.ScreeningResultRepository;
import com.resumescreening.service.JobDescriptionService;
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

    public JobDescriptionController(JobDescriptionService jobDescriptionService,
                                    JobDescriptionRepository jobDescriptionRepository,
                                    ScreeningResultRepository screeningResultRepository) {
        this.jobDescriptionService = jobDescriptionService;
        this.jobDescriptionRepository = jobDescriptionRepository;
        this.screeningResultRepository = screeningResultRepository;
    }

    @PostMapping
    public JobDescriptionDto createJobDescription(@Valid @RequestBody JobDescriptionRequest request) {
        return jobDescriptionService.createJobDescription(request);
    }

    @PostMapping("/extract-skills")
    public Map<String, List<String>> extractSkillsPreview(@RequestBody Map<String, String> payload) {
        String text = payload.getOrDefault("text", "");
        return Map.of("skills", jobDescriptionService.previewExtractedSkills(text));
    }

    @GetMapping
    public List<JobDescriptionDto> listJobDescriptions() {
        return jobDescriptionService.getAllJobDescriptions();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> deleteJobDescription(@PathVariable Long id) {
        screeningResultRepository.deleteByJobDescriptionId(id);
        jobDescriptionRepository.deleteById(id);
        return ResponseEntity.ok(Map.of("message", "Job description deleted"));
    }
}
