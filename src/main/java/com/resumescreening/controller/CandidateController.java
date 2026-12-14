package com.resumescreening.controller;

import com.resumescreening.dto.CandidateDto;
import com.resumescreening.model.Candidate;
import com.resumescreening.repository.CandidateRepository;
import com.resumescreening.repository.ScreeningResultRepository;
import com.resumescreening.service.JsonUtil;
import com.resumescreening.service.ResumeParserService;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/candidates")
public class CandidateController {

    private final CandidateRepository candidateRepository;
    private final ScreeningResultRepository screeningResultRepository;
    private final ResumeParserService resumeParserService;
    private final JsonUtil jsonUtil;

    public CandidateController(CandidateRepository candidateRepository,
                               ScreeningResultRepository screeningResultRepository,
                               ResumeParserService resumeParserService,
                               JsonUtil jsonUtil) {
        this.candidateRepository = candidateRepository;
        this.screeningResultRepository = screeningResultRepository;
        this.resumeParserService = resumeParserService;
        this.jsonUtil = jsonUtil;
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<List<CandidateDto>> uploadResumes(@RequestParam("files") MultipartFile[] files) throws IOException {
        if (files == null || files.length == 0) {
            throw new IllegalArgumentException("Please select at least one PDF or DOCX resume file.");
        }
        List<CandidateDto> uploaded = new ArrayList<>();
        for (MultipartFile file : files) {
            if (!file.isEmpty()) {
                Candidate parsed = resumeParserService.parseAndBuildCandidate(file);
                Candidate saved = candidateRepository.save(parsed);
                uploaded.add(toDto(saved));
            }
        }
        return ResponseEntity.ok(uploaded);
    }

    @GetMapping
    public List<CandidateDto> listCandidates() {
        return candidateRepository.findAllByOrderByUploadedAtDesc()
                .stream()
                .map(this::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    public CandidateDto getCandidate(@PathVariable Long id) {
        Candidate candidate = candidateRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Candidate not found: " + id));
        return toDto(candidate);
    }

    @GetMapping("/{id}/photo")
    public ResponseEntity<Resource> getCandidatePhoto(@PathVariable Long id) throws IOException {
        Candidate candidate = candidateRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Candidate not found: " + id));
        if (!candidate.isHasPhoto() || candidate.getPhotoPath() == null) {
            return ResponseEntity.notFound().build();
        }
        Path photoPath = Paths.get(candidate.getPhotoPath());
        if (!Files.exists(photoPath)) {
            return ResponseEntity.notFound().build();
        }
        Resource resource = new UrlResource(photoPath.toUri());
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .body(resource);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> deleteCandidate(@PathVariable Long id) {
        Candidate candidate = candidateRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Candidate not found: " + id));
        screeningResultRepository.deleteByCandidateId(id);
        deleteQuietly(candidate.getFilePath());
        deleteQuietly(candidate.getPhotoPath());
        candidateRepository.delete(candidate);
        return ResponseEntity.ok(Map.of("message", "Candidate deleted successfully"));
    }

    private void deleteQuietly(String pathStr) {
        if (pathStr == null || pathStr.isBlank()) return;
        try {
            Files.deleteIfExists(Paths.get(pathStr));
        } catch (IOException ignored) {}
    }

    private CandidateDto toDto(Candidate c) {
        CandidateDto dto = new CandidateDto();
        dto.setId(c.getId());
        dto.setFullName(c.getFullName());
        dto.setOriginalFileName(c.getOriginalFileName());
        dto.setFileType(c.getFileType());
        dto.setHasPhoto(c.isHasPhoto());
        dto.setPhotoUrl(c.isHasPhoto() ? "/api/candidates/" + c.getId() + "/photo" : null);
        dto.setEducation(c.getEducation());
        dto.setTechnicalSkills(jsonUtil.fromJsonList(c.getSkillsJson()));
        dto.setProjects(c.getProjects());
        dto.setWorkExperience(c.getWorkExperience());
        dto.setEstimatedExperienceYears(c.getEstimatedExperienceYears());
        dto.setUploadedAt(c.getUploadedAt());
        return dto;
    }
}
