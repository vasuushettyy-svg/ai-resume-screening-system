package com.resumescreening.service;

import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Curated technical skills dictionary with canonical names and aliases
 * for reliable, bias-free extraction from resumes and job descriptions.
 */
@Component
public class SkillDictionary {

    private static final Map<String, List<String>> SKILL_ALIASES = new LinkedHashMap<>();

    static {
        // Programming Languages
        SKILL_ALIASES.put("Java", List.of("java", "core java", "java 8", "java 11", "java 17", "java 21", "jdk", "j2ee"));
        SKILL_ALIASES.put("Python", List.of("python"));
        SKILL_ALIASES.put("JavaScript", List.of("javascript", "es6", "ecmascript"));
        SKILL_ALIASES.put("TypeScript", List.of("typescript"));
        SKILL_ALIASES.put("C++", List.of("c++", "cpp"));
        SKILL_ALIASES.put("C#", List.of("c#", "csharp", "c-sharp"));
        SKILL_ALIASES.put("C", List.of("c programming", "embedded c"));
        SKILL_ALIASES.put("Kotlin", List.of("kotlin"));
        SKILL_ALIASES.put("Go", List.of("golang"));
        SKILL_ALIASES.put("SQL", List.of("sql", "t-sql", "pl/sql", "plsql"));

        // Java & Backend Frameworks
        SKILL_ALIASES.put("Spring Boot", List.of("spring boot", "springboot"));
        SKILL_ALIASES.put("Spring Framework", List.of("spring framework", "spring mvc", "spring data", "spring security", "spring cloud"));
        SKILL_ALIASES.put("Hibernate / JPA", List.of("hibernate", "jpa", "spring data jpa"));
        SKILL_ALIASES.put("REST APIs", List.of("rest api", "rest apis", "restful", "restful apis", "web services"));
        SKILL_ALIASES.put("Microservices", List.of("microservices", "microservice architecture"));
        SKILL_ALIASES.put("Maven", List.of("maven", "pom.xml"));
        SKILL_ALIASES.put("Gradle", List.of("gradle"));
        SKILL_ALIASES.put("JUnit", List.of("junit", "mockito", "unit testing"));

        // Frontend
        SKILL_ALIASES.put("HTML5", List.of("html", "html5"));
        SKILL_ALIASES.put("CSS3", List.of("css", "css3", "scss", "sass"));
        SKILL_ALIASES.put("Bootstrap", List.of("bootstrap", "bootstrap 5"));
        SKILL_ALIASES.put("React", List.of("react", "reactjs", "react.js"));
        SKILL_ALIASES.put("Angular", List.of("angular", "angularjs"));
        SKILL_ALIASES.put("Vue.js", List.of("vue", "vuejs", "vue.js"));
        SKILL_ALIASES.put("Node.js", List.of("node.js", "nodejs", "express.js", "expressjs"));
        SKILL_ALIASES.put("Chart.js", List.of("chart.js", "chartjs"));

        // Databases
        SKILL_ALIASES.put("SQLite", List.of("sqlite", "sqlite3"));
        SKILL_ALIASES.put("MySQL", List.of("mysql"));
        SKILL_ALIASES.put("PostgreSQL", List.of("postgresql", "postgres"));
        SKILL_ALIASES.put("Oracle DB", List.of("oracle database", "oracle db"));
        SKILL_ALIASES.put("MongoDB", List.of("mongodb", "mongo"));
        SKILL_ALIASES.put("Redis", List.of("redis"));

        // AI / ML / NLP / Data
        SKILL_ALIASES.put("Machine Learning", List.of("machine learning", "supervised learning", "unsupervised learning", "scikit-learn"));
        SKILL_ALIASES.put("Deep Learning", List.of("deep learning", "neural networks", "cnn", "rnn", "transformers"));
        SKILL_ALIASES.put("Natural Language Processing", List.of("natural language processing", "nlp", "text mining", "tf-idf", "tfidf"));
        SKILL_ALIASES.put("Weka", List.of("weka"));
        SKILL_ALIASES.put("Apache OpenNLP", List.of("opennlp", "apache opennlp"));
        SKILL_ALIASES.put("ONNX Runtime", List.of("onnx", "onnx runtime", "onnxruntime"));
        SKILL_ALIASES.put("Deep Java Library (DJL)", List.of("djl", "deep java library"));
        SKILL_ALIASES.put("TensorFlow", List.of("tensorflow"));
        SKILL_ALIASES.put("PyTorch", List.of("pytorch"));
        SKILL_ALIASES.put("Generative AI / LLMs", List.of("gemini api", "llm", "large language model", "generative ai", "rag", "prompt engineering"));
        SKILL_ALIASES.put("Data Science", List.of("data science", "data analysis", "pandas", "numpy"));

        // Document Parsing & Tools
        SKILL_ALIASES.put("Apache PDFBox", List.of("pdfbox", "apache pdfbox"));
        SKILL_ALIASES.put("Apache POI", List.of("apache poi", "poi-ooxml"));
        SKILL_ALIASES.put("Git", List.of("git", "github", "gitlab", "bitbucket"));
        SKILL_ALIASES.put("Docker", List.of("docker", "containerization"));
        SKILL_ALIASES.put("Kubernetes", List.of("kubernetes", "k8s"));
        SKILL_ALIASES.put("AWS", List.of("aws", "amazon web services", "ec2", "s3", "lambda"));
        SKILL_ALIASES.put("Azure", List.of("azure", "microsoft azure"));
        SKILL_ALIASES.put("Google Cloud", List.of("gcp", "google cloud", "google cloud platform"));
        SKILL_ALIASES.put("Linux", List.of("linux", "ubuntu", "bash", "shell scripting"));
        SKILL_ALIASES.put("CI/CD", List.of("ci/cd", "jenkins", "github actions"));
        SKILL_ALIASES.put("Agile / Scrum", List.of("agile", "scrum", "jira"));
        SKILL_ALIASES.put("Data Structures & Algorithms", List.of("data structures", "algorithms", "dsa", "oop", "object oriented programming"));
    }

    /**
     * Extracts canonical technical skills from input text using boundary-aware matching.
     */
    public List<String> extractSkills(String text) {
        if (text == null || text.isBlank()) {
            return Collections.emptyList();
        }
        String normalized = " " + text.toLowerCase(Locale.ROOT)
                .replaceAll("[\\r\\n\\t,;()\\[\\]{}|/]+", " ") + " ";

        List<String> found = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : SKILL_ALIASES.entrySet()) {
            String canonical = entry.getKey();
            for (String alias : entry.getValue()) {
                if (containsAlias(normalized, alias)) {
                    found.add(canonical);
                    break;
                }
            }
        }
        return found;
    }

    private boolean containsAlias(String normalizedText, String alias) {
        String quoted = Pattern.quote(alias.toLowerCase(Locale.ROOT));
        Pattern pattern = Pattern.compile("(?<![a-z0-9_+#])" + quoted + "(?![a-z0-9_+#])");
        Matcher matcher = pattern.matcher(normalizedText);
        return matcher.find();
    }
}
