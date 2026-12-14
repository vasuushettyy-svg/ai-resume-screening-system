package com.resumescreening.storage;

import com.resumescreening.config.AppConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class ObjectStorageServiceTests {
    @TempDir Path tempDir;

    @Test
    void localStoragePersistsByBucketAndSupportsLegacyAbsolutePaths() throws Exception {
        AppConfig config = new AppConfig();
        ReflectionTestUtils.setField(config, "uploadDir", tempDir.resolve("resumes").toString());
        ReflectionTestUtils.setField(config, "photoDir", tempDir.resolve("photos").toString());
        config.ensureDirectories();
        LocalObjectStorageService storage = new LocalObjectStorageService(config);
        byte[] resume = "resume-bytes".getBytes();
        String key = "users/24/candidate/7/resume.pdf";

        assertEquals(key, storage.store(StorageBuckets.RESUMES, key, resume, "application/pdf"));
        assertTrue(storage.exists(StorageBuckets.RESUMES, key));
        assertArrayEquals(resume, storage.read(StorageBuckets.RESUMES, key));
        assertThrows(IOException.class, () -> storage.store(StorageBuckets.RESUMES, key,
                "different".getBytes(), "application/pdf"));

        Path legacy = tempDir.resolve("old-resume.pdf");
        Files.write(legacy, resume);
        assertArrayEquals(resume, storage.read(StorageBuckets.RESUMES, legacy.toString()));
        storage.delete(StorageBuckets.RESUMES, key);
        assertFalse(storage.exists(StorageBuckets.RESUMES, key));
        assertThrows(IOException.class, () -> storage.store(StorageBuckets.RESUMES, "../escape.pdf", resume, "application/pdf"));
    }

    @Test
    void supabaseStorageUsesPrivateObjectEndpointsAndDoesNotSendOpaqueSecretAsBearerJwt() throws Exception {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SupabaseObjectStorageService storage = new SupabaseObjectStorageService(builder.build(),
                "https://example.supabase.co", "sb_secret_test_secret");
        String key = "users/24/candidates/7/photo.png";
        byte[] png = new byte[]{1, 2, 3};

        server.expect(requestTo("https://example.supabase.co/storage/v1/object/candidate-photos/" + key))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("apikey", "sb_secret_test_secret"))
                .andExpect(headerDoesNotExist("Authorization"))
                .andExpect(header("x-upsert", "false"))
                .andRespond(withStatus(org.springframework.http.HttpStatus.CREATED));
        server.expect(requestTo("https://example.supabase.co/storage/v1/object/authenticated/candidate-photos/" + key))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("apikey", "sb_secret_test_secret"))
                .andExpect(headerDoesNotExist("Authorization"))
                .andRespond(withSuccess(png, MediaType.IMAGE_PNG));

        assertEquals(key, storage.store(StorageBuckets.CANDIDATE_PHOTOS, key, png, "image/png"));
        assertArrayEquals(png, storage.read(StorageBuckets.CANDIDATE_PHOTOS, key));
        server.verify();
    }

    @Test
    void postgresProfileUsesSslFlywayAndValidatedSchemaWithoutSqliteSettings() throws Exception {
        Properties properties = new Properties();
        try (var input = getClass().getResourceAsStream("/application-prod.properties")) {
            assertNotNull(input);
            properties.load(input);
        }
        assertEquals("${DB_URL}", properties.getProperty("spring.datasource.url"));
        assertEquals("org.postgresql.Driver", properties.getProperty("spring.datasource.driver-class-name"));
        assertEquals("validate", properties.getProperty("spring.jpa.hibernate.ddl-auto"));
        assertEquals("true", properties.getProperty("spring.flyway.enabled"));
        assertFalse(properties.getProperty("spring.jpa.database-platform").contains("SQLite"));
        assertEquals("require", properties.getProperty("spring.datasource.hikari.data-source-properties.sslmode"));
        assertNull(properties.getProperty("spring.datasource.hikari.connection-init-sql"));
    }
}
