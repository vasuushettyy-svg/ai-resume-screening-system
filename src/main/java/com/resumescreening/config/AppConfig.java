package com.resumescreening.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Application storage and runtime configuration.
 */
@Configuration
@Profile("local")
public class AppConfig {

    @Value("${app.storage.upload-dir:./data/uploads}")
    private String uploadDir;

    @Value("${app.storage.photo-dir:./data/photos}")
    private String photoDir;

    @PostConstruct
    public void ensureDirectories() throws IOException {
        Files.createDirectories(Paths.get("./data"));
        Files.createDirectories(getUploadPath());
        Files.createDirectories(getPhotoPath());
    }

    public Path getUploadPath() {
        return Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    public Path getPhotoPath() {
        return Paths.get(photoDir).toAbsolutePath().normalize();
    }
}
