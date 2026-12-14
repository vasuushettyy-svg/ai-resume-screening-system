package com.resumescreening.controller;

import com.resumescreening.dto.CandidateDto;
import com.resumescreening.model.Candidate;
import com.resumescreening.repository.CandidateRepository;
import com.resumescreening.repository.ScreeningResultRepository;
import com.resumescreening.service.JsonUtil;
import com.resumescreening.service.ResumeParserService;
import com.resumescreening.service.CurrentUser;
import com.resumescreening.config.AppConfig;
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
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.UUID;

@RestController
@RequestMapping("/api/candidates")
public class CandidateController {

    private final CandidateRepository candidateRepository;
    private final ScreeningResultRepository screeningResultRepository;
    private final ResumeParserService resumeParserService;
    private final JsonUtil jsonUtil;
    private final CurrentUser currentUser;
    private final AppConfig appConfig;

    public CandidateController(CandidateRepository candidateRepository,
                               ScreeningResultRepository screeningResultRepository,
                               ResumeParserService resumeParserService,
                               JsonUtil jsonUtil, CurrentUser currentUser, AppConfig appConfig) {
        this.candidateRepository = candidateRepository;
        this.screeningResultRepository = screeningResultRepository;
        this.resumeParserService = resumeParserService;
        this.jsonUtil = jsonUtil;
        this.currentUser = currentUser;
        this.appConfig = appConfig;
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<List<CandidateDto>> uploadResumes(@RequestParam("files") MultipartFile[] files) throws IOException {
        if (files == null || files.length == 0) {
            throw new IllegalArgumentException("Please select at least one PDF or DOCX resume file.");
        }
        List<CandidateDto> uploaded = new ArrayList<>();
        java.util.Set<String> batchHashes = new java.util.HashSet<>();
        for (MultipartFile file : files) {
            if (!file.isEmpty()) {
                Long ownerId = currentUser.require().getId();
                String digest = sha256(file.getBytes());
                if (!batchHashes.add(digest) || candidateRepository.existsByOwnerIdAndResumeSha256(ownerId, digest))
                    throw new IllegalStateException("This resume has already been uploaded to your account.");
                Candidate parsed = resumeParserService.parseAndBuildCandidate(file);
                parsed.setOwner(currentUser.require());
                parsed.setResumeSha256(digest);
                Candidate saved = candidateRepository.save(parsed);
                uploaded.add(toDto(saved));
            }
        }
        return ResponseEntity.ok(uploaded);
    }

    @GetMapping
    public List<CandidateDto> listCandidates() {
        return candidateRepository.findAllByOwnerIdOrderByUploadedAtDesc(currentUser.require().getId())
                .stream()
                .map(this::toDto)
                .toList();
    }

    @GetMapping("/{id}")
    public CandidateDto getCandidate(@PathVariable Long id) {
        Candidate candidate = candidateRepository.findByIdAndOwnerId(id, currentUser.require().getId())
                .orElseThrow(() -> new IllegalArgumentException("Candidate not found: " + id));
        return toDto(candidate);
    }

    @GetMapping("/{id}/photo")
    public ResponseEntity<Resource> getCandidatePhoto(@PathVariable Long id) throws IOException {
        Candidate candidate = candidateRepository.findByIdAndOwnerId(id, currentUser.require().getId())
                .orElseThrow(() -> new IllegalArgumentException("Candidate not found: " + id));
        if (!candidate.isHasPhoto() || candidate.getPhotoPath() == null) {
            return ResponseEntity.notFound().build();
        }
        Path photoPath = Paths.get(candidate.getPhotoPath());
        if (!Files.exists(photoPath)) {
            return ResponseEntity.notFound().build();
        }
        Resource resource = new UrlResource(photoPath.toUri());
        String contentType = Files.probeContentType(photoPath);
        return ResponseEntity.ok()
                .contentType(contentType != null && contentType.startsWith("image/") ? MediaType.parseMediaType(contentType) : MediaType.IMAGE_PNG)
                .body(resource);
    }

    @PostMapping(value = "/{id}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public CandidateDto uploadPhoto(@PathVariable Long id, @RequestParam("file") MultipartFile file) throws IOException {
        Candidate candidate = candidateRepository.findByIdAndOwnerId(id, currentUser.require().getId())
                .orElseThrow(() -> new IllegalArgumentException("Candidate not found: " + id));
        if (file.isEmpty() || file.getSize() > 10 * 1024 * 1024)
            throw new IllegalArgumentException("Choose an image file no larger than 10 MB.");
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(file.getBytes()));
        if (image == null || !isSuitablePortrait(image))
            throw new IllegalArgumentException("Choose a portrait image at least 40 by 40 pixels with a portrait or near-square shape.");
        Path savedPath = appConfig.getPhotoPath()
                .resolve("manual_" + UUID.randomUUID() + ".png");
        Files.createDirectories(savedPath.getParent());
        ImageIO.write(image, "png", savedPath.toFile());
        deleteQuietly(candidate.getPhotoPath());
        candidate.setPhotoPath(savedPath.toString()); candidate.setHasPhoto(true);
        return toDto(candidateRepository.save(candidate));
    }

    private boolean isSuitablePortrait(BufferedImage image) {
        int width = image.getWidth(), height = image.getHeight();
        double ratio = (double) width / height;
        return width >= 40 && height >= 40 && (long) width * height <= 2_000_000L
                && ratio >= 0.5 && ratio <= 1.35;
    }

    private String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 is unavailable", e); }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> deleteCandidate(@PathVariable Long id) {
        Long ownerId = currentUser.require().getId();
        Candidate candidate = candidateRepository.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> new IllegalArgumentException("Candidate not found: " + id));
        screeningResultRepository.deleteByCandidateIdAndCandidateOwnerId(id, ownerId);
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
        boolean availablePhoto = c.isHasPhoto() && c.getPhotoPath() != null && Files.isRegularFile(Paths.get(c.getPhotoPath()));
        dto.setHasPhoto(availablePhoto);
        dto.setPhotoUrl(availablePhoto ? "/api/candidates/" + c.getId() + "/photo" : null);
        dto.setEducation(c.getEducation());
        dto.setTechnicalSkills(jsonUtil.fromJsonList(c.getSkillsJson()));
        dto.setProjects(c.getProjects());
        dto.setWorkExperience(c.getWorkExperience());
        dto.setEstimatedExperienceYears(c.getEstimatedExperienceYears());
        dto.setUploadedAt(c.getUploadedAt());
        return dto;
    }
}
