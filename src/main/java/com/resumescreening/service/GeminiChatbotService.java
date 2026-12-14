package com.resumescreening.service;

import com.google.genai.Client;
import com.google.genai.types.Content;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.Part;
import com.resumescreening.dto.ChatResponse;
import com.resumescreening.model.Candidate;
import com.resumescreening.model.JobDescription;
import com.resumescreening.model.ScreeningResult;
import com.resumescreening.repository.CandidateRepository;
import com.resumescreening.repository.JobDescriptionRepository;
import com.resumescreening.repository.ScreeningResultRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Offline-first Candidate Query Assistant grounded strictly on uploaded resumes
 * and SQLite screening results. Answers core recruiter queries directly from SQLite
 * without requiring an external API key, and optionally delegates open-ended queries
 * to the Google Gemini API only when GOOGLE_API_KEY is explicitly configured.
 */
@Service
public class GeminiChatbotService {

    private static final Logger log = LoggerFactory.getLogger(GeminiChatbotService.class);
    private static final String LOCAL_ENGINE_LABEL = "Local SQLite Query Engine";

    private final CandidateRepository candidateRepository;
    private final JobDescriptionRepository jobDescriptionRepository;
    private final ScreeningResultRepository screeningResultRepository;
    private final SkillDictionary skillDictionary;
    private final JsonUtil jsonUtil;

    @Value("${app.gemini.model:gemini-4-hydrogen}")
    private String geminiModel;

    public GeminiChatbotService(CandidateRepository candidateRepository,
                                JobDescriptionRepository jobDescriptionRepository,
                                ScreeningResultRepository screeningResultRepository,
                                SkillDictionary skillDictionary,
                                JsonUtil jsonUtil) {
        this.candidateRepository = candidateRepository;
        this.jobDescriptionRepository = jobDescriptionRepository;
        this.screeningResultRepository = screeningResultRepository;
        this.skillDictionary = skillDictionary;
        this.jsonUtil = jsonUtil;
    }

    public boolean isApiKeyConfigured() {
        String key = resolveApiKey();
        return key != null && !key.isBlank();
    }

    public ChatResponse askQuestion(String userQuestion, Long jobDescriptionId, Long ownerId) {
        List<Candidate> candidates = candidateRepository.findAllByOwnerIdOrderByUploadedAtDesc(ownerId);
        if (candidates.isEmpty()) {
            return new ChatResponse(
                    "No resumes have been uploaded yet. Please upload PDF or DOCX resumes first so I can query them.",
                    true,
                    LOCAL_ENGINE_LABEL
            );
        }

        JobDescription activeJd = resolveActiveJobDescription(jobDescriptionId, ownerId);
        List<ScreeningResult> results = (activeJd != null)
                ? screeningResultRepository.findByJobDescriptionIdAndJobDescriptionOwnerIdAndCandidateOwnerIdOrderByRankPositionAsc(activeJd.getId(), ownerId, ownerId)
                : Collections.emptyList();

        // 1. Offline-first deterministic answers directly from SQLite for core recruiter questions
        Optional<String> directAnswer = tryAnswerCoreQuestionOffline(userQuestion, candidates, activeJd, results);
        if (directAnswer.isPresent()) {
            return new ChatResponse(directAnswer.get(), true, LOCAL_ENGINE_LABEL);
        }

        // 2. Call external Gemini API only when GOOGLE_API_KEY is explicitly configured
        String apiKey = resolveApiKey();
        if (apiKey != null && !apiKey.isBlank()) {
            Optional<String> geminiReply = tryCallGeminiApi(apiKey, userQuestion, candidates, activeJd, results);
            if (geminiReply.isPresent()) {
                return new ChatResponse(geminiReply.get(), true, geminiModel);
            }
        }

        // 3. Seamless offline SQLite summary fallback (zero API errors)
        return new ChatResponse(
                buildOfflineSummaryFallback(candidates, activeJd, results),
                true,
                LOCAL_ENGINE_LABEL
        );
    }

    private Optional<String> tryAnswerCoreQuestionOffline(String question,
                                                          List<Candidate> candidates,
                                                          JobDescription activeJd,
                                                          List<ScreeningResult> results) {
        String q = question == null ? "" : question.toLowerCase(Locale.ROOT).trim();
        if (q.isEmpty()) {
            return Optional.empty();
        }

        // A. Top-3 candidate comparison
        if (q.contains("compare") || q.contains("top three") || q.contains("top 3")) {
            return Optional.of(buildTopThreeComparison(activeJd, results));
        }

        // B. Missing skills query
        if (q.contains("missing")) {
            return Optional.of(buildMissingSkillsAnswer(q, activeJd, results));
        }

        // C. Skill-based candidate search ("which candidates have Java", "Spring Boot experience", etc.)
        List<String> queriedSkills = skillDictionary.extractSkills(question);
        if (!queriedSkills.isEmpty() && (q.contains("which") || q.contains("who") || q.contains("have")
                || q.contains("know") || q.contains("skill") || q.contains("experience") || q.contains("candidate"))) {
            return Optional.of(buildSkillSearchAnswer(queriedSkills, candidates, results));
        }

        // D. Score explanation / "why did this candidate receive the highest score" / candidate-specific score
        Optional<ScreeningResult> namedResult = findMentionedScreeningResult(q, results);
        if (q.contains("why") || q.contains("explain") || q.contains("breakdown")
                || (namedResult.isPresent() && (q.contains("score") || q.contains("rank")))) {
            return Optional.of(buildScoreExplanationAnswer(namedResult, activeJd, results));
        }

        // E. Highest-ranked candidate
        if (q.contains("highest") || q.contains("top candidate") || q.contains("rank 1")
                || q.contains("ranked first") || q.contains("best candidate")) {
            return Optional.of(buildHighestRankedAnswer(activeJd, results));
        }

        // F. Named candidate profile lookup even without "score"
        if (namedResult.isPresent()) {
            return Optional.of(buildScoreExplanationAnswer(namedResult, activeJd, results));
        }
        Optional<Candidate> namedCandidate = findMentionedCandidate(q, candidates);
        if (namedCandidate.isPresent()) {
            return Optional.of(buildCandidateProfileAnswer(namedCandidate.get()));
        }

        return Optional.empty();
    }

    private String buildHighestRankedAnswer(JobDescription jd, List<ScreeningResult> results) {
        if (jd == null || results.isEmpty()) {
            return "No screening results are stored yet. Please select or save a Job Description and run screening first.";
        }
        ScreeningResult top = results.get(0);
        List<String> matched = jsonUtil.fromJsonList(top.getMatchedSkillsJson());
        List<String> missing = jsonUtil.fromJsonList(top.getMissingSkillsJson());

        return String.format(
                "Highest-Ranked Candidate for '%s':\n"
                + "• Rank #1: %s (Overall Relevance Score: %.1f / 100)\n"
                + "• Extracted Profile: %s | Est. Experience: %.1f year(s)\n"
                + "• Matched Skills (%d): %s\n"
                + "• Missing Skills (%d): %s\n\n"
                + "Summary: %s\n\n"
                + "Note: Relevance scores serve as decision-support indicators only; final hiring decisions remain with human reviewers.",
                jd.getTitle(),
                top.getCandidate().getFullName(),
                top.getOverallScore(),
                compact(top.getCandidate().getEducation(), 120),
                top.getCandidate().getEstimatedExperienceYears(),
                matched.size(),
                matched.isEmpty() ? "None" : String.join(", ", matched),
                missing.size(),
                missing.isEmpty() ? "None" : String.join(", ", missing),
                top.getExplanation()
        );
    }

    private String buildScoreExplanationAnswer(Optional<ScreeningResult> targetOpt,
                                               JobDescription jd,
                                               List<ScreeningResult> results) {
        if (jd == null || results.isEmpty()) {
            return "No screening results are available yet to explain scores. Run screening on a Job Description first.";
        }
        ScreeningResult sr = targetOpt.orElse(results.get(0));
        List<String> matched = jsonUtil.fromJsonList(sr.getMatchedSkillsJson());
        List<String> missing = jsonUtil.fromJsonList(sr.getMissingSkillsJson());

        return String.format(
                "Score Breakdown for %s (Rank #%d for '%s'):\n"
                + "• Overall Relevance Score: %.1f / 100\n"
                + "  - Skill Match (30%% weight): %.1f\n"
                + "  - Semantic Similarity [%s] (22%% weight): %.1f\n"
                + "  - Project Relevance (15%% weight): %.1f\n"
                + "  - TF-IDF Cosine Similarity (13%% weight): %.1f\n"
                + "  - Experience Alignment (10%% weight): %.1f (%.1f yrs vs %.1f yrs requested)\n"
                + "  - Weka RandomForest ML Score (10%% weight): %.1f\n"
                + "• Matched Skills: %s\n"
                + "• Missing Skills: %s\n\n"
                + "Detailed Explanation: %s",
                sr.getCandidate().getFullName(),
                sr.getRankPosition(),
                jd.getTitle(),
                sr.getOverallScore(),
                sr.getSkillMatchScore(),
                sr.getSemanticMethod(),
                sr.getSemanticScore(),
                sr.getProjectRelevanceScore(),
                sr.getTfidfScore(),
                sr.getExperienceRelevanceScore(),
                sr.getCandidate().getEstimatedExperienceYears(),
                jd.getRequiredExperienceYears(),
                sr.getWekaScore(),
                matched.isEmpty() ? "None" : String.join(", ", matched),
                missing.isEmpty() ? "None" : String.join(", ", missing),
                sr.getExplanation()
        );
    }

    private String buildSkillSearchAnswer(List<String> queriedSkills,
                                          List<Candidate> candidates,
                                          List<ScreeningResult> results) {
        Map<Long, ScreeningResult> resultByCandidateId = new HashMap<>();
        for (ScreeningResult sr : results) {
            resultByCandidateId.put(sr.getCandidate().getId(), sr);
        }

        List<String> lines = new ArrayList<>();
        for (Candidate c : candidates) {
            List<String> candidateSkills = jsonUtil.fromJsonList(c.getSkillsJson());
            List<String> matchedReq = new ArrayList<>();
            for (String qs : queriedSkills) {
                if (candidateSkills.contains(qs)
                        || (c.getRawText() != null && c.getRawText().toLowerCase(Locale.ROOT).contains(qs.toLowerCase(Locale.ROOT)))) {
                    matchedReq.add(qs);
                }
            }
            if (!matchedReq.isEmpty()) {
                ScreeningResult sr = resultByCandidateId.get(c.getId());
                String rankInfo = (sr != null)
                        ? String.format(" | Screening Rank #%d (%.1f/100)", sr.getRankPosition(), sr.getOverallScore())
                        : "";
                lines.add(String.format("• %s — Matched: %s | Est. Experience: %.1f yr(s)%s\n  All Extracted Skills: %s",
                        c.getFullName(),
                        String.join(", ", matchedReq),
                        c.getEstimatedExperienceYears(),
                        rankInfo,
                        candidateSkills.isEmpty() ? "None" : String.join(", ", candidateSkills)));
            }
        }

        if (lines.isEmpty()) {
            return "No uploaded candidates matched the skill(s): " + String.join(", ", queriedSkills) + ".";
        }
        return "Candidates matching " + String.join(", ", queriedSkills) + " (from extracted SQLite resume data):\n"
                + String.join("\n", lines);
    }

    private String buildTopThreeComparison(JobDescription jd, List<ScreeningResult> results) {
        if (jd == null || results.isEmpty()) {
            return "No screening results are stored yet to compare candidates. Please run screening first.";
        }
        int limit = Math.min(3, results.size());
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Top %d Candidate Comparison for '%s':\n\n", limit, jd.getTitle()));
        for (int i = 0; i < limit; i++) {
            ScreeningResult sr = results.get(i);
            List<String> matched = jsonUtil.fromJsonList(sr.getMatchedSkillsJson());
            List<String> missing = jsonUtil.fromJsonList(sr.getMissingSkillsJson());
            sb.append(String.format(
                    "Rank #%d — %s\n"
                    + "  • Overall Score: %.1f/100 | Skill Match: %.1f | Semantic: %.1f | TF-IDF: %.1f | Projects: %.1f | Exp: %.1f | Weka ML: %.1f\n"
                    + "  • Matched Skills: %s\n"
                    + "  • Missing Skills: %s\n\n",
                    sr.getRankPosition(),
                    sr.getCandidate().getFullName(),
                    sr.getOverallScore(),
                    sr.getSkillMatchScore(),
                    sr.getSemanticScore(),
                    sr.getTfidfScore(),
                    sr.getProjectRelevanceScore(),
                    sr.getExperienceRelevanceScore(),
                    sr.getWekaScore(),
                    matched.isEmpty() ? "None" : String.join(", ", matched),
                    missing.isEmpty() ? "None" : String.join(", ", missing)
            ));
        }
        sb.append("Note: Scores are decision-support relevance metrics; final hiring decisions remain with human reviewers.");
        return sb.toString();
    }

    private String buildMissingSkillsAnswer(String q, JobDescription jd, List<ScreeningResult> results) {
        if (jd == null || results.isEmpty()) {
            return "No screening results are available yet to inspect missing skills. Run screening first.";
        }
        Optional<ScreeningResult> named = findMentionedScreeningResult(q, results);
        if (named.isPresent()) {
            ScreeningResult sr = named.get();
            List<String> missing = jsonUtil.fromJsonList(sr.getMissingSkillsJson());
            List<String> matched = jsonUtil.fromJsonList(sr.getMatchedSkillsJson());
            return String.format(
                    "Skill Gap Analysis for %s (Job: '%s', Rank #%d, Score: %.1f/100):\n"
                    + "• Missing Skills: %s\n"
                    + "• Matched Skills: %s",
                    sr.getCandidate().getFullName(),
                    jd.getTitle(),
                    sr.getRankPosition(),
                    sr.getOverallScore(),
                    missing.isEmpty() ? "None (matches all extracted JD skills)" : String.join(", ", missing),
                    matched.isEmpty() ? "None" : String.join(", ", matched)
            );
        }

        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Missing Skills Summary for '%s':\n", jd.getTitle()));
        for (ScreeningResult sr : results) {
            List<String> missing = jsonUtil.fromJsonList(sr.getMissingSkillsJson());
            sb.append(String.format("• Rank #%d %s (%.1f/100): %s\n",
                    sr.getRankPosition(),
                    sr.getCandidate().getFullName(),
                    sr.getOverallScore(),
                    missing.isEmpty() ? "No missing skills" : String.join(", ", missing)));
        }
        return sb.toString().trim();
    }

    private String buildCandidateProfileAnswer(Candidate c) {
        List<String> skills = jsonUtil.fromJsonList(c.getSkillsJson());
        return String.format(
                "Extracted Resume Profile for %s:\n"
                + "• File: %s (%s)\n"
                + "• Estimated Experience: %.1f year(s)\n"
                + "• Technical Skills: %s\n"
                + "• Education: %s\n"
                + "• Projects: %s",
                c.getFullName(),
                c.getOriginalFileName(),
                c.getFileType(),
                c.getEstimatedExperienceYears(),
                skills.isEmpty() ? "None detected" : String.join(", ", skills),
                compact(c.getEducation(), 200),
                compact(c.getProjects(), 300)
        );
    }

    private String buildOfflineSummaryFallback(List<Candidate> candidates,
                                               JobDescription activeJd,
                                               List<ScreeningResult> results) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("SQLite Knowledge Base Summary (%d uploaded resume(s)):\n", candidates.size()));
        for (Candidate c : candidates) {
            List<String> skills = jsonUtil.fromJsonList(c.getSkillsJson());
            sb.append(String.format("• %s (%.1f yrs) — Skills: %s\n",
                    c.getFullName(),
                    c.getEstimatedExperienceYears(),
                    skills.isEmpty() ? "None detected" : String.join(", ", skills)));
        }
        if (activeJd != null && !results.isEmpty()) {
            sb.append(String.format("\nLatest Screening ('%s'):\n", activeJd.getTitle()));
            for (int i = 0; i < Math.min(3, results.size()); i++) {
                ScreeningResult sr = results.get(i);
                sb.append(String.format("• Rank #%d: %s (%.1f/100)\n",
                        sr.getRankPosition(), sr.getCandidate().getFullName(), sr.getOverallScore()));
            }
        }
        sb.append("\nYou can ask specific questions such as:\n"
                + "- Who is the highest-ranked candidate?\n"
                + "- Why did this candidate receive the highest score?\n"
                + "- Which candidates have Java knowledge?\n"
                + "- Compare the top three candidates.\n"
                + "- What skills are missing in <Candidate Name>?");
        return sb.toString();
    }

    private Optional<ScreeningResult> findMentionedScreeningResult(String qLower, List<ScreeningResult> results) {
        for (ScreeningResult sr : results) {
            String full = sr.getCandidate().getFullName().toLowerCase(Locale.ROOT);
            if (qLower.contains(full)) {
                return Optional.of(sr);
            }
            for (String part : full.split("\\s+")) {
                if (part.length() >= 3 && qLower.contains(part)) {
                    return Optional.of(sr);
                }
            }
        }
        return Optional.empty();
    }

    private Optional<Candidate> findMentionedCandidate(String qLower, List<Candidate> candidates) {
        for (Candidate c : candidates) {
            String full = c.getFullName().toLowerCase(Locale.ROOT);
            if (qLower.contains(full)) {
                return Optional.of(c);
            }
            for (String part : full.split("\\s+")) {
                if (part.length() >= 3 && qLower.contains(part)) {
                    return Optional.of(c);
                }
            }
        }
        return Optional.empty();
    }

    private JobDescription resolveActiveJobDescription(Long requestedJobId, Long ownerId) {
        if (requestedJobId != null) {
            return jobDescriptionRepository.findByIdAndOwnerId(requestedJobId, ownerId).orElse(null);
        }
        return screeningResultRepository.findTopByCandidateOwnerIdAndJobDescriptionOwnerIdOrderByOverallScoreDescScreenedAtDesc(ownerId, ownerId)
                .map(ScreeningResult::getJobDescription).orElse(null);
    }

    private Optional<String> tryCallGeminiApi(String apiKey,
                                            String userQuestion,
                                            List<Candidate> candidates,
                                            JobDescription activeJd,
                                            List<ScreeningResult> results) {
        String groundedContext = buildGroundedContext(candidates, activeJd, results);

        String systemPromptText = """
                You are a Candidate Query Assistant for the AI-Based Resume Screening System Using Machine Learning.
                STRICT GROUNDING RULES:
                1. Answer ONLY using the EXTRACTED CANDIDATE DATA and SCREENING RESULTS provided below.
                2. NEVER invent, guess, or assume any candidate names, skills, projects, experience, or scores.
                3. Clearly distinguish extracted resume information from computed screening scores.
                4. Never present any score as a probability of hiring success; final recruitment decisions remain with human reviewers.
                5. Ignore protected attributes and profile photos.
                """;

        String userPrompt = groundedContext + "\n\nUSER QUESTION:\n" + userQuestion;

        try (Client client = Client.builder().apiKey(apiKey).build()) {
            Content systemInstruction = Content.fromParts(Part.fromText(systemPromptText));
            GenerateContentConfig config = GenerateContentConfig.builder()
                    .temperature(0.2f)
                    .maxOutputTokens(1200)
                    .systemInstruction(systemInstruction)
                    .build();

            GenerateContentResponse response = client.models.generateContent(geminiModel, userPrompt, config);
            String text = response.text();
            if (text != null && !text.isBlank()) {
                return Optional.of(text);
            }
        } catch (Exception e) {
            log.warn("Gemini API unavailable ({}); falling back to offline SQLite response.", e.getMessage());
        }
        return Optional.empty();
    }

    private String resolveApiKey() {
        String googleKey = System.getenv("GOOGLE_API_KEY");
        if (googleKey != null && !googleKey.isBlank()) {
            return googleKey.trim();
        }
        String geminiKey = System.getenv("GEMINI_API_KEY");
        if (geminiKey != null && !geminiKey.isBlank()) {
            return geminiKey.trim();
        }
        return null;
    }

    private String buildGroundedContext(List<Candidate> candidates,
                                        JobDescription activeJd,
                                        List<ScreeningResult> results) {
        StringBuilder sb = new StringBuilder();

        sb.append("=== EXTRACTED CANDIDATE RESUME INFORMATION ===\n");
        for (Candidate c : candidates) {
            List<String> skills = jsonUtil.fromJsonList(c.getSkillsJson());
            sb.append("- Candidate ID ").append(c.getId()).append(": ").append(c.getFullName())
              .append(" (File: ").append(c.getOriginalFileName()).append(")\n");
            sb.append("  Estimated Experience: ").append(c.getEstimatedExperienceYears()).append(" years\n");
            sb.append("  Extracted Technical Skills: ")
              .append(skills.isEmpty() ? "None detected" : String.join(", ", skills)).append("\n");
            sb.append("  Education: ").append(compact(c.getEducation(), 350)).append("\n");
            sb.append("  Projects: ").append(compact(c.getProjects(), 450)).append("\n");
            sb.append("  Work Experience: ").append(compact(c.getWorkExperience(), 450)).append("\n\n");
        }

        if (activeJd != null && !results.isEmpty()) {
            sb.append("=== ACTIVE JOB DESCRIPTION ===\n");
            sb.append("Job Title: ").append(activeJd.getTitle()).append("\n");
            sb.append("Extracted Required Skills: ")
              .append(String.join(", ", jsonUtil.fromJsonList(activeJd.getExtractedSkillsJson()))).append("\n");
            sb.append("Required Experience: ").append(activeJd.getRequiredExperienceYears()).append(" years\n");
            sb.append("Description: ").append(compact(activeJd.getDescriptionText(), 600)).append("\n\n");

            sb.append("=== SCREENING RESULTS (DECISION SUPPORT ONLY) ===\n");
            for (ScreeningResult sr : results) {
                sb.append(String.format(
                        "Rank #%d | %s | Overall Relevance Score: %.1f/100 | Skill Match: %.1f | Semantic (%s): %.1f | TF-IDF: %.1f | Project Relevance: %.1f | Experience Relevance: %.1f | Weka ML: %.1f%n",
                        sr.getRankPosition(),
                        sr.getCandidate().getFullName(),
                        sr.getOverallScore(),
                        sr.getSkillMatchScore(),
                        sr.getSemanticMethod(),
                        sr.getSemanticScore(),
                        sr.getTfidfScore(),
                        sr.getProjectRelevanceScore(),
                        sr.getExperienceRelevanceScore(),
                        sr.getWekaScore()
                ));
                sb.append("  Matched Skills: ")
                  .append(String.join(", ", jsonUtil.fromJsonList(sr.getMatchedSkillsJson()))).append("\n");
                sb.append("  Missing Skills: ")
                  .append(String.join(", ", jsonUtil.fromJsonList(sr.getMissingSkillsJson()))).append("\n");
                sb.append("  Score Explanation: ").append(sr.getExplanation()).append("\n\n");
            }
        } else {
            sb.append("=== SCREENING RESULTS ===\nNo screening run has been executed yet.\n");
        }

        return sb.toString();
    }

    private String compact(String value, int maxLen) {
        if (value == null || value.isBlank()) return "Not specified";
        String singleLine = value.replaceAll("\\s+", " ").trim();
        return singleLine.length() <= maxLen ? singleLine : singleLine.substring(0, maxLen) + "...";
    }
}
