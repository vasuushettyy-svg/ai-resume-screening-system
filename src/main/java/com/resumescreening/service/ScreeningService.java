package com.resumescreening.service;

import com.resumescreening.dto.ScreeningResultDto;
import com.resumescreening.model.Candidate;
import com.resumescreening.model.JobDescription;
import com.resumescreening.model.ScreeningHistory;
import com.resumescreening.model.ScreeningResult;
import com.resumescreening.repository.CandidateRepository;
import com.resumescreening.repository.JobDescriptionRepository;
import com.resumescreening.repository.ScreeningHistoryRepository;
import com.resumescreening.repository.ScreeningResultRepository;
import com.resumescreening.storage.ObjectStorageService;
import com.resumescreening.storage.StorageBuckets;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Orchestrates transparent AI-based resume screening against a job description.
 * Combines Skill Matching, OpenNLP TF-IDF Cosine Similarity, ONNX Semantic Similarity,
 * Project & Experience Relevance, and Weka ML Relevance Scoring.
 * Never uses sensitive personal attributes or profile photographs for scoring.
 */
@Service
public class ScreeningService {

    private final CandidateRepository candidateRepository;
    private final JobDescriptionRepository jobDescriptionRepository;
    private final ScreeningResultRepository screeningResultRepository;
    private final ScreeningHistoryRepository screeningHistoryRepository;
    private final NlpFeatureService nlpFeatureService;
    private final SemanticSimilarityService semanticSimilarityService;
    private final WekaScoringService wekaScoringService;
    private final JsonUtil jsonUtil;
    private final ObjectStorageService objectStorage;

    public ScreeningService(CandidateRepository candidateRepository,
                            JobDescriptionRepository jobDescriptionRepository,
                            ScreeningResultRepository screeningResultRepository,
                            ScreeningHistoryRepository screeningHistoryRepository,
                            NlpFeatureService nlpFeatureService,
                            SemanticSimilarityService semanticSimilarityService,
                            WekaScoringService wekaScoringService,
                            JsonUtil jsonUtil,
                            ObjectStorageService objectStorage) {
        this.candidateRepository = candidateRepository;
        this.jobDescriptionRepository = jobDescriptionRepository;
        this.screeningResultRepository = screeningResultRepository;
        this.screeningHistoryRepository = screeningHistoryRepository;
        this.nlpFeatureService = nlpFeatureService;
        this.semanticSimilarityService = semanticSimilarityService;
        this.wekaScoringService = wekaScoringService;
        this.jsonUtil = jsonUtil;
        this.objectStorage = objectStorage;
    }

    @Transactional
    public List<ScreeningResultDto> runScreening(Long jobDescriptionId, List<Long> candidateIds, Long ownerId) {
        JobDescription jd = jobDescriptionRepository.findByIdAndOwnerId(jobDescriptionId, ownerId)
                .orElseThrow(() -> new IllegalArgumentException("Job description not found: " + jobDescriptionId));

        List<Candidate> candidates = (candidateIds == null || candidateIds.isEmpty())
                ? candidateRepository.findAllByOwnerIdOrderByUploadedAtDesc(ownerId)
                : candidateIds.stream().distinct()
                    .map(id -> candidateRepository.findByIdAndOwnerId(id, ownerId)
                            .orElseThrow(() -> new IllegalArgumentException("Candidate not found: " + id)))
                    .toList();

        if (candidates.isEmpty()) {
            throw new IllegalStateException("No resumes uploaded to screen. Please upload at least one PDF or DOCX resume.");
        }

        // Clear previous results for this JD so ranking stays clean and consistent
        screeningResultRepository.deleteByJobDescriptionIdAndJobDescriptionOwnerId(jobDescriptionId, ownerId);

        List<String> corpus = candidates.stream()
                .map(Candidate::getRawText)
                .filter(Objects::nonNull)
                .toList();

        List<String> jdSkills = jsonUtil.fromJsonList(jd.getExtractedSkillsJson());
        String jdFullText = jd.getTitle() + ". " + jd.getDescriptionText();

        List<ScreeningResult> results = new ArrayList<>();
        for (Candidate candidate : candidates) {
            ScreeningResult result = evaluateCandidate(jd, jdFullText, jdSkills, candidate, corpus);
            results.add(result);
        }

        // Rank descending by overallScore, then skillMatchScore
        results.sort(Comparator.comparingDouble(ScreeningResult::getOverallScore).reversed()
                .thenComparing(Comparator.comparingDouble(ScreeningResult::getSkillMatchScore).reversed()));

        for (int i = 0; i < results.size(); i++) {
            results.get(i).setRankPosition(i + 1);
        }

        List<ScreeningResult> saved = screeningResultRepository.saveAll(results);

        // Save screening history record
        ScreeningResult top = saved.get(0);
        ScreeningHistory history = new ScreeningHistory();
        history.setJobDescriptionId(jd.getId());
        history.setOwner(jd.getOwner());
        history.setJobTitle(jd.getTitle());
        history.setTotalCandidatesScreened(saved.size());
        history.setTopCandidateName(top.getCandidate().getFullName());
        history.setTopScore(top.getOverallScore());
        history.setSummary(String.format("Screened %d candidate(s) for '%s'. Top match: %s (%.1f/100).",
                saved.size(), jd.getTitle(), top.getCandidate().getFullName(), top.getOverallScore()));
        screeningHistoryRepository.save(history);

        return saved.stream().map(this::toDto).toList();
    }

    public List<ScreeningResultDto> getResultsForJob(Long jobDescriptionId, Long ownerId) {
        if (jobDescriptionRepository.findByIdAndOwnerId(jobDescriptionId, ownerId).isEmpty())
            throw new IllegalArgumentException("Job description not found: " + jobDescriptionId);
        return screeningResultRepository.findByJobDescriptionIdAndJobDescriptionOwnerIdAndCandidateOwnerIdOrderByRankPositionAsc(jobDescriptionId, ownerId, ownerId)
                .stream()
                .map(this::toDto)
                .toList();
    }

    private ScreeningResult evaluateCandidate(JobDescription jd,
                                              String jdFullText,
                                              List<String> jdSkills,
                                              Candidate candidate,
                                              List<String> corpus) {
        List<String> candidateSkills = jsonUtil.fromJsonList(candidate.getSkillsJson());
        Set<String> candidateSkillSet = new LinkedHashSet<>(candidateSkills);

        List<String> matchedSkills = new ArrayList<>();
        List<String> missingSkills = new ArrayList<>();
        for (String reqSkill : jdSkills) {
            if (candidateSkillSet.contains(reqSkill)) {
                matchedSkills.add(reqSkill);
            } else {
                missingSkills.add(reqSkill);
            }
        }

        double skillRatio = jdSkills.isEmpty()
                ? (candidateSkills.isEmpty() ? 0.3 : 0.7)
                : (double) matchedSkills.size() / jdSkills.size();

        double tfidfSim = nlpFeatureService.computeTfidfCosineSimilarity(
                jdFullText, Objects.requireNonNullElse(candidate.getRawText(), ""), corpus);

        double semanticSim = semanticSimilarityService.computeSimilarity(
                jdFullText, buildSemanticSummary(candidate));

        String projectText = isMeaningfulSection(candidate.getProjects())
                ? candidate.getProjects()
                : candidate.getRawText();
        double projectSim = computeSectionRelevance(jdFullText, projectText, jdSkills);

        String expText = isMeaningfulSection(candidate.getWorkExperience())
                ? candidate.getWorkExperience()
                : candidate.getRawText();
        double expTextSim = computeSectionRelevance(jdFullText, expText, jdSkills);
        double expYearsRatio = computeExperienceYearsAlignment(
                jd.getRequiredExperienceYears(), candidate.getEstimatedExperienceYears());
        double experienceRelevance = (0.65 * expTextSim) + (0.35 * expYearsRatio);

        double wekaScore = wekaScoringService.predictRelevanceScore(
                skillRatio, tfidfSim, semanticSim, projectSim, experienceRelevance);

        double skillScore = round1(skillRatio * 100.0);
        double tfidfScore = round1(tfidfSim * 100.0);
        double semanticScore = round1(semanticSim * 100.0);
        double projectScore = round1(projectSim * 100.0);
        double experienceScore = round1(experienceRelevance * 100.0);

        // Transparent weighted formula combining extracted metrics + Weka ML relevance
        double overall = round1(
                0.30 * skillScore
                + 0.22 * semanticScore
                + 0.13 * tfidfScore
                + 0.15 * projectScore
                + 0.10 * experienceScore
                + 0.10 * wekaScore
        );

        String explanation = buildExplanation(
                candidate, jd, overall, skillScore, tfidfScore, semanticScore,
                projectScore, experienceScore, wekaScore, matchedSkills, missingSkills
        );

        ScreeningResult sr = new ScreeningResult();
        sr.setJobDescription(jd);
        sr.setCandidate(candidate);
        sr.setOverallScore(overall);
        sr.setSkillMatchScore(skillScore);
        sr.setTfidfScore(tfidfScore);
        sr.setSemanticScore(semanticScore);
        sr.setProjectRelevanceScore(projectScore);
        sr.setExperienceRelevanceScore(experienceScore);
        sr.setWekaScore(wekaScore);
        sr.setMatchedSkillsJson(jsonUtil.toJson(matchedSkills));
        sr.setMissingSkillsJson(jsonUtil.toJson(missingSkills));
        sr.setExplanation(explanation);
        sr.setSemanticMethod(semanticSimilarityService.getEngineStatus());
        sr.setScreenedAt(LocalDateTime.now());
        return sr;
    }

    private double computeSectionRelevance(String jdFullText, String sectionText, List<String> jdSkills) {
        if (sectionText == null || sectionText.isBlank()) {
            return 0.0;
        }
        double sem = semanticSimilarityService.computeSimilarity(jdFullText, sectionText);
        if (jdSkills.isEmpty()) {
            return sem;
        }
        String lowerSection = sectionText.toLowerCase(Locale.ROOT);
        long hits = jdSkills.stream()
                .filter(s -> lowerSection.contains(s.toLowerCase(Locale.ROOT)))
                .count();
        double kwOverlap = (double) hits / jdSkills.size();
        return Math.max(0.0, Math.min(1.0, 0.65 * sem + 0.35 * kwOverlap));
    }

    private double computeExperienceYearsAlignment(double requiredYears, double candidateYears) {
        if (requiredYears <= 0.0) {
            return candidateYears > 0 ? Math.min(1.0, 0.6 + candidateYears * 0.1) : 0.5;
        }
        if (candidateYears >= requiredYears) {
            return 1.0;
        }
        return Math.max(0.15, candidateYears / requiredYears);
    }

    private boolean isMeaningfulSection(String text) {
        return text != null && !text.isBlank() && !text.startsWith("Not explicitly specified");
    }

    private String buildSemanticSummary(Candidate c) {
        StringBuilder sb = new StringBuilder();
        List<String> skills = jsonUtil.fromJsonList(c.getSkillsJson());
        if (!skills.isEmpty()) {
            sb.append("Technical Skills: ").append(String.join(", ", skills)).append(". ");
        }
        if (isMeaningfulSection(c.getProjects())) {
            sb.append("Projects: ").append(c.getProjects()).append(" ");
        }
        if (isMeaningfulSection(c.getWorkExperience())) {
            sb.append("Experience: ").append(c.getWorkExperience()).append(" ");
        }
        if (sb.length() < 120 && c.getRawText() != null) {
            sb.append(c.getRawText());
        }
        return sb.toString();
    }

    private String buildExplanation(Candidate candidate,
                                    JobDescription jd,
                                    double overall,
                                    double skillScore,
                                    double tfidfScore,
                                    double semanticScore,
                                    double projectScore,
                                    double experienceScore,
                                    double wekaScore,
                                    List<String> matched,
                                    List<String> missing) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Overall Relevance Score: %.1f/100 for '%s'. ", overall, jd.getTitle()));
        if (!matched.isEmpty()) {
            sb.append("Matched ").append(matched.size()).append(" required skill(s): ")
              .append(String.join(", ", matched)).append(". ");
        } else {
            sb.append("No direct matches found against extracted JD skills. ");
        }
        if (!missing.isEmpty()) {
            sb.append("Missing skill(s): ").append(String.join(", ", missing)).append(". ");
        } else {
            sb.append("Covers all extracted JD skills. ");
        }
        sb.append(String.format(
                "Component breakdown — Skill Match (30%%): %.1f, Semantic Embedding (22%%): %.1f, "
                + "Project Relevance (15%%): %.1f, TF-IDF Cosine (13%%): %.1f, "
                + "Experience Alignment (10%%): %.1f (est. %.1f yrs vs %.1f yrs requested), "
                + "Weka RandomForest ML (10%%): %.1f. ",
                skillScore, semanticScore, projectScore, tfidfScore,
                experienceScore, candidate.getEstimatedExperienceYears(), jd.getRequiredExperienceYears(),
                wekaScore));
        sb.append("Decision-support indicator only; final hiring decisions must be made by human reviewers.");
        return sb.toString();
    }

    public ScreeningResultDto toDto(ScreeningResult sr) {
        Candidate c = sr.getCandidate();
        JobDescription jd = sr.getJobDescription();

        ScreeningResultDto dto = new ScreeningResultDto();
        dto.setId(sr.getId());
        dto.setJobDescriptionId(jd.getId());
        dto.setJobTitle(jd.getTitle());
        dto.setCandidateId(c.getId());
        dto.setCandidateName(c.getFullName());
        boolean photoAvailable = c.isHasPhoto() && c.getPhotoPath() != null
                && objectStorage.exists(StorageBuckets.CANDIDATE_PHOTOS, c.getPhotoPath());
        dto.setHasPhoto(photoAvailable);
        dto.setPhotoUrl(photoAvailable ? "/api/candidates/" + c.getId() + "/photo" : null);
        dto.setEducation(c.getEducation());
        dto.setCandidateSkills(jsonUtil.fromJsonList(c.getSkillsJson()));
        dto.setProjects(c.getProjects());
        dto.setWorkExperience(c.getWorkExperience());
        dto.setEstimatedExperienceYears(c.getEstimatedExperienceYears());
        dto.setRankPosition(sr.getRankPosition());
        dto.setOverallScore(sr.getOverallScore());
        dto.setSkillMatchScore(sr.getSkillMatchScore());
        dto.setTfidfScore(sr.getTfidfScore());
        dto.setSemanticScore(sr.getSemanticScore());
        dto.setProjectRelevanceScore(sr.getProjectRelevanceScore());
        dto.setExperienceRelevanceScore(sr.getExperienceRelevanceScore());
        dto.setWekaScore(sr.getWekaScore());
        dto.setMatchedSkills(jsonUtil.fromJsonList(sr.getMatchedSkillsJson()));
        dto.setMissingSkills(jsonUtil.fromJsonList(sr.getMissingSkillsJson()));
        dto.setExplanation(sr.getExplanation());
        dto.setSemanticMethod(sr.getSemanticMethod());
        dto.setScreenedAt(sr.getScreenedAt());
        return dto;
    }

    private double round1(double val) {
        return Math.round(val * 10.0) / 10.0;
    }
}
