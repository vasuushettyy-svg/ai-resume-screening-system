package com.resumescreening.service;

import com.resumescreening.model.Candidate;
import com.resumescreening.storage.ObjectStorageService;
import com.resumescreening.storage.StorageBuckets;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFPictureData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.time.Year;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts text, structured candidate attributes, and optional display-only profile
 * photographs from uploaded PDF and DOCX resumes using Apache PDFBox and Apache POI.
 */
@Service
public class ResumeParserService {

    private static final Logger log = LoggerFactory.getLogger(ResumeParserService.class);

    private static final Pattern SENSITIVE_LINE_PATTERN = Pattern.compile(
            "(?i)\\b(age|gender|sex|caste|religion|ethnicity|race|marital\\s*status|nationality|date\\s*of\\s*birth|dob)\\b\\s*[:\\-].*"
    );

    private static final Pattern YEARS_EXP_PATTERN = Pattern.compile(
            "(?i)(\\d+(?:\\.\\d+)?)\\s*\\+?\\s*(?:years?|yrs?)\\s+(?:of\\s+)?experience"
    );

    private static final Pattern YEAR_RANGE_PATTERN = Pattern.compile(
            "(?i)(19\\d{2}|20\\d{2})\\s*[\\-–—to]+\\s*(19\\d{2}|20\\d{2}|present|current|till\\s+date)"
    );

    private final ObjectStorageService objectStorage;
    private final SkillDictionary skillDictionary;
    private final NlpFeatureService nlpFeatureService;
    private final JsonUtil jsonUtil;

    public ResumeParserService(ObjectStorageService objectStorage,
                               SkillDictionary skillDictionary,
                               NlpFeatureService nlpFeatureService,
                               JsonUtil jsonUtil) {
        this.objectStorage = objectStorage;
        this.skillDictionary = skillDictionary;
        this.nlpFeatureService = nlpFeatureService;
        this.jsonUtil = jsonUtil;
    }

    public Candidate parseAndBuildCandidate(MultipartFile file) throws IOException {
        return parseAndBuildCandidate(file, null);
    }

    public Candidate parseAndBuildCandidate(MultipartFile file, Long ownerId) throws IOException {
        String originalFilename = Objects.requireNonNullElse(file.getOriginalFilename(), "resume");
        String lower = originalFilename.toLowerCase(Locale.ROOT);
        byte[] bytes = file.getBytes();

        String fileType;
        if (lower.endsWith(".pdf")) {
            fileType = "PDF";
        } else if (lower.endsWith(".docx")) {
            fileType = "DOCX";
        } else {
            throw new IllegalArgumentException("Unsupported file format for '" + originalFilename + "'. Only PDF and DOCX are supported.");
        }

        String extractedText;
        byte[] extractedPhoto = null;

        if ("PDF".equals(fileType)) {
            extractedText = Objects.requireNonNullElse(extractTextFromPdf(bytes), "");
            if (extractedText.trim().length() < 15) {
                throw new IllegalArgumentException(
                        "No readable text could be extracted from '" + originalFilename
                        + "'. Scanned image-only or blank PDFs are not supported; please upload a text-based PDF or DOCX.");
            }
            extractedPhoto = extractPhotoFromPdf(bytes);
        } else {
            extractedText = Objects.requireNonNullElse(extractTextFromDocx(bytes), "");
            if (extractedText.trim().length() < 15) {
                throw new IllegalArgumentException(
                        "No readable text could be extracted from '" + originalFilename
                        + "'. Please upload a non-empty DOCX resume.");
            }
            extractedPhoto = extractPhotoFromDocx(bytes);
        }

        // Fairness safeguard: strip sensitive demographic lines before storage and NLP analysis
        String sanitizedText = sanitizeSensitiveAttributes(extractedText);

        Map<String, String> sections = splitIntoSections(sanitizedText);
        String candidateName = extractCandidateName(sanitizedText, originalFilename);
        String education = extractSectionOrFallback(sections, "education", sanitizedText,
                List.of("b.tech", "b.e", "bachelor", "master", "m.tech", "bca", "mca", "b.sc", "m.sc", "university", "college", "cgpa", "gpa", "degree"));
        String projects = extractSectionOrFallback(sections, "projects", sanitizedText,
                List.of("project", "developed", "built", "implemented", "github", "application", "system"));
        String workExperience = extractSectionOrFallback(sections, "experience", sanitizedText,
                List.of("intern", "engineer", "developer", "analyst", "company", "worked", "experience", "responsibilities"));

        List<String> skills = skillDictionary.extractSkills(sanitizedText);
        double estimatedYears = estimateExperienceYears(workExperience.isBlank() ? sanitizedText : workExperience);

        String ownerFolder = ownerId == null ? "legacy-unassigned" : "users/" + ownerId;
        String candidateToken = UUID.randomUUID().toString();
        String resumeKey = ownerFolder + "/" + candidateToken + "/resume." + fileType.toLowerCase(Locale.ROOT);
        String resumeReference = objectStorage.store(StorageBuckets.RESUMES, resumeKey, bytes,
                "PDF".equals(fileType) ? "application/pdf" : "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        String photoReference = null;
        try {
            if (extractedPhoto != null) {
                photoReference = objectStorage.store(StorageBuckets.CANDIDATE_PHOTOS,
                        ownerFolder + "/" + candidateToken + "/embedded-photo.png", extractedPhoto, "image/png");
            }
        } catch (IOException | RuntimeException e) {
            try { objectStorage.delete(StorageBuckets.RESUMES, resumeReference); } catch (IOException | RuntimeException cleanupFailure) { e.addSuppressed(cleanupFailure); }
            throw e;
        }

        Candidate candidate = new Candidate();
        candidate.setFullName(candidateName);
        candidate.setOriginalFileName(originalFilename);
        candidate.setFileType(fileType);
        candidate.setFilePath(resumeReference);
        candidate.setPhotoPath(photoReference);
        candidate.setHasPhoto(photoReference != null);
        candidate.setRawText(sanitizedText);
        candidate.setEducation(education);
        candidate.setSkillsJson(jsonUtil.toJson(skills));
        candidate.setProjects(projects);
        candidate.setWorkExperience(workExperience);
        candidate.setEstimatedExperienceYears(estimatedYears);

        return candidate;
    }

    private String extractTextFromPdf(byte[] bytes) throws IOException {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document);
        }
    }

    private byte[] extractPhotoFromPdf(byte[] bytes) {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            BufferedImage best = null;
            long bestArea = 0;
            for (PDPage page : document.getPages()) {
                PDResources resources = page.getResources();
                if (resources == null) continue;
                for (COSName name : resources.getXObjectNames()) {
                    if (resources.isImageXObject(name)) {
                        PDXObject xObject = resources.getXObject(name);
                        if (xObject instanceof PDImageXObject imageXObject) {
                            BufferedImage buffered = imageXObject.getImage();
                            if (isLikelyPortraitImage(buffered) && (long) buffered.getWidth() * buffered.getHeight() > bestArea) {
                                best = buffered;
                                bestArea = (long) buffered.getWidth() * buffered.getHeight();
                            }
                        }
                    }
                }
            }
            if (best != null) return encodePng(best);
        } catch (Exception e) {
            log.debug("No extractable profile photograph found in PDF: {}", e.getMessage());
        }
        return null;
    }

    private String extractTextFromDocx(byte[] bytes) throws IOException {
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes));
             XWPFWordExtractor extractor = new XWPFWordExtractor(doc)) {
            return extractor.getText();
        }
    }

    private byte[] extractPhotoFromDocx(byte[] bytes) {
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            List<XWPFPictureData> pictures = doc.getAllPictures();
            BufferedImage best = null;
            long bestArea = 0;
            for (XWPFPictureData pic : pictures) {
                byte[] imgBytes = pic.getData();
                BufferedImage buffered = ImageIO.read(new ByteArrayInputStream(imgBytes));
                if (isLikelyPortraitImage(buffered) && (long) buffered.getWidth() * buffered.getHeight() > bestArea) {
                    best = buffered;
                    bestArea = (long) buffered.getWidth() * buffered.getHeight();
                }
            }
            if (best != null) return encodePng(best);
        } catch (Exception e) {
            log.debug("No extractable profile photograph found in DOCX: {}", e.getMessage());
        }
        return null;
    }

    private boolean isLikelyPortraitImage(BufferedImage img) {
        if (img == null) return false;
        int w = img.getWidth();
        int h = img.getHeight();
        if (w < 40 || h < 40) return false;
        if ((long) w * h > 2_000_000L) return false; // skip full-page scans
        double ratio = (double) w / h;
        return ratio >= 0.5 && ratio <= 1.35;
    }

    private byte[] encodePng(BufferedImage image) throws IOException {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        }
    }

    private String sanitizeSensitiveAttributes(String text) {
        if (text == null) return "";
        String[] lines = text.split("\\r?\\n");
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            if (!SENSITIVE_LINE_PATTERN.matcher(line).find()) {
                sb.append(line).append("\n");
            }
        }
        return sb.toString().trim();
    }

    private String extractCandidateName(String text, String filename) {
        String[] lines = text.split("\\r?\\n");
        for (int i = 0; i < Math.min(lines.length, 10); i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || line.length() < 3 || line.length() > 55) continue;
            String lower = line.toLowerCase(Locale.ROOT);
            if (lower.contains("@") || lower.contains("http") || lower.contains("linkedin")
                    || lower.contains("github") || lower.contains("resume") || lower.contains("curriculum vitae")
                    || lower.matches(".*\\d{4,}.*")) {
                continue;
            }
            // Likely a name if it has 2-4 alphabetic words
            String[] words = line.split("\\s+");
            if (words.length >= 2 && words.length <= 4 && line.matches("^[\\p{L}\\p{M} .'-]+$")) {
                return normalizeCandidateName(line);
            }
        }
        // Fallback: derive clean name from filename
        String base = filename.replaceAll("\\.[^.]+$", "")
                .replaceAll("(?i)(resume|cv|_|-)+", " ")
                .trim();
        return normalizeCandidateName(base.isEmpty() ? "Candidate" : capitalizeWords(base));
    }

    private String normalizeCandidateName(String name) {
        String normalized = name.replaceAll("[^\\p{L}\\p{M} .'-]", " ").replaceAll("\\s+", " ").trim();
        return normalized.isBlank() ? "Candidate" : normalized;
    }

    private Map<String, String> splitIntoSections(String text) {
        Map<String, String> sections = new LinkedHashMap<>();
        String currentSection = "header";
        StringBuilder buffer = new StringBuilder();

        for (String rawLine : text.split("\\r?\\n")) {
            String line = rawLine.trim();
            String detected = detectSectionHeader(line);
            if (detected != null) {
                sections.put(currentSection, buffer.toString().trim());
                currentSection = detected;
                buffer.setLength(0);
            } else if (!line.isEmpty()) {
                buffer.append(line).append("\n");
            }
        }
        sections.put(currentSection, buffer.toString().trim());
        return sections;
    }

    private String detectSectionHeader(String line) {
        if (line.length() > 45 || line.isEmpty()) return null;
        String clean = line.toLowerCase(Locale.ROOT).replaceAll("[:\\-_•*]+", "").trim();
        if (clean.matches("^(education|academic background|academic qualifications|qualifications)$")) {
            return "education";
        }
        if (clean.matches("^(technical skills|skills|core competencies|technologies|tech stack)$")) {
            return "skills";
        }
        if (clean.matches("^(projects|academic projects|key projects|personal projects)$")) {
            return "projects";
        }
        if (clean.matches("^(work experience|experience|professional experience|employment history|internships|internship)$")) {
            return "experience";
        }
        return null;
    }

    private String extractSectionOrFallback(Map<String, String> sections,
                                            String sectionKey,
                                            String fullText,
                                            List<String> keywords) {
        String content = sections.getOrDefault(sectionKey, "");
        if (!content.isBlank()) {
            return limitLength(content, 1800);
        }
        List<String> matchedSentences = new ArrayList<>();
        for (String sentence : nlpFeatureService.splitIntoSentences(fullText)) {
            String lower = sentence.toLowerCase(Locale.ROOT);
            for (String kw : keywords) {
                if (lower.contains(kw)) {
                    matchedSentences.add(sentence);
                    break;
                }
            }
            if (matchedSentences.size() >= 6) break;
        }
        return matchedSentences.isEmpty()
                ? "Not explicitly specified in resume"
                : limitLength(String.join("\n", matchedSentences), 1200);
    }

    private double estimateExperienceYears(String text) {
        if (text == null || text.isBlank()) return 0.0;

        double maxYears = 0.0;
        Matcher explicitMatcher = YEARS_EXP_PATTERN.matcher(text);
        while (explicitMatcher.find()) {
            try {
                double val = Double.parseDouble(explicitMatcher.group(1));
                if (val <= 40) {
                    maxYears = Math.max(maxYears, val);
                }
            } catch (NumberFormatException ignored) {}
        }

        int currentYear = Year.now().getValue();
        double summedRangeYears = 0.0;
        Matcher rangeMatcher = YEAR_RANGE_PATTERN.matcher(text);
        while (rangeMatcher.find()) {
            try {
                int start = Integer.parseInt(rangeMatcher.group(1));
                String endStr = rangeMatcher.group(2).toLowerCase(Locale.ROOT);
                int end = (endStr.contains("present") || endStr.contains("current") || endStr.contains("till"))
                        ? currentYear
                        : Integer.parseInt(endStr);
                if (end >= start && (end - start) <= 20) {
                    summedRangeYears += Math.max(0.5, (end - start));
                }
            } catch (NumberFormatException ignored) {}
        }

        double result = Math.max(maxYears, Math.min(summedRangeYears, 25.0));
        if (result == 0.0 && text.toLowerCase(Locale.ROOT).contains("intern")) {
            result = 0.5;
        }
        return Math.round(result * 10.0) / 10.0;
    }

    private String limitLength(String value, int maxLen) {
        if (value == null) return "";
        return value.length() <= maxLen ? value : value.substring(0, maxLen) + "...";
    }

    private String capitalizeWords(String input) {
        String[] parts = input.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (!part.isEmpty()) {
                sb.append(Character.toUpperCase(part.charAt(0)))
                  .append(part.substring(1).toLowerCase(Locale.ROOT))
                  .append(" ");
            }
        }
        return sb.toString().trim();
    }
}
