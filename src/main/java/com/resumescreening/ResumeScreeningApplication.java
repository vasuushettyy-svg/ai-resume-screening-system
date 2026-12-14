package com.resumescreening;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Main entry point for the AI-Based Resume Screening System.
 * Ensures local SQLite and file storage directories exist before startup.
 */
@SpringBootApplication
public class ResumeScreeningApplication {

    static {
        System.setProperty("java.awt.headless", "true");
        initializeDataDirectories();
    }

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        initializeDataDirectories();
        SpringApplication.run(ResumeScreeningApplication.class, args);
    }

    private static void initializeDataDirectories() {
        try {
            Files.createDirectories(Paths.get("./data"));
            Files.createDirectories(Paths.get("./data/uploads"));
            Files.createDirectories(Paths.get("./data/photos"));
        } catch (IOException e) {
            throw new IllegalStateException("Failed to create required local data directories", e);
        }
    }
}
