package com.resumescreening.service;

import com.resumescreening.dto.JobDescriptionDto;
import com.resumescreening.dto.JobDescriptionRequest;
import com.resumescreening.model.JobDescription;
import com.resumescreening.model.User;
import com.resumescreening.repository.JobDescriptionRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses Job Descriptions to extract required technical skills and experience expectations.
 */
@Service
public class JobDescriptionService {

    private static final Pattern EXP_PATTERN = Pattern.compile(
            "(?i)(\\d+(?:\\.\\d+)?)\\s*\\+?\\s*(?:years?|yrs?)\\s+(?:of\\s+)?experience"
    );

    private final JobDescriptionRepository jobDescriptionRepository;
    private final SkillDictionary skillDictionary;
    private final JsonUtil jsonUtil;

    public JobDescriptionService(JobDescriptionRepository jobDescriptionRepository,
                                 SkillDictionary skillDictionary,
                                 JsonUtil jsonUtil) {
        this.jobDescriptionRepository = jobDescriptionRepository;
        this.skillDictionary = skillDictionary;
        this.jsonUtil = jsonUtil;
    }

    public JobDescriptionDto createJobDescription(JobDescriptionRequest request, User owner) {
        List<String> extractedSkills = skillDictionary.extractSkills(
                request.getTitle() + " " + request.getDescriptionText()
        );
        double requiredYears = extractRequiredExperienceYears(request.getDescriptionText());

        JobDescription jd = new JobDescription();
        jd.setOwner(owner);
        jd.setTitle(request.getTitle().trim());
        jd.setDescriptionText(request.getDescriptionText().trim());
        jd.setExtractedSkillsJson(jsonUtil.toJson(extractedSkills));
        jd.setRequiredExperienceYears(requiredYears);

        JobDescription saved = jobDescriptionRepository.save(jd);
        return toDto(saved);
    }

    public List<String> previewExtractedSkills(String text) {
        return skillDictionary.extractSkills(text);
    }

    public List<JobDescriptionDto> getAllJobDescriptions(Long ownerId) {
        return jobDescriptionRepository.findAllByOwnerIdOrderByCreatedAtDesc(ownerId)
                .stream()
                .map(this::toDto)
                .toList();
    }

    public JobDescription getEntity(Long id) {
        return jobDescriptionRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Job description not found: " + id));
    }

    public JobDescriptionDto toDto(JobDescription jd) {
        JobDescriptionDto dto = new JobDescriptionDto();
        dto.setId(jd.getId());
        dto.setTitle(jd.getTitle());
        dto.setDescriptionText(jd.getDescriptionText());
        dto.setExtractedSkills(jsonUtil.fromJsonList(jd.getExtractedSkillsJson()));
        dto.setRequiredExperienceYears(jd.getRequiredExperienceYears());
        dto.setCreatedAt(jd.getCreatedAt());
        return dto;
    }

    private double extractRequiredExperienceYears(String text) {
        if (text == null) return 0.0;
        Matcher m = EXP_PATTERN.matcher(text);
        double max = 0.0;
        while (m.find()) {
            try {
                max = Math.max(max, Double.parseDouble(m.group(1)));
            } catch (NumberFormatException ignored) {}
        }
        return max;
    }
}
