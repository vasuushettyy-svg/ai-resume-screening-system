package com.resumescreening;

import com.resumescreening.dto.JobDescriptionRequest;
import com.resumescreening.dto.ScreeningResultDto;
import com.resumescreening.model.Candidate;
import com.resumescreening.model.User;
import com.resumescreening.repository.UserRepository;
import com.resumescreening.service.*;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.MockMvc;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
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

    @Autowired private UserRepository userRepository;
    @Autowired private com.resumescreening.repository.CandidateRepository candidateRepository;
    @Autowired private com.resumescreening.repository.JobDescriptionRepository jobDescriptionRepository;
    @Autowired private com.resumescreening.repository.ScreeningHistoryRepository screeningHistoryRepository;
    @Autowired private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;
    private MockHttpSession session;
    private User testUser;

    @BeforeEach
    void createAuthenticatedUser() throws Exception {
        String email = "test-" + java.util.UUID.randomUUID() + "@EXAMPLE.COM";
        String username = "test_" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        mockMvc.perform(post("/api/auth/register").contentType("application/json")
                .content("{\"username\":\"" + username + "\",\"email\":\"" + email + "\",\"password\":\"StrongPass123\"}"))
                .andExpect(status().isCreated());
        MvcResult login = mockMvc.perform(post("/api/auth/login").contentType("application/json")
                .content("{\"identifier\":\"" + username + "\",\"password\":\"StrongPass123\"}"))
                .andExpect(status().isOk()).andReturn();
        session = (MockHttpSession) login.getRequest().getSession(false);
        testUser = userRepository.findByEmail(email.toLowerCase(java.util.Locale.ROOT)).orElseThrow();
        assertEquals(email.toLowerCase(java.util.Locale.ROOT), testUser.getEmail());
    }

    @Test
    void authenticationStoresPasswordHashAndProtectsApi() throws Exception {
        assertNotEquals("StrongPass123", testUser.getPasswordHash());
        assertTrue(passwordEncoder.matches("StrongPass123", testUser.getPasswordHash()));
        assertNotNull(testUser.getUsername());
        mockMvc.perform(get("/api/candidates")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(testUser.getUsername()));
        MvcResult caseInsensitiveLogin = mockMvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"identifier\":\"" + testUser.getUsername().toUpperCase(java.util.Locale.ROOT)
                                + "\",\"password\":\"StrongPass123\"}"))
                .andExpect(status().isOk()).andReturn();
        mockMvc.perform(post("/api/auth/logout").session((MockHttpSession) caseInsensitiveLogin.getRequest().getSession(false)))
                .andExpect(status().isNoContent());
        // Existing email-based login requests remain valid for already registered accounts.
        mockMvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"email\":\"" + testUser.getEmail() + "\",\"password\":\"StrongPass123\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.username").value(testUser.getUsername()));
        mockMvc.perform(post("/api/auth/logout").session(session)).andExpect(status().isNoContent());
    }

    @Test
    void registerLogoutThenLoginWithSameUsernameAndEmailKeepsBcryptAccount() throws Exception {
        Long userId = testUser.getId();
        String savedHash = testUser.getPasswordHash();
        assertTrue(savedHash.startsWith("$2a$") || savedHash.startsWith("$2b$") || savedHash.startsWith("$2y$"));
        assertTrue(passwordEncoder.matches("StrongPass123", savedHash));

        mockMvc.perform(post("/api/auth/logout").session(session))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
        assertTrue(session.isInvalid(), "Logout must invalidate the session");
        User afterLogout = userRepository.findById(userId).orElseThrow();
        assertEquals(savedHash, afterLogout.getPasswordHash(), "Logout must not alter stored credentials");

        MvcResult usernameLogin = mockMvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"identifier\":\"" + afterLogout.getUsername() + "\",\"password\":\"StrongPass123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(afterLogout.getUsername()))
                .andReturn();
        MockHttpSession usernameSession = (MockHttpSession) usernameLogin.getRequest().getSession(false);

        mockMvc.perform(post("/api/auth/logout").session(usernameSession))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"identifier\":\"" + afterLogout.getEmail() + "\",\"password\":\"StrongPass123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(afterLogout.getEmail()));

        User afterRelogin = userRepository.findById(userId).orElseThrow();
        assertEquals(savedHash, afterRelogin.getPasswordHash());
    }

    @Test
    void incorrectPasswordReturnsGenericUnauthorizedAndDuplicateEmailDoesNotChangeAccount() throws Exception {
        String savedHash = testUser.getPasswordHash();
        mockMvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"identifier\":\"" + testUser.getUsername() + "\",\"password\":\"WrongPass123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid username/email or password."))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Bad credentials"))));
        mockMvc.perform(post("/api/auth/register").contentType("application/json")
                        .content("{\"username\":\"another_user\",\"email\":\"" + testUser.getEmail().toUpperCase(java.util.Locale.ROOT)
                                + "\",\"password\":\"DifferentPass123\"}"))
                .andExpect(status().isConflict());
        assertEquals(savedHash, userRepository.findById(testUser.getId()).orElseThrow().getPasswordHash());
    }

    @Test
    void registeringAnotherAccountDoesNotClaimOwnerlessLegacyRows() throws Exception {
        Candidate legacyCandidate = new Candidate();
        legacyCandidate.setFullName("Legacy Candidate");
        legacyCandidate.setOriginalFileName("legacy.pdf");
        legacyCandidate.setFileType("PDF");
        legacyCandidate.setFilePath("legacy-resume.pdf");
        candidateRepository.save(legacyCandidate);

        var legacyJob = new com.resumescreening.model.JobDescription();
        legacyJob.setTitle("Legacy Job");
        legacyJob.setDescriptionText("Preserved legacy job");
        jobDescriptionRepository.save(legacyJob);

        var legacyHistory = new com.resumescreening.model.ScreeningHistory();
        legacyHistory.setJobDescriptionId(123L);
        legacyHistory.setJobTitle("Legacy Job");
        legacyHistory.setTotalCandidatesScreened(0);
        legacyHistory.setTopScore(0);
        screeningHistoryRepository.save(legacyHistory);

        mockMvc.perform(post("/api/auth/register").contentType("application/json")
                        .content("{\"username\":\"next_user\",\"email\":\"next-user@example.com\",\"password\":\"StrongPass789\"}"))
                .andExpect(status().isCreated());

        assertNull(candidateRepository.findById(legacyCandidate.getId()).orElseThrow().getOwner());
        assertNull(jobDescriptionRepository.findById(legacyJob.getId()).orElseThrow().getOwner());
        assertNull(screeningHistoryRepository.findById(legacyHistory.getId()).orElseThrow().getOwner());
    }

    @Test
    void usernamesAreValidatedAndUniqueWithoutCaseSensitivity() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType("application/json")
                        .content("{\"username\":\"bad name\",\"email\":\"bad-name@example.com\",\"password\":\"StrongPass123\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/auth/register").contentType("application/json")
                        .content("{\"username\":\"bad!name\",\"email\":\"bad-symbol@example.com\",\"password\":\"StrongPass123\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/auth/register").contentType("application/json")
                        .content("{\"username\":\"" + testUser.getUsername().toUpperCase(java.util.Locale.ROOT)
                                + "\",\"email\":\"duplicate-username@example.com\",\"password\":\"StrongPass123\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void usersCannotAccessAnotherAccountsCandidatesJobsOrExports() throws Exception {
        byte[] resume = createSamplePdf("Morgan Lee", "Education", "B.Tech Computer Science",
                "Technical Skills", "Java Spring Boot", "Projects", "Built a Java API",
                "Work Experience", "2 years experience as Java Developer");
        MvcResult uploaded = mockMvc.perform(multipart("/api/candidates/upload").file(new MockMultipartFile("files", "morgan.pdf", "application/pdf", resume)).session(session))
                .andExpect(status().isOk()).andReturn();
        Integer candidateId = com.jayway.jsonpath.JsonPath.read(uploaded.getResponse().getContentAsString(), "$[0].id");
        JobDescriptionRequest request = new JobDescriptionRequest();
        request.setTitle("Java Engineer"); request.setDescriptionText("Java Spring Boot developer with 2 years experience.");
        var job = jobDescriptionService.createJobDescription(request, testUser);
        screeningService.runScreening(job.getId(), null, testUser.getId());

        String secondEmail = "other-" + java.util.UUID.randomUUID() + "@example.com";
        String secondUsername = "other_" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        mockMvc.perform(post("/api/auth/register").contentType("application/json")
                .content("{\"username\":\"" + secondUsername + "\",\"email\":\"" + secondEmail + "\",\"password\":\"StrongPass456\"}"))
                .andExpect(status().isCreated());
        MvcResult secondLogin = mockMvc.perform(post("/api/auth/login").contentType("application/json")
                .content("{\"identifier\":\"" + secondUsername + "\",\"password\":\"StrongPass456\"}"))
                .andExpect(status().isOk()).andReturn();
        MockHttpSession secondSession = (MockHttpSession) secondLogin.getRequest().getSession(false);

        mockMvc.perform(get("/api/candidates").session(secondSession)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/candidates/" + candidateId).session(secondSession)).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/candidates/" + candidateId + "/photo").session(secondSession)).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/jobs").session(secondSession)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/screening/results/" + job.getId()).session(secondSession)).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/screening/export/" + job.getId()).session(secondSession)).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/screening/history").session(secondSession)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/dashboard").session(secondSession)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalResumesUploaded").value(0));
    }

    @Test
    void duplicateResumeIsRejectedPerUserAndManualPortraitCanBeUploaded() throws Exception {
        byte[] resume = createSamplePdf("Taylor Quinn", "Education", "B.Tech Computer Science",
                "Technical Skills", "Java Spring Boot", "Projects", "Built backend services",
                "Work Experience", "3 years experience as Java Developer");
        MvcResult first = mockMvc.perform(multipart("/api/candidates/upload")
                        .file(new MockMultipartFile("files", "taylor.pdf", "application/pdf", resume)).session(session))
                .andExpect(status().isOk()).andReturn();
        mockMvc.perform(multipart("/api/candidates/upload")
                        .file(new MockMultipartFile("files", "renamed-copy.pdf", "application/pdf", resume)).session(session))
                .andExpect(status().isConflict());
        Integer id = com.jayway.jsonpath.JsonPath.read(first.getResponse().getContentAsString(), "$[0].id");

        BufferedImage portrait = new BufferedImage(80, 120, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream imageBytes = new ByteArrayOutputStream(); ImageIO.write(portrait, "png", imageBytes);
        mockMvc.perform(multipart("/api/candidates/" + id + "/photo").file(new MockMultipartFile("file", "portrait.png", "image/png", imageBytes.toByteArray())).session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hasPhoto").value(true));
        mockMvc.perform(get("/api/candidates/" + id + "/photo").session(session))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith("image/png"));
    }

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
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", weakDocx)).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        JobDescriptionRequest jdReq = new JobDescriptionRequest();
        jdReq.setTitle("Java & ML Software Engineer");
        jdReq.setDescriptionText("Looking for a Java Developer with 2 years experience in Spring Boot, SQLite, Machine Learning, Weka, Apache OpenNLP, and REST APIs.");
        var savedJd = jobDescriptionService.createJobDescription(jdReq, testUser);

        List<ScreeningResultDto> results = screeningService.runScreening(savedJd.getId(), null, testUser.getId());
        assertTrue(results.size() >= 2);
        assertEquals("Priya Nair", results.get(0).getCandidateName());
        assertTrue(results.get(0).getOverallScore() > results.get(results.size() - 1).getOverallScore());

        String csv = csvExportService.exportScreeningResultsToCsv(results);
        assertTrue(csv.contains("Priya Nair"));
        assertTrue(csv.contains("Overall Relevance Score"));

        mockMvc.perform(get("/api/dashboard").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalResumesUploaded").isNumber());

        mockMvc.perform(get("/api/screening/export/" + savedJd.getId()).session(session))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"));

        mockMvc.perform(post("/api/chat")
                        .session(session)
                        .contentType("application/json")
                        .content("{\"message\":\"Who is the highest-ranked candidate?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("Priya Nair")));

        mockMvc.perform(post("/api/chat")
                        .session(session)
                        .contentType("application/json")
                        .content("{\"message\":\"Why did this candidate receive the highest score?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("Skill Match")));

        mockMvc.perform(post("/api/chat")
                        .session(session)
                        .contentType("application/json")
                        .content("{\"message\":\"Which candidates have Spring Boot experience?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("Priya Nair")));

        mockMvc.perform(post("/api/chat")
                        .session(session)
                        .contentType("application/json")
                        .content("{\"message\":\"Compare the top three candidates.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("Rank #1")));

        mockMvc.perform(post("/api/chat")
                        .session(session)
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
