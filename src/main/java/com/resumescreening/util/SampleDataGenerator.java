package com.resumescreening.util;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * Generates 5 realistic synthetic Indian B.E. CSE candidate resumes (3 PDFs, 2 DOCX,
 * including one embedded portrait photograph) and 1 sample Java Backend Developer
 * job description inside ./sample-data/ for demonstration and testing.
 */
public class SampleDataGenerator {

    public static void main(String[] args) throws IOException {
        Path outDir = Paths.get("sample-data");
        Files.createDirectories(outDir);

        // 1. PDF with embedded portrait photo (Strongest Java Backend + ML profile)
        createPdfResume(
                outDir.resolve("01_Ananya_Kulkarni_Resume.pdf"),
                true,
                List.of(
                        "Ananya Kulkarni",
                        "Bengaluru, Karnataka | ananya.kulkarni@example.in | +91-98450-11223",
                        "",
                        "Education",
                        "B.E. in Computer Science and Engineering, R.V. College of Engineering (VTU), Bengaluru",
                        "CGPA: 9.1 / 10.0 (2020 - 2024)",
                        "",
                        "Technical Skills",
                        "Java 17, Spring Boot, Spring Data JPA, Hibernate, REST APIs, SQLite, MySQL, PostgreSQL,",
                        "Microservices, Docker, Git, Maven, JUnit, Machine Learning, Weka, Apache OpenNLP, HTML5, CSS3, Bootstrap",
                        "",
                        "Projects",
                        "1. Distributed Order & Inventory Service (Java, Spring Boot, PostgreSQL, Docker, REST APIs)",
                        "   Designed and implemented a microservices backend with JWT security, JPA caching, and JUnit tests.",
                        "2. Automated Document Classifier (Java, Weka, Apache OpenNLP, Apache PDFBox)",
                        "   Built an NLP text classification pipeline achieving clean multi-class document routing.",
                        "",
                        "Work Experience",
                        "Software Engineer Intern - FinTech Systems Bengaluru (Jan 2024 - Jul 2024)",
                        "2 years experience across academic & internship backend engineering using Java, Spring Boot, SQLite, and REST APIs."
                )
        );

        // 2. PDF (Strong Java Backend / Microservices profile, no ML)
        createPdfResume(
                outDir.resolve("02_Karthik_Reddy_Resume.pdf"),
                false,
                List.of(
                        "Karthik Reddy",
                        "Hyderabad, Telangana | karthik.reddy@example.in | +91-98480-22334",
                        "",
                        "Education",
                        "B.E. in Computer Science and Engineering, BMS College of Engineering (VTU), Bengaluru",
                        "CGPA: 8.6 / 10.0 (2019 - 2023)",
                        "",
                        "Technical Skills",
                        "Java, Spring Boot, Spring Framework, Hibernate / JPA, REST APIs, Microservices, MySQL, Redis, Maven, Git, Linux",
                        "",
                        "Projects",
                        "1. Campus Placement Portal Backend (Java, Spring Boot, MySQL, REST APIs)",
                        "   Developed role-based RESTful APIs and automated student eligibility filtering for 1,200+ students.",
                        "2. Library Inventory Tracker (Java, SQLite, JDBC, Maven)",
                        "   Built desktop and web sync utility with transaction-safe SQLite queries.",
                        "",
                        "Work Experience",
                        "Junior Java Developer - CloudBridge Solutions (Jul 2023 - Present)",
                        "1.5 years experience developing enterprise Spring Boot APIs, optimizing SQL queries, and writing JUnit tests."
                )
        );

        // 3. PDF (Frontend / MERN stack focus, limited Java)
        createPdfResume(
                outDir.resolve("03_Sneha_Deshmukh_Resume.pdf"),
                false,
                List.of(
                        "Sneha Deshmukh",
                        "Pune, Maharashtra | sneha.deshmukh@example.in | +91-98220-33445",
                        "",
                        "Education",
                        "B.E. in Computer Science and Engineering, Pune Institute of Computer Technology (SPPU), Pune",
                        "CGPA: 8.8 / 10.0 (2020 - 2024)",
                        "",
                        "Technical Skills",
                        "JavaScript, TypeScript, React, Node.js, HTML5, CSS3, Bootstrap, MongoDB, Git, REST APIs, Java",
                        "",
                        "Projects",
                        "1. Real-Time Collaborative Study Board (React, Node.js, MongoDB, WebSockets)",
                        "   Created responsive single-page web application with Bootstrap 5 and real-time canvas updates.",
                        "2. Student Attendance Dashboard (HTML5, CSS3, JavaScript, Chart.js)",
                        "   Implemented interactive data visualization charts for semester attendance analytics.",
                        "",
                        "Work Experience",
                        "Frontend Engineering Intern - WebCraft Pune (Jun 2023 - Dec 2023)",
                        "0.5 years experience building responsive UI components and consuming REST APIs."
                )
        );

        // 4. DOCX (Balanced Java + Data Science / ML profile)
        createDocxResume(
                outDir.resolve("04_Vikram_Joshi_Resume.docx"),
                List.of(
                        "Vikram Joshi",
                        "Mysuru, Karnataka | vikram.joshi@example.in | +91-99001-44556",
                        "",
                        "Education",
                        "B.E. in Computer Science and Engineering, SJCE (JSS Science and Technology University), Mysuru",
                        "CGPA: 8.4 / 10.0 (2020 - 2024)",
                        "",
                        "Technical Skills",
                        "Java, Python, Spring Boot, SQL, SQLite, Machine Learning, Natural Language Processing, Weka, Apache POI, Git, Maven",
                        "",
                        "Projects",
                        "1. Smart Resume Keyword Analyzer (Java, Apache OpenNLP, Apache POI, SQLite)",
                        "   Extracted structured sections from DOCX resumes and ranked skills against job postings.",
                        "2. Student Performance Predictor (Weka, Java, Data Structures & Algorithms)",
                        "   Trained RandomForest classifiers in Weka to identify at-risk academic cohorts.",
                        "",
                        "Work Experience",
                        "Software Development Intern - Mysuru Tech Labs (Jan 2024 - Jun 2024)",
                        "1 year experience working on Java backend utilities, SQLite reporting, and ML feature pipelines."
                )
        );

        // 5. DOCX (Embedded Systems / C++ focus, minimal Java backend overlap)
        createDocxResume(
                outDir.resolve("05_Meera_Iyer_Resume.docx"),
                List.of(
                        "Meera Iyer",
                        "Chennai, Tamil Nadu | meera.iyer@example.in | +91-98401-55667",
                        "",
                        "Education",
                        "B.E. in Computer Science and Engineering, SSN College of Engineering (Anna University), Chennai",
                        "CGPA: 8.9 / 10.0 (2020 - 2024)",
                        "",
                        "Technical Skills",
                        "C, C++, Linux, Python, Data Structures & Algorithms, Git, SQL",
                        "",
                        "Projects",
                        "1. IoT Smart Energy Meter Firmware (Embedded C, C++, Linux)",
                        "   Designed low-latency sensor telemetry collector over serial UART and MQTT.",
                        "2. Network Packet Analyzer (C++, Linux, TCP/IP)",
                        "   Built command-line packet inspection utility for local campus diagnostics.",
                        "",
                        "Work Experience",
                        "Embedded Systems Intern - AutoCore Chennai (May 2023 - Nov 2023)",
                        "0.5 years experience writing C/C++ firmware modules and Linux shell automation scripts."
                )
        );

        // 6. Sample Java Backend Developer Job Description
        String sampleJd = """
                Job Title: Java Backend Developer

                Role Overview:
                We are seeking a B.E. CSE graduate or Junior Java Backend Developer with 1.5+ years of experience (including internships/projects) to design, build, and maintain scalable backend services.

                Required Technical Skills:
                - Strong proficiency in Core Java (Java 17) and Object-Oriented Programming
                - Hands-on experience with Spring Boot, Spring Framework, and Hibernate / JPA
                - Designing and consuming REST APIs and Microservices
                - Relational database experience with SQLite, MySQL, or PostgreSQL
                - Build & quality tooling: Maven, Git, JUnit
                - Familiarity with Docker, Linux, and Machine Learning / NLP concepts (Weka or OpenNLP) is a strong plus

                Responsibilities:
                - Implement clean, modular RESTful backend services using Spring Boot.
                - Model and persist structured application data in relational databases.
                - Collaborate with frontend teams and write unit/integration tests using JUnit.
                """;
        Files.writeString(outDir.resolve("Java_Backend_Developer_JD.txt"), sampleJd, StandardCharsets.UTF_8);
    }

    private static void createPdfResume(Path target, boolean includePhoto, List<String> lines) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);

            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                if (includePhoto) {
                    byte[] avatarPng = generateSyntheticPortraitPng();
                    PDImageXObject pdImage = PDImageXObject.createFromByteArray(doc, avatarPng, "portrait.png");
                    cs.drawImage(pdImage, 465, 675, 80, 90);
                }

                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10.5f);
                cs.setLeading(14.5f);
                cs.newLineAtOffset(45, 745);
                for (String line : lines) {
                    cs.showText(line);
                    cs.newLine();
                }
                cs.endText();
            }
            doc.save(target.toFile());
        }
    }

    private static void createDocxResume(Path target, List<String> lines) throws IOException {
        try (XWPFDocument doc = new XWPFDocument()) {
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                XWPFParagraph p = doc.createParagraph();
                XWPFRun run = p.createRun();
                run.setText(line);
                if (i == 0 || line.equals("Education") || line.equals("Technical Skills")
                        || line.equals("Projects") || line.equals("Work Experience")) {
                    run.setBold(true);
                }
            }
            try (var fos = Files.newOutputStream(target)) {
                doc.write(fos);
            }
        }
    }

    private static byte[] generateSyntheticPortraitPng() throws IOException {
        int w = 160;
        int h = 180;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Clean corporate slate/teal background
        g.setColor(new Color(241, 245, 249));
        g.fillRect(0, 0, w, h);
        g.setColor(new Color(15, 118, 110));
        g.fillRect(0, 0, w, 12);

        // Stylized silhouette portrait (for display-only UI demonstration)
        g.setColor(new Color(30, 41, 59));
        g.fillOval(50, 32, 60, 60);
        g.fillRoundRect(26, 102, 108, 70, 36, 36);

        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        g.drawString("AK", 65, 69);

        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }
}
