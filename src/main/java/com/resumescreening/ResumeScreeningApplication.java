package com.resumescreening;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;


/**
 * Main entry point for the AI-Based Resume Screening System.
 * Spring Boot entry point. Local filesystem initialization is profile-specific.
 */
@SpringBootApplication
public class ResumeScreeningApplication {

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        SpringApplication.run(ResumeScreeningApplication.class, args);
    }
}
