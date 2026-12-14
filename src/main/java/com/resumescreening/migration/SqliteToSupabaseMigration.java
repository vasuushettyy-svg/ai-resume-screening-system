package com.resumescreening.migration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.resumescreening.storage.ObjectStorageService;
import com.resumescreening.storage.StorageBuckets;
import com.resumescreening.storage.SupabaseObjectStorageService;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;

/** Explicit, retry-safe data copy. This is a CLI entry point and is never run by the web application. */
public final class SqliteToSupabaseMigration {
    private static final List<String> TABLES = List.of(
            "app_users", "job_descriptions", "candidates", "screening_results", "screening_history");
    private static final String DEFAULT_SQLITE_URL = "jdbc:sqlite:file:./data/resume_screening.db?mode=ro";

    private SqliteToSupabaseMigration() {}

    public static void main(String[] args) throws Exception {
        MigrationReport report = new MigrationReport();
        Path reportPath = Path.of(env("MIGRATION_REPORT", "./supabase-migration-report.json"));
        try {
            migrate(report);
            report.complete = true;
        } catch (Exception e) {
            report.error = Objects.toString(e.getMessage(), e.getClass().getSimpleName());
            throw e;
        } finally {
            report.finishedAt = LocalDateTime.now().toString();
            Path parent = reportPath.toAbsolutePath().normalize().getParent();
            if (parent != null) Files.createDirectories(parent);
            Files.writeString(reportPath.toAbsolutePath().normalize(), new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(report));
        }
    }

    private static void migrate(MigrationReport report) throws Exception {
        String sourceUrl = env("SQLITE_SOURCE_URL", DEFAULT_SQLITE_URL);
        String targetUrl = required("DB_URL");
        String targetUser = required("DB_USERNAME");
        String targetPassword = required("DB_PASSWORD");
        boolean dryRun = Boolean.parseBoolean(env("MIGRATION_DRY_RUN", "false"));
        report.dryRun = dryRun;
        if (!dryRun && !"MIGRATE_SQLITE_TO_SUPABASE".equals(System.getenv("CONFIRM_DATA_MIGRATION"))) {
            throw new IllegalStateException("Set CONFIRM_DATA_MIGRATION=MIGRATE_SQLITE_TO_SUPABASE to authorize database and storage writes.");
        }

        try (Connection source = DriverManager.getConnection(sourceUrl);
             Connection target = DriverManager.getConnection(targetUrl, targetProperties(targetUser, targetPassword))) {
            source.setReadOnly(true);
            Long explicitLegacyOwner = optionalLong(System.getenv("MIGRATION_LEGACY_OWNER_ID"));
            List<Map<String, Object>> users = readRows(source, "app_users");
            List<Map<String, Object>> jobs = readRows(source, "job_descriptions");
            List<Map<String, Object>> sourceCandidates = readRows(source, "candidates");
            List<Map<String, Object>> results = readRows(source, "screening_results");
            List<Map<String, Object>> history = readRows(source, "screening_history");
            report.sourceCounts.put("app_users", users.size());
            report.sourceCounts.put("job_descriptions", jobs.size());
            report.sourceCounts.put("candidates", sourceCandidates.size());
            report.sourceCounts.put("screening_results", results.size());
            report.sourceCounts.put("screening_history", history.size());

            boolean ownerWillBeImported = explicitLegacyOwner != null && users.stream()
                    .anyMatch(user -> number(user.get("id")).longValue() == explicitLegacyOwner);
            if (explicitLegacyOwner != null && !ownerWillBeImported && !rowExists(target, "app_users", explicitLegacyOwner)) {
                throw new IllegalStateException("MIGRATION_LEGACY_OWNER_ID does not identify an imported/target user.");
            }
            validateSourceAccountUniqueness(users);
            List<Map<String, Object>> preparedJobs = applyExplicitLegacyOwner(jobs, explicitLegacyOwner);
            List<Map<String, Object>> preparedCandidates = new ArrayList<>();
            for (Map<String, Object> sourceRow : sourceCandidates) {
                preparedCandidates.add(applyExplicitLegacyOwner(sourceRow, explicitLegacyOwner));
            }
            List<Map<String, Object>> preparedHistory = applyExplicitLegacyOwner(history, explicitLegacyOwner);
            validateSourceReferences(target, users, preparedJobs, preparedCandidates, results, preparedHistory);

            List<FilePlan> filePlans = new ArrayList<>();
            for (Map<String, Object> row : preparedCandidates) {
                prepareCandidateFiles(row, filePlans, report, dryRun);
            }
            report.ownerlessRowsPreserved = countOwnerless(preparedJobs) + countOwnerless(preparedCandidates) + countOwnerless(preparedHistory);

            // Fail before uploading anything if an ID or unique account value would overwrite/conflict.
            for (String table : TABLES) {
                List<Map<String, Object>> rows = switch (table) {
                    case "app_users" -> users;
                    case "job_descriptions" -> preparedJobs;
                    case "candidates" -> preparedCandidates;
                    case "screening_results" -> results;
                    case "screening_history" -> preparedHistory;
                    default -> throw new IllegalStateException("Unexpected table.");
                };
                preflightRows(target, table, rows, report);
            }
            preflightUserUniqueValues(target, users);

            if (!dryRun) {
                ObjectStorageService storage = new SupabaseObjectStorageService(RestClient.builder(),
                        required("SUPABASE_URL"), required("SUPABASE_SECRET_KEY"),
                        java.time.Duration.ofSeconds(10), java.time.Duration.ofSeconds(60));
                for (FilePlan file : filePlans) {
                    storage.store(file.bucket, file.key, file.bytes, file.contentType);
                    String remoteHash = sha256(storage.read(file.bucket, file.key));
                    if (!file.sha256.equals(remoteHash)) throw new IOException("Storage hash verification failed for candidate " + file.candidateId + ".");
                    report.verifiedObjects++;
                    report.files.add(new FileReport(file.candidateId, file.bucket, file.key, file.sha256, true));
                }
            } else {
                for (FilePlan file : filePlans) report.files.add(new FileReport(file.candidateId, file.bucket, file.key, file.sha256, false));
            }

            if (!dryRun) {
                target.setAutoCommit(false);
                try {
                    importRows(target, "app_users", users, report);
                    importRows(target, "job_descriptions", preparedJobs, report);
                    importRows(target, "candidates", preparedCandidates, report);
                    importRows(target, "screening_results", results, report);
                    importRows(target, "screening_history", preparedHistory, report);
                    verifyRows(target, "app_users", users);
                    verifyRows(target, "job_descriptions", preparedJobs);
                    verifyRows(target, "candidates", preparedCandidates);
                    verifyRows(target, "screening_results", results);
                    verifyRows(target, "screening_history", preparedHistory);
                    resetIdentitySequences(target);
                    target.commit();
                    for (String table : TABLES) report.targetCounts.put(table, countRows(target, table));
                } catch (Exception e) {
                    target.rollback();
                    throw e;
                } finally {
                    target.setAutoCommit(true);
                }
            } else {
                for (String table : TABLES) report.targetCounts.put(table, countRows(target, table));
            }
        }
    }

    private static void prepareCandidateFiles(Map<String, Object> row, List<FilePlan> plans,
                                              MigrationReport report, boolean dryRun) throws IOException {
        long candidateId = number(row.get("id")).longValue();
        Long ownerId = row.get("owner_id") == null ? null : number(row.get("owner_id")).longValue();
        String accountFolder = ownerId == null ? "legacy-unassigned" : "users/" + ownerId;
        Path originalResume = existingLocalFile(row.get("file_path"), "resume", candidateId);
        byte[] resumeBytes = Files.readAllBytes(originalResume);
        String resumeHash = sha256(resumeBytes);
        String storedHash = Objects.toString(row.get("resume_sha256"), "");
        if (!storedHash.isBlank() && !storedHash.equalsIgnoreCase(resumeHash)) {
            throw new IOException("Resume hash does not match the SQLite record for candidate " + candidateId + ".");
        }
        row.put("resume_sha256", resumeHash);
        String extension = "DOCX".equalsIgnoreCase(Objects.toString(row.get("file_type"), "")) ? "docx" : "pdf";
        String prefix = accountFolder + "/candidates/" + candidateId;
        String resumeKey = prefix + "/resume-" + resumeHash + "." + extension;
        row.put("file_path", resumeKey);
        plans.add(new FilePlan(candidateId, StorageBuckets.RESUMES, resumeKey, resumeBytes,
                "DOCX".equals(extension.toUpperCase(Locale.ROOT))
                        ? "application/vnd.openxmlformats-officedocument.wordprocessingml.document" : "application/pdf", resumeHash));

        Object oldPhoto = row.get("photo_path");
        if (oldPhoto != null && !Objects.toString(oldPhoto, "").isBlank()) {
            Path originalPhoto = existingLocalFile(oldPhoto, "photo", candidateId);
            byte[] photoBytes = Files.readAllBytes(originalPhoto);
            String photoHash = sha256(photoBytes);
            String photoKey = prefix + "/photo-" + photoHash + ".png";
            row.put("photo_path", photoKey);
            plans.add(new FilePlan(candidateId, StorageBuckets.CANDIDATE_PHOTOS, photoKey, photoBytes, "image/png", photoHash));
        } else if (Boolean.TRUE.equals(row.get("has_photo"))) {
            throw new IOException("Candidate " + candidateId + " is marked as having a photo but has no readable photo file.");
        }
    }

    private static Path existingLocalFile(Object value, String type, long candidateId) throws IOException {
        if (value == null || value.toString().isBlank()) throw new IOException("Candidate " + candidateId + " has no local " + type + " reference.");
        Path path = Path.of(value.toString()).toAbsolutePath().normalize();
        if (!Files.isRegularFile(path)) throw new IOException("Local " + type + " file is missing for candidate " + candidateId + ": " + path);
        return path;
    }

    private static List<Map<String, Object>> applyExplicitLegacyOwner(List<Map<String, Object>> rows, Long owner) {
        List<Map<String, Object>> copy = new ArrayList<>();
        for (Map<String, Object> row : rows) copy.add(applyExplicitLegacyOwner(row, owner));
        return copy;
    }

    private static Map<String, Object> applyExplicitLegacyOwner(Map<String, Object> row, Long owner) {
        Map<String, Object> copy = new LinkedHashMap<>(row);
        if (owner != null && copy.containsKey("owner_id") && copy.get("owner_id") == null) copy.put("owner_id", owner);
        return copy;
    }

    private static int countOwnerless(List<Map<String, Object>> rows) {
        return (int) rows.stream().filter(r -> r.containsKey("owner_id") && r.get("owner_id") == null).count();
    }

    private static void validateSourceReferences(Connection target, List<Map<String, Object>> users,
                                                 List<Map<String, Object>> jobs,
                                                 List<Map<String, Object>> candidates,
                                                 List<Map<String, Object>> results,
                                                 List<Map<String, Object>> history) throws SQLException {
        Set<Long> userIds = ids(users);
        Set<Long> jobIds = ids(jobs);
        Set<Long> candidateIds = ids(candidates);
        for (Map<String, Object> row : jobs) validateOwnerReference(target, row, userIds, "job description");
        for (Map<String, Object> row : candidates) validateOwnerReference(target, row, userIds, "candidate");
        for (Map<String, Object> row : history) validateOwnerReference(target, row, userIds, "screening history");
        for (Map<String, Object> row : results) {
            long candidateId = number(row.get("candidate_id")).longValue();
            long jobId = number(row.get("job_description_id")).longValue();
            if (!candidateIds.contains(candidateId) && !rowExists(target, "candidates", candidateId))
                throw new IllegalStateException("A screening result references a missing candidate " + candidateId + ".");
            if (!jobIds.contains(jobId) && !rowExists(target, "job_descriptions", jobId))
                throw new IllegalStateException("A screening result references a missing job description " + jobId + ".");
        }
    }

    private static void validateOwnerReference(Connection target, Map<String, Object> row,
                                               Set<Long> userIds, String recordType) throws SQLException {
        if (row.get("owner_id") == null) return;
        long ownerId = number(row.get("owner_id")).longValue();
        if (!userIds.contains(ownerId) && !rowExists(target, "app_users", ownerId))
            throw new IllegalStateException("A " + recordType + " references missing owner account " + ownerId + ".");
    }

    private static Set<Long> ids(List<Map<String, Object>> rows) {
        Set<Long> ids = new HashSet<>();
        for (Map<String, Object> row : rows) ids.add(number(row.get("id")).longValue());
        return ids;
    }

    private static List<Map<String, Object>> readRows(Connection connection, String table) throws SQLException {
        if (!TABLES.contains(table)) throw new IllegalArgumentException("Unsupported table.");
        List<Map<String, Object>> rows = new ArrayList<>();
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery("SELECT * FROM " + table + " ORDER BY id")) {
            ResultSetMetaData meta = result.getMetaData();
            while (result.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    String name = meta.getColumnLabel(i).toLowerCase(Locale.ROOT);
                    Object value = result.getObject(i);
                    row.put(name, normalizeForColumn(name, value));
                }
                rows.add(row);
            }
        }
        return rows;
    }

    private static Object normalizeForColumn(String name, Object value) {
        if (value == null) return null;
        if (name.endsWith("_at")) return localDateTime(value);
        if ("has_photo".equals(name)) return value instanceof Boolean b ? b : number(value).intValue() != 0;
        if (Set.of("id", "owner_id", "candidate_id", "job_description_id").contains(name)) return number(value).longValue();
        if (Set.of("estimated_experience_years", "required_experience_years", "overall_score", "skill_match_score", "tfidf_score", "semantic_score", "project_relevance_score", "experience_relevance_score", "weka_score", "top_score").contains(name)) return number(value).doubleValue();
        if (Set.of("rank_position", "total_candidates_screened").contains(name)) return number(value).intValue();
        return value.toString();
    }

    private static LocalDateTime localDateTime(Object value) {
        if (value instanceof Timestamp timestamp) return timestamp.toLocalDateTime();
        String text = value.toString().replace(' ', 'T');
        return LocalDateTime.parse(text);
    }

    private static Number number(Object value) {
        if (value instanceof Number n) return n;
        return new BigDecimal(value.toString());
    }

    private static void preflightRows(Connection target, String table, List<Map<String, Object>> rows,
                                      MigrationReport report) throws SQLException {
        for (Map<String, Object> row : rows) {
            Long id = number(row.get("id")).longValue();
            Map<String, Object> targetRow = selectById(target, table, id);
            if (targetRow == null) continue;
            if (!equivalent(row, targetRow)) throw new IllegalStateException("Target " + table + " row " + id + " exists with different values; refusing to overwrite it.");
            report.rowsAlreadyPresent.merge(table, 1, Integer::sum);
        }
    }

    private static void preflightUserUniqueValues(Connection target, List<Map<String, Object>> rows) throws SQLException {
        for (Map<String, Object> row : rows) {
            long id = number(row.get("id")).longValue();
            try (PreparedStatement email = target.prepareStatement("SELECT id FROM app_users WHERE LOWER(email)=LOWER(?) AND id<>?")) {
                email.setString(1, row.get("email").toString()); email.setLong(2, id);
                try (ResultSet rs = email.executeQuery()) { if (rs.next()) throw new IllegalStateException("An email in SQLite is already assigned to a different PostgreSQL account ID."); }
            }
            if (row.get("username") != null) {
                try (PreparedStatement username = target.prepareStatement("SELECT id FROM app_users WHERE LOWER(username)=LOWER(?) AND id<>?")) {
                    username.setString(1, row.get("username").toString()); username.setLong(2, id);
                    try (ResultSet rs = username.executeQuery()) { if (rs.next()) throw new IllegalStateException("A username in SQLite is already assigned to a different PostgreSQL account ID."); }
                }
            }
        }
    }

    private static void validateSourceAccountUniqueness(List<Map<String, Object>> users) {
        Set<String> emails = new HashSet<>();
        Set<String> usernames = new HashSet<>();
        for (Map<String, Object> row : users) {
            String email = Objects.toString(row.get("email"), "").toLowerCase(Locale.ROOT);
            if (!emails.add(email)) throw new IllegalStateException("SQLite contains email addresses that collide case-insensitively; resolve them before migration.");
            Object usernameValue = row.get("username");
            if (usernameValue != null && !usernames.add(usernameValue.toString().toLowerCase(Locale.ROOT)))
                throw new IllegalStateException("SQLite contains usernames that collide case-insensitively; resolve them before migration.");
        }
    }

    private static Map<String, Object> selectById(Connection connection, String table, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT * FROM " + table + " WHERE id=?")) {
            statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) return null;
                ResultSetMetaData meta = result.getMetaData();
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    String name = meta.getColumnLabel(i).toLowerCase(Locale.ROOT);
                    row.put(name, normalizeForColumn(name, result.getObject(i)));
                }
                return row;
            }
        }
    }

    private static boolean equivalent(Map<String, Object> expected, Map<String, Object> actual) {
        if (!expected.keySet().equals(actual.keySet())) return false;
        for (String key : expected.keySet()) {
            Object left = expected.get(key), right = actual.get(key);
            if (left == null || right == null) { if (left != right) return false; continue; }
            if (left instanceof Number a && right instanceof Number b) {
                if (new BigDecimal(a.toString()).compareTo(new BigDecimal(b.toString())) != 0) return false;
            } else if (!left.equals(right)) return false;
        }
        return true;
    }

    private static void importRows(Connection target, String table, List<Map<String, Object>> rows,
                                   MigrationReport report) throws SQLException {
        for (Map<String, Object> row : rows) {
            long id = number(row.get("id")).longValue();
            if (selectById(target, table, id) != null) continue;
            String columns = String.join(",", row.keySet());
            String params = String.join(",", Collections.nCopies(row.size(), "?"));
            try (PreparedStatement statement = target.prepareStatement("INSERT INTO " + table + " (" + columns + ") VALUES (" + params + ")")) {
                int index = 1;
                for (Object value : row.values()) statement.setObject(index++, value);
                statement.executeUpdate();
            }
            report.rowsImported.merge(table, 1, Integer::sum);
        }
    }

    private static void resetIdentitySequences(Connection target) throws SQLException {
        for (String table : TABLES) {
            try (PreparedStatement statement = target.prepareStatement(
                    "SELECT setval(pg_get_serial_sequence(?, 'id'), COALESCE((SELECT MAX(id) FROM " + table + "), 1), EXISTS(SELECT 1 FROM " + table + "))")) {
                statement.setString(1, table);
                statement.executeQuery().close();
            }
        }
    }

    private static boolean rowExists(Connection connection, String table, long id) throws SQLException {
        return selectById(connection, table, id) != null;
    }

    private static void verifyRows(Connection target, String table, List<Map<String, Object>> rows) throws SQLException {
        for (Map<String, Object> expected : rows) {
            long id = number(expected.get("id")).longValue();
            Map<String, Object> actual = selectById(target, table, id);
            if (actual == null || !equivalent(expected, actual))
                throw new IllegalStateException("Post-import verification failed for " + table + " row " + id + ".");
        }
    }

    private static int countRows(Connection target, String table) throws SQLException {
        if (!TABLES.contains(table)) throw new IllegalArgumentException("Unsupported table.");
        try (Statement statement = target.createStatement(); ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            result.next();
            return result.getInt(1);
        }
    }

    private static Properties targetProperties(String username, String password) {
        Properties properties = new Properties();
        properties.setProperty("user", username);
        properties.setProperty("password", password);
        return properties;
    }

    private static Long optionalLong(String value) {
        return value == null || value.isBlank() ? null : Long.parseLong(value.trim());
    }

    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) throw new IllegalStateException("Required environment variable is missing: " + key);
        return value;
    }

    private static String env(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 is unavailable", e); }
    }

    private record FilePlan(long candidateId, String bucket, String key, byte[] bytes, String contentType, String sha256) {}
    public record FileReport(long candidateId, String bucket, String key, String sha256, boolean verified) {}

    public static final class MigrationReport {
        public String startedAt = LocalDateTime.now().toString();
        public String finishedAt;
        public boolean complete;
        public boolean dryRun;
        public String error;
        public int ownerlessRowsPreserved;
        public int verifiedObjects;
        public Map<String, Integer> sourceCounts = new LinkedHashMap<>();
        public Map<String, Integer> targetCounts = new LinkedHashMap<>();
        public Map<String, Integer> rowsImported = new LinkedHashMap<>();
        public Map<String, Integer> rowsAlreadyPresent = new LinkedHashMap<>();
        public List<FileReport> files = new ArrayList<>();
    }
}
