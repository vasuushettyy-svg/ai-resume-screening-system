package com.resumescreening;

import com.resumescreening.dto.JobDescriptionRequest;
import com.resumescreening.dto.ScreeningResultDto;
import com.resumescreening.model.Candidate;
import com.resumescreening.service.*;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:./data/test_resume_screening.db",
        "app.semantic.enabled=false"
})
@AutoConfigureMockMvc
class ResumeScreeningTests {

    @BeforeAll
    static void cleanTestDb() throws Exception {
        Files.createDirectories(Paths.get("./data"));
        Files.deleteIfExists(Paths.get("./data/test_resume_screening.db"));
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ResumeParserService resumeParserService;

    @Autowired
    private SkillDictionary skillDictionary;

    @Autowired
    private WekaScoringService wekaScoringService;

    @Autowired
    private NlpFeatureService nlpFeatureService;

    @Autowired
    private JobDescriptionService jobDescriptionService;

    @Autowired
    private ScreeningService screeningService;

    @Autowired
    private CsvExportService csvExportService;

    @Test
    void testSkillExtractionAndSanitization() throws Exception {
        byte[] pdfBytes = createSamplePdf(
                "Aarav Sharma",
                "Gender: Male",
                "Age: 23",
                "Education",
                "B.Tech in Computer Science, VTU (2020 - 2024)",
                "Technical Skills",
                "Java, Spring Boot, SQLite, Machine Learning, Weka, Apache OpenNLP, REST APIs",
                "Projects",
                "Built an AI Resume Screening System using Java, Spring Boot, Weka, and PDFBox.",
                "Work Experience",
                "Software Engineer Intern (2023 - 2024): Developed REST APIs with Spring Boot and SQLite."
        );

        MockMultipartFile pdfFile = new MockMultipartFile(
                "files", "aarav_sharma_resume.pdf", "application/pdf", pdfBytes);

        Candidate parsed = resumeParserService.parseAndBuildCandidate(pdfFile);
        assertEquals("Aarav Sharma", parsed.getFullName());
        assertFalse(parsed.getRawText().contains("Gender: Male"));
        assertFalse(parsed.getRawText().contains("Age: 23"));
        assertTrue(parsed.getSkillsJson().contains("Java"));
        assertTrue(parsed.getSkillsJson().contains("Spring Boot"));
        assertTrue(parsed.getEstimatedExperienceYears() >= 0.5);
    }

    @Test
    void testDocxParsingAndEndToEndScreening() throws Exception {
        byte[] strongDocx = createSampleDocx(
                "Priya Nair",
                "Education: B.E. Information Science",
                "Technical Skills: Java, Spring Boot, SQLite, HTML5, CSS3, Bootstrap, JavaScript, Weka, Apache OpenNLP, REST APIs",
                "Projects: Developed Java Spring Boot Resume Screening Platform using Weka and OpenNLP.",
                "Work Experience: 2 years experience as Java Backend Developer building Spring Boot microservices."
        );

        byte[] weakDocx = createSampleDocx(
                "Rohan Verma",
                "Education: B.Com Accounting",
                "Technical Skills: Excel, Tally, Accounting",
                "Projects: Financial ledger tracking sheet.",
                "Work Experience: 1 year experience in accounting operations."
        );

        mockMvc.perform(multipart("/api/candidates/upload")
                        .file(new MockMultipartFile("files", "priya_nair.docx",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", strongDocx))
                        .file(new MockMultipartFile("files", "rohan_verma.docx",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", weakDocx)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        JobDescriptionRequest jdReq = new JobDescriptionRequest();
        jdReq.setTitle("Java & ML Software Engineer");
        jdReq.setDescriptionText("Looking for a Java Developer with 2 years experience in Spring Boot, SQLite, Machine Learning, Weka, Apache OpenNLP, and REST APIs.");
        var savedJd = jobDescriptionService.createJobDescription(jdReq);

        List<ScreeningResultDto> results = screeningService.runScreening(savedJd.getId(), null);
        assertTrue(results.size() >= 2);
        assertEquals("Priya Nair", results.get(0).getCandidateName());
        assertTrue(results.get(0).getOverallScore() > results.get(results.size() - 1).getOverallScore());

        String csv = csvExportService.exportScreeningResultsToCsv(results);
        assertTrue(csv.contains("Priya Nair"));
        assertTrue(csv.contains("Overall Relevance Score"));

        mockMvc.perform(get("/api/dashboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalResumesUploaded").isNumber());

        mockMvc.perform(get("/api/screening/export/" + savedJd.getId()))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"));

        mockMvc.perform(post("/api/chat")
                        .contentType("application/json")
                        .content("{\"message\":\"Who is the highest-ranked candidate?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("Priya Nair")));

        mockMvc.perform(post("/api/chat")
                        .contentType("application/json")
                        .content("{\"message\":\"Why did this candidate receive the highest score?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("Skill Match")));

        mockMvc.perform(post("/api/chat")
                        .contentType("application/json")
                        .content("{\"message\":\"Which candidates have Spring Boot experience?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("Priya Nair")));

        mockMvc.perform(post("/api/chat")
                        .contentType("application/json")
                        .content("{\"message\":\"Compare the top three candidates.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("Rank #1")));

        mockMvc.perform(post("/api/chat")
                        .contentType("application/json")
                        .content("{\"message\":\"What skills are missing in Rohan Verma?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("Java")));
    }

    @Test
    void testWekaAndTfidfMonotonicity() {
        double strongWeka = wekaScoringService.predictRelevanceScore(0.9, 0.8, 0.85, 0.85, 0.9);
        double weakWeka = wekaScoringService.predictRelevanceScore(0.1, 0.1, 0.15, 0.1, 0.1);
        assertTrue(strongWeka > weakWeka);

        double simHigh = nlpFeatureService.computeTfidfCosineSimilarity(
                "Java Spring Boot SQLite REST API developer",
                "Experienced Java and Spring Boot developer with SQLite and REST APIs",
                List.of("Accounting and finance resume")
        );
        double simLow = nlpFeatureService.computeTfidfCosineSimilarity(
                "Java Spring Boot SQLite REST API developer",
                "Financial accounting bookkeeping tax audit resume",
                List.of("Experienced Java and Spring Boot developer")
        );
        assertTrue(simHigh > simLow);
    }

    @Test
    void testSemanticSimilarityService() {
        SemanticSimilarityService liveSemantic = new SemanticSimilarityService(nlpFeatureService);
        // Uses fallback or ONNX depending on configuration; verify cosine similarity ordering
        double high = liveSemantic.computeSimilarity(
                "Java Spring Boot backend REST API engineer",
                "Built microservices using Java, Spring Boot, and RESTful APIs"
        );
        double low = liveSemantic.computeSimilarity(
                "Java Spring Boot backend REST API engineer",
                "Experienced pastry chef specializing in French bakery desserts"
        );
        assertTrue(high > low, "Expected relevant text similarity (" + high + ") > unrelated (" + low + ")");
    }

    private byte[] createSamplePdf(String... lines) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                cs.setLeading(15f);
                cs.newLineAtOffset(50, 720);
                for (String line : lines) {
                    cs.showText(line);
                    cs.newLine();
                }
                cs.endText();
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    private byte[] createSampleDocx(String... lines) throws Exception {
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (String line : lines) {
                XWPFParagraph p = doc.createParagraph();
                p.createRun().setText(line);
            }
            doc.write(out);
            return out.toByteArray();
        }
    }
}
