package com.resumescreening.controller;

import com.resumescreening.dto.CandidateDto;
import com.resumescreening.model.Candidate;
import com.resumescreening.repository.CandidateRepository;
import com.resumescreening.repository.ScreeningResultRepository;
import com.resumescreening.service.JsonUtil;
import com.resumescreening.service.ResumeParserService;
import com.resumescreening.service.CurrentUser;
import com.resumescreening.storage.ObjectStorageService;
import com.resumescreening.storage.StorageBuckets;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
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
    private static final Logger log = LoggerFactory.getLogger(CandidateController.class);

    private final CandidateRepository candidateRepository;
    private final ScreeningResultRepository screeningResultRepository;
    private final ResumeParserService resumeParserService;
    private final JsonUtil jsonUtil;
    private final CurrentUser currentUser;
    private final ObjectStorageService objectStorage;

    public CandidateController(CandidateRepository candidateRepository,
                               ScreeningResultRepository screeningResultRepository,
                               ResumeParserService resumeParserService,
                               JsonUtil jsonUtil, CurrentUser currentUser, ObjectStorageService objectStorage) {
        this.candidateRepository = candidateRepository;
        this.screeningResultRepository = screeningResultRepository;
        this.resumeParserService = resumeParserService;
        this.jsonUtil = jsonUtil;
        this.currentUser = currentUser;
        this.objectStorage = objectStorage;
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<List<CandidateDto>> uploadResumes(@RequestParam("files") MultipartFile[] files) throws IOException {
        if (files == null || files.length == 0) {
            throw new IllegalArgumentException("Please select at least one PDF or DOCX resume file.");
        }
        List<CandidateDto> uploaded = new ArrayList<>();
        java.util.Set<String> batchHashes = new java.util.HashSet<>();
        var owner = currentUser.require();
        for (MultipartFile file : files) {
            if (!file.isEmpty()) {
                Long ownerId = owner.getId();
                String digest = sha256(file.getBytes());
                if (!batchHashes.add(digest) || candidateRepository.existsByOwnerIdAndResumeSha256(ownerId, digest))
                    throw new IllegalStateException("This resume has already been uploaded to your account.");
                Candidate parsed = resumeParserService.parseAndBuildCandidate(file, ownerId);
                parsed.setOwner(owner);
                parsed.setResumeSha256(digest);
                Candidate saved;
                try {
                    saved = candidateRepository.save(parsed);
                } catch (RuntimeException e) {
                    deleteQuietly(StorageBuckets.RESUMES, parsed.getFilePath());
                    deleteQuietly(StorageBuckets.CANDIDATE_PHOTOS, parsed.getPhotoPath());
                    throw e;
                }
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
    public ResponseEntity<byte[]> getCandidatePhoto(@PathVariable Long id) throws IOException {
        Candidate candidate = candidateRepository.findByIdAndOwnerId(id, currentUser.require().getId())
                .orElseThrow(() -> new IllegalArgumentException("Candidate not found: " + id));
        if (!candidate.isHasPhoto() || candidate.getPhotoPath() == null) {
            return ResponseEntity.notFound().build();
        }
        if (!objectStorage.exists(StorageBuckets.CANDIDATE_PHOTOS, candidate.getPhotoPath())) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .body(objectStorage.read(StorageBuckets.CANDIDATE_PHOTOS, candidate.getPhotoPath()));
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
        String key = "users/" + currentUser.require().getId() + "/candidates/" + id + "/manual-" + UUID.randomUUID() + ".png";
        byte[] png;
        try (var out = new java.io.ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            png = out.toByteArray();
        }
        String newReference = objectStorage.store(StorageBuckets.CANDIDATE_PHOTOS, key, png, "image/png");
        String oldReference = candidate.getPhotoPath();
        candidate.setPhotoPath(newReference);
        candidate.setHasPhoto(true);
        Candidate saved;
        try {
            saved = candidateRepository.save(candidate);
        } catch (RuntimeException e) {
            deleteQuietly(StorageBuckets.CANDIDATE_PHOTOS, newReference);
            throw e;
        }
        if (oldReference != null) deleteQuietly(StorageBuckets.CANDIDATE_PHOTOS, oldReference);
        return toDto(saved);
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
        String resumeReference = candidate.getFilePath();
        String photoReference = candidate.getPhotoPath();
        candidateRepository.delete(candidate);
        deleteQuietly(StorageBuckets.RESUMES, resumeReference);
        deleteQuietly(StorageBuckets.CANDIDATE_PHOTOS, photoReference);
        return ResponseEntity.ok(Map.of("message", "Candidate deleted successfully"));
    }

    private void deleteQuietly(String bucket, String reference) {
        if (reference == null || reference.isBlank()) return;
        try {
            objectStorage.delete(bucket, reference);
        } catch (IOException | RuntimeException e) {
            log.warn("Could not clean up stored object in bucket {} for reference {}", bucket, reference, e);
        }
    }

    private CandidateDto toDto(Candidate c) {
        CandidateDto dto = new CandidateDto();
        dto.setId(c.getId());
        dto.setFullName(c.getFullName());
        dto.setOriginalFileName(c.getOriginalFileName());
        dto.setFileType(c.getFileType());
        boolean availablePhoto = c.isHasPhoto() && c.getPhotoPath() != null
                && objectStorage.exists(StorageBuckets.CANDIDATE_PHOTOS, c.getPhotoPath());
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
