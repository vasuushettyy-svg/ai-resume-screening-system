package com.resumescreening.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Map;

/** Server-only Supabase Storage REST client. Buckets remain private; application ownership is checked before reads. */
@Service
@Profile("prod")
public class SupabaseObjectStorageService implements ObjectStorageService {
    private final RestClient restClient;
    private final String baseUrl;
    private final String secretKey;

    @Autowired
    public SupabaseObjectStorageService(RestClient.Builder builder,
                                       @Value("${app.storage.supabase.url:}") String baseUrl,
                                       @Value("${app.storage.supabase.secret-key:}") String secretKey,
                                       @Value("${app.storage.supabase.connect-timeout:10s}") Duration connectTimeout,
                                       @Value("${app.storage.supabase.read-timeout:60s}") Duration readTimeout) {
        this(createClient(builder, connectTimeout, readTimeout), baseUrl, secretKey);
    }

    public SupabaseObjectStorageService(RestClient restClient, String baseUrl, String secretKey) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.replaceAll("/+$", "");
        this.secretKey = secretKey == null ? "" : secretKey;
        this.restClient = restClient;
        if (this.baseUrl.isBlank() || this.secretKey.isBlank()) {
            throw new IllegalStateException("SUPABASE_URL and SUPABASE_SECRET_KEY must be configured for the prod profile.");
        }
        URI serviceUri = URI.create(this.baseUrl);
        if (!"https".equalsIgnoreCase(serviceUri.getScheme())) {
            throw new IllegalStateException("SUPABASE_URL must use HTTPS.");
        }
    }

    private static RestClient createClient(RestClient.Builder builder, Duration connectTimeout, Duration readTimeout) {
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        return builder.requestFactory(requestFactory).build();
    }

    @Override
    public String store(String bucket, String key, byte[] content, String contentType) throws IOException {
        validate(bucket, key);
        try {
            restClient.post().uri(objectUri(bucket, key)).headers(this::applyHeaders)
                    .contentType(MediaType.parseMediaType(contentType))
                    .header("x-upsert", "false").body(content).retrieve().toBodilessEntity();
            return key;
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 400 || ex.getStatusCode().value() == 409) {
                byte[] existing = read(bucket, key);
                if (MessageDigest.isEqual(sha256(existing), sha256(content))) return key;
                throw new IOException("A different object already exists at the requested Supabase key.", ex);
            }
            throw storageError("upload", ex);
        }
    }

    @Override
    public byte[] read(String bucket, String reference) throws IOException {
        validate(bucket, reference);
        try {
            return restClient.get().uri(objectUri(bucket, reference, true)).headers(this::applyHeaders)
                    .retrieve().body(byte[].class);
        } catch (RestClientResponseException ex) {
            throw storageError("read", ex);
        }
    }

    @Override
    public boolean exists(String bucket, String reference) {
        try {
            read(bucket, reference);
            return true;
        } catch (StorageObjectNotFoundException ex) {
            return false;
        } catch (IOException ex) {
            throw new UncheckedIOException("Unable to check Supabase Storage object.", ex);
        }
    }

    @Override
    public void delete(String bucket, String reference) throws IOException {
        validate(bucket, reference);
        try {
            restClient.method(org.springframework.http.HttpMethod.DELETE)
                    .uri(baseUrl + "/storage/v1/object/" + bucket)
                    .headers(this::applyHeaders)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("prefixes", List.of(reference)))
                    .retrieve().toBodilessEntity();
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() != 404) throw storageError("delete", ex);
        }
    }

    private void applyHeaders(org.springframework.http.HttpHeaders headers) {
        headers.set("apikey", secretKey);
        // New Supabase sb_secret keys are opaque API keys, not JWT bearer tokens.
        // Legacy service_role JWTs still need the Authorization header.
        if (!secretKey.startsWith("sb_secret_")) headers.setBearerAuth(secretKey);
    }

    private URI objectUri(String bucket, String key) {
        return objectUri(bucket, key, false);
    }

    private URI objectUri(String bucket, String key, boolean authenticatedDownload) {
        String prefix = authenticatedDownload ? "/storage/v1/object/authenticated/" : "/storage/v1/object/";
        return URI.create(baseUrl + prefix + bucket + "/" + UriUtils.encodePath(key, StandardCharsets.UTF_8));
    }

    private void validate(String bucket, String key) {
        if (!StorageBuckets.isAllowed(bucket)) throw new IllegalArgumentException("Unsupported storage bucket.");
        if (key == null || key.isBlank() || key.startsWith("/") || key.contains(".."))
            throw new IllegalArgumentException("Invalid storage object key.");
    }

    private IOException storageError(String operation, RestClientResponseException ex) {
        if (ex.getStatusCode().value() == 404) return new StorageObjectNotFoundException("Storage object was not found.", ex);
        return new IOException("Supabase Storage " + operation + " failed with HTTP " + ex.getStatusCode().value() + ".", ex);
    }

    private byte[] sha256(byte[] value) {
        try { return MessageDigest.getInstance("SHA-256").digest(value); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 is unavailable", e); }
    }

    static class StorageObjectNotFoundException extends IOException {
        StorageObjectNotFoundException(String message, Throwable cause) { super(message, cause); }
    }
}
