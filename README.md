# AI-Based Resume Screening System Using Machine Learning

An enterprise-grade, decision-support web application built in **Java 17** with **Spring Boot**, **SQLite**, **Weka**, **Apache OpenNLP**, **Apache PDFBox**, **Apache POI**, **Deep Java Library (DJL) + ONNX Runtime**, **Bootstrap 5**, and **Chart.js**, featuring an offline-first **Candidate Query Assistant** (with optional Google Gemini API enhancement when `GOOGLE_API_KEY` is configured).

---

## Architecture & Major Components

```text
src/main/java/com/resumescreening/
├── ResumeScreeningApplication.java      # Spring Boot entry point & local data folder init
├── config/AppConfig.java                # Storage directories for resumes & display-only photos
├── model/                               # SQLite JPA Entities
│   ├── Candidate.java                   # Extracted resume data (no sensitive demographics)
│   ├── JobDescription.java              # Job profile & extracted required skills
│   ├── ScreeningResult.java             # Transparent scoring metrics, ranks & explanations
│   └── ScreeningHistory.java            # Recent screening activity log
├── repository/                          # Spring Data JPA repositories for SQLite
├── dto/                                 # API data transfer objects
├── service/
│   ├── SkillDictionary.java             # Canonical technical skill ontology & alias matcher
│   ├── NlpFeatureService.java           # Apache OpenNLP tokenization & TF-IDF cosine similarity
│   ├── ResumeParserService.java         # PDFBox & POI text/portrait extraction + sanitization
│   ├── JobDescriptionService.java       # Job requirement & skill extraction
│   ├── SemanticSimilarityService.java   # DJL + ONNX Runtime (all-MiniLM-L6-v2) embeddings
│   ├── WekaScoringService.java          # Weka RandomForest relevance regression scorer
│   ├── ScreeningService.java            # Multi-factor scoring, ranking & explanation engine
│   ├── CsvExportService.java            # CSV report generation
│   └── GeminiChatbotService.java        # Offline-first SQLite Candidate Query Assistant (optional Gemini API)
├── util/
│   └── SampleDataGenerator.java         # Generates 5 synthetic B.E. CSE resumes & 1 sample JD
└── controller/                          # REST API controllers + GlobalExceptionHandler

sample-data/                             # 3 PDFs (1 with portrait), 2 DOCX, 1 sample JD
```

Frontend (`src/main/resources/static/`):
- `index.html`: Responsive Bootstrap 5 **TalentScreen** dashboard (`Recruitment Analytics`) with sidebar navigation (Dashboard, Upload Resumes, Job & Screening, Ranked Results, Candidate Query Assistant).
- `css/styles.css`: Clean flat Slate Navy (`#1E293B`), Off-White (`#F8FAFC`), and Deep Teal (`#0F766E`) enterprise styling.
- `js/app.js`: REST API integration, Chart.js grouped bar & radar charts, candidate inspection modals, CSV export, and Candidate Query Assistant UI.

---

## Fairness & Security Principles

- **Zero Demographic Bias**: Sensitive personal attributes (age, gender, caste, religion, ethnicity, marital status) are stripped during text sanitization and never used in evaluation.
- **Display-Only Photographs**: Embedded resume portraits (if present) are extracted strictly for UI card display and excluded from scoring.
- **Decision-Support Only**: Matching scores measure technical and semantic relevance (`0–100`), never probabilities of hiring success. Final recruitment decisions remain with human reviewers.
- **Offline-First & Secure Key Handling**: Core Candidate Query Assistant questions are answered directly from the local SQLite database with zero external API dependencies. If `GOOGLE_API_KEY` is configured as an environment variable, open-ended queries can optionally use the Gemini API without ever hardcoding credentials.

---

## Prerequisites

- **Java Development Kit (JDK) 17 or 21** (`java` and `javac`)
- **Apache Maven 3.9+** (or the included Maven Wrapper `mvnw.cmd`)
- **VS Code** with *Extension Pack for Java* OR **Eclipse IDE for Enterprise Java and Web Developers**

---

## Running in VS Code

1. Install **Extension Pack for Java** (and optionally **Spring Boot Extension Pack**) in VS Code.
2. Open the project folder (`AI_Based_Resume_Screening_System`) in VS Code.
3. Wait for Maven project import to finish.
4. Press **`F5`** (or open **Run and Debug** and select **"Run AI-Based Resume Screening System"** from `.vscode/launch.json`).
5. Open **http://localhost:8080** in your browser.

---

## Running in Eclipse IDE

1. Open Eclipse IDE and choose **File -> Import... -> Maven -> Existing Maven Projects**.
2. Browse to the `AI_Based_Resume_Screening_System` root directory (containing `pom.xml`) and click **Finish**.
3. Wait for Eclipse `m2e` to resolve dependencies.
4. Right-click `ResumeScreeningApplication.java` (`src/main/java/com/resumescreening/ResumeScreeningApplication.java`) and choose **Run As -> Java Application**.
5. Open **http://localhost:8080** in your browser.

---

## Running from Terminal (PowerShell)

```powershell
# Ensure JAVA_HOME points to JDK 17 or 21
$env:JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"

# Optional: set GOOGLE_API_KEY only if you want Gemini API enhancement for open-ended queries
# $env:GOOGLE_API_KEY="your-api-key"

# Build and run tests
.\mvnw.cmd clean test

# Start the Spring Boot server
.\mvnw.cmd spring-boot:run
```

Open **http://localhost:8080** and upload the synthetic resumes from `sample-data/` along with `sample-data/Java_Backend_Developer_JD.txt` to test the full pipeline.
