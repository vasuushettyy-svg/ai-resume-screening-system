package com.resumescreening.storage;

import com.resumescreening.config.AppConfig;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

@Service
@Profile("local")
public class LocalObjectStorageService implements ObjectStorageService {
    private final AppConfig appConfig;

    public LocalObjectStorageService(AppConfig appConfig) {
        this.appConfig = appConfig;
    }

    @Override
    public String store(String bucket, String key, byte[] content, String contentType) throws IOException {
        Path path = resolve(bucket, key);
        Files.createDirectories(path.getParent());
        if (Files.exists(path)) {
            if (MessageDigest.isEqual(sha256(Files.readAllBytes(path)), sha256(content))) return key;
            throw new IOException("A different local object already exists at the requested key.");
        }
        Files.write(path, content, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        return key;
    }

    @Override
    public byte[] read(String bucket, String reference) throws IOException {
        return Files.readAllBytes(resolve(bucket, reference));
    }

    @Override
    public boolean exists(String bucket, String reference) {
        try {
            return Files.isRegularFile(resolve(bucket, reference));
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to resolve local storage object.", e);
        }
    }

    @Override
    public void delete(String bucket, String reference) throws IOException {
        Files.deleteIfExists(resolve(bucket, reference));
    }

    private Path resolve(String bucket, String reference) throws IOException {
        if (!StorageBuckets.isAllowed(bucket)) throw new IllegalArgumentException("Unsupported storage bucket.");
        if (reference == null || reference.isBlank()) throw new IllegalArgumentException("Storage reference is required.");
        Path value = Path.of(reference);
        Path root = (StorageBuckets.RESUMES.equals(bucket) ? appConfig.getUploadPath() : appConfig.getPhotoPath())
                .toAbsolutePath().normalize();
        Path resolved = value.isAbsolute() ? value.toAbsolutePath().normalize() : root.resolve(value).normalize();
        if (!value.isAbsolute() && !resolved.startsWith(root)) throw new IOException("Storage key is outside its configured directory.");
        return resolved;
    }

    private byte[] sha256(byte[] value) {
        try { return MessageDigest.getInstance("SHA-256").digest(value); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 is unavailable", e); }
    }
}
